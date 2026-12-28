/**
 * Keeps search engines and other crawlers out. Wishlists are meant for people who got a link or follow
 * someone, so nothing here should ever turn up in a search:
 * - crawlers get 403 for every page, API response and image,
 * - every response says "noindex" for those that don't identify themselves,
 * - robots.txt asks everyone else to stay away.
 * Messengers fetching a link preview are not crawlers and stay allowed.
 */
import type { RequestHandler } from 'express';

/** Search engines. They may read robots.txt and then get 403 everywhere, see ROBOTS_TXT. */
const SEARCH_ENGINES = [
  'Googlebot', 'Bingbot', 'DuckDuckBot', 'YandexBot', 'Baiduspider', 'Applebot', 'Slurp', 'Qwantbot',
  'SeznamBot', 'PetalBot',
];
/** Crawlers whose names the generic pattern below would miss, and AI and archive services. */
const OTHER_CRAWLERS =
  /google-(?:extended|inspectiontool|read-aloud|safety)|googleother|mediapartners-google|adsbot|bingpreview|yandex|baidu|sogou|naver|yeti\/|mojeek|ia_archiver|archive\.org|heritrix|scrapy|httrack|chatgpt-user|oai-search|anthropic-ai|claude-(?:web|user|search)|perplexity|cohere-ai|meta-externalagent|meta-externalfetcher|bytespider|diffbot|ahrefs|semrush/i;
/** Link previews in messengers and social networks. iMessage pretends to be two of them at once. */
const LINK_PREVIEWS =
  /facebookexternalhit|facebot|whatsapp|twitterbot|telegrambot|slackbot|slack-imgproxy|discordbot|linkedinbot|skypeuripreview|microsoftpreview|mastodon|pinterestbot|redditbot|viber|signal/i;
/** Nearly every crawler calls itself one of these. CUBOT is a phone brand. */
const GENERIC_CRAWLER = /(?<!cu)bot\b|crawl|spider|scraper/i;
const SEARCH_ENGINE_PATTERN = new RegExp(SEARCH_ENGINES.join('|'), 'i');

export function isCrawler(userAgent: string | undefined): boolean {
  if (!userAgent) return false;
  if (SEARCH_ENGINE_PATTERN.test(userAgent) || OTHER_CRAWLERS.test(userAgent)) return true;
  return !LINK_PREVIEWS.test(userAgent) && GENERIC_CRAWLER.test(userAgent);
}

/**
 * Search engines list a bare address they found elsewhere if robots.txt keeps them from opening it, and a
 * share link is all it takes to see a list. So they are not told to stay away but are turned down with 403,
 * which removes the address.
 */
export const ROBOTS_TXT = `# Nothing on this site is meant for search engines.
# The ones listed first get 403 for every page, which also removes addresses found elsewhere.
${SEARCH_ENGINES.map((name) => `User-agent: ${name}`).join('\n')}
Allow: /

# Link previews in messengers
${['facebookexternalhit', 'Twitterbot', 'WhatsApp', 'TelegramBot', 'Slackbot', 'Discordbot', 'LinkedInBot']
  .map((name) => `User-agent: ${name}`)
  .join('\n')}
Allow: /

User-agent: *
Disallow: /
`;

/** Monitoring services and Apple's check of the iOS app's domain (AASA-Bot) look like crawlers too. */
const ALWAYS_ALLOWED = /^\/(?:api\/health|healthz|\.well-known\/.*)$/;

export function rejectCrawlers(): RequestHandler {
  return (req, res, next) => {
    res.set('X-Robots-Tag', 'noindex, nofollow, noarchive, nosnippet, noimageindex');
    if (req.path === '/robots.txt') {
      res.type('text/plain').set('Cache-Control', 'public, max-age=3600').send(ROBOTS_TXT);
      return;
    }
    if (!ALWAYS_ALLOWED.test(req.path) && isCrawler(req.get('user-agent'))) {
      res.status(403).type('text/plain').set('Cache-Control', 'no-store').send('Crawlers are not allowed here.\n');
      return;
    }
    next();
  };
}
