#!/usr/bin/env python3
"""Validate the matrix and reproducibility of the original 2.8.222-ex112 observations."""
import csv
import hashlib
import itertools
from pathlib import Path
import sys

def validate(tsv):
    targets = ('cow', 'zombie', 'iron_golem', 'player')
    suits = ('none', 'iron', 'diamond', 'nano', 'quantum', 'nano_empty', 'quantum_empty', 'hazmat')
    effects = ('none', 'strength', 'resistance')
    weapons = [('empty',-1,False), ('drill',1000,False), ('diamond_drill',1000,False)]
    weapons += [('chainsaw',n,False) for n in (0,99,100,101,10000)]
    weapons += [('nano_saber',1000,False)]
    weapons += [('nano_saber',n,True) for n in (0,399,400,401,2399,2400,4399,4400,6399,6400,8399,8400,160000)]
    expected = {(t,a,e,*w) for t,a,e,w in itertools.product(targets,suits,effects,weapons)}
    with tsv.open(newline='') as src:
        rows = list(csv.DictReader(src, delimiter='\t'))
    failures = 0
    for r in rows:
        t,a,e,w,n,on = r['target'],r['armor'],r['effect'],r['tool'],int(r['charge']),r['active']=='true'
        expected.remove((t,a,e,w,n,on))
        failure = (on and ((a.endswith('_empty') and n>=2400) or (t=='player' and a=='quantum' and n>=4400)))
        if r['error'] != ('NullPointerException' if failure else ''):
            raise ValueError(('unexpected outcome', r))
        failures += failure
        if float(r['hpBefore']) != 200 or not 0 < float(r['hpAfter']) <= 200:
            raise ValueError(('invalid initial or final health', r))
        if a == 'none' and float(r['hpAfter']) == 200:
            raise ValueError(('target immune', r))
        if w in ('drill','diamond_drill') and int(r['chargeAfter']) != n:
            raise ValueError(('unexpected drill cost', r))
        if w == 'chainsaw' and int(r['chargeAfter']) != (n if n<100 else n-100):
            raise ValueError(('unexpected chainsaw cost', r))
        if a == 'none' and w == 'nano_saber':
            powered = on and n >= 400
            if int(r['chargeAfter']) != (n-400 if powered else n) or (r['activeAfter']=='true') != powered:
                raise ValueError(('unexpected saber charge', r))
    if expected or len(rows) != 2112 or failures != 210:
        raise ValueError(('unexpected sample coverage',len(expected),len(rows),failures))
    print(tsv.name, hashlib.sha256(tsv.read_bytes()).hexdigest(), len(rows),'attacks,',len(rows)-failures,
          'normal returns,',failures,'original ItemNanoSaber exceptions')

if __name__ == '__main__':
    paths = [Path(name) for name in sys.argv[1:]] or [Path(__file__).resolve().parent/'impacts.tsv']
    for path in paths:
        validate(path)
        if path.read_bytes()!=paths[0].read_bytes():
            raise ValueError('Measurements differ: '+str(path))
