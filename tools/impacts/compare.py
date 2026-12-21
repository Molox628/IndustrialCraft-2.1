#!/usr/bin/env python3
"""Compare recorded directed player attacks, keeping non-returning 1.12.2 calls separate."""
import argparse
from collections import Counter,defaultdict
import csv
from pathlib import Path
import struct

HERE=Path(__file__).resolve().parent
ID=('target','armor','effect','tool','charge','active')
GEAR=('boots','leggings','chestplate','helmet')
FIELDS=('baseDamage','hpBefore','hpAfter','chargeAfter','activeAfter')+GEAR
CATEGORIES=('equal','hp','hp+gear','gear','other','legacy_exception')

def read(path):
    out={}
    with path.open(encoding='utf-8',newline='') as f:
        for r in csv.DictReader(f,delimiter='\t'):
            key=tuple(r[k] for k in ID)
            if key in out or None in r or None in r.values():
                raise ValueError(('Duplicate or invalid record',path,key))
            out[key]=r
    return out

def write(path,columns,rows):
    with path.open('w',encoding='utf-8',newline='') as stream:
        writer=csv.writer(stream,delimiter='\t',lineterminator='\n')
        writer.writerow(columns)
        writer.writerows(rows)

def bits(field):
    # All sampled post-hit health values are positive, not subnormal.
    return struct.unpack('!I',struct.pack('!f',float(field)))[0]

def compare_platforms(home):
    a,b=[read(home/(p+'.tsv')) for p in ('fabric','neoforge')]
    if set(a)!=set(b) or set(a)!=set(read(home/'input.tsv')):
        raise AssertionError('Incomplete input matrix')
    deltas=[]
    errors=[]
    for key,x in a.items():
        y=b[key]
        for r in (x,y):
            if (r['inWorld']!='true' or r['error'] or float(r['hpBefore'])!=200 or float(r['attackScale'])!=1
                    or not 0<float(r['hpAfter'])<=200 or (r['armor']=='none' and float(r['hpAfter'])==200)):
                raise AssertionError(r)
        diff=[col for col in x if x[col]!=y[col]]
        if not diff:continue
        ulp=abs(bits(x['hpAfter'])-bits(y['hpAfter']))
        deltas.append([*key,','.join(diff),x['hpAfter'],y['hpAfter'],ulp,x['hpLoss'],y['hpLoss']])
        if set(diff)-{'hpAfter','hpLoss'} or ulp>1:
            errors.append(key)
    write(home/'loaders.tsv',(*ID,'fields','fabricHP','neoHP','distanceFloatULP','fabricLoss','neoLoss'),deltas)
    print(f'{len(a)-len(deltas)}/{len(a)} identical records, {len(deltas)} differences, {len(errors)} beyond 1 health ULP or in another field')
    if errors:
        raise AssertionError(('Review loaders.tsv',errors[:3]))
    return a,b

def compare_legacy(home,ref,actual,name):
    missing=ref.keys()-actual.keys()
    if missing: raise AssertionError(('Missing measurements',len(missing)))
    summary=defaultdict(Counter)
    comparison=[]
    for key,x in ref.items():
        y=actual[key]
        changed={f for f in FIELDS if x[f]!=y[f]}
        kinds=set(('gear' if f in GEAR else 'hp' if f=='hpAfter' else 'other') for f in changed)
        if x['error']:
            kind='legacy_exception'
        elif not changed:
            kind='equal'
        elif 'other' in kinds:
            kind='other'
        else:
            kind='hp+gear' if len(kinds)>1 else next(iter(kinds))
        for pair in (('*','*'),(key[0],'*'),('*',key[1]),key[:2]):
            summary[pair][kind]+=1
            if not x['error']:
                for f in ('baseDamage','chargeAfter','activeAfter'):
                    if f in changed:summary[pair][f]+=1
        comparison.append([*key,kind,x['error'],','.join(f for f in FIELDS if f in changed),
                           *(r[f] for f in FIELDS for r in (x,y))])
    write(home/(name+'-vs-legacy.tsv'),(*ID,'group','legacyError','recordedDifferences',
          *(f+'_'+p for f in FIELDS for p in ('legacy',name))),comparison)
    stats=[]
    for pair,c in sorted(summary.items()):
        stats.append([*pair,sum(c[k] for k in CATEGORIES),*(c[k] for k in CATEGORIES),c['baseDamage'],c['chargeAfter'],c['activeAfter']])
    write(home/(name+'-summary.tsv'),('target','armor','all',*CATEGORIES,'normalBaseDiff','normalChargeDiff','normalSwitchDiff'),stats)
    print(name,'common',len(comparison),'extra',len(actual)-len(comparison),dict(summary['*','*']))
    return summary

def main():
    ap=argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--measured',type=Path,default=HERE/'measured')
    ap.add_argument('--legacy',type=Path,default=HERE/'reference/impacts.tsv')
    args=ap.parse_args()
    ref=read(args.legacy)
    if len(ref)!=2112: raise AssertionError('Expected the complete 1.12.2 reference')
    targets=compare_platforms(args.measured)
    for name,table in zip(('fabric','neoforge'),targets):
        counts=compare_legacy(args.measured,ref,table,name)['*','*']
        if counts != Counter(equal=1902,legacy_exception=210):
            raise AssertionError((name,counts))
if __name__=='__main__':main()
