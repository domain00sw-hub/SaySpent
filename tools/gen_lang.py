import json,re,sys
sys.path.insert(0,'.')
from lang_cfg import CFG,CATN
keys=json.load(open('/tmp/keys.json'))
def jss(s): return json.dumps(s,ensure_ascii=False)
out=['const XLANG = {']
for L,c in CFG.items():
    tr={}
    for line in open(f'tr_{L}.tsv',encoding='utf-8'):
        line=line.rstrip('\n')
        if not line: continue
        i,t=line.split('\t',1); tr[keys[int(i)][0]]=t.replace('\\n','\n')
    assert len(tr)==399,(L,len(tr))
    for k,v in c['cn'].items(): tr[k]=v
    tr['지금']=c['T']['now']
    if L in CATN: cat=CATN[L]
    else: cat=json.load(open(f'{L}_full.json'))['cat']; cat['기타']={'zh':'其他','it':'Altro'}[L]
    for k,v in cat.items(): tr.setdefault(k,v)
    T=c['T']; mon=c['mon']; monl=c.get('monl',mon); wdl=c['wdl']
    md=lambda mo,d,w=None: c['md'].replace('{m}',mo).replace('{d}',d) if w is None else c['mdw'].replace('{m}',mo).replace('{d}',d).replace('{w}',w)
    M=jss(mon); ML=jss(monl); WL=jss(wdl)
    def fmt_md(): return "(m, mo, d) => " + jss(c['md']) + ".replace('{m}', "+M+"[+mo - 1]).replace('{d}', d)"
    rx=[
     ("/^(\\d+)개$/","'$1'"),("/^(\\d+)건$/","'$1'"),
     ("/^(\\d{1,2})월 (\\d{1,2})일 일정$/",fmt_md()),
     ('/^"(.+)" — 쓴 돈을 말해 주세요$/',jss(T['sayspent'])),('/^"(.+)" 일정을 지울까요\\?$/',jss(T['delq'])),
     ("/^지난\\s?달 (.+) · (.+) 더( 썼어요)?$/",jss(T['lastmore'])),("/^지난\\s?달 (.+) · (.+) 덜( 썼어요)?$/",jss(T['lastless'])),
     ("/^([\\d,]+)개\\+$/","'$1+'"),
     ("/^(\\d{4})년 (\\d{1,2})월$/","(m, y, mo) => "+jss(c['ymfmt'])+".replace('{y}', y).replace('{ml}', "+ML+"[+mo - 1]).replace('{m}', "+M+"[+mo - 1])"),
     ("/(\\d{1,2})월 (\\d{1,2})일 (.)요일/","(m, mo, d, w) => "+jss(c['mdw'])+".replace('{m}', "+M+"[+mo - 1]).replace('{d}', d).replace('{w}', "+WL+"['일월화수목금토'.indexOf(w)])"),
     ("/(\\d{1,2})월 (\\d{1,2})일/g",fmt_md()),
     ("/(\\d{4})년/g","'$1'"),
     ("/(\\d{1,2})월(?![가-힣])/g","(m, mo) => "+M+"[+mo - 1] || m"),
     ("/(\\d+)개 완료 · 다음 항목을 말하세요/",jss(T['done'])),("/✓\\s*(\\d+)개 완료/",jss(T['donec'])),
     ("/(\\d+)건 기록/",jss(T['ent'])),("/(\\d+)건 확정했어요/",jss(T['conf'])),("/(\\d+)건을 모두 확정할까요\\?/",jss(T['confall'])),
     ("/(\\d+)건/g","'$1'"),("/외 (\\d+)개/",jss(T['more'])),("/\\+(\\d+)개 더 ▼/",jss(T['moreD'])),
     ("/(\\d+)개 · 합계 (.+) 저장했어요/",jss(T['saved'])),
     ("/(\\d+)개 · 합계/",jss(T['itot'])),("/(\\d+)개 담았어요 · 합계/",jss(T['added'])),
     ("/(\\d+)개 정리했어요\\. 맞으면 저장해 주세요\\./",jss(T['org1'])),("/(\\d+)개 정리했어요\\. 빨간 칸 금액만 알려 주세요\\./",jss(T['org2'])),
     ("/(\\d+)개만 금액을 넣으면 끝나요/",jss(T['fin'])),("/금액 빠짐 (\\d+)/",jss(T['miss'])),
     ("/(\\d+)개$/",jss(T['items'])),("/(\\d+)개 /g","'$1 '"),
     ("/(\\d+(?:\\.\\d+)?)만(?![가-힣])/g","(m, v) => (Math.round(parseFloat(v) * 100) / 10) + 'k'"),("/(\\d+(?:\\.\\d+)?)천(?![가-힣])/g","'$1k'"),
     ("/(.+) 금액만 말하세요/",jss(T['sayamt'])),("/(.+) 메모를 말하세요/",jss(T['saymemo'])),
     ("/^예\\) 오천원$/",jss(T['exAmt'])),("/^예\\) 친구랑 반반, 회사 회식$/",jss(T['exMemo'])),
     ("/(.+)\\(으\\)?로 넣었어요/",jss(T['addto'])),("/^금액 \\((.+)\\)$/",jss(T['amt'])),
    ]
    out.append(f"  {L}: {{ ex: {jss(tr)},")
    out.append("    rx: [" + ", ".join(f"[{a}, {b}]" for a,b in rx) + "],")
    out.append(f"    cat: {jss(cat)}, wk: {jss(c['wk'])}, wd: {jss(c['wd'])}, seg: {jss(c['seg'])}, cart: {jss(c['cart'])}, rep: {jss(c['rep'])},")
    out.append(f"    cq: (a, b) => {jss(c['cq'])}.replace('{{a}}', a).replace('{{b}}', b) }},")
out.append('};')
js='\n'.join(out)
# T 문자열 안의 \' 정리 (jss가 이미 처리)
js=js.replace("\\\\'","'")
open('/tmp/xlang.js','w',encoding='utf-8').write(js)
print(len(js))
