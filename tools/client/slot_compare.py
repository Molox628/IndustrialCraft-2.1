"""Compare non-player menu slots by position and accepted creative variants. Use the two probes on idle machines."""
import argparse
import csv
from collections import Counter
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from private_reference import private_path, available

BASE=Path(__file__).resolve().parents[1]
TABLE=private_path("tools/legacy/slot-rules.tsv")
SAMPLES=(BASE.parent/'common/src/main/resources/ic2/creative.tsv').read_text(encoding='utf-8').splitlines()


def load(path):
    result={}
    with path.open(encoding='utf-8') as source:
        for row in csv.DictReader(source,delimiter='\t'):
            key=(row['machine'],int(row['x']),int(row['y']))
            if key in result:
                raise ValueError(f"Overlapping slots {key}")
            result[key]=row
    return result


def ids(row):
    return {int(i) for i in row['accepted'].split(',') if i}


def examples(indexes):
    return ','.join(str(i)+'='+SAMPLES[i].replace('\t','/') for i in sorted(indexes))


def compare(live,ref,output,strict=False):
    summary=Counter()
    detail=Counter()
    names={key[0] for key in live}
    with output.open('w',encoding='utf-8') as f:
        w=csv.writer(f,delimiter='\t',lineterminator='\n')
        w.writerow(['machine','x','y','status','oldSlot','newSlot','oldLimit','newLimit','missing','extra','missingItems','extraItems'])
        for key in sorted(set(live)|set(ref)):
            if not strict and key[0] not in names: continue
            a,b=ref.get(key),live.get(key)
            lost=added=set()
            flags=[]
            if a is None:
                # The port keeps six columns in place while the basic reactor has no chambers.
                reactor=key[0]=='nuclear_reactor' and key[1] in range(80,171,18) and key[2] in range(25,116,18)
                flags.append('inactive slot' if reactor and b['active']=='false' else 'extra slot')
                if b['errors']: flags.append('error')
            elif b is None:
                flags.append('missing slot')
            else:
                if a['errors'] or b['errors']: flags.append('error')
                for field in ('take','active','limit'):
                    if a[field]!=b[field]: flags.append(field)
                lost,added=ids(a)-ids(b),ids(b)-ids(a)
                if lost or added: flags.append('filter')
            state=','.join(flags) or 'match'
            summary.update(flags or ['match'])
            if flags and state!='inactive slot': detail[key[0]]+=1
            w.writerow([*key,state,(a or {}).get('slot',''),(b or {}).get('slot',''),(a or {}).get('limit',''),
                        (b or {}).get('limit',''),len(lost),len(added),examples(lost),examples(added)])
    print(len(names),'menus with machine slots;',len(live),'observations;',dict(summary))
    print('Mismatching slots',dict(detail))
    if strict and detail: raise SystemExit("Slot behavior changed")


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('live',type=Path)
    p.add_argument('--reference',type=Path,default=TABLE)
    p.add_argument('--out',type=Path)
    p.add_argument('--all',action='store_true',help="also compare the held menus")
    p.add_argument('--strict',action='store_true',help="require all reference slots, including entire missing menus")
    args=p.parse_args()
    if args.reference == TABLE and not available(TABLE):
        raise SystemExit(0)
    ref=load(args.reference)
    if args.all: ref.update(load(BASE/'legacy/held-rules.tsv'))
    compare(load(args.live),ref,args.out or args.live.with_name('slot-diff.tsv'),args.strict)
