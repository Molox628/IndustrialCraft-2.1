"""Compare actual menus recorded in 26.4 with the original client. No image or behaviour inference."""
import argparse
import csv
from collections import Counter
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from private_reference import private_path, available

LEGACY = Path(__file__).resolve().parents[1] / 'legacy'
SCREENS = private_path("tools/legacy/screens.tsv")


def rows(path):
    with path.open(encoding='utf-8') as source:
        data={}
        for row in csv.DictReader(source,delimiter='\t'):
            key=row['machine']
            if key in data: raise ValueError(f"Duplicate menu {key}")
            data[key]=row
        return data


def layout(row):
    values = [tuple(map(int,cell.split(',')[:2])) for cell in row['coordinates'].split(';') if cell]
    if len(values)!=int(row['slots']): raise ValueError(row['machine'])
    return values


def points(counts):
    return ';'.join(f'{x},{y}' for x,y in sorted(counts.elements()))


def comparison(ref, live):
    for name, expected in ref.items():
        if name not in live:
            yield (name,'unrecorded',expected['class'],'','','','','','','','')
            continue
        actual = live[name]
        size=lambda r: r['width']+'×'+r['height']
        old,new=layout(expected),layout(actual)
        minus=Counter(old)-Counter(new)
        plus=Counter(new)-Counter(old)
        if not actual['slots'] or actual['class']=='missing': mark='no screen'
        elif actual['class']=='ContainerScreen': mark='generic container'
        elif size(expected)!=size(actual): mark='size'
        elif minus or plus: mark='slot positions'
        else: mark='geometry'
        yield (name,mark,expected['class'],actual['class'],size(expected),size(actual),
                str(len(old)),str(len(new)),points(minus),points(plus),'yes' if old==new else 'no')


def compare(source,out,reference=SCREENS,include_held=False,strict=False):
    if reference == SCREENS and not available(reference):
        return
    ref=rows(reference)
    if include_held:
        ref.update(rows(LEGACY/'held-layout.tsv'))
    live=rows(source)
    result=list(comparison(ref,live))
    with out.open('w',encoding='utf-8') as target:
        target.write('machine\tcomparison\toriginalClass\tportClass\toriginalSize\tportSize\toriginalSlots\tactiveSlots\tmissingCoordinates\tadditionalCoordinates\tsameOrder\n')
        for line in result: target.write('\t'.join(line)+'\n')
    print(len(live),'of',len(ref),dict(Counter(line[1] for line in result)))
    for line in result:
        if line[1] in ('slot positions','size'):
            print(line[0],line[1],*line[4:8],line[8][:76],line[9][:76])

    if strict:
        wrong=[r[0] for r in result if r[1]!='geometry' or r[-1]!='yes']
        extra=live.keys()-ref.keys()
        if wrong or extra: raise SystemExit(f"Unexpected panels or slot order: {wrong} {sorted(extra)}")


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('source',type=Path)
    p.add_argument('--out',type=Path)
    p.add_argument('--reference',type=Path,default=SCREENS)
    p.add_argument('--all',action='store_true',help="also compare the eight held menus")
    p.add_argument('--strict',action='store_true',help="fail on any missing menu, changed size, slot coordinate or order")
    args=p.parse_args()
    compare(args.source,args.out or args.source.with_name('comparison.tsv'),args.reference,args.all,args.strict)
