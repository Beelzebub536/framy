// Framy's Worker: the Global chat wall, the daily update check (also the active-phone count) and the owner dashboard.
// Never stores IPs or any per-phone id.
import { neon } from '@neondatabase/serverless';

const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json' } });
const empty = (status) => new Response(null, { status });

function isAdmin(given, expected) {
  if (!given || !expected || given.length !== expected.length) return false;
  let diff = 0; // constant-time compare
  for (let i = 0; i < given.length; i++) diff |= given.charCodeAt(i) ^ expected.charCodeAt(i);
  return diff === 0;
}

export async function handle(request, env, sql) {
  const path = new URL(request.url).pathname.replace(/\/+$/, '');
  const admin = isAdmin(request.headers.get('x-admin-key'), env.ADMIN_KEY);

  if (path === '/comments' && request.method === 'GET') {
    return json(await sql`SELECT id, nick, tag, body, is_dev, created_at FROM comments ORDER BY id DESC LIMIT 100`);
  }

  if (path === '/comments' && request.method === 'POST') {
    if (!admin) {
      const { success } = await env.POST_LIMIT.limit({ key: request.headers.get('cf-connecting-ip') || 'unknown' });
      if (!success) return json({ error: 'slow down' }, 429);
    }
    let input;
    try { input = await request.json(); } catch { return json({ error: 'invalid json' }, 400); }
    const body = typeof input?.body === 'string' ? input.body.trim() : '';
    const nick = (typeof input?.nick === 'string' ? input.nick.trim() : '').slice(0, 30) || 'Anonymous';
    const tag = typeof input?.tag === 'string' ? input.tag : '';
    if (body.length < 1 || body.length > 1000 || !/^[0-9a-f]{4}$/.test(tag)) return json({ error: 'invalid comment' }, 400);
    const [row] = await sql`INSERT INTO comments (nick, tag, body, is_dev) VALUES (${nick}, ${tag}, ${body}, ${admin}) RETURNING id`;
    return json({ id: row.id }, 201);
  }

  const del = path.match(/^\/comments\/(\d+)$/);
  if (del && request.method === 'DELETE') {
    if (!admin) return empty(401);
    await sql`DELETE FROM comments WHERE id = ${Number(del[1])}`;
    return empty(204);
  }

  if (path === '/update' && request.method === 'GET') {
    // each phone checks once a day on its own (auto=1): checks per day ~= phones in use that day
    // limit per IP: many phones can share one carrier IP, so it is generous; a flood still stops counting
    const ip = request.headers.get('cf-connecting-ip') || 'unknown';
    if (new URL(request.url).searchParams.get('auto') === '1' && (await env.UPDATE_LIMIT.limit({ key: ip })).success) {
      await sql`INSERT INTO checkins (day, n) VALUES (current_date, 1) ON CONFLICT (day) DO UPDATE SET n = checkins.n + 1`;
    }
    const latest = (await releases(env))[0];
    const apk = latest?.assets?.find((a) => a.name.endsWith('.apk'));
    if (!latest || !apk) return json({ error: 'no release' }, 404);
    const busiest = (await sql`SELECT coalesce(max(n), 0) AS m FROM checkins WHERE day > current_date - 7`)[0]?.m ?? 0;
    return json({ version: latest.tag_name.replace(/^v/, ''), apk: apk.browser_download_url, notes: (latest.body || '').slice(0, 2000), chat: Number(busiest) >= CHAT_AT });
  }

  if (path === '/dashboard' && request.method === 'GET') {
    // browser login box; any user name, password = ADMIN_KEY
    const auth = request.headers.get('authorization') || '';
    const pass = auth.startsWith('Basic ') ? (atob(auth.slice(6)).split(':').slice(1).join(':')) : '';
    if (!isAdmin(pass, env.ADMIN_KEY)) return new Response('login required', { status: 401, headers: { 'www-authenticate': 'Basic realm="Framy"' } });
    const days = await sql`SELECT day::text AS day, n FROM checkins ORDER BY day DESC LIMIT 30`;
    return new Response(dashboard(days, await releases(env)), { headers: { 'content-type': 'text/html; charset=utf-8', 'cache-control': 'no-store' } });
  }

  return empty(404);
}

const REPO = 'Beelzebub536/framy';
const CHAT_AT = 1000; // Global chat shows in the app once one day in the last week had this many phones

// Kept in the Worker's memory: the Cache API does nothing on workers.dev. A failure keeps the last good list.
// shortcut: memory is per Cloudflare isolate, so each isolate asks GitHub once an hour; set GITHUB_TOKEN if that ever hits the limit.
let memo = { at: -Infinity, list: [] };

/** Newest first. Asks GitHub at most once an hour (a failed ask is retried after 5 minutes). */
export async function releases(env, now = Date.now()) {
  if (now - memo.at < 3600_000) return memo.list;
  const headers = { 'user-agent': 'framy-worker', accept: 'application/vnd.github+json' };
  if (env.GITHUB_TOKEN) headers.authorization = `Bearer ${env.GITHUB_TOKEN}`;
  const r = await fetch(`https://api.github.com/repos/${REPO}/releases?per_page=100`, { headers }).catch(() => null);
  if (!r?.ok) { memo.at = now - 3600_000 + 300_000; return memo.list; }
  memo = { at: now, list: (await r.json()).filter((x) => !x.draft && !x.prerelease) };
  return memo.list;
}

export const resetReleases = () => { memo = { at: -Infinity, list: [] }; };

const esc = (s) => String(s).replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);

export function dashboard(days, rels) {
  const downloads = rels.map((r) => ({ tag: r.tag_name, n: r.assets.filter((a) => a.name.endsWith('.apk')).reduce((t, a) => t + a.download_count, 0) }));
  const total = downloads.reduce((t, d) => t + d.n, 0);
  const today = days[0]?.n ?? 0;
  const month = Math.max(0, ...days.map((d) => d.n));
  const rows = (list, f) => list.map(f).join('');
  return `<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><title>Framy dashboard</title>
<style>body{font:16px system-ui;margin:24px;max-width:640px;color:#222}.k{display:flex;gap:12px;flex-wrap:wrap}.k div{background:#eef2f7;border-radius:12px;padding:12px 16px}
.k b{display:block;font-size:28px}table{border-collapse:collapse;margin-top:16px;width:100%}td,th{text-align:left;padding:6px 8px;border-bottom:1px solid #ddd}</style>
<h1>Framy</h1><div class="k"><div><b>${total}</b>downloads</div><div><b>${today}</b>phones today</div><div><b>${month}</b>busiest day (30 days)</div></div>
<p style="color:#666">Phones = update checks; each phone checks once a day. No ids or IPs are stored.</p>
<table><tr><th>Day</th><th>Phones</th></tr>${rows(days, (d) => `<tr><td>${esc(d.day)}</td><td>${Number(d.n)}</td></tr>`)}</table>
<table><tr><th>Release</th><th>Downloads</th></tr>${rows(downloads, (d) => `<tr><td>${esc(d.tag)}</td><td>${d.n}</td></tr>`)}</table>`;
}

export async function cleanup(sql) {
  await sql`DELETE FROM comments WHERE created_at < now() - interval '60 days' OR id NOT IN (SELECT id FROM comments ORDER BY id DESC LIMIT 1000)`;
}

export default {
  fetch: (request, env) => handle(request, env, neon(env.DATABASE_URL)).catch(() => json({ error: 'unavailable' }, 503)),
  scheduled: (event, env, ctx) => ctx.waitUntil(cleanup(neon(env.DATABASE_URL))),
};
