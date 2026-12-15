import asyncio, json, sys, time, urllib.request
from playwright.async_api import async_playwright

APP = 'file:///home/claude/sayspent/app/src/main/assets/__sim.html'
REAL = 'https://moneybook-ai.domain00sw.workers.dev'
PORT = int(sys.argv[1]) if len(sys.argv) > 1 else 8787
SRV = f'http://localhost:{PORT}'
STUB = """window.__toasts=[];window.Android={toast:m=>__toasts.push(m),buzz:()=>{},hush:()=>{},cancel:()=>{},ask:()=>{},listen:()=>{},
isNight:()=>false,country:()=>'KR',copy:()=>{},shareText:()=>{}};"""
R = []   # 결과

def srv(path, body=None):
    req = urllib.request.Request(SRV + path, data=json.dumps(body).encode() if body is not None else None, method='POST' if body is not None else 'GET', headers={'content-type': 'application/json'})
    with urllib.request.urlopen(req) as r: return json.loads(r.read() or b'null') if path != '/__reset' and not path.startswith('/__age') else None
def raw(body, edge='A', nodb=False):
    h = {'content-type': 'application/json', 'X-Edge': edge}
    if nodb: h['X-NoDB'] = '1'
    req = urllib.request.Request(SRV + '/', data=json.dumps(body).encode(), method='POST', headers=h)
    try:
        with urllib.request.urlopen(req) as r: return json.loads(r.read())
    except urllib.error.HTTPError as e: return json.loads(e.read())

def rec(no, item, expect, got, ok, note=''):
    R.append(dict(no=no, item=item, expect=expect, got=got, ok=ok, note=note))
    print(('✅' if ok else '❌'), no, item, '|', got, ('· ' + note if note else ''), flush=True)

