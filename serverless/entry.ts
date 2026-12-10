import { GET as seasonal } from '../app/api/seasonal/route';
import { GET as mountains } from '../app/api/mountains/route';
import { GET as nearby } from '../app/api/nearby/route';
import { GET as temples } from '../app/api/temples/route';
import { GET as festivals } from '../app/api/festivals/route';
import { GET as transit } from '../app/api/transit/route';
import { GET as safety } from '../app/api/safety/route';
import { GET as photo } from '../app/api/photo/route';
import { GET as poi } from '../app/api/poi/route';
import { loadMountains } from '../lib/mountains-loader';
import { distKm } from '../lib/geo';

const routes = new Map(Object.entries({ seasonal, mountains, nearby, temples, festivals, transit, safety, photo, poi }));
const base = Deno.env.get('SUPABASE_URL');
const service = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY');
const keys = [Deno.env.get('SANNEOMEO_PUBLIC_KEY'), Deno.env.get('SUPABASE_ANON_KEY')].filter(Boolean);
const headers = { apikey: service, Authorization: 'Bearer ' + service, 'Content-Type': 'application/json' };
const bucket = base + '/storage/v1/object';
const prefix = '/sanneomeo-verified/';
const json = (value: unknown, status = 200) => Response.json(value, { status, headers: { 'Cache-Control': 'no-store' } });
const filename = (name: string) => Array.from(new TextEncoder().encode(name), b => b.toString(16).padStart(2, '0')).join('');

const visitIdPattern = /^([0-9]{13})-([0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12})$/;
const koreaDate = (time: number) => new Date(time + 9 * 3600000).toISOString().slice(0, 10);
const journalKey = (name: string, visitId: string) => 'journal-' + filename(name) + '-' + visitId;
type StoredFile = { name: string; created_at: string };
type Visit = { mountain: string; date: string; visitId?: string };

async function listPage(id: string, offset: number): Promise<StoredFile[]> {
  const res = await fetch(bucket + '/list/sanneomeo-verified', { method: 'POST', headers,
    body: JSON.stringify({prefix: id + '/', offset, limit: 500, sortBy: {column: 'name', order: 'asc'}}) });
  if (!res.ok) throw new Error('Storage list unavailable');
  return await res.json();
}

async function listVisits(id: string): Promise<Visit[]> {
  const files: StoredFile[] = [];
  for (;;) {
    const page = await listPage(id, files.length);
    files.push(...page);
    if (page.length < 500) break;
  }
  const dates = new Map<string, string>();
  const visits: Visit[] = [];
  const decode = (hex: string) => new TextDecoder().decode(Uint8Array.from(hex.match(/../g)!, pair => parseInt(pair, 16)));
  for (const file of files) {
    const marker = /^visit-(\d{4}-\d{2}-\d{2})-([a-f0-9]+)$/.exec(file.name);
    if (marker) dates.set(marker[2], marker[1]);
    const entry = /^journal-((?:[a-f0-9]{2})+)-(.+)$/.exec(file.name);
    if (entry && visitIdPattern.test(entry[2])) {
      visits.push({ mountain: decode(entry[1]), date: koreaDate(Number(entry[2].slice(0, 13))), visitId: entry[2] });
    }
  }
  for (const file of files) {
    if (/^(?:[a-f0-9]{2})+$/.test(file.name))
      visits.push({ mountain: decode(file.name), date: dates.get(file.name) ?? file.created_at });
  }
  return visits.sort((a, b) => a.date.slice(0, 10).localeCompare(b.date.slice(0, 10)) ||
    (a.visitId ?? '').localeCompare(b.visitId ?? ''));
}

async function readStampBody(req: Request): Promise<string | null> {
  const reader = req.body?.getReader();
  if (!reader) return '';
  const decoder = new TextDecoder();
  let body = '';
  let bytes = 0;
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) return body + decoder.decode();
      bytes += value.length;
      if (bytes > 250000) {
        await reader.cancel();
        return null;
      }
      body += decoder.decode(value, { stream: true });
    }
  } finally {
    reader.releaseLock();
  }
}

