// 음성 머니북 AI 서버 (Cloudflare Worker)
// 1) 말하기: 사전에 없어서 '기타'가 된 것만 보내면 Claude가 대항목·가게·품목을 정해 줘요
// 2) 영수증: 폰이 읽은 영수증 글자를 보내면 가게·날짜·합계·품목·대항목을 뽑아 줘요
// 3) 일정 공유: 그룹 만들기·초대 코드·참여·약속/기념일 같이 보기 (KV 바인딩 SHARE 필요)
// 필요한 설정: Secret ANTHROPIC_API_KEY, APP_TOKEN · (선택) MODEL · (선택) KV 바인딩 LIMIT = 1인당 한도 · KV 바인딩 SHARE = 일정 공유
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
const GCOLORS = ['#3B82F6', '#10B981', '#A855F7', '#EAB308', '#EC4899', '#14B8A6', '#6366F1', '#84CC16', '#06B6D4', '#8B5CF6', '#22C55E', '#0EA5E9', '#D946EF', '#65A30D', '#B45309', '#475569', '#0891B2', '#7C3AED', '#CA8A04', '#DB2777'];   // 주황·빨강은 뺌 (고른 날짜·공휴일 색과 헷갈림)
const CODE_CH = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';   // 헷갈리는 0·O·1·I 뺌
const rnd = n => { const a = new Uint8Array(n); crypto.getRandomValues(a); return a; };
const newCode = () => [...rnd(6)].map(x => CODE_CH[x % CODE_CH.length]).join('');
const newId = n => [...rnd(n)].map(x => (x % 36).toString(36)).join('');
const clip = (v, n) => String(v == null ? '' : v).slice(0, n);
async function gLoad(env, gid){ const t = await env.SHARE.get('g:' + gid); return t ? JSON.parse(t) : null; }
async function gSave(env, g){ g.v = (g.v || 0) + 1; g.up = Date.now();
  const ttl = g.hostEnd ? Math.max(120, Math.round((g.hostEnd + 37 * 864e5 - Date.now()) / 1000)) : 0;   // 구독이 끝난 그룹: 7일 안내 + 30일 보관 뒤 서버에서 저절로 지워져요
  await env.SHARE.put('g:' + g.id, JSON.stringify(g), ttl ? { expirationTtl: ttl } : undefined); }
function gView(g, mid){   // 앱에 돌려줄 모양 (토큰은 빼고)
  const cut = new Date(Date.now() - 40 * 864e5).toISOString().slice(0, 10);
  return { id: g.id, type: g.type, name: g.name, max: g.max, owner: g.owner, v: g.v, me: mid,
    code: g.owner === mid && g.codeExp > Date.now() ? g.code : '', codeExp: g.owner === mid ? g.codeExp || 0 : 0,
    members: g.members.map(m => ({ id: m.id, name: m.name, color: m.color, at: m.at })),
    ev: Object.values(g.ev || {}).filter(e => e.k === 'a' || e.k === 's' || (e.d || '') >= (e.k === 'x' ? new Date(Date.now() - 62 * 864e5).toISOString().slice(0, 10) : cut)),
    dues: g.dues ? duesView(g) : null, subs: g.subs || [], host: g.host || g.owner, hostEnd: g.hostEnd || 0, frozen: gFrozen(g), keep: HOST_KEEP / 864e5, mon: g.type === 'room' ? monView(g) : null, monK: g.type === 'room' ? monKView(g) : null };
}
// ── 모임 회비 (2026-12-16): 총무만 고침 · 잔액 = 시작 잔액 + 받은 회비 + 기타 수입 − 모임에서 쓴 돈(시작일부터)
// 쉐어하우스 월별 공용요금: 오래된 지출은 달마다 사람별 합계로만 남김 + 최근 지출 더하기
const roomU = e => e.cat === '주거·관리비' || /관리비|전기|가스|수도|인터넷|월세|공과금|공용|공공/.test(e.t || '');   // 공공요금(자동) · 나머지는 공동생활비
function monKView(g){ const K = JSON.parse(JSON.stringify(g.monK || {}));
  Object.values(g.ev || {}).forEach(e => { if (e.k === 'x' && e.d){ const y = e.d.slice(0, 7); K[y] = K[y] || { u: 0, c: 0 }; K[y][roomU(e) ? 'u' : 'c'] += +e.amt || 0; } }); return K; }
