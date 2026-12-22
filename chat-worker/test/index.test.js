import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handle, cleanup, dashboard, releases, resetReleases } from '../src/index.js';

// Fake Neon tagged-template sql: records each query's text and values, returns `rows`.
function fakeSql(rows = []) {
  const calls = [];
  const sql = (strings, ...values) => { calls.push({ text: strings.join('?'), values }); return Promise.resolve(rows); };
  sql.calls = calls;
  return sql;
}
const env = (allow = true) => ({ ADMIN_KEY: 'k3y', POST_LIMIT: { limit: async () => ({ success: allow }) }, UPDATE_LIMIT: { limit: async () => ({ success: allow }) } });
const post = (body, headers = {}) => new Request('https://w/comments', { method: 'POST', body: JSON.stringify(body), headers: { 'content-type': 'application/json', ...headers } });

test('listReturnsNewest100', async () => {
  const sql = fakeSql([{ id: 1 }]);
  const res = await handle(new Request('https://w/comments'), env(), sql);
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), [{ id: 1 }]);
  assert.match(sql.calls[0].text, /ORDER BY id DESC LIMIT 100/);
});

test('emptyBodyRejected', async () => {
  assert.equal((await handle(post({ nick: 'a', tag: 'abcd', body: '   ' }), env(), fakeSql())).status, 400);
});

test('oversizeBodyRejected', async () => {
  assert.equal((await handle(post({ tag: 'abcd', body: 'x'.repeat(1001) }), env(), fakeSql())).status, 400);
});

test('badTagRejected', async () => {
  assert.equal((await handle(post({ tag: 'ZZZZ', body: 'hi' }), env(), fakeSql())).status, 400);
});

test('notJsonRejected', async () => {
  const req = new Request('https://w/comments', { method: 'POST', body: '{oops' });
  assert.equal((await handle(req, env(), fakeSql())).status, 400);
});

test('postOk', async () => {
  const sql = fakeSql([{ id: 9 }]);
  const res = await handle(post({ nick: '  Rafi  ', tag: 'a3f2', body: '  Mail is late  ' }), env(), sql);
  assert.equal(res.status, 201);
  assert.deepEqual(await res.json(), { id: 9 });
  assert.deepEqual(sql.calls[0].values, ['Rafi', 'a3f2', 'Mail is late', false]);
});

test('blankNickBecomesAnonymousAndLongNickCut', async () => {
  const sql = fakeSql([{ id: 1 }]);
  await handle(post({ nick: ' ', tag: 'a3f2', body: 'hi' }), env(), sql);
  await handle(post({ nick: 'n'.repeat(50), tag: 'a3f2', body: 'hi' }), env(), sql);
  assert.equal(sql.calls[0].values[0], 'Anonymous');
  assert.equal(sql.calls[1].values[0].length, 30);
});

test('adminPostIsDev', async () => {
  const sql = fakeSql([{ id: 2 }]);
  await handle(post({ tag: 'a3f2', body: 'Fixed in v0.2' }, { 'x-admin-key': 'k3y' }), env(), sql);
  assert.equal(sql.calls[0].values[3], true);
});

test('wrongAdminKeyIsNotDev', async () => {
  const sql = fakeSql([{ id: 2 }]);
  await handle(post({ tag: 'a3f2', body: 'hi' }, { 'x-admin-key': 'nope' }), env(), sql);
  assert.equal(sql.calls[0].values[3], false);
});

test('deleteNeedsAdminKey', async () => {
  const del = (h) => new Request('https://w/comments/5', { method: 'DELETE', headers: h });
  assert.equal((await handle(del({}), env(), fakeSql())).status, 401);
  const sql = fakeSql();
  assert.equal((await handle(del({ 'x-admin-key': 'k3y' }), env(), sql)).status, 204);
  assert.deepEqual(sql.calls[0].values, [5]);
});

test('rateLimited', async () => {
  const sql = fakeSql();
  assert.equal((await handle(post({ tag: 'a3f2', body: 'hi' }), env(false), sql)).status, 429);
  assert.equal(sql.calls.length, 0);
});

