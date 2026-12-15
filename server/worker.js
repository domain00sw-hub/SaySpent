// 음성 머니북 AI 서버 (Cloudflare Worker)
// 1) 말하기: 사전에 없어서 '기타'가 된 것만 보내면 Claude가 대항목·가게·품목을 정해 줘요
// 2) 영수증: 폰이 읽은 영수증 글자를 보내면 가게·날짜·합계·품목·대항목을 뽑아 줘요
// 3) 일정 공유: 그룹 만들기·초대 코드·참여·약속/기념일·지출 같이 보기 (D1 바인딩 DB 권장 · 없으면 KV 바인딩 SHARE)
// 필요한 설정: Secret ANTHROPIC_API_KEY, APP_TOKEN · (선택) MODEL · (선택) KV 바인딩 LIMIT = 1인당 한도 · D1 바인딩 DB = 일정 공유(권장, 표는 자동으로 만들어요) · KV 바인딩 SHARE = 예전 일정 공유(DB가 있으면 옛 그룹을 한 번 옮겨 와요)
// 한도를 넘으면 알림 없이 빈 결과를 돌려주고, 앱은 조용히 규칙(사전) 방식으로 처리해요
const CATS = ['외식비','카페·간식','주류·담배','장보기','편의점','교통','자동차','쇼핑','생활용품','주거·관리비','통신·구독','의료·건강','운동','미용','교육','육아','반려동물','여가·문화','여행·숙박','경조사·선물','모임·회비','보험·세금','금융·수수료','기부','수리·AS','택배·우편','사업','기타'];
const MAX = { voice: 600, receipt: 150 };   // 한 사람이 한 달에 쓸 수 있는 횟수
const CORS = { 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Methods': 'POST, OPTIONS', 'Access-Control-Allow-Headers': 'Content-Type, X-App-Token, X-User' };
const json = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { 'Content-Type': 'application/json; charset=utf-8', ...CORS } });

async function overLimit(env, user, kind){
  if (!env.LIMIT || !user) return false;
  const key = kind + ':' + new Date().toISOString().slice(0, 7) + ':' + user;
  const n = parseInt(await env.LIMIT.get(key) || '0', 10);
  if (n >= MAX[kind]) return true;
  await env.LIMIT.put(key, String(n + 1), { expirationTtl: 60 * 60 * 24 * 40 });
  return false;
}

async function ask(env, prompt, maxTokens){
  const r = await fetch('https://api.anthropic.com/v1/messages', {
    method: 'POST',
    headers: { 'content-type': 'application/json', 'x-api-key': env.ANTHROPIC_API_KEY, 'anthropic-version': '2023-06-01' },
    body: JSON.stringify({ model: env.MODEL || 'claude-haiku-5-5', max_tokens: maxTokens, messages: [{ role: 'user', content: prompt }] })
  });
  if (!r.ok) throw new Error('ai ' + r.status + ' ' + (await r.text()).slice(0, 200));
  const d = await r.json();
  return (d.content || []).map(c => c.text || '').join('');
}
const pick = (s, a, b) => { try { return JSON.parse(s.slice(s.indexOf(a), s.lastIndexOf(b) + 1)); } catch (e) { return null; } };


