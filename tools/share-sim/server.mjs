// 시뮬레이션용 공유 서버: 실제 worker.js를 그대로 돌리고, KV만 메모리로 흉내
// MODE=normal  : 바로 반영되는 KV
// MODE=edge    : 실제 Cloudflare KV처럼 '다른 위치에서 읽으면 최대 N초 늦게 보임' (X-Edge 헤더로 폰마다 다른 위치)
import http from 'node:http';
import worker from '../../server/worker.js';
import { DatabaseSync } from 'node:sqlite';
// D1 흉내: 문장 하나하나와 batch는 원자적으로, 문장 사이에는 다른 요청이 끼어들 수 있게(진짜 네트워크처럼)
let sq = new DatabaseSync(':memory:'); let lock = Promise.resolve();
const tick = () => new Promise(r => setTimeout(r, 8 + Math.random() * 12));
const exec1 = (sql, a) => { const st = sq.prepare(sql); return /^\s*(SELECT)/i.test(sql) ? { results: st.all(...a) } : (() => { const r = st.run(...a); return { results: [], meta: { changes: Number(r.changes) } }; })(); };
function serial(fn){ const p = lock.then(async () => { await tick(); return fn(); }); lock = p.catch(() => {}); return p; }
const DB = { prepare(sql){ const mk = a => ({ sql, a, bind: (...b) => mk(b), first: async () => (await serial(() => exec1(sql, a))).results[0] || null, all: async () => serial(() => exec1(sql, a)), run: async () => serial(() => exec1(sql, a)) }); return mk([]); },
  batch: async L => serial(() => { sq.exec('BEGIN'); try { const R = L.map(x => exec1(x.sql, x.a)); sq.exec('COMMIT'); return R; } catch (e) { sq.exec('ROLLBACK'); throw e; } }) };
const USE_DB = process.env.DB !== '0';
const MODE = process.env.MODE || 'normal', LAG = +(process.env.LAG || 60) * 1000, PORT = +(process.env.PORT || 8787);
const store = new Map();            // key -> {v, at, exp}
const cache = new Map();            // edge|key -> {v, until}
const log = [];
function kv(edge){ return {
  async get(k){ const now = Date.now();
    if (MODE === 'edge'){ const c = cache.get(edge + '|' + k); if (c && c.until > now) return c.v; }
    const o = store.get(k); const v = o && (!o.exp || o.exp > now) ? o.v : null;
    if (MODE === 'edge') cache.set(edge + '|' + k, { v, until: now + LAG });
    await new Promise(r => setTimeout(r, 15)); return v; },
  async put(k, v, opt){ await new Promise(r => setTimeout(r, 25)); store.set(k, { v, at: Date.now(), exp: opt && opt.expirationTtl ? Date.now() + opt.expirationTtl * 1000 : 0 });
    if (MODE === 'edge') cache.set(edge + '|' + k, { v, until: Date.now() + LAG }); },
  async delete(k){ store.delete(k); if (MODE === 'edge') cache.delete(edge + '|' + k); } }; }
http.createServer(async (req, res) => {
  if (req.url === '/__reset'){ store.clear(); cache.clear(); log.length = 0; for (const t of ['grp','mem','ev','code']) try { sq.exec('DELETE FROM ' + t); } catch (e) {} res.end('ok'); return; }
  if (req.url === '/__dump'){ res.setHeader('content-type', 'application/json');
    let groups = [...store].filter(([k]) => k.startsWith('g:')).map(([k, o]) => JSON.parse(o.v));
    try { const G = sq.prepare('SELECT * FROM grp').all(); if (G.length) groups = groups.filter(g => !G.some(x => x.id === g.id)).concat(G.map(g => ({ ...g, members: sq.prepare('SELECT * FROM mem WHERE gid = ?').all(g.id), ev: Object.fromEntries(sq.prepare('SELECT key, j FROM ev WHERE gid = ?').all(g.id).map(r => [r.key, JSON.parse(r.j)])) }))); } catch (e) {}
    res.end(JSON.stringify({ keys: [...store.keys()], groups, log })); return; }
  if (req.url.startsWith('/__age')){ const ms = +new URL(req.url, 'http://x').searchParams.get('ms'); try { sq.prepare('UPDATE code SET exp = exp - ?').run(ms); sq.prepare('UPDATE grp SET codeExp = codeExp - ?').run(ms); } catch (e) {} for (const o of store.values()) if (o.exp) o.exp -= ms; for (const [k, o] of store) if (k.startsWith('g:')){ const g = JSON.parse(o.v); if (g.codeExp) g.codeExp -= ms; o.v = JSON.stringify(g); } res.end('ok'); return; }
  const chunks = []; for await (const c of req) chunks.push(c); const body = Buffer.concat(chunks);
  const edge = req.headers['x-edge'] || 'A';
  const r = new Request('https://moneybook-ai.domain00sw.workers.dev' + req.url, { method: req.method, headers: req.headers, body: req.method === 'POST' ? body : undefined });
  const out = await worker.fetch(r, USE_DB && !req.headers['x-nodb'] ? { SHARE: kv(edge), DB } : { SHARE: kv(edge) });
  if (req.method === 'POST'){ try { const b = JSON.parse(body); log.push({ t: Date.now(), edge, kind: b.kind, st: out.status }); } catch (e) {} }
  res.writeHead(out.status, Object.fromEntries(out.headers)); res.end(Buffer.from(await out.arrayBuffer()));
}).listen(PORT, () => console.log('sim server', MODE, PORT));
