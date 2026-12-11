// 음성 머니북 AI 서버 (Cloudflare Worker)
// 1) 말하기: 사전에 없어서 '기타'가 된 것만 보내면 Claude가 대항목·가게·품목을 정해 줘요
// 2) 영수증: 폰이 읽은 영수증 글자를 보내면 가게·날짜·합계·품목·대항목을 뽑아 줘요
// 필요한 설정: Secret ANTHROPIC_API_KEY, APP_TOKEN · (선택) MODEL · (선택) KV 바인딩 LIMIT = 1인당 한도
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
  if (!r.ok) throw new Error('ai ' + r.status);
  const d = await r.json();
  return (d.content || []).map(c => c.text || '').join('');
}
const pick = (s, a, b) => { try { return JSON.parse(s.slice(s.indexOf(a), s.lastIndexOf(b) + 1)); } catch (e) { return null; } };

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
