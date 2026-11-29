#!/bin/bash
# usage: threads.sh <seconds>  -> CPU % per thread name of the running Minecraft client over that window
PID=$(pgrep -f "fabric.dli.env=clien[t]" | head -1)
snap() { for t in /proc/$PID/task/*; do n=$(cat $t/comm 2>/dev/null); s=($(cat $t/stat 2>/dev/null | sed 's/.*) //')); echo "$(basename $t) ${s[11]} ${s[12]} $n"; done; }
snap > /tmp/th_a; sleep $1; snap > /tmp/th_b
python3 - "$1" <<'PY'
import sys,collections
secs=float(sys.argv[1]); hz=100
a={l.split()[0]:l.split() for l in open('/tmp/th_a') if len(l.split())>=4}
b={l.split()[0]:l.split() for l in open('/tmp/th_b') if len(l.split())>=4}
agg=collections.Counter()
for tid,v in b.items():
    if tid in a:
        d=(int(v[1])+int(v[2])-int(a[tid][1])-int(a[tid][2]))/hz/secs*100
        name=' '.join(v[3:])
        import re
        name=re.sub(r'[-_ ]?\d+$','#',name)
        agg[name]+=d
tot=sum(agg.values())
print(f"total {tot:.0f}% of one core")
for n,c in agg.most_common(12): print(f"  {c:6.1f}%  {n}")
PY