test('unknownRouteIs404', async () => {
  assert.equal((await handle(new Request('https://w/admin'), env(), fakeSql())).status, 404);
});

test('cleanupQuery', async () => {
  const sql = fakeSql();
  await cleanup(sql);
  assert.match(sql.calls[0].text, /DELETE FROM comments WHERE created_at < now\(\) - interval '60 days' OR id NOT IN \(SELECT id FROM comments ORDER BY id DESC LIMIT 1000\)/);
});

const release = { tag_name: 'v0.4.0', body: 'notes', draft: false, prerelease: false, assets: [{ name: 'framy-v0.4.0.apk', browser_download_url: 'https://github.com/x.apk', download_count: 5 }] };
const withGitHub = (fn) => async () => {
  resetReleases();
  const real = globalThis.fetch;
  globalThis.fetch = async () => new Response(JSON.stringify([release]));
  try { await fn(); } finally { globalThis.fetch = real; }
};

test('autoUpdateCheckCountsOnce', withGitHub(async () => {
  const sql = fakeSql();
  const res = await handle(new Request('https://w/update?auto=1'), env(), sql);
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { version: '0.4.0', apk: 'https://github.com/x.apk', notes: 'notes', chat: false });
  assert.equal(sql.calls.filter((c) => /INSERT INTO checkins/.test(c.text)).length, 1);
}));

test('manualUpdateCheckNotCounted', withGitHub(async () => {
  const sql = fakeSql();
  await handle(new Request('https://w/update'), env(), sql);
  assert.equal(sql.calls.filter((c) => /INSERT/.test(c.text)).length, 0);
}));

test('dashboardNeedsAdminKey', async () => {
  assert.equal((await handle(new Request('https://w/dashboard'), env(), fakeSql())).status, 401);
  const bad = { authorization: 'Basic ' + btoa('me:wrong') };
  assert.equal((await handle(new Request('https://w/dashboard', { headers: bad }), env(), fakeSql())).status, 401);
});

test('dashboardShowsCounts', withGitHub(async () => {
  const ok = { authorization: 'Basic ' + btoa('me:k3y') };
  const res = await handle(new Request('https://w/dashboard', { headers: ok }), env(), fakeSql([{ day: '2026-12-23', n: 7 }]));
  assert.equal(res.status, 200);
  const html = await res.text();
  assert.match(html, /<b>5<\/b>downloads/);
  assert.match(html, /<b>7<\/b>phones today/);
}));

test('dashboardEscapes', () => {
  assert.doesNotMatch(dashboard([{ day: '<x>', n: 1 }], []), /<x>/);
});

test('rateLimitedCheckStillAnswersButNotCounted', withGitHub(async () => {
  const sql = fakeSql();
  const res = await handle(new Request('https://w/update?auto=1'), env(false), sql);
  assert.equal(res.status, 200);
  assert.equal(sql.calls.filter((c) => /INSERT/.test(c.text)).length, 0);
}));

test('releasesAskGitHubOnceAnHourAndKeepLastGoodList', async () => {
  resetReleases();
  const real = globalThis.fetch;
  let calls = 0;
  globalThis.fetch = async () => { calls++; return calls === 1 ? new Response(JSON.stringify([release])) : new Response('no', { status: 403 }); };
  try {
    assert.equal((await releases({}, 1_000_000)).length, 1);
    assert.equal((await releases({}, 1_000_000 + 60_000)).length, 1);
    assert.equal(calls, 1);
    assert.equal((await releases({}, 1_000_000 + 3_700_000)).length, 1); // GitHub fails: last good list stays
    assert.equal(calls, 2);
  } finally { globalThis.fetch = real; }
});

test('chatOpensAt1000PhonesADay', withGitHub(async () => {
  assert.equal((await (await handle(new Request('https://w/update'), env(), fakeSql([{ m: 999 }]))).json()).chat, false);
  assert.equal((await (await handle(new Request('https://w/update'), env(), fakeSql([{ m: 1000 }]))).json()).chat, true);
}));
