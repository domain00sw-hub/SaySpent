#!/bin/bash
# 일정 공유 시뮬레이션: 폰 여러 대(브라우저)를 띄워 28가지 상황을 자동으로 돌려요. 진짜 서버·데이터는 건드리지 않아요.
# 필요: node 22+, python3 + playwright(chromium)
cd "$(dirname "$0")"; A=../../app/src/main/assets
python3 - <<'P'
s=open('../../app/src/main/assets/app.html',encoding='utf-8').read(); e=s.rfind('</script>'); i=s.rfind('})();',0,e)
open('../../app/src/main/assets/__sim.html','w',encoding='utf-8').write(s[:i]+'window.__t = k => eval(k);\n'+s[i:])
P
sed -i "s#^APP = .*#APP = 'file://$(cd $A && pwd)/__sim.html'#" sim.py
pkill -f "node server.mjs" 2>/dev/null; sleep 0.5
MODE=normal PORT=8787 node server.mjs >/tmp/sim_n.log 2>&1 & MODE=edge LAG=60 PORT=8788 node server.mjs >/tmp/sim_e.log 2>&1 & sleep 1
python3 sim.py 8787 | grep "^[✅❌]"; python3 sim_edge.py | grep "^[✅❌]"
pkill -f "node server.mjs"; rm -f $A/__sim.html