function monView(g){ const M = JSON.parse(JSON.stringify(g.mon || {}));
  Object.values(g.ev || {}).forEach(e => { if (e.k === 'x' && e.d){ const y = e.d.slice(0, 7); M[y] = M[y] || {}; M[y][e.by] = (M[y][e.by] || 0) + (+e.amt || 0); } }); return M; }
function duesView(g){ const D = g.dues; let paid = 0, inc = 0, out = D.spentOld || 0;
  for (const ym in D.pays || {}) for (const id in D.pays[ym]) paid += +D.pays[ym][id].amt || 0;
  (D.inc || []).forEach(x => inc += +x.amt || 0);
  const outM = Object.assign({}, D.spentM || {});
  Object.values(g.ev || {}).forEach(e => { if (e.k === 'x' && e.d >= D.start){ out += +e.amt || 0; const y = e.d.slice(0, 7); outM[y] = (outM[y] || 0) + (+e.amt || 0); } });
  const yms = Object.keys(D.pays || {}).sort().slice(-30), pays = {}; yms.forEach(y => pays[y] = D.pays[y]);
  return { amt: D.amt || 0, per: D.per || {}, outM, startBal: D.startBal || 0, start: D.start, pays, inc: (D.inc || []).slice(-300), bal: (D.startBal || 0) + paid + inc - out, paid, incT: inc, out }; }
