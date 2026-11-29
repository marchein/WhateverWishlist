/**
 * "Save from any page": the bookmarklet (web) and the share extension (iOS) both run
 * PAGE_CAPTURE_SOURCE on the shop page. It copies the parts of the page that the backend's scraper
 * reads (title, meta tags, JSON-LD, product markup) into a small HTML document, so details are taken
 * from what the user's browser shows – including pages that block our server.
 *
 * Keep this function in sync with ios/WishlistShare/ExtensionPreprocessing.js (a test checks it).
 * It runs on arbitrary websites and inside a javascript: URL, so it is plain ES5, uses no comments,
 * ends every statement with a semicolon and contains no "%".
 */
export const PAGE_CAPTURE_SOURCE = `function (doc, max) {
  var parts = [];
  var used = 0;
  var add = function (html) {
    if (html && used + html.length <= max) {
      parts.push(html);
      used += html.length;
    }
  };
  var escape = function (text) {
    return String(text || '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  };
  var each = function (selector, take) {
    var list = doc.querySelectorAll(selector);
    for (var i = 0; i < list.length; i++) take(list[i]);
  };
  var first = function (root, selector) {
    var el = root.querySelector(selector);
    return el ? el.outerHTML : '';
  };
  add('<title>' + escape(doc.title) + '</title>');
  each('meta[property],meta[name],meta[itemprop],link[rel="image_src"],link[rel="canonical"]', function (el) {
    add(el.outerHTML);
  });
  each('#productTitle,#landingImage,#imgBlkFront,#ebooksImgBlkFront,#priceblock_ourprice,#priceblock_dealprice,#price_inside_buybox', function (el) {
    add(el.outerHTML);
  });
  each('#corePrice_feature_div,#corePriceDisplay_desktop_feature_div', function (el) {
    add('<div id="' + el.id + '">' + first(el, '.a-offscreen') + '</div>');
  });
  add(first(doc, '[itemprop="price"]'));
  add(first(doc, '[itemprop="priceCurrency"]'));
  var product = doc.querySelector('[itemtype*="schema.org/Product"]');
  if (product) {
    add('<div itemscope itemtype="https://schema.org/Product">' + first(product, '[itemprop="name"]') + first(product, '[itemprop="image"]') + '</div>');
  }
  each('script[type="application/ld+json"]', function (el) {
    add('<script type="application/ld+json">' + el.textContent + '</script>');
  });
  return '<!doctype html><html><head>' + parts.join('') + '</head><body></body></html>';
}`;

/** Characters of captured HTML; the backend accepts up to 200 000, URLs must stay reasonably short. */
export const PAGE_SNAPSHOT_MAX_LENGTH = 100_000;

/** Path of the page that receives what the bookmarklet captured. */
export const ADD_PATH = '/add';

/** The bookmarklet as a `javascript:` URL for `origin` (where the web app is served). */
export function bookmarkletUrl(origin: string): string {
  const capture = PAGE_CAPTURE_SOURCE.replace(/\s*\n\s*/g, ' ');
  const code =
    '(function () {' +
    ` var capture = ${capture};` +
    ' var params = new URLSearchParams();' +
    " params.set('url', location.href);" +
    " try { params.set('page', capture(document, " + PAGE_SNAPSHOT_MAX_LENGTH + ')); } catch (e) {}' +
    ` var target = ${JSON.stringify(origin + ADD_PATH)} + '#' + params.toString();` +
    " if (!window.open(target, '_blank')) location.href = target;" +
    ' })(); void 0;';
  return `javascript:${code.replace(/%/g, '%25')}`;
}

/** What arrives at /add: from the bookmarklet (#url=…&page=…) or a share target (?url=…&title=…&text=…). */
export interface AddRequest {
  url: string | null;
  /** Captured HTML of the page. */
  page: string | null;
  /** Text shared along with the link, e.g. the product name. */
  text: string | null;
}

export function parseAddRequest(search: string, hash: string): AddRequest | null {
  const fromHash = new URLSearchParams(hash.replace(/^#/, ''));
  const fromQuery = new URLSearchParams(search.replace(/^\?/, ''));
  const value = (key: string) => (fromHash.get(key) ?? fromQuery.get(key))?.trim() || null;
  const url = value('url');
  const text = [value('title'), value('text')].filter(Boolean).join(' ') || null;
  if (!url && !text) return null;
  return { url, page: url ? value('page') : null, text };
}

/** The text sent to the scraper: the shared text plus the link, unless the text already contains it. */
export function scrapeInput(request: AddRequest): string {
  const { url, text } = request;
  if (!url) return text ?? '';
  if (!text || text.includes(url)) return text ?? url;
  return `${text} ${url}`;
}
