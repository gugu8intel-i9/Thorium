#!/bin/bash
# usage: stacks.sh <samples> -> where the Render thread spends its time (top Java frames), by sampling jstack
PID=$(pgrep -f "fabric.dli.env=clien[t]" | head -1)
OUT=/tmp/stk; rm -f $OUT
for i in $(seq 1 $1); do
  /opt/jdk25/bin/jstack $PID 2>/dev/null | awk '/^"Render thread"/{f=1;n=0;next} f&&/^$/{f=0} f&&/at /{n++; if(n<=40) printf "%s | ", $2} f==0&&n>0{print ""; n=0}' >> $OUT
  echo >> $OUT
  sleep 0.15
done
python3 - <<'PY'
import collections
lines=[l.strip() for l in open('/tmp/stk') if l.strip()]
c=collections.Counter()
for l in lines:
    frames=[f.strip() for f in l.split('|') if f.strip()]
    # first non-JDK/LWJGL-internal meaningful frame plus the top frame
    top=frames[0] if frames else '?'
    th=[f for f in frames if 'thorium' in f or 'blaze3d' in f or 'GL' in f]
    key=' <- '.join(th[:3]) if th else ' <- '.join(frames[:3])
    c[key]+=1
n=len(lines)
print("samples",n)
for k,v in c.most_common(18): print(f"{v*100/n:5.1f}%  {k[:230]}")
PY
