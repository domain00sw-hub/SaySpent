// ── 새 언어 말 알아듣기 (2026-12-15): 중국어(번체)·독일어·프랑스어·이탈리아어·스페인어·포르투갈어
//  금액은 속으로 "1250원"(센트·정수)처럼 바꿔서 한국어와 같은 규칙으로 읽고, 항목은 나라별 조사 단어 사전에서 찾아요
const xNorm = s => String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/’/g, "'");
let XMAP = null, XMAXW = 1;
function xMap(){ if (XMAP) return XMAP; XMAP = new Map(); const D = XDICT[LNG]; if (!D) return XMAP; for (const k in D) for (const w of D[k].split('|')){ if (w && !XMAP.has(w)){ XMAP.set(w, k); const n = w.split(' ').length; if (n > XMAXW) XMAXW = n; } } return XMAP; }
function xToks(t){ const out = [], re = /[A-Za-z0-9À-ÖØ-öø-ÿ'’&\-\.]+/g; let m; while ((m = re.exec(t))){ const n = xNorm(m[0]).replace(/[^a-z0-9ß'&\-\.]/g, '').replace(/^[\-\.']+|[\-\.']+$/g, ''); if (n) out.push({ n, s: m.index, e: m.index + m[0].replace(/[\-\.']+$/, '').length }); } return out; }
const XSUF = { de: ['en', 'n', 'e', 's', 'er'], fr: ['s', 'x'], it: ['i', 'e'], es: ['es', 's'], pt: ['s', 'es'] };
function xHits(t){ const M = xMap(), src = String(t || ''), tk = xToks(src).filter(x => !/^\d/.test(x.n)), hits = []; let i = 0;
  while (i < tk.length){ let got = 0;
    for (let L = Math.min(XMAXW, tk.length - i); L >= 1; L--){ const k = tk.slice(i, i + L).map(x => x.n).join(' '); let c = M.get(k);
      if (!c && L === 1 && k.length > 4) for (const s of XSUF[LNG] || []) if (k.endsWith(s) && M.has(k.slice(0, -s.length))){ c = M.get(k.slice(0, -s.length)); break; }   // 복수형 (Brötchen·cafés·pesos)
      if (c){ got = L; hits.push({ cat: c, w: src.slice(tk[i].s, tk[i + L - 1].e), len: k.length }); break; } }
    i += got || 1; }
  return hits; }
function xCat(t){ const h = xHits(t); if (!h.length) return null; let b = h[0]; h.forEach(x => { if (x.len > b.len) b = x; }); return [b.cat, b.w]; }
const XSTOP = { de: 'ich|wir|habe|hab|haben|hat|heute|gestern|vorgestern|für|fur|bei|beim|im|in|am|auf|mit|und|dann|noch|ein|eine|einen|der|die|das|den|dem|ausgegeben|bezahlt|gekauft|gegessen|getrunken|gezahlt|gemacht|zusammen|also|äh|ähm|halt|so|etwa|ungefähr|ca|euro|euros|cent|franken|rappen|chf|von|vom|zum|zur|meine|mein|meinem|insgesamt',
  fr: "j'ai|je|on|nous|ai|avons|aujourd'hui|aujourd|hui|hier|avant-hier|pour|chez|au|aux|a|à|en|de|du|des|le|la|les|l|un|une|et|puis|avec|depense|dépensé|paye|payé|achete|acheté|mange|mangé|bu|pris|euh|ben|bah|alors|environ|euros|euro|centimes|francs|total|mon|ma|mes",
  it: "ho|abbiamo|oggi|ieri|l'altro|per|da|dal|al|alla|in|nel|nella|a|di|del|della|il|lo|la|i|gli|le|un|una|e|poi|con|speso|pagato|comprato|mangiato|bevuto|preso|ehm|allora|cioè|circa|euro|centesimi|franchi|totale|mio|mia",
  es: 'yo|hoy|ayer|anteayer|antier|en|el|la|los|las|un|una|y|luego|con|para|por|de|del|al|gasté|gaste|pagué|pague|compré|compre|comí|comi|tomé|tome|eh|este|pues|bueno|o|sea|unos|unas|como|euros|euro|pesos|peso|centavos|céntimos|lucas|total|mi|mis',
  pt: 'eu|hoje|ontem|anteontem|no|na|nos|nas|em|o|a|os|as|um|uma|e|depois|com|para|pra|de|do|da|dos|das|gastei|paguei|comprei|comi|tomei|bebi|ahn|tipo|né|então|uns|umas|reais|real|euros|euro|centavos|cêntimos|total|meu|minha' };
const XSTOPS = {}; for (const k in XSTOP) XSTOPS[k] = new Set(XSTOP[k].split('|').map(xNorm));
function xSub(seg){ const s = String(seg || '').replace(/\d[\d,.]*원/g, ' '); const h = xHits(s); if (h.length){ let b = h[0]; h.forEach(x => { if (x.len > b.len) b = x; }); return b.w; }
  const st = XSTOPS[LNG] || new Set(), tk = xToks(s).filter(x => !/^\d/.test(x.n) && !st.has(x.n)); if (!tk.length) return '';
  let j = 0; while (j + 1 < tk.length && j < 2 && tk[j + 1].s - tk[j].e <= 1) j++; return s.slice(tk[0].s, tk[j].e); }   // 사전에 없으면 앞의 낱말 1~3개 (가게 이름)
// 스페인어·포르투갈어·이탈리아어·프랑스어·독일어 숫자 낱말 (음성 인식이 글자로 적을 때만)
const XNUMW = { es: { cero: 0, un: 1, uno: 1, una: 1, dos: 2, tres: 3, cuatro: 4, cinco: 5, seis: 6, siete: 7, ocho: 8, nueve: 9, diez: 10, once: 11, doce: 12, trece: 13, catorce: 14, quince: 15, veinte: 20, treinta: 30, cuarenta: 40, cincuenta: 50, sesenta: 60, setenta: 70, ochenta: 80, noventa: 90, cien: 100, ciento: 100, doscientos: 200, trescientos: 300, quinientos: 500, mil: 1000 },
  pt: { zero: 0, um: 1, uma: 1, dois: 2, duas: 2, 'tres': 3, quatro: 4, cinco: 5, seis: 6, sete: 7, oito: 8, nove: 9, dez: 10, onze: 11, doze: 12, treze: 13, quinze: 15, vinte: 20, trinta: 30, quarenta: 40, cinquenta: 50, sessenta: 60, setenta: 70, oitenta: 80, noventa: 90, cem: 100, cento: 100, duzentos: 200, trezentos: 300, quinhentos: 500, mil: 1000 },
  it: { uno: 1, una: 1, due: 2, tre: 3, quattro: 4, cinque: 5, sei: 6, sette: 7, otto: 8, nove: 9, dieci: 10, undici: 11, dodici: 12, quindici: 15, venti: 20, trenta: 30, quaranta: 40, cinquanta: 50, sessanta: 60, settanta: 70, ottanta: 80, novanta: 90, cento: 100, mille: 1000 },
  fr: { un: 1, une: 1, deux: 2, trois: 3, quatre: 4, cinq: 5, six: 6, sept: 7, huit: 8, neuf: 9, dix: 10, onze: 11, douze: 12, treize: 13, quinze: 15, vingt: 20, trente: 30, quarante: 40, cinquante: 50, soixante: 60, septante: 70, huitante: 80, octante: 80, nonante: 90, cent: 100, mille: 1000 },
  de: { eins: 1, ein: 1, eine: 1, zwei: 2, zwo: 2, drei: 3, vier: 4, 'funf': 5, sechs: 6, sieben: 7, acht: 8, neun: 9, zehn: 10, elf: 11, 'zwolf': 12, zwanzig: 20, dreissig: 30, 'dreißig': 30, vierzig: 40, 'funfzig': 50, sechzig: 60, siebzig: 70, achtzig: 80, neunzig: 90, hundert: 100, tausend: 1000 } };
function xWordNum(t){ const W = XNUMW[LNG]; if (!W) return t;
  if (LNG === 'fr') t = t.replace(/quatre[\s-]vingt(s)?(?:[\s-](et[\s-])?(dix|onze|douze|treize|quatorze|quinze|seize|un|deux|trois|quatre|cinq|six|sept|huit|neuf|dix-sept|dix-huit|dix-neuf))?/gi, (m, s, e, u) => { const v = { dix: 10, onze: 11, douze: 12, treize: 13, quatorze: 14, quinze: 15, seize: 16, 'dix-sept': 17, 'dix-huit': 18, 'dix-neuf': 19 }[String(u || '').toLowerCase()] ?? (W[xNorm(u || '')] || 0); return String(80 + v); }).replace(/soixante[\s-](et[\s-])?(dix|onze|douze|treize|quatorze|quinze|seize|dix-sept|dix-huit|dix-neuf)/gi, (m, e, u) => String(60 + { dix: 10, onze: 11, douze: 12, treize: 13, quatorze: 14, quinze: 15, seize: 16, 'dix-sept': 17, 'dix-huit': 18, 'dix-neuf': 19 }[u.toLowerCase()]));   // 70·80·90 (soixante-dix, quatre-vingts…)
  if (LNG === 'de') t = t.replace(/\b(ein|zwei|drei|vier|fünf|funf|sechs|sieben|acht|neun)und(zwanzig|dreißig|dreissig|vierzig|fünfzig|funfzig|sechzig|siebzig|achtzig|neunzig)\b/gi, (m, a, b) => String((W[xNorm(a)] || 0) + (W[xNorm(b)] || 0)));   // einundzwanzig = 21
  const keys = Object.keys(W).sort((a, b) => b.length - a.length).map(k => k.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('|');
  return t.replace(new RegExp('(?<![\\p{L}\\d])((?:' + keys + ')(?:[\\s-]+(?:y|e|et|und|i)?[\\s-]*(?:' + keys + '))*)(?![\\p{L}])', 'giu'), m => {
    const w = m.split(/[\s-]+/).map(xNorm).filter(x => x && !/^(y|e|et|und|i)$/.test(x)); if (w.length === 1 && W[w[0]] === 1) return m;   // "un café"의 un은 숫자 아님
    let tot = 0, cur = 0; for (const x of w){ const v = W[x]; if (v == null) return m; if (v === 1000){ tot += (cur || 1) * 1000; cur = 0; } else if (v === 100){ cur = (cur || 1) * 100; } else cur += v; }
    return String(tot + cur); }); }
const XCUR = 'euros?|eur|€|chf|franken|franchi|francs?|fr\\.|reais|real|r\\$|pesos?|mxn|ars|cop|clp|d[oó]lares|dollars?|usd|bucks|pavos|pratas|paus|mangos|kröten|krone|balles';
const XCENT = 'centavos?|c[ée]ntimos?|centimes?|centesimi|cents?|rappen|cts?|pence';
function latPre(t){ if (t == null) return t; t = String(t); const U = US() ? 100 : 1;
  t = xWordNum(t);
  t = t.replace(/(\d{1,3}(?:\.\d{3})+)(?![\d,])/g, m => m.replace(/\./g, ''));   // 1.250 → 1250 (유럽식 천 단위 점)
  if (LNG === 'fr') t = t.replace(/(\d{1,3}) (\d{3})(?!\d)/g, '$1$2');   // 1 250 € → 1250
  t = t.replace(/(\d+(?:[.,]\d+)?)\s*(?:mil|mille|tausend|k)(?![\p{L}])/giu, (m, a) => String(Math.round(parseFloat(a.replace(',', '.')) * 1000)));   // 5 mil = 5000
  t = t.replace(/(\d+(?:[.,]\d+)?)\s*(?:lucas?|lukas?)(?![\p{L}])/giu, (m, a) => Math.round(parseFloat(a.replace(',', '.')) * 1000) + ' pesos');   // 10 lucas = 10000 (아르헨티나·칠레)
  t = t.replace(/(\d+(?:[.,]\d+)?)\s*(?:palos?)(?![\p{L}])/giu, (m, a) => Math.round(parseFloat(a.replace(',', '.')) * 1e6) + ' pesos');   // 1 palo = 1,000,000 (콜롬비아)
  t = t.replace(/(?:R\$|MX\$|AR\$|CL\$|COL\$|CHF|€|\$)\s?(\d+(?:[.,]\d{1,2})?)/gi, (m, a) => ' ' + Math.round(parseFloat(a.replace(',', '.')) * U) + '원 ');
  t = t.replace(new RegExp('(\\d+)(?:[.,](\\d{1,2}))?\\s*(?:' + XCUR + ')(?![\\p{L}])(?:\\s*(?:con|y|e|et|und|com|i)?\\s*(\\d{1,2})(?!\\d)(?:\\s*(?:' + XCENT + ')(?![\\p{L}]))?)?', 'giu'), (m, a, b, c) => { const cc = b ? +(b.length === 1 ? b + '0' : b) : c ? +c : 0; return ' ' + (U === 100 ? +a * 100 + cc : +a) + '원 '; });
  t = t.replace(new RegExp('(\\d{1,2})\\s*(?:' + XCENT + ')(?![\\p{L}])', 'giu'), (m, a) => U === 100 ? ' ' + a + '원 ' : m);
  t = t.replace(/(^|[^\d원])(\d+),(\d{1,2})(?![\d원])/g, (m, p, a, b) => p + (U === 100 ? +a * 100 + +(b.length === 1 ? b + '0' : b) : +a) + '원');   // 12,50
  t = t.replace(/(^|,\s*|\d원\s+|\s(?:y|e|et|und|i|dann|luego|depois|puis|poi)\s+)(\d{1,2})\s+(?=[\p{L}][^,\d]*\d)/gu, (m, p, a) => +a >= 1 && +a <= 20 ? p + '\u0001' + a + ' ' : m);   // "2 cafés 7 euros" → 앞의 2는 개수
  t = t.replace(/(^|[^\d\u0001])(\d+(?:\.\d{1,2})?)(?![\d,.]*\s*(?:원|%|\d|kg|g|ml|l\b|km|h\b|uhr|min))/gi, (m, p, a) => p + Math.round(parseFloat(a) * U) + '원');   // 단위 없는 숫자 = 금액
  t = t.replace(/(\d+원)\s+(?:bei|beim|im|in der|in|à|au|chez|en el|en la|en|na|no|em|da|dal|al|alla|nel|nella|dans)\s+([\p{L}][\p{L}0-9'&.\- ]*?)(?=\s*(?:,|$|\d))/giu, '$2 $1');   // "30 euros en Mercadona" → "Mercadona 30"
  t = t.replace(/[.;!?¿¡]+(?=\s|$)/g, ', ').replace(/\s*,\s*/g, ', ').replace(/[ \t]{2,}/g, ' ').replace(/\u0001/g, '');
  return t; }
// 중국어 (대만·홍콩): 一百五 = 150, 兩千三 = 2300, 三萬五 = 35000, 塊/元/蚊 = 돈, 毛/角/毫 = 10센트
const ZD = { '零': 0, '〇': 0, '一': 1, '壹': 1, '二': 2, '兩': 2, '两': 2, '貳': 2, '三': 3, '參': 3, '四': 4, '肆': 4, '五': 5, '伍': 5, '六': 6, '陸': 6, '七': 7, '柒': 7, '八': 8, '捌': 8, '九': 9, '玖': 9 };
function zhNum(x){ x = String(x).replace(/[,，]/g, ''); if (/^\d+(\.\d+)?$/.test(x)) return parseFloat(x);
  const U = { '十': 10, '拾': 10, '百': 100, '佰': 100, '千': 1000, '仟': 1000 }; let tot = 0, sec = 0, num = 0, last = 0, prevZero = false;
  for (let i = 0; i < x.length; i++){ const c = x[i];
    if (/\d/.test(c)){ let j = i; while (j < x.length && /[\d.]/.test(x[j])) j++; num = parseFloat(x.slice(i, j)); i = j - 1; continue; }
    if (c in ZD){ if (ZD[c] === 0) prevZero = true; else num = ZD[c]; continue; }
    if (c in U){ sec += (num || (U[c] === 10 ? 1 : 0)) * U[c]; last = U[c]; num = 0; prevZero = false; continue; }
    if (c === '萬' || c === '万'){ tot += (sec + num) * 10000; sec = 0; num = 0; last = 10000; prevZero = false; continue; }
    if (c === '億' || c === '亿'){ tot += (sec + num) * 1e8; sec = 0; num = 0; last = 1e8; prevZero = false; continue; } }
  if (num && !prevZero && last >= 100) num = num * last / 10;   // 一百五 → 150, 三萬五 → 35000
  return tot + sec + num; }
function zhPre(t){ if (t == null) return t; t = String(t).replace(/[０-９]/g, c => String.fromCharCode(c.charCodeAt(0) - 0xFEE0)).replace(/，/g, ','); const U = US() ? 100 : 1;
  t = t.replace(/(嗯+|呃+|那個|那个|然後|然后|就是|大概|差不多|左右|今天|昨天|前天)/g, m => /今天|昨天|前天/.test(m) ? ' ' + m + ' ' : ' ');
  t = t.replace(/(?:NT\$|HK\$|\$)\s*(\d[\d,]*(?:\.\d{1,2})?)/g, (m, a) => ' ' + Math.round(parseFloat(a.replace(/,/g, '')) * U) + '원 ');
  const N = '[\\d.,零〇一壹二兩两貳三參四肆五伍六陸七柒八捌九玖十拾百佰千仟萬万億亿]+';
  t = t.replace(new RegExp('(' + N + ')\\s*(?:塊錢|块钱|新台幣|台幣|港幣|港元|塊|块|蚊|元|圓|圆)(?:\\s*([一二兩三四五六七八九\\d])\\s*(?:毛|角|毫|仙)?)?', 'g'), (m, a, b) => { const v = zhNum(a); if (!(v > 0)) return m; const c = b && U === 100 ? (ZD[b] != null ? ZD[b] : +b) * 10 : 0; return ' ' + Math.round(v * U + c) + '원 '; });
  t = t.replace(new RegExp('(' + N + ')\\s*(?:毛|角|毫)', 'g'), (m, a) => { const v = zhNum(a); return v > 0 && U === 100 ? ' ' + Math.round(v * 10) + '원 ' : m; });
  t = t.replace(/(^|[^\d,.A-Za-z])(\d[\d,]*(?:\.\d{1,2})?)(?![\d,.]*\s*(?:원|個|个|杯|瓶|件|張|张|本|份|包|盒|罐|支|條|条|位|人|次|點|点|分|秒|號|号|樓|楼|%|％|g|kg|ml|公斤|公克|公升|斤|天|日|月|年|歲|岁|折|顆|颗|雙|双|台|輛|辆))/g, (m, p, a) => { const v = parseFloat(a.replace(/,/g, '')); return v >= 10 ? p + ' ' + Math.round(v * U) + '원 ' : m; });
  t = t.replace(/[、。！？!?；;]/g, ', ').replace(/[ \t]{2,}/g, ' ');
  return t; }
let ZMAP = null, ZMAX = 0;
function zMap(){ if (ZMAP) return ZMAP; ZMAP = new Map(); for (const k in ZHDICT) for (const w of ZHDICT[k].split('|')){ if (w && !ZMAP.has(w)){ ZMAP.set(w, k); if (w.length > ZMAX) ZMAX = w.length; } } return ZMAP; }
function zHits(t){ const M = zMap(), src = [...String(t || '')]; let s = ''; const ix = [];
  src.forEach((c, i) => { const n = c.normalize('NFKC').toLowerCase().replace(/\s/g, ''); for (const ch of n){ s += ch; ix.push(i); } });
  const hits = []; let i = 0;
  while (i < s.length){ let got = 0;
    for (let L = Math.min(ZMAX, s.length - i); L >= 2; L--){ const k = s.substr(i, L); if (M.has(k)){ got = L; hits.push({ cat: M.get(k), w: src.slice(ix[i], ix[i + L - 1] + 1).join('').trim(), len: L }); break; } }
    i += got || 1; }
  return hits; }
function zCat(t){ const h = zHits(String(t || '').replace(/\d[\d,]*원/g, ' ')); if (!h.length) return null; let b = h[0]; h.forEach(x => { if (x.len > b.len) b = x; }); return [b.cat, b.w]; }
const ZH_STRIP = /(和|跟|同)?(朋友|家人|老婆|老公|太太|先生|小孩|同事|老闆|大家)(一起)?|今天|昨天|前天|總共|一共|合計|大概|差不多|左右|買了|买了|吃了|喝了|花了|付了|用了|去了|坐了|搭了|在|了|的|和|跟|然後|还有|還有|AA|平分|一人一半/g;
function zSub(seg){ const s = String(seg || '').replace(/\d[\d,]*원/g, ' '); const h = zHits(s); if (h.length){ let b = h[0]; h.forEach(x => { if (x.len > b.len) b = x; }); return b.w; }
  const tk = s.replace(ZH_STRIP, ' ').split(/[\s,，、。]+/).filter(x => x && !/^[\d,]+$/.test(x)); return tk.length ? tk[0] : ''; }
const XDAY = { zh: [/前天/, /昨天/, /今天|昨天|前天/], de: [/vorgestern/i, /gestern/i, /heute|gestern|vorgestern/i], fr: [/avant-hier/i, /(?<!avant-)\bhier\b/i, /aujourd'hui|aujourd’hui|hier/i], it: [/l'altro ieri|altroieri|l’altro ieri/i, /\bieri\b/i, /\boggi\b|\bieri\b/i], es: [/anteayer|antier|antes de ayer/i, /\bayer\b/i, /\bhoy\b|\bayer\b|anteayer|antier/i], pt: [/anteontem/i, /\bontem\b/i, /\bhoje\b|\bontem\b|anteontem/i] };