// ── 일정 공유 (2026-12-15) ─────────────────────────────
// KV SHARE: 'g:<gid>' = 그룹 전체(멤버·약속·기념일), 'c:<CODE>' = 초대 코드 → gid (48시간)
const GMAX = { family: 5, couple: 2, room: 5, club: 20 };
const GCOLORS = ['#F2683A', '#3B82F6', '#10B981', '#A855F7', '#EAB308', '#EC4899', '#14B8A6', '#6366F1', '#F97316', '#84CC16', '#06B6D4', '#EF4444', '#8B5CF6', '#22C55E', '#F43F5E', '#0EA5E9', '#D946EF', '#65A30D', '#B45309', '#475569'];
const CODE_CH = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';   // 헷갈리는 0·O·1·I 뺌
const rnd = n => { const a = new Uint8Array(n); crypto.getRandomValues(a); return a; };
const newCode = () => [...rnd(6)].map(x => CODE_CH[x % CODE_CH.length]).join('');
const newId = n => [...rnd(n)].map(x => (x % 36).toString(36)).join('');
const clip = (v, n) => String(v == null ? '' : v).slice(0, n);
async function gLoad(env, gid){ const t = await env.SHARE.get('g:' + gid); return t ? JSON.parse(t) : null; }
async function gSave(env, g){ g.v = (g.v || 0) + 1; g.up = Date.now(); await env.SHARE.put('g:' + g.id, JSON.stringify(g)); }
function gView(g, mid){   // 앱에 돌려줄 모양 (토큰은 빼고)
  const cut = new Date(Date.now() - 40 * 864e5).toISOString().slice(0, 10);
  return { id: g.id, type: g.type, name: g.name, max: g.max, owner: g.owner, v: g.v, me: mid,
    code: g.owner === mid && g.codeExp > Date.now() ? g.code : '', codeExp: g.owner === mid ? g.codeExp || 0 : 0,
    members: g.members.map(m => ({ id: m.id, name: m.name, color: m.color, at: m.at })),
    ev: Object.values(g.ev || {}).filter(e => e.k === 'a' || (e.d || '') >= (e.k === 'x' ? new Date(Date.now() - 62 * 864e5).toISOString().slice(0, 10) : cut)) };
}
async function gCodeNew(env, g){
  if (g.code) try { await env.SHARE.delete('c:' + g.code); } catch (e) {}
  let c = newCode(); for (let i = 0; i < 5 && await env.SHARE.get('c:' + c); i++) c = newCode();
  g.code = c; g.codeExp = Date.now() + 48 * 3600e3;
  await env.SHARE.put('c:' + c, g.id, { expirationTtl: 48 * 3600 });
}
async function share(env, b){
  if (env.DB) return shareDB(env, b);   // 2026-12-15: D1 데이터베이스가 연결돼 있으면 그쪽으로 (동시에 써도 안 사라지고, 바로 보임)
  return shareKV(env, b);
}
async function shareKV(env, b){
  if (!env.SHARE) return json({ error: 'noshare' }, 503);
  const k = b.kind;
  if (k === 'g.create'){
    const type = GMAX[b.type] ? b.type : 'family', name = clip(b.name, 24).trim(), me = clip(b.me, 12).trim();
    if (!name || !me) return json({ error: 'name' }, 400);
    const mid = newId(8), tok = newId(24), g = { id: newId(12), type, name, max: GMAX[type], owner: mid, members: [{ id: mid, name: me, color: GCOLORS[0], tok, at: Date.now() }], ev: {}, at: Date.now() };
    await gCodeNew(env, g); await gSave(env, g);
    return json({ ok: 1, tok, g: gView(g, mid) });
  }
  if (k === 'g.peek' || k === 'g.join'){
    const code = clip(b.code, 6).toUpperCase(), gid = await env.SHARE.get('c:' + code);
    if (!gid) return json({ error: 'code' }, 404);
    const g = await gLoad(env, gid); if (!g || g.code !== code || !(g.codeExp > Date.now())) return json({ error: 'code' }, 404);
    const own = g.members.find(m => m.id === g.owner);
    if (k === 'g.peek') return json({ ok: 1, gid: g.id, name: g.name, type: g.type, count: g.members.length, max: g.max, by: own ? own.name : '' });
    if (g.members.length >= g.max) return json({ error: 'full' }, 409);
    const me = clip(b.me, 12).trim(); if (!me) return json({ error: 'name' }, 400);
    const used = g.members.map(m => m.color), mid = newId(8), tok = newId(24);
    g.members.push({ id: mid, name: me, color: GCOLORS.find(c => !used.includes(c)) || GCOLORS[g.members.length % GCOLORS.length], tok, at: Date.now() });
    await gSave(env, g);
    return json({ ok: 1, tok, g: gView(g, mid) });
  }
  // 아래는 멤버만: gid · mid · tok 확인
  const g = await gLoad(env, clip(b.gid, 20)); if (!g) return json({ error: 'gone' }, 404);
  const m = g.members.find(x => x.id === b.mid && x.tok === b.tok); if (!m) return json({ error: 'gone' }, 404);
  if (k === 'g.get') return json({ ok: 1, g: gView(g, m.id) });
  if (k === 'g.put'){   // 약속(k:'p') · 기념일(k:'a') 올리기·고치기·지우기 (올린 사람만)
    const L = (Array.isArray(b.ev) ? b.ev : [b.ev]).filter(Boolean).slice(0, 100); g.ev = g.ev || {};
    for (const e of L){
      const id = clip(e.id, 24); if (!id) continue; const key = m.id + ':' + id, old = g.ev[key];
      if (e.del){ delete g.ev[key]; continue; }
      g.ev[key] = e.k === 'x'   // 지출 (최근 60일)
        ? { key, id, by: m.id, k: 'x', d: /^20\d\d-\d\d-\d\d$/.test(e.d) ? e.d : '', amt: Math.round(+e.amt || 0), cat: clip(e.cat, 12), t: clip(e.t, 40), c: clip(e.c, 2) }
        : e.k === 'a'
        ? { key, id, by: m.id, k: 'a', n: clip(e.n, 40), ic: clip(e.ic, 4), lun: !!e.lun, m: +e.m || 1, d: +e.d || 1 }
        : { key, id, by: m.id, k: 'p', d: /^20\d\d-\d\d-\d\d$/.test(e.d) ? e.d : '', tm: /^\d\d:\d\d$/.test(e.tm || '') ? e.tm : '', t: clip(e.t, 60) };
      if (old && old.by !== m.id) g.ev[key] = old;
    }
    { const ox = new Date(Date.now() - 62 * 864e5).toISOString().slice(0, 10), op = new Date(Date.now() - 120 * 864e5).toISOString().slice(0, 10);   // 오래된 지출·약속은 서버에서 정리
      for (const key in g.ev){ const e = g.ev[key]; if ((e.k === 'x' && e.d < ox) || (e.k === 'p' && e.d && e.d < op)) delete g.ev[key]; } }
    if (Object.keys(g.ev).length > 3000) return json({ error: 'many' }, 413);
    await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) });
  }
  if (k === 'g.code'){ if (g.owner !== m.id) return json({ error: 'owner' }, 403); await gCodeNew(env, g); await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) }); }
  if (k === 'g.rename'){ if (g.owner !== m.id) return json({ error: 'owner' }, 403); const n = clip(b.name, 24).trim(); if (n) g.name = n; await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) }); }
  if (k === 'g.kick'){ if (g.owner !== m.id || b.who === m.id) return json({ error: 'owner' }, 403); g.members = g.members.filter(x => x.id !== b.who); for (const key in g.ev) if (g.ev[key].by === b.who) delete g.ev[key]; await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) }); }
  if (k === 'g.leave'){
    g.members = g.members.filter(x => x.id !== m.id); for (const key in g.ev) if (g.ev[key].by === m.id) delete g.ev[key];
    if (!g.members.length){ await env.SHARE.delete('g:' + g.id); if (g.code) try { await env.SHARE.delete('c:' + g.code); } catch (e) {} return json({ ok: 1 }); }
    if (g.owner === m.id) g.owner = g.members[0].id;   // 만든 사람이 나가면 가장 먼저 들어온 사람이 이어받음
    await gSave(env, g); return json({ ok: 1 });
  }
  return json({ error: 'kind' }, 400);
}