async function gCodeNew(env, g){
  if (g.code) try { await env.SHARE.delete('c:' + g.code); } catch (e) {}
  let c = newCode(); for (let i = 0; i < 5 && await env.SHARE.get('c:' + c); i++) c = newCode();
  g.code = c; g.codeExp = Date.now() + 48 * 3600e3;
  await env.SHARE.put('c:' + c, g.id, { expirationTtl: 48 * 3600 });
}
// 그룹 주인(구독자): 구독이 끝나면 7일 동안은 그대로, 그 뒤엔 보기만 · 누가 구독해서 이어받으면 다시 열림
const HOST_GRACE = 7 * 864e5, HOST_KEEP = 30 * 864e5;
const gFrozen = g => !!(g.hostEnd && (g.type === 'couple' || Date.now() - g.hostEnd > HOST_GRACE));   // 연인은 끊는 순간부터 7일 동안 보기만
async function share(env, b){
  if (!env.SHARE) return json({ error: 'noshare' }, 503);
  const k = b.kind;
  if (k === 'g.create'){
    const type = GMAX[b.type] ? b.type : 'family', name = clip(b.name, 24).trim(), me = clip(b.me, 12).trim();
    if (!name || !me) return json({ error: 'name' }, 400);
    const mid = newId(8), tok = newId(24), g = { id: newId(12), type, name, max: GMAX[type], owner: mid, host: mid, members: [{ id: mid, name: me, color: GCOLORS[0], tok, at: Date.now() }], ev: {}, at: Date.now() };
    await gCodeNew(env, g); await gSave(env, g);
    return json({ ok: 1, tok, g: gView(g, mid) });
  }
  if (k === 'g.peek' || k === 'g.join'){
    const code = clip(b.code, 6).toUpperCase(), gid = await env.SHARE.get('c:' + code);
    if (!gid) return json({ error: 'code' }, 404);
    const g = await gLoad(env, gid); if (!g || g.code !== code || !(g.codeExp > Date.now())) return json({ error: 'code' }, 404);
    const own = g.members.find(m => m.id === g.owner);
    if (k === 'g.peek') return json({ ok: 1, name: g.name, type: g.type, count: g.members.length, max: g.max, by: own ? own.name : '' });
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
  if (g.hostEnd && Date.now() - g.hostEnd > HOST_GRACE + HOST_KEEP){ await env.SHARE.delete('g:' + g.id); if (g.code) try { await env.SHARE.delete('c:' + g.code); } catch (e) {} return json({ error: 'gone' }, 404); }   // 7일 안내 + 30일 보관 뒤에도 아무도 구독 안 하면 그룹 기록 삭제
  if (k === 'g.get') return json({ ok: 1, g: gView(g, m.id) });
  if (k === 'g.hostEnd'){   // 그룹 주인 폰이 구독 끝남(on)·다시 구독(off)을 알려요
    if ((g.host || g.owner) !== m.id) return json({ error: 'host' }, 403);
    g.hostEnd = b.on ? (g.hostEnd || Date.now()) : 0; await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) }); }
  if (k === 'g.take'){   // 구독한 멤버가 그룹 주인을 이어받아요
    if (g.type === 'couple') return json({ error: 'couple' }, 403);   // 연인은 이어받기 없음: 상대는 개인용으로만 구독, 공유는 7일 뒤 끝
    g.host = m.id; g.hostEnd = 0; if (g.type !== 'club') g.owner = m.id;   // 쉐어하우스·가족·연인은 그룹 권한도 같이 넘어와요 (모임은 총무 그대로)
    await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) }); }
  if (gFrozen(g) && ['g.put', 'g.dues', 'g.sub', 'g.rename', 'g.code'].includes(k)) return json({ error: 'frozen' }, 423);
  if (k === 'g.put'){   // 약속(k:'p') · 기념일(k:'a') 올리기·고치기·지우기 (올린 사람만)
    const L = (Array.isArray(b.ev) ? b.ev : [b.ev]).filter(Boolean).slice(0, 100); g.ev = g.ev || {};
    for (const e of L){
      const id = clip(e.id, 24); if (!id) continue; const key = m.id + ':' + id, old = g.ev[key];
      if (e.del){ delete g.ev[key]; continue; }
      g.ev[key] = e.k === 's'   // 쉐어하우스 정산: 누가(who) 그 달(ym) 몫을 냈다고 표시
        ? { key, id, by: m.id, k: 's', ym: /^20\d\d-\d\d$/.test(e.ym) ? e.ym : '', who: clip(e.who, 12), amt: Math.round(+e.amt || 0), d: /^20\d\d-\d\d-\d\d$/.test(e.d) ? e.d : '' }
        : e.k === 'x'   // 지출 (최근 60일)
        ? { key, id, by: m.id, k: 'x', d: /^20\d\d-\d\d-\d\d$/.test(e.d) ? e.d : '', amt: Math.round(+e.amt || 0), cat: clip(e.cat, 12), t: clip(e.t, 40), c: clip(e.c, 2) }
        : e.k === 'a'
        ? { key, id, by: m.id, k: 'a', n: clip(e.n, 40), ic: clip(e.ic, 4), lun: !!e.lun, m: +e.m || 1, d: +e.d || 1 }
        : { key, id, by: m.id, k: 'p', d: /^20\d\d-\d\d-\d\d$/.test(e.d) ? e.d : '', tm: /^\d\d:\d\d$/.test(e.tm || '') ? e.tm : '', t: clip(e.t, 60) };
      if (old && old.by !== m.id) g.ev[key] = old;
    }
    { const ox = new Date(Date.now() - 62 * 864e5).toISOString().slice(0, 10), op = new Date(Date.now() - 120 * 864e5).toISOString().slice(0, 10);   // 오래된 지출·약속은 서버에서 정리
      for (const key in g.ev){ const e = g.ev[key]; if (e.k === 's' && e.ym && e.ym < new Date(Date.now() - 730 * 864e5).toISOString().slice(0, 7)){ delete g.ev[key]; continue; }
        if ((e.k === 'x' && e.d < ox) || (e.k === 'p' && e.d && e.d < op)){ if (e.k === 'x' && g.type === 'room'){ const y = e.d.slice(0, 7); g.mon = g.mon || {}; g.mon[y] = g.mon[y] || {}; g.mon[y][e.by] = (g.mon[y][e.by] || 0) + (+e.amt || 0); g.monK = g.monK || {}; g.monK[y] = g.monK[y] || { u: 0, c: 0 }; g.monK[y][roomU(e) ? 'u' : 'c'] += +e.amt || 0; const ks = Object.keys(g.mon).sort(); while (ks.length > 24){ const k0 = ks.shift(); delete g.mon[k0]; if (g.monK) delete g.monK[k0]; } } if (e.k === 'x' && g.dues && e.d >= g.dues.start) { g.dues.spentOld = (g.dues.spentOld || 0) + (+e.amt || 0); const y = e.d.slice(0, 7); g.dues.spentM = g.dues.spentM || {}; g.dues.spentM[y] = (g.dues.spentM[y] || 0) + (+e.amt || 0); } delete g.ev[key]; } } }
    if (Object.keys(g.ev).length > 3000) return json({ error: 'many' }, 413);
    await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) });
  }
  if (k === 'g.give'){   // 총무 넘기기
    if (g.owner !== m.id) return json({ error: 'owner' }, 403); const to = g.members.find(x => x.id === b.who); if (!to) return json({ error: 'who' }, 404);
    g.owner = to.id; g.subs = (g.subs || []).filter(x => x !== to.id); await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) }); }
  if (k === 'g.sub'){   // 부총무 정하기·풀기 (총무만)
    if (g.owner !== m.id) return json({ error: 'owner' }, 403); const to = g.members.find(x => x.id === b.who); if (!to || to.id === g.owner) return json({ error: 'who' }, 404);
    const S = new Set(g.subs || []); if (b.on) S.add(to.id); else S.delete(to.id); g.subs = [...S].slice(0, 5); await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) }); }
  if (k === 'g.dues'){   // 회비: set(금액·시작 잔액) · pay(납부 체크) · inc(기타 수입) — 총무·부총무
    if (g.owner !== m.id && !(g.subs || []).includes(m.id)) return json({ error: 'owner' }, 403);
    const today = new Date(Date.now() + 9 * 3600e3).toISOString().slice(0, 10);
    g.dues = g.dues || { amt: 0, startBal: 0, start: today, pays: {}, inc: [], spentOld: 0 }; const D = g.dues;
    if (b.op === 'set'){ D.amt = Math.max(0, Math.round(+b.amt || 0)); if (b.startBal != null) D.startBal = Math.round(+b.startBal || 0); }
    else if (b.op === 'pay'){ const ym = clip(b.ym, 7); if (!/^20\d\d-\d\d$/.test(ym) || !g.members.some(x => x.id === b.who)) return json({ error: 'bad' }, 400);
      D.pays[ym] = D.pays[ym] || {}; if (b.on) D.pays[ym][b.who] = { d: /^20\d\d-\d\d-\d\d$/.test(b.d) ? b.d : today, amt: Math.round(+b.amt || ((D.per || {})[b.who] != null ? D.per[b.who] : D.amt) || 0) }; else delete D.pays[ym][b.who]; }
    else if (b.op === 'per'){ if (!g.members.some(x => x.id === b.who)) return json({ error: 'bad' }, 400); D.per = D.per || {};   // 사람마다 회비 (0 = 면제, null = 기본)
      if (b.amt == null || b.amt === '') delete D.per[b.who]; else D.per[b.who] = Math.max(0, Math.round(+b.amt || 0)); }
    else if (b.op === 'inc'){ const id = clip(b.id, 20); D.inc = (D.inc || []).filter(x => x.id !== id);
      if (!b.del) D.inc.push({ id, d: /^20\d\d-\d\d-\d\d$/.test(b.d) ? b.d : today, amt: Math.round(+b.amt || 0), t: clip(b.t, 30) }); D.inc = D.inc.slice(-300); }
    await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) }); }
  if (k === 'g.code'){ if (g.owner !== m.id) return json({ error: 'owner' }, 403); await gCodeNew(env, g); await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) }); }
  if (k === 'g.rename'){ if (g.owner !== m.id) return json({ error: 'owner' }, 403); const n = clip(b.name, 24).trim(); if (n) g.name = n; await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) }); }
  if (k === 'g.kick'){ if (g.owner !== m.id || b.who === m.id) return json({ error: 'owner' }, 403); g.members = g.members.filter(x => x.id !== b.who); g.subs = (g.subs || []).filter(x => x !== b.who); for (const key in g.ev) if (g.ev[key].by === b.who) delete g.ev[key]; await gSave(env, g); return json({ ok: 1, g: gView(g, m.id) }); }
  if (k === 'g.leave'){
    g.members = g.members.filter(x => x.id !== m.id); g.subs = (g.subs || []).filter(x => x !== m.id); for (const key in g.ev) if (g.ev[key].by === m.id) delete g.ev[key];
    if (!g.members.length){ await env.SHARE.delete('g:' + g.id); if (g.code) try { await env.SHARE.delete('c:' + g.code); } catch (e) {} return json({ ok: 1 }); }
    const wasHost = (g.host || g.owner) === m.id;
    if (g.owner === m.id) g.owner = g.members[0].id;   // 만든 사람이 나가면 가장 먼저 들어온 사람이 이어받음
    if (wasHost){ g.host = g.owner; if (!g.hostEnd) g.hostEnd = Date.now(); }   // 구독자가 나가면 7일 유예 시작
    await gSave(env, g); return json({ ok: 1 });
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
