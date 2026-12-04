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
globalThis.fetch = async (url, options) => {
  const path = new URL(url).pathname;
  if (path === '/auth/v1/user') return Response.json({ id: user });
  assert.equal(options.headers.apikey, 'test-service');
  if (path === '/storage/v1/object/list/sanneomeo-verified') {
    assert.equal(JSON.parse(options.body).prefix, user + '/');
    return Response.json([...stored.keys()].map(name => ({ name, created_at: '2026-12-04' })));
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
    assert.equal(options.headers['x-upsert'], 'false');
    if (stored.has(name)) return Response.json({error:'Duplicate'}, {status:400});
    stored.set(name, JSON.parse(options.body));
  }
  return Response.json(stored.get(name));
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
