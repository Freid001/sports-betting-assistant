r"""
Backtest of the value check's goals model: v2 (the last 10 games) against v3 (every game in the year before
kick-off, weighted e^(-0.0065 x days)). Each finished game is predicted from the games before its kick-off only,
and the home/draw/away and over-2.5 chances are scored (log loss, Brier) against what happened. Squad stats are
left out of both: they are a current-season snapshot and would leak the future.

Run on a COPY of the database (it opens it read-only and never reads settings or keys):
    python tools/backtest-model.py "%USERPROFILE%\Documents\bt-copy.db"
"""
import sqlite3, math, random
from datetime import datetime
import sys
if len(sys.argv) != 2:
    sys.exit('usage: python tools/backtest-model.py <copy of sports-betting-assistant.db>')
from pathlib import Path
DB=Path(sys.argv[1]).resolve().as_uri() + '?mode=ro'   # opened read-only
c=sqlite3.connect(DB,uri=True)
rows=c.execute("""select id,competition,kickoff_at,home_team_id,away_team_id,home_goals,away_goals
                  from games where status='FINISHED' and home_goals is not null order by kickoff_at""").fetchall()
ts=lambda s: datetime.fromisoformat(s.replace('Z','+00:00')).timestamp()
games=[dict(id=r[0],comp=r[1],t=ts(r[2]),h=r[3],a=r[4],hg=r[5],ag=r[6]) for r in rows]
ANY_VENUE_HOME=1.15; DECAY=0.0065; YEAR=365; VENUE_MIN=5
def views(team,before):
    out=[]
    for g in games:
        if g['t']>=before: break
        if g['h']==team: out.append(dict(home=True,gf=g['hg'],ga=g['ag'],t=g['t']))
        elif g['a']==team: out.append(dict(home=False,gf=g['ag'],ga=g['hg'],t=g['t']))
    return out[::-1]   # newest first
def mean(vs,f):
    tot=sum(v.get('w',1) for v in vs)
    return sum(v.get('w',1)*f(v) for v in vs)/tot if vs and tot>0 else None
def v2(ha,aa):
    hv=[v for v in ha if v['home']][:10]; av=[v for v in aa if not v['home']][:10]
    anyv=len(hv)<5 or len(av)<5
    if anyv: hv,av=ha[:10],aa[:10]
    return hv,av,anyv
def v3(ha,aa,ko):
    def year(l):
        r=[]
        for v in l:
            d=(ko-v['t'])/86400
            if 0<=d<=YEAR: r.append(dict(v,w=math.exp(-DECAY*d)))
        return r
    hy,ay=year(ha),year(aa)
    hv=[v for v in hy if v['home']]; av=[v for v in ay if not v['home']]
    anyv=len(hv)<VENUE_MIN or len(av)<VENUE_MIN
    if anyv: hv,av=hy,ay
    return hv,av,anyv
pois=lambda k,l: math.exp(-l)*l**k/math.factorial(k)
def model(hv,av,anyv):
    hs=mean(hv,lambda v:v['gf']); hc=mean(hv,lambda v:v['ga']); as_=mean(av,lambda v:v['gf']); ac=mean(av,lambda v:v['ga'])
    if hs is None or as_ is None: return None
    k=ANY_VENUE_HOME if anyv else 1
    lh=max(0.2,(hs+ac)/2*k); la=max(0.2,(as_+hc)/2/k)
    H=D=A=U=0
    for i in range(11):
        for j in range(11):
            p=pois(i,lh)*pois(j,la)
            if i>j:H+=p
            elif i==j:D+=p
            else:A+=p
            if i+j<=2:U+=p
    t=H+D+A
    return H/t,D/t,A/t,1-U
res=[]
for g in games:
    ha,aa=views(g['h'],g['t']),views(g['a'],g['t'])
    if min(len(ha),len(aa))<3: continue      # need a little history for either model
    p2=model(*v2(ha,aa)); p3=model(*v3(ha,aa,g['t']))
    if not p2 or not p3: continue
    out=0 if g['hg']>g['ag'] else 1 if g['hg']==g['ag'] else 2
    over=1 if g['hg']+g['ag']>2 else 0
    res.append(dict(comp=g['comp'],out=out,over=over,p2=p2,p3=p3,n=min(len(ha),len(aa))))
def ll(p,o): return -math.log(max(1e-9,p[o]))
def brier(p,o): return sum((p[i]-(1 if i==o else 0))**2 for i in range(3))
def llo(p,ov): q=p[3]; return -math.log(max(1e-9,q if ov else 1-q))
def summary(rs,label):
    n=len(rs)
    if not n: return
    L2=sum(ll(r['p2'],r['out']) for r in rs)/n; L3=sum(ll(r['p3'],r['out']) for r in rs)/n
    B2=sum(brier(r['p2'],r['out']) for r in rs)/n; B3=sum(brier(r['p3'],r['out']) for r in rs)/n
    O2=sum(llo(r['p2'],r['over']) for r in rs)/n; O3=sum(llo(r['p3'],r['over']) for r in rs)/n
    # bootstrap the 1X2 log-loss difference (v3 - v2): negative = v3 better
    random.seed(1); diffs=[ll(r['p3'],r['out'])-ll(r['p2'],r['out']) for r in rs]; boots=[]
    for _ in range(2000):
        s=[random.choice(diffs) for _ in range(n)]; boots.append(sum(s)/n)
    boots.sort(); lo,hi=boots[50],boots[1949]
    print(f"{label:28s} n={n:3d}  1X2 log loss v2 {L2:.4f} v3 {L3:.4f} (diff {L3-L2:+.4f}, 95% {lo:+.4f}..{hi:+.4f})  Brier v2 {B2:.4f} v3 {B3:.4f}  O2.5 log loss v2 {O2:.4f} v3 {O3:.4f}")
base=[0,0,0]
for r in res: base[r['out']]+=1
print('outcomes H/D/A:',base, ' uniform 1X2 log loss would be', round(math.log(3),4))
summary(res,'all games')
for comp in sorted({r['comp'] for r in res}): summary([r for r in res if r['comp']==comp],comp)
summary([r for r in res if r['n']>=6],'6+ prior games each')
print('identical predictions:',sum(1 for r in res if all(abs(a-b)<1e-12 for a,b in zip(r['p2'],r['p3']))),'of',len(res))