// ── 일정 공유 · D1 데이터베이스판 (2026-12-15)
// 예전 KV판은 그룹 전체를 한 덩어리로 읽고-고치고-다시 써서, 두 사람이 동시에 쓰면 한 사람 것이 사라졌어요.
// 여기서는 약속·기념일·지출 하나하나를 따로 한 줄씩 저장해서 서로 덮어쓰지 않아요. 인원 확인도 한 번에 처리해요.
const DDL = [
  'CREATE TABLE IF NOT EXISTS grp (id TEXT PRIMARY KEY, type TEXT, name TEXT, max INTEGER, owner TEXT, v INTEGER DEFAULT 1, up INTEGER, code TEXT, codeExp INTEGER, at INTEGER)',
  'CREATE TABLE IF NOT EXISTS mem (gid TEXT, id TEXT, name TEXT, color TEXT, tok TEXT, at INTEGER, PRIMARY KEY (gid, id))',
  'CREATE TABLE IF NOT EXISTS ev (gid TEXT, key TEXT, who TEXT, k TEXT, d TEXT, j TEXT, PRIMARY KEY (gid, key))',
  'CREATE TABLE IF NOT EXISTS code (code TEXT PRIMARY KEY, gid TEXT, exp INTEGER)'];
let dbReady = false;
async function dbInit(env){ if (dbReady) return; await env.DB.batch(DDL.map(q => env.DB.prepare(q))); dbReady = true; }
const q = (env, sql, ...a) => env.DB.prepare(sql).bind(...a);
const bump = (env, gid) => q(env, 'UPDATE grp SET v = v + 1, up = ? WHERE id = ?', Date.now(), gid);
async function dView(env, gid, mid){
  const [G, M, V] = (await env.DB.batch([q(env, 'SELECT * FROM grp WHERE id = ?', gid), q(env, 'SELECT id, name, color, at FROM mem WHERE gid = ? ORDER BY at', gid), q(env, 'SELECT j FROM ev WHERE gid = ? AND (k = ? OR d >= ?)', gid, 'a', new Date(Date.now() - 62 * 864e5).toISOString().slice(0, 10))])).map(r => r.results || []);
  const g = G[0]; if (!g) return null;
  const cut = new Date(Date.now() - 40 * 864e5).toISOString().slice(0, 10);
  return { id: g.id, type: g.type, name: g.name, max: g.max, owner: g.owner, v: g.v, me: mid,
    code: g.owner === mid && g.codeExp > Date.now() ? g.code : '', codeExp: g.owner === mid ? g.codeExp || 0 : 0,
    members: M.map(m => ({ id: m.id, name: m.name, color: m.color, at: m.at })),
    ev: V.map(r => JSON.parse(r.j)).filter(e => e.k === 'a' || e.k === 'x' || (e.d || '') >= cut) };
}
async function dCodeNew(env, gid){
  let c = newCode(); for (let i = 0; i < 5 && await q(env, 'SELECT 1 FROM code WHERE code = ? AND exp > ?', c, Date.now()).first(); i++) c = newCode();
  const exp = Date.now() + 48 * 3600e3;
  await env.DB.batch([q(env, 'DELETE FROM code WHERE gid = ? OR exp < ?', gid, Date.now()), q(env, 'INSERT OR REPLACE INTO code (code, gid, exp) VALUES (?, ?, ?)', c, gid, exp), q(env, 'UPDATE grp SET code = ?, codeExp = ? WHERE id = ?', c, exp, gid)]);
}
async function dImport(env, gid){   // 예전 KV에 있던 그룹을 한 번 옮겨 오기
  if (!env.SHARE || !gid) return false; let g = null; try { g = await gLoad(env, gid); } catch (e) {} if (!g) return false;
  const S = [q(env, 'INSERT OR IGNORE INTO grp (id, type, name, max, owner, v, up, code, codeExp, at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)', g.id, g.type, g.name, g.max, g.owner, (g.v || 1) + 1, Date.now(), g.code || '', g.codeExp || 0, g.at || Date.now())];
  g.members.forEach(m => S.push(q(env, 'INSERT OR IGNORE INTO mem (gid, id, name, color, tok, at) VALUES (?, ?, ?, ?, ?, ?)', g.id, m.id, m.name, m.color, m.tok, m.at || 0)));
  Object.values(g.ev || {}).forEach(e => S.push(q(env, 'INSERT OR IGNORE INTO ev (gid, key, who, k, d, j) VALUES (?, ?, ?, ?, ?, ?)', g.id, e.key, e.by, e.k, e.d || '', JSON.stringify(e))));
  if (g.code && g.codeExp > Date.now()) S.push(q(env, 'INSERT OR IGNORE INTO code (code, gid, exp) VALUES (?, ?, ?)', g.code, g.id, g.codeExp));
  await env.DB.batch(S); return true;
}
async function shareDB(env, b){
  await dbInit(env); const k = b.kind;
  if (k === 'g.create'){
    const type = GMAX[b.type] ? b.type : 'family', name = clip(b.name, 24).trim(), me = clip(b.me, 12).trim();
    if (!name || !me) return json({ error: 'name' }, 400);
    const gid = newId(12), mid = newId(8), tok = newId(24), now = Date.now();
    await env.DB.batch([q(env, 'INSERT INTO grp (id, type, name, max, owner, v, up, at) VALUES (?, ?, ?, ?, ?, 1, ?, ?)', gid, type, name, GMAX[type], mid, now, now),
      q(env, 'INSERT INTO mem (gid, id, name, color, tok, at) VALUES (?, ?, ?, ?, ?, ?)', gid, mid, me, GCOLORS[0], tok, now)]);
    await dCodeNew(env, gid);
    return json({ ok: 1, tok, g: await dView(env, gid, mid) });
  }
  if (k === 'g.peek' || k === 'g.join'){
    const code = clip(b.code, 6).toUpperCase();
    let c = await q(env, 'SELECT gid FROM code WHERE code = ? AND exp > ?', code, Date.now()).first();
    if (!c && env.SHARE){ const og = await env.SHARE.get('c:' + code); if (og && await dImport(env, og)) c = await q(env, 'SELECT gid FROM code WHERE code = ? AND exp > ?', code, Date.now()).first(); }
    if (!c) return json({ error: 'code' }, 404);
    const g = await q(env, 'SELECT * FROM grp WHERE id = ?', c.gid).first(); if (!g) return json({ error: 'code' }, 404);
    const M = (await q(env, 'SELECT id, name, color FROM mem WHERE gid = ? ORDER BY at', g.id).all()).results || [];
    const own = M.find(m => m.id === g.owner);
    if (k === 'g.peek') return json({ ok: 1, gid: g.id, name: g.name, type: g.type, count: M.length, max: g.max, by: own ? own.name : '' });
    const me = clip(b.me, 12).trim(); if (!me) return json({ error: 'name' }, 400);
    if (M.length >= g.max) return json({ error: 'full' }, 409);
    const used = M.map(m => m.color), mid = newId(8), tok = newId(24), color = GCOLORS.find(x => !used.includes(x)) || GCOLORS[M.length % GCOLORS.length];
    // 자리 확인과 넣기를 한 번에: 동시에 여러 명이 들어와도 최대 인원을 넘지 않아요
    const r = await q(env, 'INSERT INTO mem (gid, id, name, color, tok, at) SELECT ?, ?, ?, ?, ?, ? WHERE (SELECT COUNT(*) FROM mem WHERE gid = ?) < ?', g.id, mid, me, color, tok, Date.now(), g.id, g.max).run();
    if (!r.meta || !r.meta.changes) return json({ error: 'full' }, 409);
    await bump(env, g.id).run();
    return json({ ok: 1, tok, g: await dView(env, g.id, mid) });
  }
  const gid = clip(b.gid, 20);
  let m = await q(env, 'SELECT id FROM mem WHERE gid = ? AND id = ? AND tok = ?', gid, String(b.mid || ''), String(b.tok || '')).first();
  if (!m && await dImport(env, gid)) m = await q(env, 'SELECT id FROM mem WHERE gid = ? AND id = ? AND tok = ?', gid, String(b.mid || ''), String(b.tok || '')).first();
  if (!m) return json({ error: 'gone' }, 404);
  const g = await q(env, 'SELECT * FROM grp WHERE id = ?', gid).first(); if (!g) return json({ error: 'gone' }, 404);
  if (k === 'g.get') return json({ ok: 1, g: await dView(env, gid, m.id) });
  if (k === 'g.put'){
    const L = (Array.isArray(b.ev) ? b.ev : [b.ev]).filter(Boolean).slice(0, 100), S = [];
    for (const e of L){
      const id = clip(e.id, 24); if (!id) continue; const key = m.id + ':' + id;   // 키 앞에 내 id가 붙어서 남의 것은 고치거나 지울 수 없어요
      if (e.del){ S.push(q(env, 'DELETE FROM ev WHERE gid = ? AND key = ?', gid, key)); continue; }
      const o = e.k === 'x'
        ? { key, id, by: m.id, k: 'x', d: /^20\d\d-\d\d-\d\d$/.test(e.d) ? e.d : '', amt: Math.round(+e.amt || 0), cat: clip(e.cat, 12), t: clip(e.t, 40), c: clip(e.c, 2) }
        : e.k === 'a'
        ? { key, id, by: m.id, k: 'a', n: clip(e.n, 40), ic: clip(e.ic, 4), lun: !!e.lun, m: +e.m || 1, d: +e.d || 1 }
        : { key, id, by: m.id, k: 'p', d: /^20\d\d-\d\d-\d\d$/.test(e.d) ? e.d : '', tm: /^\d\d:\d\d$/.test(e.tm || '') ? e.tm : '', t: clip(e.t, 60) };
      S.push(q(env, 'INSERT OR REPLACE INTO ev (gid, key, who, k, d, j) VALUES (?, ?, ?, ?, ?, ?)', gid, key, m.id, o.k, o.k === 'a' ? '' : o.d, JSON.stringify(o)));
    }
    // 오래된 지출(62일)·약속(120일)은 정리
    S.push(q(env, "DELETE FROM ev WHERE gid = ? AND ((k = 'x' AND d < ?) OR (k = 'p' AND d <> '' AND d < ?))", gid, new Date(Date.now() - 62 * 864e5).toISOString().slice(0, 10), new Date(Date.now() - 120 * 864e5).toISOString().slice(0, 10)));
    const n = await q(env, 'SELECT COUNT(*) AS n FROM ev WHERE gid = ?', gid).first(); if (n && n.n > 3000) return json({ error: 'many' }, 413);
    S.push(bump(env, gid)); await env.DB.batch(S);
    return json({ ok: 1, g: await dView(env, gid, m.id) });
  }
  if (k === 'g.code'){ if (g.owner !== m.id) return json({ error: 'owner' }, 403); await dCodeNew(env, gid); await bump(env, gid).run(); return json({ ok: 1, g: await dView(env, gid, m.id) }); }
  if (k === 'g.rename'){ if (g.owner !== m.id) return json({ error: 'owner' }, 403); const n = clip(b.name, 24).trim(); if (n) await env.DB.batch([q(env, 'UPDATE grp SET name = ? WHERE id = ?', n, gid), bump(env, gid)]); return json({ ok: 1, g: await dView(env, gid, m.id) }); }
  if (k === 'g.kick'){ if (g.owner !== m.id || b.who === m.id) return json({ error: 'owner' }, 403);
    await env.DB.batch([q(env, 'DELETE FROM mem WHERE gid = ? AND id = ?', gid, String(b.who || '')), q(env, 'DELETE FROM ev WHERE gid = ? AND who = ?', gid, String(b.who || '')), bump(env, gid)]);
    return json({ ok: 1, g: await dView(env, gid, m.id) }); }
  if (k === 'g.leave'){
    await env.DB.batch([q(env, 'DELETE FROM mem WHERE gid = ? AND id = ?', gid, m.id), q(env, 'DELETE FROM ev WHERE gid = ? AND who = ?', gid, m.id)]);
    const first = await q(env, 'SELECT id FROM mem WHERE gid = ? ORDER BY at LIMIT 1', gid).first();
    if (!first){ await env.DB.batch([q(env, 'DELETE FROM grp WHERE id = ?', gid), q(env, 'DELETE FROM code WHERE gid = ?', gid), q(env, 'DELETE FROM ev WHERE gid = ?', gid)]); return json({ ok: 1 }); }
    if (g.owner === m.id) await q(env, 'UPDATE grp SET owner = ? WHERE id = ?', first.id, gid).run();   // 만든 사람이 나가면 가장 먼저 들어온 사람이 이어받음
    await bump(env, gid).run(); return json({ ok: 1 });
  }
  return json({ error: 'kind' }, 400);
}