class Phone:
    def __init__(s, name, edge='A'): s.name, s.edge, s.off = name, edge, False
    async def start(s, br):
        s.ctx = await br.new_context(viewport={'width': 400, 'height': 860}, device_scale_factor=1, locale='ko-KR', timezone_id='Asia/Seoul')
        await s.ctx.add_init_script(STUB)
        async def route(rt):
            if s.off: await rt.abort('internetdisconnected'); return
            u = rt.request.url.replace(REAL, SRV)
            try:
                resp = await rt.fetch(url=u, headers={**rt.request.headers, 'x-edge': s.edge})
                await rt.fulfill(response=resp)
            except Exception: await rt.abort()
        await s.ctx.route(REAL + '/**', route); await s.ctx.route(REAL, route)
        s.pg = await s.ctx.new_page(); s.err = []
        s.pg.on('pageerror', lambda e: s.err.append(str(e)))
        s.pg.on('dialog', lambda d: asyncio.ensure_future(d.accept()))
        await s.pg.goto(APP); await s.pg.wait_for_timeout(1500)
        return s
    async def ev(s, js): return await s.pg.evaluate('k => __t(k)', js)
    async def toasts(s): return await s.ev('__toasts.slice(-3)')
    async def sync(s):   # 앱을 다시 켠 것과 같음 (visibilitychange → gSync)
        await s.ev('gSync(true)'); await s.pg.wait_for_timeout(250)
    async def tab_plan(s): await s.ev("go('sPlan')"); await s.pg.wait_for_timeout(150)
    async def create(s, typ, gname):
        await s.tab_plan(); await s.pg.click('#shNew'); await s.pg.click(f'.gTp button[data-t={typ}]')
        await s.pg.fill('#gNm', gname); await s.pg.fill('#gMe', s.name); await s.pg.click('#gMake'); await s.pg.wait_for_timeout(500)
        g = await s.ev("GRP.length ? GRP[GRP.length-1].g : null"); await s.ev('gClose()'); return g
    async def join(s, code, me=None):
        await s.tab_plan(); await s.pg.click('#shJoin'); await s.pg.fill('#gCd', code); await s.pg.wait_for_timeout(500)
        peek = await s.ev('GV.peek')
        if not peek: await s.ev("gClose()"); return None, await s.toasts()
        if peek['count'] >= peek['max']:
            t = await s.ev("$('gCard').innerText"); await s.ev("gClose()"); return peek, [t.replace('\n', ' ')]
        await s.pg.fill('#gMe', me or s.name); await s.pg.click('#gGo'); await s.pg.wait_for_timeout(600)
        out = peek, await s.toasts(); await s.ev("gClose()"); return out
    async def plan(s, d, t, tm='', lock=False):
        await s.ev("go('sCal')"); await s.ev(f"sel='{d}'; view=new Date('{d}T00:00:00'); view.setDate(1); paintCal(); paintPlans()")
        await s.pg.fill('#pTx', t)
        if tm: await s.ev(f"$('pTm').value='{tm}'")
        if lock: await s.pg.click('#pSh button[data-l="1"]')
        await s.pg.click(timeout=4000, selector='#pAdd'); await s.pg.wait_for_timeout(400)
        return await s.ev(f"(PLANS['{d}']||[]).slice(-1)[0]")
    async def plan_del(s, d, t):
        await s.ev("go('sCal')"); await s.ev(f"sel='{d}'; paintCal(); paintPlans()")
        pid = await s.ev(f"(PLANS['{d}']||[]).find(p=>p.t==={json.dumps(t)}).id")
        await s.pg.click(timeout=4000, selector=f'#plans [data-k="p:{pid}"] .px' if await s.pg.locator(f'#plans [data-k="p:{pid}"] .px').count() else f'#plans .px')
        await s.pg.wait_for_timeout(400)
    async def anniv(s, n, m, d, lun=False, lock=False, edit_of=None):
        await s.ev("go('sCal')"); await s.pg.click('#anOpen'); await s.pg.wait_for_timeout(150)
        if edit_of: await s.ev(f"anForm(ANNIV.find(a=>a.n==={json.dumps(edit_of)}))")
        else: await s.pg.click('#anNew')
        await s.pg.fill('#anName', n)
        await s.pg.click(timeout=4000, selector=f'#anCal button[data-v="{1 if lun else 0}"]')
        await s.pg.select_option('#anM', str(m)); await s.pg.select_option('#anD', str(d))
        if lock: await s.pg.click('#anSh button[data-l="1"]')
        await s.pg.click(timeout=4000, selector='#anSave'); await s.pg.wait_for_timeout(400)
        await s.ev("$('aSheet').classList.remove('on')")
    async def spend(s, d, amt, cat, name):
        await s.ev(f"E.push({{id:Date.now().toString(36)+Math.random().toString(36).slice(2,5),date:'{d}',amt:{amt},cat:{json.dumps(cat)},name:{json.dumps(name)},t:Date.now()}}); save('ss.items',E); paintCal()")
        await s.pg.wait_for_timeout(1300)
    async def seen_plans(s, d): return await s.ev(f"gEvOn('{d}').map(r=>r.who+':'+r.t)")
    async def dots(s, d):
        await s.ev(f"view=new Date('{d}T00:00:00'); view.setDate(1); paintCal()")
        return await s.ev(f"[...document.querySelectorAll('.day[data-d=\"{d}\"] .gd i')].map(i=>i.style.background)")
    async def spend_seen(s, d): return await s.ev(f"gSpendOn('{d}').map(r=>r.who+':'+r.t+':'+r.amt)")
    async def detail(s, gid):
        await s.tab_plan(); await s.ev(f"gOpen('det',{{gid:'{gid}'}})"); await s.pg.wait_for_timeout(500)
    async def shot(s, path): await s.pg.screenshot(path=path)

