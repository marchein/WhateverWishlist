import { extractFromHtml, extractUrl, guessTitleFromUrl, type Extracted, type ScrapeSource } from './extract.js';
import { fetchPage, ScrapeError, type FetchedPage, type ScrapeErrorCode } from './safe-fetch.js';
import { imageCache } from '../services/image-cache.js';

export type ScrapeMessageCode =
  | ScrapeErrorCode
  | 'NO_LINK_FOUND'
  | 'TIMEOUT'
  | 'DNS_NOT_FOUND'
  | 'CONNECTION_REFUSED'
  | 'TLS_ERROR'
  | 'FETCH_FAILED'
  | 'BLOCKED_HTTP'
  | 'HTTP_ERROR'
  | 'ROBOT_CHECK'
  | 'NOT_A_WEB_PAGE'
  | 'TITLE_GUESSED';

/** Explains what went wrong or was guessed. Clients translate `code`; `message` is an English fallback. */
export interface ScrapeMessage {
  code: ScrapeMessageCode;
  params?: Record<string, string | number>;
  message: string;
}

export interface ScrapeResult {
  /** Exactly what the user pasted. */
  input: string;
  /** The link found in the input (null if there was none). */
  url: string | null;
  /** Where we ended up after following redirects (e.g. short links). */
  finalUrl: string | null;
  /** ok = title, image and price found on the page; partial = some; failed = nothing from the page. */
  status: 'ok' | 'partial' | 'failed';
  title: string | null;
  image: string | null;
  price: number | null;
  currency: string | null;
  siteName: string | null;
  sources: { title?: ScrapeSource; image?: ScrapeSource; price?: ScrapeSource };
  messages: ScrapeMessage[];
}

const msg = (code: ScrapeMessageCode, message: string, params?: ScrapeMessage['params']): ScrapeMessage => ({
  code,
  message,
  ...(params && { params }),
});

function describeFetchError(error: unknown): ScrapeMessage {
  const cause = (error as { cause?: unknown })?.cause;
  if (error instanceof ScrapeError) return msg(error.code, error.message);
  if (cause instanceof ScrapeError) return msg(cause.code, cause.message);
  const name = (error as Error)?.name;
  if (name === 'TimeoutError' || name === 'AbortError') return msg('TIMEOUT', 'The website took too long to respond.');
  const code = (cause as { code?: string })?.code;
  if (code === 'ENOTFOUND' || code === 'EAI_AGAIN') {
    return msg('DNS_NOT_FOUND', "The website's address couldn't be found – is the link correct?");
  }
  if (code === 'ECONNREFUSED' || code === 'ECONNRESET') return msg('CONNECTION_REFUSED', 'The website refused the connection.');
  if (code?.startsWith('CERT_') || code?.includes('SSL')) return msg('TLS_ERROR', "The website's security certificate is invalid.");
  return msg('FETCH_FAILED', 'The website could not be loaded.');
}

/** A page as the user's own browser shows it, sent by the bookmarklet or the iOS share extension. */
export interface PageSnapshot {
  url: string;
  html: string;
}

type Field = 'title' | 'image' | 'price';

/** Takes over what `extracted` found, without replacing values that are already known. */
function fillFrom(result: ScrapeResult, extracted: Extracted): void {
  const missing = (field: Field) => result[field] === null;
  if (extracted.title !== undefined && missing('title')) {
    result.title = extracted.title;
    result.sources.title = extracted.sources.title;
  }
  if (extracted.image !== undefined && missing('image')) {
    result.image = extracted.image;
    result.sources.image = extracted.sources.image;
    void imageCache.cacheImage(extracted.image).catch(() => {});
  }
  if (extracted.price !== undefined && missing('price')) {
    result.price = extracted.price;
    result.currency = extracted.currency ?? null;
    result.sources.price = extracted.sources.price;
  }
  result.siteName ??= extracted.siteName ?? null;
}

const foundCount = (result: ScrapeResult) => [result.title, result.image, result.price].filter((v) => v !== null).length;

