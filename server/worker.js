// SaySpent AI 분류 서버 (Cloudflare Worker)
// 앱이 사전에 없는 단어('기타')만 보내면, Claude가 대항목·소항목·품목을 정해서 돌려줘요.
// 필요한 설정: Secret ANTHROPIC_API_KEY, (선택) APP_TOKEN, (선택) MODEL
const CATS = ['식비','카페·간식','술·유흥','장보기','편의점','교통','자동차','쇼핑','생활용품','주거·관리비','통신·구독','의료·건강','운동','미용','교육','육아','반려동물','문화·여가','여행·숙박','경조사·선물','보험·세금','기부','사업','기타'];
const CORS = { 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Methods': 'POST, OPTIONS', 'Access-Control-Allow-Headers': 'Content-Type, X-App-Token' };
const json = (o, s = 200) => new Response(JSON.stringify(o), { status: s, headers: { 'Content-Type': 'application/json; charset=utf-8', ...CORS } });

export default {
  async fetch(req, env) {
    if (req.method === 'OPTIONS') return new Response(null, { headers: CORS });
    if (req.method !== 'POST') return json({ ok: true, name: 'SaySpent AI' });
    if (env.APP_TOKEN && req.headers.get('X-App-Token') !== env.APP_TOKEN) return json({ error: 'forbidden' }, 403);
    let body; try { body = await req.json(); } catch (e) { return json({ error: 'bad json' }, 400); }
    const text = String(body.text || '').slice(0, 300);
    const items = (Array.isArray(body.items) ? body.items : []).slice(0, 10).map(x => ({ sub: String(x.sub || '').slice(0, 30), item: String(x.item || '').slice(0, 30) }));
    if (!text || !items.length) return json({ rows: [] });

    const prompt = `한국어 지출 메모를 분류해 주세요.
문장: "${text}"
분류할 것(순서대로): ${JSON.stringify(items)}
대항목은 반드시 이 중 하나: ${CATS.join(', ')}
각 항목마다 {"cat":대항목, "sub":가게나 대상 이름(명사), "item":산 물건(명사, 없으면 빈칸)}을 만들어
JSON 배열만 출력하세요. 설명은 쓰지 마세요.`;

    const r = await fetch('https://api.anthropic.com/v1/messages', {
      method: 'POST',
      headers: { 'content-type': 'application/json', 'x-api-key': env.ANTHROPIC_API_KEY, 'anthropic-version': '2023-06-01' },
      body: JSON.stringify({ model: env.MODEL || 'claude-haiku-5-5', max_tokens: 400, messages: [{ role: 'user', content: prompt }] })
    });
    if (!r.ok) return json({ error: 'ai ' + r.status }, 502);
    const d = await r.json();
    const out = (d.content || []).map(c => c.text || '').join('');
    let rows = [];
    try { rows = JSON.parse(out.slice(out.indexOf('['), out.lastIndexOf(']') + 1)); } catch (e) {}
    rows = (Array.isArray(rows) ? rows : []).map(x => ({ cat: CATS.includes(x.cat) ? x.cat : '기타', sub: String(x.sub || ''), item: String(x.item || '') }));
    return json({ rows });
  }
};
