import assert from 'node:assert/strict';
import type { Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { after, describe, it } from 'node:test';
import express, { type Request } from 'express';
import { appLinksRouter, parseIosAppConfig, smartBannerFor, type IosAppConfig } from './app-links.js';

const servers: Server[] = [];

async function serve(ios: IosAppConfig): Promise<string> {
  const app = express();
  app.use(appLinksRouter(ios));
  const server = app.listen(0);
  servers.push(server);
  await new Promise<void>((resolve) => server.once('listening', resolve));
  return `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
}

after(() => servers.forEach((server) => server.close()));

describe('iOS app links', () => {
  it('parses and validates the configuration', () => {
    assert.deepEqual(parseIosAppConfig({}), { appIds: [], appStoreId: undefined });
    assert.deepEqual(
      parseIosAppConfig({ IOS_APP_IDS: ' ABCDE12345.com.example.app , ABCDE12345.com.example.beta', IOS_APP_STORE_ID: '123' }),
      { appIds: ['ABCDE12345.com.example.app', 'ABCDE12345.com.example.beta'], appStoreId: '123' },
    );
    assert.throws(() => parseIosAppConfig({ IOS_APP_IDS: 'com.example.app' }), /IOS_APP_IDS/);
    assert.throws(() => parseIosAppConfig({ IOS_APP_STORE_ID: 'id123' }), /IOS_APP_STORE_ID/);
  });

  it('serves nothing while no app is configured', async () => {
    const base = await serve({ appIds: [] });
    assert.equal((await fetch(`${base}/.well-known/apple-app-site-association`)).status, 404);
    assert.equal(smartBannerFor({} as Request, { appIds: [] }, 'https://wishlist.example.com'), '');
  });

  it('serves the apple-app-site-association file as JSON', async () => {
    const base = await serve({ appIds: ['ABCDE12345.com.example.app'] });
    const response = await fetch(`${base}/.well-known/apple-app-site-association`);
    assert.equal(response.status, 200);
    assert.match(response.headers.get('content-type') ?? '', /application\/json/);
    assert.deepEqual(await response.json(), {
      applinks: {
        details: [
          {
            appIDs: ['ABCDE12345.com.example.app'],
            components: [{ '/': '/s/*' }, { '/': '/wishlists' }, { '/': '/status' }],
          },
        ],
      },
      webcredentials: { apps: ['ABCDE12345.com.example.app'] },
    });
  });

  it('renders the Smart App Banner, pointing share pages to their list', () => {
    const banner = (token?: string) =>
      smartBannerFor({} as Request, { appIds: [], appStoreId: '6835103795' }, 'https://wishlist.example.com', token);
    assert.equal(banner(), '<meta name="apple-itunes-app" content="app-id=6835103795">');
    assert.equal(
      banner('abcDEF12_-'),
      '<meta name="apple-itunes-app" content="app-id=6835103795, app-argument=https://wishlist.example.com/s/abcDEF12_-">',
    );
    // Anything that isn't a share token is dropped instead of ending up in the page.
    assert.equal(banner('x"><script>'), '<meta name="apple-itunes-app" content="app-id=6835103795">');
  });
});
