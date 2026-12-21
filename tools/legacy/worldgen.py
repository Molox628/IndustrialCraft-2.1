#!/usr/bin/env python3
"""Measure complete IC2 1.12.2 terrain in an isolated world. No retrogen or player saves."""
import argparse
import csv
import hashlib
import json
from pathlib import Path
import shutil
import tempfile
import probe

BIOMES = {'forest':4, 'swamp':6, 'plains':1, 'jungle':21, 'taiga':5}


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument('jar', type=Path)
    parser.add_argument('--accept-eula', required=True, action='store_true',
                        help='Accept https://www.minecraft.net/eula for the disposable server')
    parser.add_argument('--forge-dir', type=Path, default=probe.CACHE)
    parser.add_argument('--jdk', type=Path, default=probe.JDK)
    parser.add_argument('--output', type=Path)
    parser.add_argument('--check', type=Path)
    parser.add_argument('--seed', type=int, default=42)
    parser.add_argument('--radius', type=int, default=6, choices=range(1,13))
    parser.add_argument('--biome', choices=['normal','stone',*BIOMES], default='normal')
    args = parser.parse_args()
    root = probe.ROOT / '.work/legacy-worldgen'
    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='terrain-', dir=root) as folder:
        home = Path(folder)
        output = args.output or root / (home.name + '.tsv')
        if args.check and output.resolve() == args.check.resolve():
            parser.error('Keep measurements separate from the reference')
        forge = args.forge_dir.resolve() / 'forge-1.12.2-14.23.5.2859-universal.jar'
        print('Testing', args.jar, hashlib.sha256(args.jar.read_bytes()).hexdigest(), args.seed, args.biome, flush=True)
        probe.prepare(home, args.jar.resolve(), forge, args.jdk.resolve(), 'LegacyWorldProbe.java')
        (home/'radius.txt').write_text(str(args.radius))
        path = home/'server.properties'
        conf = path.read_text().replace('level-seed=42', 'level-seed='+str(args.seed))
        if args.biome == 'stone':
            profile = 'FLAT\ngenerator-settings=3;63*minecraft:stone;1;'
        elif args.biome == 'normal':
            profile = 'DEFAULT'
        else:
            profile = 'CUSTOMIZED\ngenerator-settings='+json.dumps({'fixedBiome': BIOMES[args.biome]})
        path.write_text(conf.replace('level-type=FLAT', 'level-type='+profile))
        probe.run_server(home, forge, args.jdk.resolve(), root / (home.name + '.log'))
        data = home/'world.tsv'
        with data.open() as f:
            chunks = [r for r in csv.DictReader(f, delimiter='\t') if r['type']=='chunk']
        if len(chunks)!=(2*args.radius+1)**2:
            raise SystemExit('Incomplete terrain observations')
        output.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(data, output)
        if args.check and output.read_bytes() != args.check.read_bytes():
            raise SystemExit('World observations differ: ' + str(output))
        print(len(chunks), 'chunks', {k: sum(int(row[k]) for row in chunks) for k in list(chunks[0])[4:]}, output)


if __name__ == '__main__':
    main()
