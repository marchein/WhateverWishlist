import assert from 'node:assert/strict';
import type { AddressInfo } from 'node:net';
import { after, before, describe, it } from 'node:test';
import { listRequests } from './admin.js';
import { createApp } from './app.js';
import { openDatabase } from './db.js';

const db = openDatabase(':memory:');
const server = createApp(db).listen(0);

async function api(method: string, path: string, token?: string, body?: unknown) {
  const response = await fetch(`http://127.0.0.1:${(server.address() as AddressInfo).port}/api${path}`, {
    method,
    headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await response.text();
  return { status: response.status, body: text ? JSON.parse(text) : undefined };
}

describe('public wishlists and following people', () => {
  const people: Record<string, { token: string; id: string }> = {};
  const lists: Record<string, { id: string; shareToken: string; isPublic: boolean }> = {};
  const titles = (rows: { title: string }[]) => rows.map((row) => row.title).sort();
  const followed = async () => (await api('GET', '/wishlists/followed', people['fan']!.token)).body;
  const profile = async (viewer = 'fan') => (await api('GET', `/users/${people['ada']!.id}`, people[viewer]!.token)).body;
  const publish = (name: string, isPublic: boolean) =>
    api('PATCH', `/wishlists/${lists[name]!.id}`, people['ada']!.token, { isPublic });

  before(async () => {
    if (!server.listening) await new Promise<void>((resolve) => server.once('listening', resolve));
    for (const name of ['ada', 'fan', 'other']) {
      const { body } = await api('POST', '/auth/register', undefined, {
        email: `${name}@example.com`, password: 'secret-password', displayName: name,
      });
      people[name] = { token: body.token, id: body.user.id };
    }
    for (const title of ['Birthday', 'Christmas', 'Secret']) {
      lists[title] = (await api('POST', '/wishlists', people['ada']!.token, { title })).body;
    }
  });
  after(() => {
    server.close();
    db.close();
  });

  it('creates lists as private unless asked otherwise', async () => {
    assert.ok(Object.values(lists).every((list) => list.isPublic === false));
    const created = await api('POST', '/wishlists', people['other']!.token, { title: 'Open', isPublic: true });
    assert.equal(created.body.isPublic, true);
  });

  it('leads from a shared list to its owner, showing public lists and private ones already followed', async () => {
    await api('PUT', `/shared/${lists['Secret']!.shareToken}/follow`, people['fan']!.token);
    const shared = await api('GET', `/shared/${lists['Secret']!.shareToken}`, people['fan']!.token);
    assert.equal(shared.body.wishlist.ownerId, people['ada']!.id);
    assert.deepEqual(titles((await profile()).wishlists), ['Secret']);

    const published = await publish('Birthday', true);
    assert.equal(published.body.isPublic, true);
    const page = await profile();
    assert.deepEqual(titles(page.wishlists), ['Birthday', 'Secret']);
    assert.equal(page.isFollowing, false);
    assert.equal(page.wishlists.find((list: { title: string }) => list.title === 'Secret').isFollowing, true);
    assert.deepEqual(titles((await profile('other')).wishlists), ['Birthday'], 'others never see the private list');
    assert.doesNotMatch(JSON.stringify(page), /example\.com/, 'the email address stays private');

    assert.deepEqual(titles(await followed()), ['Secret'], 'a public list alone does not appear on the start page');
  });

  it('shows all public lists of a followed person, also those made public later', async () => {
    assert.equal((await api('PUT', `/users/${people['ada']!.id}/follow`, people['fan']!.token)).status, 200);
    await api('PUT', `/users/${people['ada']!.id}/follow`, people['fan']!.token);
    assert.deepEqual(titles(await followed()), ['Birthday', 'Secret']);

    await publish('Christmas', true);
    const rows = await followed();
    assert.deepEqual(titles(rows), ['Birthday', 'Christmas', 'Secret'], 'every list appears once');
    assert.equal(rows[0].title, 'Christmas', 'new lists come first');
    assert.equal(rows[0].followedVia, 'user');
    assert.equal(rows.find((row: { title: string }) => row.title === 'Secret').followedVia, 'list');

    const following = (await api('GET', '/users/followed', people['fan']!.token)).body;
    assert.equal(following.length, 1);
    assert.equal(following[0].displayName, 'ada');
    assert.equal(following[0].wishlistCount, 3);
  });

  it('hides a list again once it is private, unless it was saved itself', async () => {
    await publish('Christmas', false);
    await api('PUT', `/shared/${lists['Birthday']!.shareToken}/follow`, people['fan']!.token);
    await publish('Birthday', false);
    assert.deepEqual(titles(await followed()), ['Birthday', 'Secret']);
    assert.equal((await api('GET', `/shared/${lists['Christmas']!.shareToken}`)).status, 200, 'the link keeps working');
    await publish('Christmas', true);
  });

  it('stops showing public lists after unfollowing', async () => {
    const result = await api('DELETE', `/users/${people['ada']!.id}/follow`, people['fan']!.token);
    assert.deepEqual(result.body, { isFollowing: false });
    assert.deepEqual(titles(await followed()), ['Birthday', 'Secret']);
  });

  it('needs a login and rejects oneself, unknown people and changes by others', async () => {
    const ada = people['ada']!;
    assert.equal((await api('GET', `/users/${ada.id}`)).status, 401);
    const own = await api('PUT', `/users/${ada.id}/follow`, ada.token);
    assert.equal(own.status, 403);
    assert.equal(own.body.code, 'OWN_PROFILE');
    assert.equal((await api('GET', '/users/nobody', ada.token)).body.code, 'USER_NOT_FOUND');
    assert.equal((await profile('ada')).isSelf, true);
    const foreign = await api('PATCH', `/wishlists/${lists['Secret']!.id}`, people['fan']!.token, { isPublic: true });
    assert.equal(foreign.status, 404);
  });

  it('keeps the visibility when other details change', async () => {
    const renamed = await api('PATCH', `/wishlists/${lists['Christmas']!.id}`, people['ada']!.token, { title: 'Xmas' });
    assert.equal(renamed.body.isPublic, true);
  });

  it('counts requests of logged-in users only', async () => {
    const rows = () => db.prepare('SELECT SUM(count) AS n FROM api_requests').get() as { n: number };
    const settled = () => new Promise((resolve) => setTimeout(resolve, 50));
    await settled();
    const before = listRequests(db);
    const total = rows().n;
    await api('GET', '/auth/me', people['other']!.token);
    await api('GET', `/shared/${lists['Secret']!.shareToken}`);
    await api('GET', '/health');
    // Counted once the answer is out, which can be a moment after the client got it.
    await settled();
    const now = listRequests(db);
    const of = (report: typeof now) => report.find((user) => user.email === 'other@example.com')!.last24Hours;
    assert.equal(of(now) - of(before), 1);
    assert.equal(rows().n - total, 1, 'guests are not counted');
  });
});
