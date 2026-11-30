import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, writeFileSync } from 'node:fs';
import type { AddressInfo } from 'node:net';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { after, before, describe, it } from 'node:test';
import { createApp } from './app.js';
import { openDatabase } from './db.js';

// A stand-in for the built Angular app (frontend/www).
const webDir = mkdtempSync(path.join(tmpdir(), 'wishlist-web-'));
writeFileSync(
  path.join(webDir, 'index.html'),
  '<!doctype html><html><head><title>WhateverWishlist</title></head><body><app-root></app-root></body></html>',
);
writeFileSync(path.join(webDir, 'main-ABC123.js'), `console.log(${JSON.stringify('x'.repeat(2000))});`);
mkdirSync(path.join(webDir, 'assets'));
writeFileSync(path.join(webDir, 'assets', 'logo.svg'), '<svg xmlns="http://www.w3.org/2000/svg"/>');

const db = openDatabase(':memory:');
const server = createApp(db, { webDir }).listen(0);
let base = '';

const get = (url: string, headers: Record<string, string> = {}) => fetch(`${base}${url}`, { headers });

describe('web app served by the API (all-in-one image)', () => {
  let shareToken = '';

  before(async () => {
    await new Promise<void>((resolve) => server.once('listening', resolve));
    base = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
    const register = await fetch(`${base}/api/auth/register`, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ email: 'web@example.com', password: 'secret-password', displayName: 'Wendy' }),
    });
    const { token } = (await register.json()) as { token: string };
    const created = await fetch(`${base}/api/wishlists`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', authorization: `Bearer ${token}` },
      body: JSON.stringify({ title: 'Garden party' }),
    });
    shareToken = ((await created.json()) as { shareToken: string }).shareToken;
  });

  after(() => {
    server.close();
    db.close();
  });

  it('answers app routes with index.html, never cached', async () => {
    for (const route of ['/', '/wishlists', '/add', '/login?returnUrl=%2Fadd']) {
      const response = await get(route);
      assert.equal(response.status, 200, route);
      assert.match(response.headers.get('content-type') ?? '', /text\/html/);
      assert.equal(response.headers.get('cache-control'), 'no-cache');
      assert.equal(response.headers.get('x-frame-options'), 'DENY');
      assert.equal(response.headers.get('referrer-policy'), 'no-referrer');
      assert.equal(response.headers.get('content-security-policy'), null, 'helmet CSP is for the API only');
      assert.match(await response.text(), /<app-root>/);
    }
  });

  it('adds Open Graph tags to share links, for messengers that do not run JavaScript', async () => {
    const response = await get(`/s/${shareToken}`, { 'accept-language': 'en' });
    const html = await response.text();
    assert.equal(response.status, 200);
    assert.match(html, /<meta property="og:title" content="Garden party – Wendy&#39;s wishlist">[\s\S]*<\/head>/);
    assert.match(html, /<app-root>/);

    const unknown = await (await get('/s/unknownToken123', { 'accept-language': 'en' })).text();
    assert.match(unknown, /Wishlist not found/);
  });

  it('serves bundles with long-lived caching and compression', async () => {
    const response = await get('/main-ABC123.js', { 'accept-encoding': 'gzip' });
    assert.equal(response.status, 200);
    assert.equal(response.headers.get('cache-control'), 'public, max-age=31536000, immutable');
    assert.equal(response.headers.get('content-encoding'), 'gzip');

    const asset = await get('/assets/logo.svg');
    assert.equal(asset.status, 200);
    assert.match(asset.headers.get('content-type') ?? '', /image\/svg\+xml/);
  });

  it('keeps missing files and API paths as 404 instead of returning the app', async () => {
    assert.equal((await get('/assets/missing.png')).status, 404);
    const api = await get('/api/nope');
    assert.equal(api.status, 404);
    assert.equal(((await api.json()) as { code: string }).code, 'ENDPOINT_NOT_FOUND');
    assert.equal((await get('/uploads/nope.jpg')).status, 404);
  });

  it('keeps the API working and offers the old health check path', async () => {
    const health = await get('/api/health');
    assert.equal(health.status, 200);
    assert.equal(((await health.json()) as { ok: boolean }).ok, true);
    assert.equal(await (await get('/healthz')).text(), 'ok\n');
  });
});
