#!/usr/bin/env python3
"""Compare vanilla Russian tooltip fields without inferring missing values.
Stdlib, Python 3.9+. Output is written to the attributes folder inside a verified report.
"""
import argparse
from collections import Counter
import csv
from decimal import Decimal
import hashlib
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[2]
PLATFORMS = ('fabric', 'neoforge')
VERSIONS = ('legacy',) + PLATFORMS
SLOTS = {
    'Когда в ведущей руке:': 'mainhand', 'Когда обуто:': 'feet',
    'Когда надето на ноги:': 'legs', 'Когда надето:': 'chest',
    'Когда надето на голову:': 'head',
}
FIELDS = ('slot', 'damage', 'speed', 'armor', 'toughness')
NUM = r'([+-]?\d+(?:[.,]\d+)?)'
PATTERNS = (
    ('damage', NUM + ' Урон'), ('damage', 'Урон при атаке: ' + NUM),
    ('speed', NUM + ' Скорость атаки'), ('speed', 'Скорость атаки: ' + NUM),
    ('armor', NUM + ' Броня'), ('toughness', NUM + ' Твёрдость брони'),
)
SERVER = re.compile(r'IC2_TOOL_ATTACK (\w+) eu=(\d+) mode=(\d+) before=([\d.]+)/([\d.]+) after=([\d.]+)/([\d.]+) removed=([\d.]+)/([\d.]+)')


def tsv(name, headers, rows):
    with (OUT/name).open('w', encoding='utf-8', newline='') as out:
        w = csv.writer(out, delimiter='\t', lineterminator='\n')
        w.writerow(headers)
        w.writerows(rows)


def read_normal(path):
    result = [[] for _ in range(628)]
    with path.open(encoding='utf-8') as f:
        for row in csv.DictReader(f, delimiter='\t', quoting=csv.QUOTE_NONE):
            if row['mode'] != 'normal':
                continue
            i = int(row['index'])
            if not (0 <= i < 628 and len(result[i]) == int(row['line'])):
                raise ValueError((path, row))
            result[i].append(row['text'])
    if not all(result):
        raise ValueError('Incomplete normal tooltip set ' + str(path))
    return result


def fields(lines):
    values, other = {}, []
    for raw in lines[1:]:
        text = raw.strip()
        if not text:
            continue
        if text in SLOTS:
            values['slot'] = SLOTS[text]
            continue
        for key, expr in PATTERNS:
            match = re.fullmatch(expr, text)
            if match:
                if key in values:
                    raise ValueError(('Duplicate attribute', key, lines))
                values[key] = Decimal(match[1].replace(',', '.'))
                break
        else:
            if re.search(r'Урон при атаке|Скорость атаки|Твёрдость брони|[0-9] Урон$|[0-9] Броня$', text):
                raise ValueError(('Unrecognised attribute line', raw))
            other.append(text)
    return values, other


def text_status(old, new):
    if old == new:
        return 'exact'
    if old[1:] == new[1:]:
        return 'title'
    if len(old) == 1:
        return 'extra_body'
    if len(new) == 1:
        return 'missing_body'
    return 'different'


def attr_status(old, new):
    if 'damage' in old or 'damage' in new or 'speed' in old or 'speed' in new:
        return 'attack_match' if (old == new and old.keys() == {'slot','damage','speed'} and old['slot'] == 'mainhand') else 'attack_diff'
    if 'armor' in old or 'armor' in new or 'toughness' in old or 'toughness' in new:
        if old == new:
            return 'armor_match'
        if not ({'armor', 'toughness'} & new.keys()):
            return 'armor_not_printed'
        return 'armor_diff'
    return 'no_numeric_attributes'


def group(name, old, new, result):
    # These are descriptive groupings, not alternative equality rules.
    if old == new:
        return 'exact'
    if result.startswith('attack_'):
        return result
    if result == 'armor_not_printed':
        if name.startswith(('nano_', 'quantum_')):
            return 'armor_not_printed_powered_suit'
        if name.startswith('hazmat_') or name == 'rubber_boots':
            return 'armor_not_printed_hazmat'
        return 'armor_not_printed_utility'
    if result != 'no_numeric_attributes':
        return result
    if any(line.startswith('Радиоактивно.') for line in new):
        return 'radiation_warning'
    if name.endswith('_tank') or name == 'tank':
        return 'tank'
    if name in ('mass_fabricator', 'uu_assembly_bench'):
        return 'legacy_machine'
    if name.startswith('rotor_'):
        return 'rotor'
    if name == 'milk_cell':
        return 'milk'
    if '_pipe_' in name:
        return 'pipe'
    if name.endswith('_cover'):
        return 'cover'
    return 'other'