async def main():
    srv('/__reset')
    async with async_playwright() as p:
        br = await p.chromium.launch()
        A, B, C, D = [await Phone(n).start(br) for n in ['아빠', '엄마', '딸', '아들']]
        T = '2026-12-'
        # ── 1. 그룹 만들기
        g = await A.create('family', '우리 가족'); code = g['code']
        rec(1, '그룹 만들기 (가족)', '초대 코드 6자리, 멤버 1명', f"코드 {code}, 멤버 {len(g['members'])}명, 최대 {g['max']}명", len(code) == 6 and len(g['members']) == 1 and g['max'] == 5)
        gid = g['id']
        # ── 3 준비: 딸은 그룹에 들어가기 전에 약속을 먼저 넣어 둠
        await C.plan(T + '18', '학원 발표회', '18:00')
        # ── 2. 코드로 참여
        pk, tb = await B.join(code); pk2, tc = await C.join(code)
        gA = (await A.sync()) or await A.ev(f"gFind('{gid}').g")
        cols = [m['color'] for m in gA['members']]
        rec(2, '코드로 참여 (엄마·딸)', '미리보기에 그룹명·만든 사람·인원, 3명 서로 다른 색', f"미리보기 '{pk['name']}' by {pk['by']} {pk['count']}/{pk['max']} · 멤버 {[m['name'] for m in gA['members']]} · 색 {len(set(cols))}개", pk['name'] == '우리 가족' and pk['by'] == '아빠' and len(gA['members']) == 3 and len(set(cols)) == 3)
        await A.sync()
        rec(3, '들어가기 전 약속 자동 공유', '딸이 전에 넣은 12/18 약속이 아빠 폰에 보임', str(await A.seen_plans(T + '18')), '딸:학원 발표회' in await A.seen_plans(T + '18'))
        # ── 4. 약속 같이 보기
        await A.plan(T + '20', '가족 외식', '19:00')
        await B.sync(); await C.sync()
        sb, dot = await B.seen_plans(T + '20'), await B.dots(T + '20')
        acol = [m['color'] for m in gA['members'] if m['name'] == '아빠'][0]
        rec(4, '약속 같이 보기', '엄마·딸 폰 12/20에 아빠 약속 + 아빠 색 점', f"엄마: {sb}, 점 {dot} · 딸: {await C.seen_plans(T + '20')}", '아빠:가족 외식' in sb and len(dot) == 1 and '아빠:가족 외식' in await C.seen_plans(T + '20'))
        await B.shot('/home/claude/sim/s04_mom_cal.png')
        # ── 5. 나만 보기
        await B.plan(T + '22', '병원 예약', '10:00', lock=True); await A.sync()
        dump = srv('/__dump'); srvhas = any(e.get('t') == '병원 예약' for gg in dump['groups'] for e in gg['ev'].values())
        rec(5, '🔒 나만 보기 약속', '다른 폰에도, 서버에도 안 올라감', f"아빠 폰: {await A.seen_plans(T + '22')}, 서버에 있음: {srvhas}", not await A.seen_plans(T + '22') and not srvhas)
        # ── 6. 약속 지우기
        await A.plan_del(T + '20', '가족 외식'); await B.sync()
        rec(6, '약속 지우기', '아빠가 지우면 엄마 폰에서도 사라짐', f"엄마 폰 12/20: {await B.seen_plans(T + '20')}", not await B.seen_plans(T + '20'))
        # ── 7. 기념일 (양력)
        await B.anniv('엄마 생일', 3, 14); await A.sync()
        al = await A.ev("(()=>{const R=[];GRP.forEach(G=>(G.g.ev||[]).forEach(e=>{if(e.k==='a'&&e.by!==G.g.me)R.push(e.n+' '+e.m+'/'+e.d)}));return R})()")
        await A.tab_plan(); txt = await A.ev("$('anQ').innerText")
        rec(7, '기념일 같이 보기 (양력)', '아빠 일정 탭 기념일에 "엄마 생일 · 엄마"', f"받은 것 {al}, 일정 탭에 보임: {'엄마 생일' in txt and '엄마' in txt}", '엄마 생일 3/14' in al and '엄마 생일' in txt)
        # ── 8. 음력 기념일
        await C.anniv('할머니 생신', 1, 15, lun=True); await A.sync()
        occ = await A.ev("(()=>{let o=null;GRP.forEach(G=>(G.g.ev||[]).forEach(e=>{if(e.n==='할머니 생신')o=anOccur(e,2027)}));return o})()")
        mine = await C.ev("anOccur(ANNIV.find(a=>a.n==='할머니 생신'),2027)")
        rec(8, '음력 기념일', '음력 1/15 → 두 폰에서 같은 양력 날짜(2027)', f"아빠 폰 {occ}, 딸 폰 {mine}", occ and occ == mine)
        # ── 9. 기념일 고치기
        await B.anniv('엄마 생신', 3, 14, edit_of='엄마 생일'); await A.sync()
        al = await A.ev("(()=>{const R=[];GRP.forEach(G=>(G.g.ev||[]).forEach(e=>{if(e.k==='a'&&e.by!==G.g.me)R.push(e.n)}));return R})()")
        rec(9, '기념일 이름 고치기', '이름만 바뀌고 두 개로 늘지 않음', str(al), '엄마 생신' in al and '엄마 생일' not in al)
        # ── 10. 지출 같이 보기
        today = await A.ev("ymd(new Date())")
        await C.spend(today, 12000, '카페·간식', '스타벅스'); await C.sync(); await A.sync()
        sp = await A.spend_seen(today)
        rec(10, '지출 같이 보기', '딸이 쓴 12,000원이 아빠 폰 오늘 칸에', str(sp), '딸:스타벅스:12000' in sp)
        await A.ev("go('sCal'); sel=ymd(new Date()); paintCal()"); await A.shot('/home/claude/sim/s10_dad_spend.png')
        # ── 11. 지출 끄기
        await C.detail(gid); await C.pg.click('#gSpend'); await C.pg.wait_for_timeout(600); await C.ev('gClose()'); await A.sync()
        rec(11, '내 지출 같이 보기 끄기', '딸이 끄면 아빠 폰에서 바로 빠짐', str(await A.spend_seen(today)), not await A.spend_seen(today))
        # ── 12. 남의 약속 못 지움
        await A.plan(T + '24', '크리스마스 이브 저녁', '18:30'); await A.sync()
        Bg = await B.ev(f"(()=>{{const G=gFind('{gid}');return {{gid:G.g.id,mid:G.g.me,tok:G.tok}}}})()")
        apid = await A.ev(f"PLANS['{T}24'][0].id")
        r = raw({'kind': 'g.put', **Bg, 'ev': [{'id': apid, 'del': 1}]})
        await B.sync()
        rec(12, '남이 올린 약속 지우기 시도', '엄마가 아빠 약속을 지우려 해도 안 지워짐', f"서버 응답 ok={r.get('ok')}, 엄마 폰에 아직 보임: {await B.seen_plans(T + '24')}", '아빠:크리스마스 이브 저녁' in await B.seen_plans(T + '24'))
        # ── 13. 커플 정원 초과
        X, Y, Z = [await Phone(n).start(br) for n in ['지민', '현우', '친구']]
        gc = await X.create('couple', '우리 둘'); await Y.join(gc['code'])
        pk, tz = await Z.join(gc['code'])
        full_msg = '그룹 인원이 다 찼어요' in ''.join(tz); no_name = not await Z.ev("!!$('gGo')")
        await X.sync(); xg = await X.ev("GRP[0].g")
        rec(13, '커플 그룹 3번째 사람', '미리보기에서 바로 "다 찼어요", 이름 칸 없음', f"3번째 화면: {tz[-1][:60] if tz else '-'} · 멤버 {len(xg['members'])}명", full_msg and len(xg['members']) == 2)
        # ── 14. 잘못된 코드
        pk, t = await D.join('ABC234')
        rec(14, '틀린 코드', '참여 안 되고 안내', f"안내: {t[-1] if t else '-'}", pk is None and t and '코드' in t[-1])
        # ── 15. 48시간 지난 코드 → 새 코드
        srv('/__age?ms=' + str(49 * 3600 * 1000))
        pk, t = await D.join(code)
        await A.sync(); await A.detail(gid); expired_ui = await A.ev("$('gCard').innerText.includes('초대 코드 시간이 지났어요')")
        await A.pg.click('#gNewCode'); await A.pg.wait_for_timeout(500); new_code = await A.ev(f"gFind('{gid}').g.code"); await A.ev('gClose()')
        pk_old, _ = await D.join(code); pk2, t2 = await D.join(new_code)
        rec(15, '48시간 지난 코드 → 새 코드', '옛 코드 안 됨, 아빠 화면에 만료 안내, 새 코드로 참여됨', f"옛 코드 참여: {'됨' if pk else '안 됨'} · 만료 안내 {expired_ui} · 새 코드 {new_code} 참여: {'됨' if pk2 else '안 됨'}", pk is None and expired_ui and pk2 is not None and pk_old is None)
        # ── 16. 같은 그룹 두 번 참여
        await A.sync(); new_code = await A.ev(f"gFind('{gid}').g.code")
        pk, t = await B.join(new_code)
        n_grp = await B.ev(f"GRP.filter(G=>G.g.id==='{gid}').length"); await A.sync()
        names = [m['name'] for m in (await A.ev(f"gFind('{gid}').g"))['members']]
        rec(16, '이미 들어간 그룹에 또 참여', '막히고 "이미 참여 중" 안내', f"안내 '{t[-1] if t else '-'}' · 엄마 폰에 같은 그룹 {n_grp}개 · 아빠 폰 멤버 {names}", n_grp == 1 and names.count('엄마') == 1,
            '' if n_grp == 1 else '중복 확인이 미리보기 응답의 gid를 보는데, 서버가 gid를 안 돌려줘서 확인이 항상 통과됨')
        # 중복 정리 (뒤 시험 영향 없게)
        if n_grp > 1:
            dup = await B.ev(f"(()=>{{const L=GRP.filter(G=>G.g.id==='{gid}');const G=L[L.length-1];return {{gid:G.g.id,mid:G.g.me,tok:G.tok}}}})()")
            raw({'kind': 'g.leave', **dup}); await B.ev(f"(()=>{{const L=GRP.filter(G=>G.g.id==='{gid}');GRP=GRP.filter(G=>G!==L[L.length-1]);gSaveL()}})()")
        # ── 17. 인터넷 끊김 → 다시 연결
        B.off = True
        await B.plan(T + '27', '장 보러 가기', '11:00'); q = await B.ev(f"gFind('{gid}').q.length")
        B.off = False; await B.ev(f"gFind('{gid}').busy=0"); await B.sync(); await A.sync()
        rec(17, '인터넷 끊겼을 때 넣은 약속', '대기했다가 연결되면 올라감', f"끊겼을 때 대기 {q}개 → 연결 후 아빠 폰: {await A.seen_plans(T + '27')}", q >= 1 and '엄마:장 보러 가기' in await A.seen_plans(T + '27'))
        # ── 18. 동시에 올리기
        await asyncio.gather(A.plan(T + '28', '아빠 동창회', '19:00'), B.plan(T + '28', '엄마 계모임', '12:00'), C.plan(T + '28', '딸 친구 생일', '15:00'), D.plan(T + '28', '아들 축구', '10:00') if await D.ev('GRP.length') else asyncio.sleep(0))
        await asyncio.sleep(1); await A.sync(); await B.sync(); await C.sync(); await D.sync()
        dump = srv('/__dump'); fam = [gg for gg in dump['groups'] if gg['id'] == gid][0]
        on28 = sorted(e['t'] for e in fam['ev'].values() if e.get('d') == T + '28')
        rec(18, '네 명이 같은 순간에 약속 넣기', '네 약속 모두 서버에 남음', f"서버에 남은 것: {on28}", len(on28) == 4,
            '' if len(on28) == 4 else '서버가 그룹 전체를 읽고-고치고-통째로 다시 쓰는 방식이라, 동시에 쓰면 먼저 쓴 게 덮여 사라짐')
        # ── 19. 내보내기
        await A.sync(); await A.detail(gid)
        cid = await C.ev(f"gFind('{gid}').g.me")
        await A.pg.click(f'.gKick[data-w="{cid}"]'); await A.pg.wait_for_timeout(500); await A.ev('gClose()')
        await B.sync(); await C.sync()
        c_has = await C.ev(f"!!gFind('{gid}')"); ct = await C.toasts()
        rec(19, '딸 내보내기', '딸 기록이 다른 폰에서 빠지고, 딸 폰엔 "나가졌어요"', f"엄마 폰 12/18: {await B.seen_plans(T + '18')} · 딸 폰 그룹 남음 {c_has} · 딸 안내 {ct[-1] if ct else '-'}", not await B.seen_plans(T + '18') and not c_has)
        # ── 20. 만든 사람 나가기
        await A.detail(gid); await A.pg.click('#gLeave'); await A.pg.wait_for_timeout(600)
        await B.sync(); bg = await B.ev(f"gFind('{gid}').g")
        await B.detail(gid); code_ui = await B.ev("!!$('gSend') || !!$('gNewCode')"); await B.ev('gClose()')
        own = [m['name'] for m in bg['members'] if m['id'] == bg['owner']]
        rec(20, '만든 사람(아빠)이 나가기', '먼저 들어온 엄마가 이어받고 초대 코드 보임', f"새 관리자 {own}, 멤버 {[m['name'] for m in bg['members']]}, 엄마 화면 초대 버튼 {code_ui}", own == ['엄마'] and code_ui)
        # ── 21. 여러 그룹
        W = await Phone('민수').start(br)
        g1 = await W.create('family', '본가'); g2 = await W.create('club', '등산 모임')
        await X.join(g1['code'], '민수 누나'); await Y.join(g2['code'], '현우')
        await W.plan(T + '30', '송년회', '18:00'); await X.sync(); await Y.sync()
        xs = [s for s in await X.seen_plans(T + '30') if '송년회' in s]; ys = [s for s in await Y.seen_plans(T + '30') if '송년회' in s]
        ylab = await Y.ev(f"gEvOn('{T}30').map(r=>r.loc)")
        rec(21, '두 그룹에 든 사람의 약속', '두 그룹 모두에 올라가고, 그룹 이름이 같이 보임', f"본가 쪽 {xs}, 모임 쪽 {ys} (표시 {ylab})", xs and ys and any('등산 모임' in l for l in ylab))
        # ── 22. 모임 20명
        own20 = await Phone('총무').start(br)
        gm = await own20.create('club', '산악회')
        errs = []
        for i in range(19):
            j = raw({'kind': 'g.join', 'code': gm['code'], 'me': f'회원{i + 1}'})
            if not j.get('ok'): errs.append(j)
            if j.get('ok') and i < 4:
                raw({'kind': 'g.put', 'gid': j['g']['id'], 'mid': j['g']['me'], 'tok': j['tok'], 'ev': [{'id': 'p' + str(i), 'k': 'p', 'd': T + '31', 'tm': '07:00', 't': f'회원{i + 1} 산행'}]})
        j21 = raw({'kind': 'g.join', 'code': gm['code'], 'me': '21번째'})
        await own20.sync(); mg = await own20.ev("GRP[0].g"); d31 = await own20.dots(T + '31')
        rec(22, '모임 20명 꽉 채우기', '20명까지 들어가고 21번째는 막힘, 달력 점은 최대 3개', f"멤버 {len(mg['members'])}명, 21번째 {j21.get('error')}, 12/31 점 {len(d31)}개(약속 4명)", len(mg['members']) == 20 and j21.get('error') == 'full' and len(d31) == 3)
        # ── 27. 마지막 한 자리에 두 명이 동시에
        P1, P2 = await Phone('동시1').start(br), await Phone('동시2').start(br)
        gq = await X.create('couple', '동시 시험')
        rr = await asyncio.gather(asyncio.to_thread(raw, {'kind': 'g.join', 'code': gq['code'], 'me': '하나'}), asyncio.to_thread(raw, {'kind': 'g.join', 'code': gq['code'], 'me': '둘'}))
        okn = sum(1 for x in rr if x.get('ok')); await X.sync(); mem = len((await X.ev(f"gFind('{gq['id']}').g"))['members'])
        rec(27, '커플 마지막 한 자리에 두 명이 동시에 참여', '한 명만 들어가고 2명 넘지 않음', f"들어간 사람 {okn}명, 그룹 인원 {mem}명", okn == 1 and mem == 2)
        # ── 28. 예전(KV) 그룹 옮겨 오기
        old = raw({'kind': 'g.create', 'type': 'family', 'name': '예전 그룹', 'me': '할머니'}, nodb=True)
        raw({'kind': 'g.put', 'gid': old['g']['id'], 'mid': old['g']['me'], 'tok': old['tok'], 'ev': [{'id': 'old1', 'k': 'p', 'd': T + '26', 'tm': '09:00', 't': '할머니 병원'}]}, nodb=True)
        pk, t = await P1.join(old['g']['code'], '손자'); await P1.sync()
        seen = await P1.seen_plans(T + '26'); oldget = raw({'kind': 'g.get', 'gid': old['g']['id'], 'mid': old['g']['me'], 'tok': old['tok']})
        rec(28, '예전 저장소에 있던 그룹 옮겨 오기', '예전 그룹 코드로 참여되고, 예전 약속도 보이고, 만든 사람도 그대로 씀', f"참여 {'됨' if pk else '안 됨'} · 손자 폰 12/26 {seen} · 할머니 쪽 멤버 {[m['name'] for m in oldget.get('g', {}).get('members', [])]}", bool(pk) and '할머니:할머니 병원' in seen and len(oldget.get('g', {}).get('members', [])) == 2)
        # ── 23. 구독자만 그룹 만들기
        has_gate = await D.ev("(()=>{const s=document.documentElement.outerHTML; return /gMake[^]{0,400}(PRO|isPro|sub\\(|구독)/.test(s)})()")
        g = await D.create('room', '우리 집')
        rec(23, '구독 안 한 사람이 그룹 만들기', '정해 둔 규칙: 그룹 만들기는 구독자만', f"구독 안 한 폰에서 만들기: {'됨' if g else '막힘'}", not g, '아직 구독 붙이기 전이라 누구나 만들 수 있음 — 구독 연결할 때 같이 막아야 함' if g else '')
        # 오류
        errs_all = {ph.name: ph.err for ph in [A, B, C, D, X, Y, Z, W, own20, P1, P2] if ph.err}
        rec(24, '앱 화면 오류 (모든 폰)', '자바스크립트 오류 0', str(errs_all) if errs_all else '0개', not errs_all)
        await B.shot('/home/claude/sim/s_end_mom.png')
        await br.close()
    json.dump(R, open(f'/home/claude/sim/result_{PORT}.json', 'w'), ensure_ascii=False, indent=1)

if __name__ == "__main__": asyncio.run(main())
