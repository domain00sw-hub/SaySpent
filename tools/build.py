# 단어 데이터 → 검토용 엑셀
# 데이터 형식 (한 줄에 대항목 하나):
#   대항목|단어/다른표기=한국어뜻@지역|단어=뜻|...
#   지역은 선택 (예: @TW, @HK, @UK). 뜻도 선택.
import re, sys, json, openpyxl
from openpyxl.styles import Font, PatternFill, Alignment, Border, Side
from openpyxl.utils import get_column_letter

CATS = ['외식비','카페·간식','주류·담배','장보기','편의점','교통','자동차','쇼핑','생활용품','주거·관리비','통신·구독','의료·건강','운동','미용','교육','육아','반려동물','여가·문화','여행·숙박','경조사·선물','모임·회비','보험·세금','금융·수수료','기부','수리·AS','택배·우편','사업']

def parse(text, default_region=''):
    rows = []
    for line in text.strip().splitlines():
        line = line.strip()
        if not line or line.startswith('#'): continue
        cat, _, rest = line.partition('|')
        cat = cat.strip()
        assert cat in CATS, cat
        for it in rest.split('|'):
            it = it.strip()
            if not it: continue
            reg = default_region
            if '@' in it: it, reg = it.rsplit('@', 1)
            ko = ''
            if '=' in it: it, ko = it.split('=', 1)
            forms = [f.strip() for f in it.split('/') if f.strip()]
            rows.append(dict(cat=cat, word=forms[0], alts=forms[1:], ko=ko.strip(), reg=reg.strip()))
    return rows

def dedupe(rows, skip=set()):
    seen = set(); out = []; dropped = []
    for r in rows:
        k = r['word'].lower()
        if k in seen or k in skip: dropped.append(r); continue
        seen.add(k); out.append(r)
    return out, dropped

H = Font(bold=True, color='FFFFFF'); HF = PatternFill('solid', fgColor='F2683A')
T = Font(bold=True, size=14); B = Font(bold=True)
Y = PatternFill('solid', fgColor='FFF3C4')
thin = Side(style='thin', color='E4E7EC')

def head(ws, row, vals, widths=None):
    for i, v in enumerate(vals, 1):
        c = ws.cell(row=row, column=i, value=v); c.font = H; c.fill = HF; c.alignment = Alignment(vertical='center', wrap_text=True)
    if widths:
        for i, w in enumerate(widths, 1): ws.column_dimensions[get_column_letter(i)].width = w

