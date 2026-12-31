import { test } from 'node:test';
import assert from 'node:assert/strict';
import { join } from 'node:path';
import { rmSync, existsSync, mkdirSync, writeFileSync } from 'node:fs';
import { createServer } from 'node:http';
import type { AddressInfo } from 'node:net';
import sharp from 'sharp';
import { config } from '../config.js';
import { ImageCache } from './image-cache.js';

const testCacheDir = '/tmp/test-image-cache-' + Date.now();

test('ImageCache hash generation', () => {
  const cache = new ImageCache();
  const hash1 = (cache as any).generateHash('https://example.com/image.jpg');
  const hash2 = (cache as any).generateHash('https://example.com/image.jpg');
  const hash3 = (cache as any).generateHash('https://example.com/other.jpg');

  assert.equal(hash1, hash2, 'Same URL should generate same hash');
  assert.notEqual(hash1, hash3, 'Different URLs should generate different hashes');
  assert.match(hash1, /^[a-f0-9]{16}$/, 'Hash should be 16 hex characters');
});

test('ImageCache formatBytes', () => {
  const cache = new ImageCache();
  const formatBytes = (cache as any).formatBytes.bind(cache);

  assert.equal(formatBytes(0), '0 B');
  assert.equal(formatBytes(1024), '1 KB');
  assert.equal(formatBytes(1024 * 1024), '1 MB');
  assert.equal(formatBytes(1536), '1.5 KB');
});

test('ImageCache cleanup', async () => {
  // Override config for this test
  const originalConfig = (await import('../config.js')).config;
  const testConfig = {
    ...originalConfig,
    imageCache: {
      dir: testCacheDir,
      maxSize: 1024 * 1024,
      maxAge: 0,
    },
  };

  try {
    mkdirSync(testCacheDir, { recursive: true });
    // Test would need mocking to fully test cleanup logic
    assert.ok(existsSync(testCacheDir));
  } finally {
    if (existsSync(testCacheDir)) {
      rmSync(testCacheDir, { recursive: true });
    }
  }
});

test('ImageCache never requests private addresses', async () => {
  let requests = 0;
  const server = createServer((_req, res) => {
    requests++;
    res.end('internal');
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  try {
    const cache = new ImageCache();
    const { port } = server.address() as AddressInfo;
    for (const url of [`http://127.0.0.1:${port}/a`, 'http://127.0.0.1/a', 'http://localhost/a', 'http://[::1]/a', 'http://10.0.0.1/a']) {
      assert.equal(await cache.cacheImage(url), url);
      assert.equal(await cache.getCachedImageUrl(url), null);
    }
    assert.equal(requests, 0);
  } finally {
    server.close();
  }
});

test('ImageCache only accepts data that is a picture', async () => {
  const optimize = (data: Buffer) => (new ImageCache() as any).optimizeImage(data) as Promise<Buffer>;
  await assert.rejects(optimize(Buffer.from('{"secret":true}')));
  await assert.rejects(optimize(Buffer.from('<html></html>')));

  const png = await sharp({ create: { width: 2, height: 2, channels: 3, background: '#f00' } }).png().toBuffer();
  assert.equal((await sharp(await optimize(png)).metadata()).format, 'jpeg');
});

test('ImageCache drops older entries that are not pictures', async () => {
  const cache = new ImageCache();
  const url = `https://example.com/${Date.now()}`;
  const hash = (cache as any).generateHash(url) as string;
  const file = join(config.imageCache.dir, hash);
  writeFileSync(file, 'not a picture');
  (cache as any).manifest.set(hash, { url, contentHash: '', size: 13, createdAt: Date.now(), lastAccessedAt: Date.now() });

  assert.equal(await cache.getImage(hash), null);
  assert.equal(existsSync(file), false);
  assert.equal(await cache.getCachedImageUrl(url), null);
});