export async function handle(req: Request): Promise<Response> {
  try {
    if (!keys.includes(req.headers.get('apikey'))) return json({}, 401);
    const url = new URL(req.url);
    const action = url.pathname.split('/').pop() || '';
    const lookup = routes.get(action);
    if (lookup && req.method === 'GET') return await lookup(req);
    if (!['passport', 'stamp', 'queued-stamp', 'journal', 'account'].includes(action)) return json({}, 404);
    const bearer = req.headers.get('Authorization') || '';
    if (!bearer.startsWith('Bearer ')) return json({}, 401);
    const who = await fetch(base + '/auth/v1/user', { headers: { apikey: service, Authorization: bearer } });
    if (!who.ok) return json({}, who.status === 401 || who.status === 403 ? 401 : 503);
    const { id, created_at: accountCreatedAt } = await who.json();
    if (typeof id !== 'string' || !/^[0-9a-f-]{36}$/i.test(id)) return json({}, 401);
    if (action === 'account' && req.method === 'DELETE') {
      for (;;) {
        const files = await listPage(id, 0);
        if (!files.length) break;
        const removed = await fetch(bucket + '/sanneomeo-verified', {
          method: 'DELETE', headers,
          body: JSON.stringify({ prefixes: files.map(file => id + '/' + file.name) }),
        });
        if (!removed.ok) return json({}, 503);
      }
      const removed = await fetch(base + '/auth/v1/admin/users/' + id, { method: 'DELETE', headers });
      return json({}, removed.ok ? 200 : 503);
    }
    if (action === 'passport' && req.method === 'GET') {
      const visits = await listVisits(id);
      const stamps = new Map<string, Visit>();
      for (const visit of visits) {
        if (!stamps.has(visit.mountain)) stamps.set(visit.mountain, { mountain: visit.mountain, date: visit.date });
      }
      return json({ stamps: [...stamps.values()], ...(url.searchParams.has('history') ? { visits } : {}) });
    }
    if (action === 'stamp' && req.method === 'GET') {
      const name = url.searchParams.get('m') || '';
      if (!name || name.length > 64) return json({},400);
      const visitId = url.searchParams.get('visitId');
      if (visitId && !visitIdPattern.test(visitId)) return json({}, 400);
      const path = bucket + prefix + id + '/';
      let record = await fetch(path + (visitId ? journalKey(name, visitId) : filename(name)), { headers });
      if (!visitId && !record.ok && !url.searchParams.has('legacy')) {
        const first = (await listVisits(id)).find(v => v.mountain === name);
        if (first?.visitId) record = await fetch(path + journalKey(name, first.visitId), { headers });
      }
      return record.ok ? json(await record.json()) : json({}, record.status === 404 ? 404 : 503);
    }
    const journal = action === 'journal';
    const queued = action === 'queued-stamp' || journal;
    if ((!queued && action !== 'stamp') || req.method !== 'POST') return json({}, 405);
    const raw = await readStampBody(req);
    if (raw === null) return json({}, 413);
    const b = JSON.parse(raw);
    const now = Date.now();
    const checkedAt = queued ? b?.checkedAt : now;
    if (queued && (b?.account !== id || !Number.isSafeInteger(checkedAt) || checkedAt > now + 5000 ||
        !Number.isFinite(Date.parse(accountCreatedAt)) || b.time < Date.parse(accountCreatedAt) - 60000)) return json({}, 422);
    if (!b || b.provider !== 'gps' || b.mock !== false || ![b.lat,b.lng,b.accuracy,b.time].every(Number.isFinite) ||
        Math.abs(b.lat) > 90 || Math.abs(b.lng) > 180 || b.accuracy <= 0 || b.accuracy > 100 ||
        b.time > now + 5000 || b.time > checkedAt + 5000 || b.time < checkedAt - 60000) return json({}, 422);
    const catalog = await loadMountains();
    const target = catalog.items.find(m => m.ko === b.mountain);
    if (queued && !target && catalog.source === 'static') return json({}, 503);
    if (!target || !(target.lat >= 32 && target.lat <= 39 && target.lng >= 124 && target.lng <= 132) || distKm(target, b) + b.accuracy / 1000 > 5) return json({},422);
    if (b.photo && (typeof b.photo !== 'string' || !/^\/9j\/[A-Za-z0-9+/=]+$/.test(b.photo))) return json({}, 400);
    if (journal && (typeof b.visitId !== 'string' || !visitIdPattern.test(b.visitId) ||
        Number(b.visitId.slice(0, 13)) !== b.time || typeof b.note !== 'string' ||
        b.note.length > 160 || /[\r\n]/.test(b.note))) return json({}, 422);
    if (!journal) {
      const previous = (await listVisits(id)).find(visit => visit.mountain === target.ko);
      if (previous?.visitId) return json({ mountain: previous.mountain, date: previous.date });
    }
    const path = bucket + prefix + id + '/' + (journal ? journalKey(target.ko, b.visitId) : filename(target.ko));
    const date = queued ? koreaDate(b.time) : new Date(now).toISOString();
    const stamp = { mountain: target.ko, date, ...(journal ? { visitId: b.visitId } : {}) };
    const saved = await fetch(path, {
      method: 'POST', headers: { ...headers, 'x-upsert': 'false' },
      body: JSON.stringify({ ...stamp, ...(journal ? {note: b.note} : {}), photo: b.photo || null }),
    });
    if (!saved.ok) {
      const reason = await saved.json().catch(() => ({}));
      if (!(saved.status === 409 || reason.error === 'Duplicate' || reason.statusCode === '409')) return json({},503);
      const existing = await fetch(path, { headers });
      if (!existing.ok) return json({}, 503);
      stamp.date = (await existing.json()).date;
    }
    if (queued && !journal) {
      const marker = bucket + prefix + id + '/visit-' + stamp.date.slice(0, 10) + '-' + filename(target.ko);
      const indexed = await fetch(marker, { method: 'POST', headers: { ...headers, 'x-upsert': 'true' }, body: '{}' });
      if (!indexed.ok) return json({}, 503);
    }
    return json(stamp);
  } catch (e) { return json({}, e instanceof SyntaxError ? 400 : 503); }
}
Deno.serve(handle);
