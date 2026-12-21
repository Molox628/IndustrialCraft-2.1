#!/usr/bin/env python3
"""Measure IC2 item-transfer order and per-neighbor amounts in an isolated 1.12.2 Forge world."""
import argparse
import hashlib
from pathlib import Path
import shutil
import tempfile
import probe


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("jar", type=Path)
    parser.add_argument("--accept-eula", required=True, action="store_true",
                        help="Accept https://www.minecraft.net/eula for the disposable server")
    parser.add_argument("--forge-dir", type=Path, default=probe.CACHE)
    parser.add_argument("--jdk", type=Path, default=probe.JDK)
    parser.add_argument("--output", type=Path)
    parser.add_argument("--check", type=Path)
    args = parser.parse_args()
    root = probe.ROOT / ".work/legacy-upgrades"
    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="buffer-", dir=root) as folder:
        home = Path(folder)
        output = args.output or root / (home.name + ".tsv")
        if args.check and output.resolve() == args.check.resolve():
            parser.error("Keep measurements separate from the reference")
        forge = args.forge_dir.resolve() / "forge-1.12.2-14.23.5.2859-universal.jar"
        print("Testing", args.jar, hashlib.sha256(args.jar.read_bytes()).hexdigest(), flush=True)
        probe.prepare(home, args.jar.resolve(), forge, args.jdk.resolve(), "LegacyUpgradeProbe.java")
        probe.run_server(home, forge, args.jdk.resolve(), root / (home.name + ".log"))
        data = home / "upgrades.tsv"
        rows = data.read_text().splitlines()
        if len(rows) != 16 or any(len(row.split("\t")) != 10 for row in rows):
            raise SystemExit("Incomplete upgrade transfer observations")
        output.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(data, output)
        if args.check and output.read_bytes() != args.check.read_bytes():
            raise SystemExit("Item transfers differ: " + str(output))
        print(f"Recorded {len(rows)-1} item transfer fixtures in {output}")


if __name__ == "__main__":
    main()