function snapshotUrl(snapshot: PageSnapshot | undefined): string | undefined {
  if (!snapshot) return undefined;
  try {
    const url = new URL(snapshot.url);
    return url.protocol === 'http:' || url.protocol === 'https:' ? url.toString() : undefined;
  } catch {
    return undefined;
  }
}

/**
 * Reads title, picture and price for a pasted link or text. With a `snapshot` of the page (what the
 * user's browser shows, including content behind logins and bot walls) that page is read first and the
 * shop is only asked for whatever the snapshot didn't contain.
 */
export async function scrape(input: string, acceptLanguage: string, snapshot?: PageSnapshot): Promise<ScrapeResult> {
  const result: ScrapeResult = {
    input,
    url: null,
    finalUrl: null,
    status: 'failed',
    title: null,
    image: null,
    price: null,
    currency: null,
    siteName: null,
    sources: {},
    messages: [],
  };

  const pageUrl = snapshotUrl(snapshot);
  const url = pageUrl ?? extractUrl(input);
  if (!url) {
    result.title = input.slice(0, 300);
    result.sources.title = 'pasted-text';
    result.messages.push(
      msg('NO_LINK_FOUND', "We couldn't find a link in what you pasted, so we used the text as the title."),
    );
    return result;
  }
  result.url = url;
  // Text around the link (e.g. from a share sheet) is often the product name.
  const surroundingText = input.replace(url, ' ').replace(/\s+/g, ' ').trim() || undefined;

  if (snapshot && pageUrl) {
    const extracted = extractFromHtml(snapshot.html, pageUrl);
    // A robot check in the browser says nothing about the product; the shop may still answer us.
    if (!extracted.blocked) fillFrom(result, extracted);
  }
  const fromSnapshot = foundCount(result);

  let page: FetchedPage | undefined;
  if (fromSnapshot < 3) {
    try {
      page = await fetchPage(url, acceptLanguage);
      result.finalUrl = page.finalUrl;
    } catch (error) {
      if (fromSnapshot === 0) result.messages.push(describeFetchError(error));
    }
  }

  // Problems loading the page only matter when the snapshot didn't already provide something.
  const report = (message: ScrapeMessage) => {
    if (fromSnapshot === 0) result.messages.push(message);
  };
  if (page) {
    if (page.status >= 400) {
      const params = { status: page.status };
      report(
        page.status === 403 || page.status === 429 || page.status === 503
          ? msg('BLOCKED_HTTP', `The shop blocked our request (HTTP ${page.status}). Please fill in the details yourself.`, params)
          : msg('HTTP_ERROR', `The website answered with an error (HTTP ${page.status}).`, params),
      );
    } else if (page.contentType.startsWith('image/')) {
      // The item keeps the original URL; the cached copy is served as displayImageUrl.
      if (result.image === null) {
        result.image = page.finalUrl;
        void imageCache.cacheImage(page.finalUrl).catch(() => {});
        result.sources.image = 'link-itself';
      }
    } else if (page.html) {
      const extracted = extractFromHtml(page.html, page.finalUrl);
      if (extracted.blocked) {
        report(msg('ROBOT_CHECK', 'The shop showed a robot check instead of the product page, so we could not read the details.'));
      } else {
        fillFrom(result, extracted);
      }
    } else {
      const contentType = page.contentType || 'unknown type';
      report(msg('NOT_A_WEB_PAGE', `The link doesn't point to a web page (${contentType}).`, { contentType }));
    }
  }
  const foundOnPage = foundCount(result);

  const effectiveUrl = new URL(result.finalUrl ?? url);
  result.siteName ??= effectiveUrl.hostname.replace(/^www\./, '');
  if (!result.title && surroundingText) {
    result.title = surroundingText.slice(0, 300);
    result.sources.title = 'pasted-text';
  }
  if (!result.title) {
    const guessed = guessTitleFromUrl(effectiveUrl) ?? guessTitleFromUrl(new URL(url));
    if (guessed) {
      result.title = guessed;
      result.sources.title = 'link-address';
      result.messages.push(msg('TITLE_GUESSED', 'The title was guessed from the link address – please check it.'));
    }
  }

  result.status = foundOnPage === 3 ? 'ok' : foundOnPage > 0 ? 'partial' : 'failed';
  return result;
}