export default {
  async fetch(req, env) {
    if (req.method === 'OPTIONS') return new Response(null, { headers: CORS });
    if (req.method === 'GET'){
      const path = new URL(req.url).pathname;
      // 앱 링크 확인 파일: 이 주소의 링크는 음성 머니북 앱이 연다는 증명 (FP2 = 구글 플레이 앱 서명 키, 출시 때 넣기)
      if (path === '/.well-known/assetlinks.json'){
        const fps = ['59:F7:29:15:8F:B4:5D:18:2B:7A:66:D2:8B:AA:63:4A:F2:C4:63:91:CF:BA:44:38:E1:28:B0:45:57:B5:B8:F0'].concat(env.FP2 ? [env.FP2] : []);
        return new Response(JSON.stringify([{ relation: ['delegate_permission/common.handle_all_urls'], target: { namespace: 'android_app', package_name: 'com.gigabill.sayspent', sha256_cert_fingerprints: fps } }]), { headers: { 'Content-Type': 'application/json' } });
      }
      // 초대 링크: 앱이 있으면 바로 '코드로 참여'가 열리고, 없으면 코드와 설치 안내
      const j = path.match(/^\/j\/([A-Za-z0-9]{6})$/);
      if (j){   // 설치 버튼: 출시 전엔 최신 APK, 출시 후엔 변수 INSTALL_URL에 플레이스토어 주소를 넣으면 그쪽으로
        const c = j[1].toUpperCase(), self = new URL(req.url).origin + '/j/' + c + '?n=1';
        const inst = env.INSTALL_URL || 'https://github.com/domain00sw-hub/SaySpent/releases/latest/download/SaySpent.apk';
        const intent = `intent://join/${c}#Intent;scheme=moneybook;package=com.gigabill.sayspent;S.browser_fallback_url=${encodeURIComponent(self)};end`;
        const auto = new URL(req.url).searchParams.get('n') ? '' : `<script>location.href=${JSON.stringify(intent)};</script>`;
        return new Response(`<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Voice Moneybook</title>
<style>body{margin:0;font-family:system-ui,sans-serif;background:#F5F6F8;display:flex;align-items:center;justify-content:center;min-height:100vh}div{text-align:center;padding:24px;max-width:360px}b{font-size:20px}p{color:#5B6170;line-height:1.6}code{display:block;font-size:34px;font-weight:900;letter-spacing:5px;color:#E2541F;margin:14px 0}a{display:block;margin-top:12px;text-decoration:none;font-weight:700;padding:15px 20px;border-radius:28px}.o{background:#F2683A;color:#fff}.i{background:#fff;color:#1C1C1E;border:1.5px solid #DADDE3}small{display:block;color:#8A90A0;margin-top:14px;line-height:1.5}</style></head>
<body><div><b>음성 머니북 · Voice Moneybook</b><code>${c}</code><p>일정 → 코드로 참여<br>Schedule → Join with code</p>
<a class="o" href="${intent}">앱에서 열기 · Open app</a><a class="i" href="${inst}">앱 설치하기 · Install app</a>
<small>앱이 없으면 먼저 설치하고, 이 링크를 다시 눌러 주세요<br>No app yet? Install it, then tap this link again</small></div>${auto}</body></html>`, { headers: { 'Content-Type': 'text/html; charset=utf-8' } });
      }
      // 캘린더 링크: 앱이 있으면 앱이 바로 열리고, 브라우저로 열리면 '앱에서 열기' 버튼
      const m = path.match(/^\/m\/(20\d{2}-\d{2}-\d{2})$/);
      if (m){
        const d = m[1], intent = `intent://open/${d}#Intent;scheme=moneybook;package=com.gigabill.sayspent;end`;
        return new Response(`<!doctype html><html lang="ko"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>음성 머니북</title>
<style>body{margin:0;font-family:system-ui,sans-serif;background:#F5F6F8;display:flex;align-items:center;justify-content:center;min-height:100vh}div{text-align:center;padding:24px}b{font-size:20px}p{color:#5B6170}a{display:inline-block;margin-top:14px;background:#F2683A;color:#fff;text-decoration:none;font-weight:700;padding:14px 28px;border-radius:28px}</style></head>
<body><div><b>음성 머니북</b><p>${d.slice(5,7) * 1}월 ${d.slice(8) * 1}일 지출 보기</p><a href="${intent}">앱에서 열기</a></div><script>location.href=${JSON.stringify(intent)};</script></body></html>`, { headers: { 'Content-Type': 'text/html; charset=utf-8' } });
      }
    }
    if (req.method !== 'POST') return json({ ok: true, name: 'Voice Moneybook AI' });
    if (env.APP_TOKEN && req.headers.get('X-App-Token') !== env.APP_TOKEN) return json({ error: 'forbidden' }, 403);
    let body; try { body = await req.json(); } catch (e) { return json({ error: 'bad json' }, 400); }
    const user = String(req.headers.get('X-User') || '').slice(0, 40);
    if (String(body.kind || '').startsWith('g.')) return share(env, body);

    // ── 영수증
    if (body.kind === 'receipt'){
      const ocr = String(body.ocr || '').slice(0, 2500);
      if (!ocr.trim() || await overLimit(env, user, 'receipt')) return json({});
      const prompt = `아래는 폰 카메라로 읽은 한국 영수증 글자예요 (오타·줄 섞임이 있을 수 있어요).
${ocr}
---
JSON 하나만 출력하세요. 설명은 쓰지 마세요.
{"store":가게 이름(지점명 빼고 짧게), "date":"YYYY-MM-DD" 또는 null, "amt":최종 결제 금액(숫자, 원), "items":[산 물건 이름(명사) 최대 5개], "cat":대항목}
대항목은 반드시 이 중 하나: ${CATS.join(', ')}`;
      try {
        const o = pick(await ask(env, prompt, 300), '{', '}') || {};
        const amt = Math.round(Number(o.amt) || 0);
        return json({
          store: String(o.store || '').slice(0, 20),
          date: /^20\d{2}-\d{2}-\d{2}$/.test(o.date || '') ? o.date : null,
          amt: amt > 0 && amt < 1e8 ? amt : 0,
          items: (Array.isArray(o.items) ? o.items : []).map(x => String(x).slice(0, 20)).filter(Boolean).slice(0, 5),
          cat: CATS.includes(o.cat) ? o.cat : '기타'
        });
      } catch (e) { return json({}); }
    }

    // ── 말하기 분류
    const text = String(body.text || '').slice(0, 300);
    const items = (Array.isArray(body.items) ? body.items : []).slice(0, 10).map(x => ({ sub: String(x.sub || '').slice(0, 30), item: String(x.item || '').slice(0, 30) }));
    if (!text || !items.length || await overLimit(env, user, 'voice')) return json({ rows: [] });
    const prompt = `한국어 지출 메모를 분류해 주세요.
문장: "${text}"
앱이 뽑은 것(순서대로, 이름이 잘못 잘렸거나 품목이 빠졌을 수 있어요): ${JSON.stringify(items)}
문장을 보고 바로잡아서, 앱이 뽑은 것과 같은 개수·같은 순서로 답하세요.
대항목은 반드시 이 중 하나: ${CATS.join(', ')}
각 항목마다 {"cat":대항목, "sub":가게·사이트·대상 이름(명사), "item":산 물건(명사, 없으면 빈칸)}
예) 문장 "냉장고 중고나라에서 3만원 주고 샀어", 앱이 뽑은 것 [{"sub":"나라","item":""}] → [{"cat":"쇼핑","sub":"중고나라","item":"냉장고"}]
JSON 배열 하나만 출력하세요. 설명은 쓰지 마세요.`;
    try {
      const out = await ask(env, prompt, 400);
      let rows = pick(out, '[', ']');
      if (!Array.isArray(rows)){ const o = pick(out, '{', '}'); rows = o && Array.isArray(o.rows) ? o.rows : o ? [o] : []; }
      rows = (Array.isArray(rows) ? rows : []).map(x => ({ cat: CATS.includes(x.cat) ? x.cat : '기타', sub: String(x.sub || ''), item: String(x.item || '') }));
      return json(body.debug ? { rows, out } : { rows });
    } catch (e) { return json(body.debug ? { rows: [], err: String(e.message) } : { rows: [] }); }
  }
};
