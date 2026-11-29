// The iOS share extension runs the same page capture as the web app's bookmarklet.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';

const frontend = readFileSync(new URL('../src/app/core/page-capture.ts', import.meta.url), 'utf8');
const ios = readFileSync(new URL('../../ios/WishlistShare/ExtensionPreprocessing.js', import.meta.url), 'utf8');

test('the iOS share extension captures pages like the bookmarklet', () => {
  const source = /export const PAGE_CAPTURE_SOURCE = `([\s\S]*?)`;/.exec(frontend)?.[1];
  assert.ok(source, 'PAGE_CAPTURE_SOURCE not found in page-capture.ts');
  assert.ok(
    ios.includes(`var capturePage = ${source};`),
    'Copy PAGE_CAPTURE_SOURCE from frontend/src/app/core/page-capture.ts into ios/WishlistShare/ExtensionPreprocessing.js',
  );
  const limit = /PAGE_SNAPSHOT_MAX_LENGTH = ([\d_]+);/.exec(frontend)?.[1]?.replaceAll('_', '');
  assert.ok(ios.includes(`capturePage(document, ${limit})`), 'Use the same size limit as PAGE_SNAPSHOT_MAX_LENGTH');
});
