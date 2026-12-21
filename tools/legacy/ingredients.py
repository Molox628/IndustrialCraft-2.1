#!/usr/bin/env python3
"""Check alternate crafting ingredients in an isolated 1.12.2 Forge world."""
import argparse
import hashlib
from pathlib import Path
import shutil
import tempfile
import sys
import probe

sys.path.insert(0,str(probe.ROOT / "tools"))
from ore_inputs import legacy_samples
from private_reference import CRAFTING, available


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("jar", type=Path)
    parser.add_argument("--accept-eula", required=True, action="store_true",
                        help="Accept https://www.minecraft.net/eula for the disposable server")
    parser.add_argument("--forge-dir", type=Path, default=probe.CACHE)
    parser.add_argument("--jdk", type=Path, default=probe.JDK)
    parser.add_argument("--output", type=Path)
    parser.add_argument("--check", type=Path)
    parser.add_argument("--ore-output", type=Path)
    parser.add_argument("--check-ores", type=Path)
    parser.add_argument("--check-replicator", type=Path)
    parser.add_argument("--replicator-output", type=Path)
    args = parser.parse_args()
    if not available(CRAFTING):
        return
    root = probe.ROOT / ".work/legacy-ingredients"
    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="inputs-", dir=root) as folder:
        home = Path(folder)
        output = args.output or root / (home.name + ".tsv")
        if args.check and output.resolve() == args.check.resolve():
            parser.error("Keep measurements separate from the reference")
        forge = args.forge_dir.resolve() / "forge-1.12.2-14.23.5.2859-universal.jar"
        print("Testing", args.jar, hashlib.sha256(args.jar.read_bytes()).hexdigest(), flush=True)
        probe.prepare(home, args.jar.resolve(), forge, args.jdk.resolve(), "IngredientProbe.java")
        (home/"ore-proxies.tsv").write_text("\n".join(legacy_samples())+"\n")
        probe.run_server(home, forge, args.jdk.resolve(), root / (home.name + ".log"))
        copies = home / "replicator.tsv"
        observed = args.replicator_output or root / (home.name + "-replicator.tsv")
        if args.check_replicator and observed.resolve() == args.check_replicator.resolve():
            parser.error("Keep measurements separate from the reference")
        observed.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(copies, observed)
        if len(observed.read_text().splitlines()) != 9:
            raise SystemExit("Missing replicator outputs")
        if args.check_replicator and observed.read_bytes() != args.check_replicator.read_bytes():
            raise SystemExit("Replicator records differ: " + str(observed))
        print(f"Recorded 8 iridium copies in {observed}")
        data = home / "ingredients.tsv"
        rows = data.read_text().splitlines()
        if len(rows) != 427 or any(len(row.split("\t")) != 7 for row in rows):
            raise SystemExit("Incomplete input observations")
        output.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(data, output)
        if args.check and output.read_bytes() != args.check.read_bytes():
            raise SystemExit("Ingredients differ: " + str(output))
        print(f"Recorded {len(rows)-1} ingredient fixtures in {output}")
        ores = home / "ore-inputs.tsv"
        lines = ores.read_text().splitlines()
        expected = list(legacy_samples())
        if lines[1:]!=expected:
            raise SystemExit("OreDictionary differs: "+str(next(((r,t) for r,t in zip(expected,lines[1:]) if r!=t),len(lines))))
        record = args.ore_output or root / (home.name + "-ores.tsv")
        if args.check_ores and record.resolve()==args.check_ores.resolve():
            parser.error("Keep observations separate from the reference")
        record.parent.mkdir(parents=True,exist_ok=True)
        shutil.copyfile(ores,record)
        if args.check_ores and record.read_bytes()!=args.check_ores.read_bytes():
            raise SystemExit("Ore ingredients differ: "+str(record))
        print(f"Recorded {len(expected)} OreDictionary substitutions in {record}")


if __name__ == "__main__":
    main()
