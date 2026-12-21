#!/usr/bin/env python3
"""Measure IC2 armour costs, protection, special damage and falls in an isolated 1.12.2 Forge world."""
import argparse
import hashlib
from pathlib import Path
import shutil
import tempfile
import probe


TABLES = (("armor", 1595, 9), ("wearables", 504, 15), ("life-support", 134, 18))


def sheets(base):
    def path(name):
        if name == "armor":
            return base
        prefix = "" if base.stem == "armor" else base.stem + "-"
        return base.with_name(prefix + name + ".tsv")
    return {name: path(name) for name, _, _ in TABLES}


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
    root = probe.ROOT / ".work/legacy-armor"
    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="armor-", dir=root) as folder:
        home = Path(folder)
        output = args.output or root / (home.name + ".tsv")
        targets = sheets(output)
        refs = sheets(args.check) if args.check else {}
        if {p.resolve() for p in targets.values()} & {p.resolve() for p in refs.values()}:
            parser.error("Keep all measurements separate from the references")
        forge = args.forge_dir.resolve() / "forge-1.12.2-14.23.5.2859-universal.jar"
        print("Testing", args.jar, hashlib.sha256(args.jar.read_bytes()).hexdigest(), flush=True)
        probe.prepare(home, args.jar.resolve(), forge, args.jdk.resolve(), "LegacyArmorProbe.java")
        probe.run_server(home, forge, args.jdk.resolve(), root / (home.name + ".log"))
        output.parent.mkdir(parents=True, exist_ok=True)
        for name, expected, columns in TABLES:
            data = home / (name + ".tsv")
            rows = data.read_text().splitlines()
            if len(rows) != expected + 1 or any(len(row.split("\t")) != columns for row in rows):
                raise SystemExit(f"Incomplete {name} observations")
            dest = targets[name]
            shutil.copyfile(data, dest)
            if refs and dest.read_bytes() != refs[name].read_bytes():
                raise SystemExit(f"{name} measurements differ in {dest}")
            print(f"Recorded {expected} {name} observations in {dest}")


if __name__ == "__main__":
    main()
