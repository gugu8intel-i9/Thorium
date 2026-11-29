import sys,collections
rows=[]
for l in sys.stdin:
    l=l.strip()
    if not l: continue
    parts=l.rsplit(None,1)
    if len(parts)<2: continue
    comm,t=parts[0].strip(),parts[1].rstrip(':')
    try: t=float(t)
    except: continue
    rows.append((t,comm))
rows.sort(); t0=rows[0][0]
B=0.005
bins=collections.defaultdict(lambda: collections.Counter())
for t,c in rows:
    k='R' if c.startswith('Render') else ('L' if c.startswith('llvmpipe') else 'o')
    bins[int((t-t0)/B)][k]+=1
n=max(bins)+1
L=[bins[b]['L'] for b in range(n)]; R=[bins[b]['R'] for b in range(n)]
print("avg llvmpipe busy cores %.2f, main %.2f" % (sum(L)/n/2.495, sum(R)/n/2.495))
start=int(float(sys.argv[1] if len(sys.argv)>1 else 5)/B)
for b in range(start,start+40):
    c=bins[b]
    print(f'{(b-start)*5:4d}ms R{"#"*c["R"]:<4} L{"="*c["L"]:<12}')