def build(path, title, intro, catnames, rows, regions=None, speech=None, screen=None, notes=None, lang_label='단어'):
    """catnames: {한국어 대항목: 현지어 이름}; regions: {코드: 이름}"""
    wb = openpyxl.Workbook()
    # 요약
    ws = wb.active; ws.title = '요약'
    ws['A1'] = title; ws['A1'].font = T
    for i, t in enumerate(intro): ws.cell(row=2 + i, column=1, value=t)
    r0 = 3 + len(intro)
    cols = ['대항목(한국어)', '현지어 이름', '대표 단어 수', '다른 표기 포함 수']
    if regions: cols += [regions[k] for k in regions]
    head(ws, r0, cols, [16, 26, 14, 16] + [12] * len(regions or {}))
    n = len(rows) + 1
    for i, c in enumerate(CATS):
        rr = r0 + 1 + i
        ws.cell(row=rr, column=1, value=c); ws.cell(row=rr, column=2, value=catnames.get(c, ''))
        ws.cell(row=rr, column=3, value=f"=COUNTIF('전체 목록'!$A$2:$A${n},A{rr})")
        ws.cell(row=rr, column=4, value=f"=SUMIF('전체 목록'!$A$2:$A${n},A{rr},'전체 목록'!$G$2:$G${n})")
        if regions:
            for j, k in enumerate(regions):
                ws.cell(row=rr, column=5 + j, value=f"=COUNTIFS('전체 목록'!$A$2:$A${n},A{rr},'전체 목록'!$F$2:$F${n},\"{regions[k]}\")")
    rt = r0 + 1 + len(CATS)
    ws.cell(row=rt, column=1, value='합계').font = B
    for col in range(3, 5 + len(regions or {})):
        L = get_column_letter(col); ws.cell(row=rt, column=col, value=f'=SUM({L}{r0+1}:{L}{rt-1})').font = B
    # 전체 목록
    w2 = wb.create_sheet('전체 목록')
    head(w2, 1, ['대항목', '현지어 대항목', lang_label, '다른 표기', '한국어 뜻', '나라·지역', '표기 수'], [14, 22, 30, 34, 22, 12, 8])
    for i, r in enumerate(rows, 2):
        w2.cell(row=i, column=1, value=r['cat']); w2.cell(row=i, column=2, value=catnames.get(r['cat'], ''))
        w2.cell(row=i, column=3, value=r['word']); w2.cell(row=i, column=4, value=' / '.join(r['alts']) or None)
        w2.cell(row=i, column=5, value=r['ko'] or None)
        w2.cell(row=i, column=6, value=(regions or {}).get(r['reg'], r['reg']) or (regions and '공통') or None)
        w2.cell(row=i, column=7, value=1 + len(r['alts']))
    w2.freeze_panes = 'A2'; w2.auto_filter.ref = f'A1:G{len(rows)+1}'
    # 항목별 보기
    w3 = wb.create_sheet('항목별 보기')
    by = {c: [r for r in rows if r['cat'] == c] for c in CATS}
    for j, c in enumerate(CATS, 1):
        cell = w3.cell(row=1, column=j, value=f"{c}\n{catnames.get(c,'')} ({len(by[c])})"); cell.font = H; cell.fill = HF; cell.alignment = Alignment(wrap_text=True, vertical='center')
        w3.column_dimensions[get_column_letter(j)].width = 24
        for i, r in enumerate(by[c], 2):
            w3.cell(row=i, column=j, value=r['word'] + (f"  ({r['ko']})" if r['ko'] and r['ko'] != r['word'] else ''))
    w3.row_dimensions[1].height = 36; w3.freeze_panes = 'A2'
    # 말하기 표현
    if speech:
        w4 = wb.create_sheet('말하기 표현')
        w4['A1'] = '그 나라 말로 말할 때 나오는 표현 — 금액·나누기는 살리고, 군말은 빼야 해요'; w4['A1'].font = B
        head(w4, 3, ['구분', '현지어', '한국어 뜻', '앱에서 할 일'], [12, 28, 24, 40])
        for i, row in enumerate(speech, 4):
            for j, v in enumerate(row, 1): w4.cell(row=i, column=j, value=v)
    if screen:
        w5 = wb.create_sheet('화면 단어')
        w5['A1'] = '앱 화면의 주요 말 — 그 나라 가계부 앱에서 흔히 쓰는 표현으로 골랐어요'; w5['A1'].font = B
        head(w5, 3, ['한국어 (지금 앱)', '현지어', '참고'], [22, 30, 44])
        for i, row in enumerate(screen, 4):
            for j, v in enumerate(row, 1): w5.cell(row=i, column=j, value=v)
    if notes:
        w6 = wb.create_sheet('확인할 점')
        w6['A1'] = '정하실 것 / 알아 두실 것'; w6['A1'].font = B; w6.column_dimensions['A'].width = 120
        for i, t in enumerate(notes, 3):
            c = w6.cell(row=i, column=1, value=t); c.alignment = Alignment(wrap_text=True)
    w7 = wb.create_sheet('추가할 단어')
    w7['A1'] = '빠진 단어를 적어 주세요 — 대항목은 요약 시트의 한국어 이름으로, 단어는 말할 때 쓰는 그대로. 3번째 줄(노란색)은 예시예요.'
    head(w7, 2, ['대항목', '단어', '한국어 뜻', '메모'], [14, 28, 22, 40])
    for j, v in enumerate(['외식비', '(예시)', '', '예시 — 지워도 돼요'], 1):
        c = w7.cell(row=3, column=j, value=v); c.fill = Y
    wb.save(path)
    return {c: len(by[c]) for c in CATS}

def add_country_sheets(path, rows, regions, catnames, lang_label='단어'):
    """나라별 시트: 그 나라에서만 쓰는 단어를 대항목별로 묶어서 (공통 단어는 '전체 목록'에)"""
    wb = openpyxl.load_workbook(path)
    pos = wb.sheetnames.index('항목별 보기') + 1
    for k, name in regions.items():
        if not k: continue
        mine = [r for r in rows if r['reg'] == k]
        ws = wb.create_sheet(name[:31], pos); pos += 1
        ws['A1'] = f'{name} — 이 나라에서 쓰는 단어 {len(mine)}개 (여러 나라 공통 단어는 \'전체 목록\'의 공통)'; ws['A1'].font = B
        head(ws, 3, ['대항목', '현지어 대항목', lang_label, '다른 표기', '한국어 뜻'], [14, 22, 30, 30, 24])
        i = 4
        for c in CATS:
            cr = [r for r in mine if r['cat'] == c]
            if not cr: continue
            for r in cr:
                ws.cell(row=i, column=1, value=c); ws.cell(row=i, column=2, value=catnames.get(c, ''))
                ws.cell(row=i, column=3, value=r['word']); ws.cell(row=i, column=4, value=' / '.join(r['alts']) or None)
                ws.cell(row=i, column=5, value=r['ko'] or None); i += 1
        ws.freeze_panes = 'A4'; ws.auto_filter.ref = f'A3:E{max(i-1,3)}'
    wb.save(path)
