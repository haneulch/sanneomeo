import assert from 'node:assert/strict';
import test from 'node:test';
import { readFile } from 'node:fs/promises';

const user = '12345678-0000-4000-8000-000000000001';
const environment = { SUPABASE_URL: 'https://trail.invalid', SUPABASE_SERVICE_ROLE_KEY: 'test-service',
  SANNEOMEO_PUBLIC_KEY: 'test-public' };
let handler;
globalThis.Deno = { env: { get: name => environment[name] }, serve: callback => { handler = callback; } };
const bundle = await readFile(new URL('../supabase/functions/sanneomeo/index.js', import.meta.url));
await import('data:text/javascript;base64,' + bundle.toString('base64'));
const stored = new Map();
let failIndexOnce = false;
globalThis.fetch = async (url, options) => {
  const path = new URL(url).pathname;
  if (path === '/auth/v1/user') return Response.json({ id: user, created_at: '2020-01-01T00:00:00Z' });
  assert.equal(options.headers.apikey, 'test-service');
  if (path === '/storage/v1/object/list/sanneomeo-verified') {
    const { prefix, offset = 0, limit } = JSON.parse(options.body);
    assert.equal(prefix, user + '/');
    return Response.json([...stored.keys()].sort().slice(offset, offset + limit).map(name => ({ name, created_at: '2026-12-04' })));
  }
  if (path === '/auth/v1/admin/users/' + user) {
    assert.equal(options.method, 'DELETE');
    assert.equal(stored.size, 0);
    return Response.json({});
  }
  if (path === '/storage/v1/object/sanneomeo-verified' && options.method === 'DELETE') {
    for (const object of JSON.parse(options.body).prefixes) {
      assert.ok(object.startsWith(user + '/'));
      stored.delete(object.slice(user.length + 1));
    }
    return Response.json({});
  }
  const prefix = '/storage/v1/object/sanneomeo-verified/' + user + '/';
  assert.ok(path.startsWith(prefix));
  const name = path.slice(prefix.length);
  if (options.method === 'POST') {
    const marker = name.startsWith('visit-');
    assert.equal(options.headers['x-upsert'], marker ? 'true' : 'false');
    if (marker && failIndexOnce) {
      failIndexOnce = false;
      return new Response(null, { status: 503 });
    }
    if (!marker && stored.has(name)) return Response.json({error:'Duplicate'}, {status:400});
    stored.set(name, JSON.parse(options.body));
  }
  return stored.has(name) ? Response.json(stored.get(name)) : Response.json({}, { status: 404 });
};
function call(path, body, account = true) {
  const headers = { apikey: 'test-public' };
  if (account) headers.Authorization = 'Bearer test-user';
  return handler(new Request('https://trail.invalid/functions/v1/sanneomeo/' + path, {
    headers, method: body ? 'POST' : 'GET', body: body ? JSON.stringify(body) : undefined,
  }));
}
test('catalog works offline and passport requires a session', async () => {
  const catalog = await (await call('mountains')).json();
  assert.equal(catalog.source, 'static');
  assert.equal(catalog.items.length, 18);
  assert.equal((await call('passport', null, false)).status, 401);
});
test('only a recent and accurate GPS visit can create a unique account stamp', async () => {
  const fix = { mountain: '북한산', lat: 37.658, lng: 126.977, accuracy: 10, time: Date.now(), provider: 'gps', mock: false };
  for (const delta of [{mock:true},{provider:'network'},{time:Date.now()-70000},{lat:36},{accuracy:101}]) {
    assert.equal((await call('stamp', {...fix, ...delta})).status, 422);
  }
  assert.equal(stored.size, 0);
  assert.equal((await call('stamp', fix)).status, 200);
  assert.equal((await call('stamp', fix)).status, 200);
  assert.equal(stored.size, 1);
  const { stamps } = await (await call('passport')).json();
  assert.deepEqual(stamps, [{ mountain: '북한산', date: '2026-12-04' }]);
  const row = await (await call('stamp?m=' + encodeURIComponent('북한산'))).json();
  assert.equal(row.mountain, fix.mountain);
  assert.equal(row.lat, undefined);
  const remove = new Request('https://trail.invalid/functions/v1/sanneomeo/account', {
    method: 'DELETE', headers: { apikey: 'test-public', Authorization: 'Bearer test-user' },
  });
  assert.equal((await handler(remove)).status, 200);
  assert.equal(stored.size, 0);
});

