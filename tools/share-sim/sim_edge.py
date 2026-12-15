# 실제 Cloudflare KV처럼: 쓴 내용이 다른 위치(엣지)에서는 최대 60초 늦게 보임
import asyncio, json, sys
from sim import Phone, srv, rec, R
import sim
sim.SRV = 'http://localhost:8788'
async def main():
    srv('/__reset')
    from playwright.async_api import async_playwright
    async with async_playwright() as p:
        br = await p.chromium.launch()
        A = await Phone('아빠', 'A').start(br); B = await Phone('엄마', 'B').start(br)
        g = await A.create('family', '우리 가족'); await B.join(g['code']); await A.sync()
        await A.plan('2026-12-20', '가족 외식', '19:00')
        await asyncio.sleep(2); await B.sync(); seen = await B.seen_plans('2026-12-20')
        rec(25, '[실제 서버 조건] 아빠가 넣고 2초 뒤 엄마 폰', '엄마 폰에 바로 보임', str(seen), '아빠:가족 외식' in seen, '' if seen else 'Cloudflare 저장소는 다른 위치에서 최대 60초 늦게 보일 수 있음')
        await B.plan('2026-12-21', '엄마 계모임', '12:00'); await asyncio.sleep(1)
        dump = srv('/__dump'); gg = [x for x in dump['groups']][0]; left = sorted(e['t'] for e in gg['ev'].values())
        rec(26, '[실제 서버 조건] 그 사이 엄마가 약속 넣기', '두 약속 모두 남음', str(left), len(left) == 2, '' if len(left) == 2 else '엄마 쪽은 옛날 그룹 내용을 보고 저장해서, 아빠 약속을 덮어써 지움')
        await br.close()
    json.dump(R, open('/home/claude/sim/result_edge.json', 'w'), ensure_ascii=False, indent=1)
asyncio.run(main())
