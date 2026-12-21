#!/usr/bin/env python3
"""Run the terrain and brewing fixtures on an unmodified IC2 2.8.222 jar."""
import argparse
from pathlib import Path
import tempfile
import probe


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar",type=Path)
    parser.add_argument("--forge-dir",type=Path,default=probe.CACHE)
    parser.add_argument("--jdk",type=Path,default=probe.JDK)
    parser.add_argument("--output",type=Path)
    parser.add_argument("--check",type=Path)
    parser.add_argument("--accept-eula",required=True,action="store_true",help="Accept https://www.minecraft.net/eula")
    args=parser.parse_args()
    root=probe.ROOT / ".work/legacy-terrain"
    root.mkdir(parents=True,exist_ok=True)
    output=args.output or Path(tempfile.mkdtemp(prefix="measure-",dir=root))
    output.mkdir(parents=True,exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="terrain-",dir=root) as folder:
        home=Path(folder)
        forge=args.forge_dir.resolve() / "forge-1.12.2-14.23.5.2859-universal.jar"
        probe.prepare(home,args.jar.resolve(),forge,args.jdk.resolve(),"LegacyTerrainProbe.java")
        probe.run_server(home,forge,args.jdk.resolve(),root/(home.name+".log"))
        for fixture in ("terrain.tsv","barrel.tsv","drinks.tsv"):
            data=(home/fixture).read_bytes()
            if not data or not data.endswith(b"\n"):
                raise SystemExit("Incomplete "+fixture)
            if args.check and data!=(args.check/fixture).read_bytes():
                raise SystemExit("Legacy mismatch "+fixture)
            (output/fixture).write_bytes(data)
            print(f"PASS {fixture} {len(data.splitlines())-1} measurements in {output}")


if __name__=="__main__":
    main()
