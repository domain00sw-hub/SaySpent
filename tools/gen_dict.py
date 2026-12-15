import json,re,unicodedata
def lat(w):
    w=unicodedata.normalize('NFD',w); w=''.join(c for c in w if unicodedata.category(c)!='Mn').lower().replace('’',"'")
    w=re.sub(r"[^a-z0-9ß'&\-\.]+",' ',w)
    toks=[t.strip("-.'") for t in w.split()]; return ' '.join(t for t in toks if t)
def zh(w): return re.sub(r'\s+','',unicodedata.normalize('NFKC',w).lower())
src={'de':'de_rows.json','fr':'fr_rows.json','es':'es_rows.json','pt':'pt_rows.json'}
D={}
for L,f in src.items(): D[L]=json.load(open(f))
D['it']=json.load(open('it_full.json'))['rows']
Z=json.load(open('zh_full.json'))['rows']
def build(rows,norm,minlen):
    out={}; seen=set()
    for r in rows:
        for w in [r['word']]+list(r.get('alts') or []):
            w=re.sub(r'\s*\([^)]*\)\s*',' ',str(w)).strip()
            n=norm(w)
            if len(n.replace(' ',''))<minlen or n in seen: continue
            seen.add(n); out.setdefault(r['cat'],[]).append(n)
    return {k:'|'.join(v) for k,v in out.items()}, len(seen)
X={}
for L,rows in D.items():
    X[L],n=build(rows,lat,3); print(L,n)
ZD,n=build(Z,zh,2); print('zh',n)
js='const ZHDICT = '+json.dumps(ZD,ensure_ascii=False)+';\nconst XDICT = '+json.dumps(X,ensure_ascii=False)+';\n'
open('/tmp/xdict.js','w',encoding='utf-8').write(js); print(len(js.encode()))
