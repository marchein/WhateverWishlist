import assert from 'node:assert/strict';
import { mkdtempSync, writeFileSync } from 'node:fs';
import type { AddressInfo } from 'node:net';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { after, before, describe, it } from 'node:test';
import { createApp } from './app.js';
import { isCrawler } from './crawlers.js';
import { openDatabase } from './db.js';

const GOOGLE = 'Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)';
const WHATSAPP = 'WhatsApp/2.23.20.0';

describe('crawlers', () => {
  it('recognizes search engines, AI and SEO crawlers', () => {
    for (const agent of [
      GOOGLE,
      'Mozilla/5.0 AppleWebKit/537.36 (KHTML, like Gecko; compatible; bingbot/2.0; +http://www.bing.com/bingbot.htm) Chrome/116.0.1938.76 Safari/537.36',
      'DuckDuckBot/1.1; (+http://duckduckgo.com/duckduckbot.html)',
      'Mozilla/5.0 (compatible; YandexImages/3.0; +http://yandex.com/bots)',
      'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_5) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/13.1.1 Safari/605.1.15 (Applebot/0.1; +http://www.apple.com/go/applebot)',
      'Mozilla/5.0 AppleWebKit/537.36 (KHTML, like Gecko; compatible; GPTBot/1.2; +https://openai.com/gptbot)',
      'Mozilla/5.0 (compatible; ClaudeBot/1.0; +claudebot@anthropic.com)',
      'CCBot/2.0 (https://commoncrawl.org/faq/)',
      'Mozilla/5.0 (compatible; AhrefsBot/7.0; +http://ahrefs.com/robot/)',
      'meta-externalagent/1.1 (+https://developers.facebook.com/docs/sharing/webmasters/crawler)',
      'Googlebot/2.1 WhatsApp/2',
    ]) {
      assert.equal(isCrawler(agent), true, agent);
    }
  });

  it('lets people, the iOS app and messenger previews through', () => {
    for (const agent of [
      undefined,
      'Mozilla/5.0 (iPhone; CPU iPhone OS 18_4 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.4 Mobile/15E148 Safari/604.1',
      'Mozilla/5.0 (Linux; Android 9; CUBOT X20) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36',
      'Wishlist/42 CFNetwork/3826.500.131 Darwin/24.5.0',
      WHATSAPP,
      // iMessage
      'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_11_1) AppleWebKit/601.2.4 (KHTML, like Gecko) Version/9.0.1 Safari/601.2.4 facebookexternalhit/1.1 Facebot Twitterbot/1.0',
      'Slackbot-LinkExpanding 1.0 (+https://api.slack.com/robots)',
      'TelegramBot (like TwitterBot)',
      'Mozilla/5.0 (compatible; Discordbot/2.0; +https://discordapp.com)',
    ]) {
      assert.equal(isCrawler(agent), false, String(agent));
    }
  });

  describe('server', () => {
    const db = openDatabase(':memory:');
    const webDir = mkdtempSync(path.join(tmpdir(), 'wishlist-crawl-'));
    writeFileSync(path.join(webDir, 'index.html'), '<html><head></head><body></body></html>');
    const server = createApp(db, { webDir }).listen(0);
    const get = (target: string, agent: string) =>
      fetch(`http://127.0.0.1:${(server.address() as AddressInfo).port}${target}`, { headers: { 'user-agent': agent } });

    before(() => new Promise<void>((resolve) => server.once('listening', resolve)));
    after(() => {
      server.close();
      db.close();
    });

    it('turns crawlers away from pages, the API and images', async () => {
      for (const target of ['/', '/s/abcdefgh12', '/api/shared/abcdefgh12', '/uploads/x.jpg', '/_cache/0123456789abcdef']) {
        const response = await get(target, GOOGLE);
        assert.equal(response.status, 403, target);
        assert.match(response.headers.get('x-robots-tag') ?? '', /noindex/);
      }
      const count = db.prepare('SELECT COUNT(*) AS n FROM api_requests').get() as { n: number };
      assert.equal(count.n, 0);
    });

    it('tells everyone else not to index anything, and serves robots.txt to all', async () => {
      const page = await get('/', 'Mozilla/5.0 Safari/604.1');
      assert.equal(page.status, 200);
      assert.match(page.headers.get('x-robots-tag') ?? '', /noindex, nofollow/);
      const robots = await get('/robots.txt', GOOGLE);
      assert.equal(robots.status, 200);
      assert.match(await robots.text(), /User-agent: \*\nDisallow: \//);
    });

    it('keeps link previews and monitoring working', async () => {
      assert.equal((await get('/s/abcdefgh12', WHATSAPP)).status, 200);
      assert.equal((await get('/api/health', 'UptimeRobot/2.0')).status, 200);
      assert.equal((await get('/healthz', 'UptimeRobot/2.0')).status, 200);
    });
  });
});