test('delayed delivery checks the original observation, preserves its date and is idempotent after a partial write', async () => {
  const time = Date.parse('2026-01-05T16:30:00Z');
  const visit = { account: user, mountain: '북한산', lat: 37.658, lng: 126.977, accuracy: 10,
    time, checkedAt: time + 500, provider: 'gps', mock: false, photo: '/9j/abcd' };
  assert.equal((await call('queued-stamp', visit, false)).status, 401);
  for (const change of [{ account: 'another-user' }, { checkedAt: time + 61000 }, { time: 1000, checkedAt: 2000 },
    { time: Date.now() + 30000, checkedAt: Date.now() + 30000 }, { checkedAt: null }, { mock: true },
    { provider: 'network' }, { accuracy: 101 }, { lat: 34 }]) {
    assert.equal((await call('queued-stamp', { ...visit, ...change })).status, 422);
  }
  assert.equal(stored.size, 0);
  failIndexOnce = true;
  assert.equal((await call('queued-stamp', visit)).status, 503);
  const expected = { mountain: '북한산', date: '2026-01-06' };
  assert.deepEqual(await (await call('queued-stamp', visit)).json(), expected);
  assert.deepEqual(await (await call('queued-stamp', { ...visit, time: time + 86400000, checkedAt: time + 86400000 })).json(), expected);
  assert.deepEqual((await (await call('passport')).json()).stamps, [expected]);
  assert.deepEqual(await (await call('stamp?m=' + encodeURIComponent('북한산'))).json(), { ...expected, photo: visit.photo });
  assert.equal(stored.size, 2);
  const response = await handler(new Request('https://trail.invalid/functions/v1/sanneomeo/account', {
    method: 'DELETE', headers: { apikey: 'test-public', Authorization: 'Bearer test-user' },
  }));
  assert.equal(response.status, 200);
  assert.equal(stored.size, 0);
});

test('repeat visits retain separate notes and photos, one stamp, and the original visit on retry', async () => {
  const time = Date.parse('2026-01-01T12:00:00Z');
  const makeVisit = (when, suffix, note) => ({ account: user, mountain: '북한산', lat: 37.658, lng: 126.977,
    accuracy: 10, provider: 'gps', mock: false, time: when, checkedAt: when + 10, note,
    visitId: when + '-12345678-0000-4000-8000-00000000000' + suffix });
  const spring = { ...makeVisit(time, '1', '첫 방문'), photo: '/9j/abcd' };
  const winter = makeVisit(time + 86400000, '2', '다시 찾은 산');
  const sameDay = makeVisit(time, '3', '');
  for (const change of [{ note: 'x'.repeat(161) }, {note: 'a\nb'}, { visitId: '../' }, { time: time + 1 }, { account: 'other' }])
    assert.equal((await call('journal', { ...spring, ...change })).status, 422);
  for (const body of [winter, spring, sameDay, { ...spring, note: 'retry' }])
    assert.equal((await call('journal', body)).status, 200);
  const get = async path => (await call(path)).json();
  const passport = await get('passport?history=1');
  assert.deepEqual(passport.stamps, [{ mountain: spring.mountain, date: '2026-01-01' }]);
  assert.deepEqual(passport.visits.map(r => r.visitId), [spring.visitId, sameDay.visitId, winter.visitId]);
  const details = 'stamp?m=' + encodeURIComponent(spring.mountain);
  assert.equal((await get(details)).photo, spring.photo);
  assert.equal((await get(details + '&visitId=' + spring.visitId)).note, spring.note);
  assert.equal((await get(details + '&visitId=' + winter.visitId)).photo, null);
  assert.equal((await call('stamp?m=other&visitId=' + winter.visitId)).status, 404);
  const oldClient = await call('queued-stamp', { ...winter, visitId: undefined });
  assert.deepEqual(await oldClient.json(), passport.stamps[0]);
  assert.equal(stored.size, 3);
  const legacyKey = Buffer.from(spring.mountain).toString('hex');
  stored.set(legacyKey, {mountain: spring.mountain, date: '2026-12-04', photo: '/9j/legacy'});
  assert.equal((await get('passport?history=1')).visits.length, 4);
  assert.equal((await get(details + '&legacy=1')).photo, '/9j/legacy');
  for (let i = 0; i < 501; i++) stored.set('test-' + i, {});
  assert.equal((await get('passport?history=1')).visits.length, 4);
  assert.equal((await handler(new Request('https://trail.invalid/functions/v1/sanneomeo/account', {
    method: 'DELETE', headers: { apikey: 'test-public', Authorization: 'Bearer test-user' },
  }))).status, 200);
  assert.equal(stored.size, 0);
});
