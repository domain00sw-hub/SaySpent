#!/usr/bin/env python3
"""음성 머니북 언어팩 넣기 — 엑셀(언어팩)을 읽어 app.html 안 LANGPACK 한 줄을 채워요.

쓰는 법 (다음 버전 빌드 전에 한 번):
    python3 tools/langpack.py 음성머니북_언어팩_9개언어_v1.0.140.xlsx app/src/main/assets/app.html

엑셀 시트 (첫 4줄은 제목·설명·빈 줄·머리줄, 5번째 줄부터 내용):
    앱 화면 문구 / 공유·그룹 문구 / 지출 분류 이름
    칸: # | 한국어 (기준) | English | 日本語 | 中文(繁體) | Deutsch | Français | Italiano | Español | Português
- 한국어 칸이 열쇠예요. 언어 칸을 고치거나 새 줄(새 한국어 문구)을 더하면 다음 빌드에 그대로 들어가요.
- 빈 칸은 건드리지 않아요(앱 안 원래 번역 유지).
- 다시 빼려면: python3 tools/langpack.py --clear app/src/main/assets/app.html
"""
import json, re, sys
LANGS = ['en', 'ja', 'zh', 'de', 'fr', 'it', 'es', 'pt']
SHEETS = {'앱 화면 문구': 'ex', '공유·그룹 문구': 'gtr', '지출 분류 이름': 'cat'}
MARK = re.compile(r'const LANGPACK = .*?; // @@LANGPACK@@')

def read_pack(xlsx):
    from openpyxl import load_workbook
    wb = load_workbook(xlsx, read_only=True, data_only=True); P = {'from': xlsx.split('/')[-1]}; n = 0
    for sh, key in SHEETS.items():
        if sh not in wb.sheetnames: continue
        out = {l: {} for l in LANGS}
        for row in wb[sh].iter_rows(min_row=5, values_only=True):
            if not row or len(row) < 3 or not row[1]: continue
            ko = str(row[1])
            for i, l in enumerate(LANGS):
                v = row[2 + i] if 2 + i < len(row) else None
                if v not in (None, ''): out[l][ko] = str(v); n += 1
        P[key] = {l: v for l, v in out.items() if v}
    return P, n

def write(app, P):
    s = open(app, encoding='utf-8').read()
    if not MARK.search(s): sys.exit('app.html 안에 "@@LANGPACK@@" 줄이 없어요 (v1.0.140 이후 버전이어야 해요)')
    js = 'null' if P is None else json.dumps(P, ensure_ascii=False, separators=(',', ':')).replace('</', '<\\/')
    s = MARK.sub(lambda m: f'const LANGPACK = {js}; // @@LANGPACK@@', s, count=1)
    open(app, 'w', encoding='utf-8').write(s)

if __name__ == '__main__':
    if len(sys.argv) == 3 and sys.argv[1] == '--clear': write(sys.argv[2], None); print('언어팩을 뺐어요'); sys.exit()
    if len(sys.argv) != 3: sys.exit(__doc__)
    P, n = read_pack(sys.argv[1]); write(sys.argv[2], P)
    print(f'언어팩을 넣었어요: 번역 {n}개 · ' + ', '.join(f'{k} {sum(len(v) for v in P.get(k, {}).values())}' for k in ('ex', 'gtr', 'cat')))