def native_logs(paths):
    observed, markers = {}, []
    for loader, path in paths.items():
        text = path.read_text(encoding='utf-8')
        rows = SERVER.findall(text)
        if len(rows) != 27 or len({row[:3] for row in rows}) != 27:
            raise ValueError('Expected 27 distinct attack samples in ' + str(path))
        for prefix in ('IC2_ARMOR_REFERENCE_PASS 1595', 'IC2_TOOL_ATTACK_PASS 27', 'IC2_TOOL_ATTACK_THRESHOLDS'):
            matched = next((s[s.index(prefix):] for s in text.splitlines() if prefix in s), None)
            if not matched:
                raise ValueError((path, prefix))
            markers.append([loader, matched])
        observed[loader] = sorted(rows)
    if len(observed) == 2 and observed['fabric'] != observed['neoforge']:
        raise ValueError('Native server attack readings differ')
    tsv('server-attacks.tsv',
        ['loader','item','eu','mode','before_damage','before_speed','after_damage','after_speed','removed_damage','removed_speed'],
        ([p, *r] for p in paths for r in observed[p]))
    tsv('server-markers.tsv',['loader','message'],markers)
    print('Frozen servers:', {k:len(v) for k,v in observed.items()})


def main():
    p = argparse.ArgumentParser(description=__doc__)
    global OUT
    p.add_argument('reports', type=Path)
    p.add_argument('--catalog', type=Path, default=ROOT/'common/src/main/resources/ic2/creative.tsv')
    args = p.parse_args()
    work = args.reports
    OUT = work / 'attributes'
    OUT.mkdir(exist_ok=True)
    items = [x.partition('\t')[::2] for x in args.catalog.read_text(encoding='utf-8').splitlines()]
    if len(items) != 628:
        raise ValueError('Expected exactly 628 creative stacks')
    inputs = {'catalog':args.catalog, 'legacy':work/'legacy-tooltips.tsv'}
    servers = {}
    for loader in PLATFORMS:
        inputs[loader] = work/loader/'icons'/'tooltips.tsv'
        path = work/(loader+'-attack.log')
        if path.is_file():
            servers[loader] = inputs[loader+'-server'] = path
    raw = {name:read_normal(inputs[name]) for name in VERSIONS}
    header = ['index','item','stack_variant']
    measurements, raw_rows, differences, totals = [], [], [], []
    for i, (item,variant) in enumerate(items):
        lines = [raw[ver][i] for ver in VERSIONS]
        data = [fields(t) for t in lines]
        prefix = [i,item,variant]
        statuses = []
        for j,loader in enumerate(PLATFORMS,1):
            text = text_status(lines[0],lines[j])
            attrs = attr_status(data[0][0],data[j][0])
            rest = lines[0][0] == lines[j][0] and data[0][1] == data[j][1]
            tag = group(item.removeprefix('ic2:'),lines[0],lines[j],attrs)
            statuses.extend((text,attrs,rest,tag))
            for reason,value in [('text',text),('attributes',attrs),('group',tag)]:
                totals.append((loader,reason,value))
        if any(v.keys() & {'damage','speed','armor','toughness'} for v,_ in data):
            measurements.append(prefix + [statuses[1],statuses[5]] +
                                [v.get(key, '') for v,_ in data for key in FIELDS])
        row = prefix + statuses + [json.dumps(lineset,ensure_ascii=False) for lineset in lines]
        raw_rows.append(row)
        if not (lines[0] == lines[1] == lines[2]):
            differences.append(row)
    labels = header + [loader+'_'+col for loader in PLATFORMS for col in
                         ('text','attributes','same_nonattribute_text_trimmed','group')] + [ver+'_lines' for ver in VERSIONS]
    tsv('normal.tsv',labels,raw_rows)
    tsv('differences.tsv',labels,differences)
    tsv('attributes.tsv',header+['fabric','neoforge']+[v+'_'+k for v in VERSIONS for k in FIELDS], measurements)
    counts = Counter(totals)
    tsv('summary.tsv',['loader','comparison','result','count'],([*key,n] for key,n in sorted(counts.items())))
    print('Fabric/NeoForge normal exact:',sum(a==b for a,b in zip(raw['fabric'],raw['neoforge'])),'of 628')
    for platform in PLATFORMS:
        print(platform,{label:n for (loader,reason,label),n in counts.items() if platform==loader and reason=='group'})
    if servers:
        native_logs(servers)
    tsv('sources.tsv',['input','path','sha256'],([k,path.name,hashlib.sha256(path.read_bytes()).hexdigest()] for k,path in inputs.items()))


if __name__ == '__main__':
    main()
