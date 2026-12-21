#!/usr/bin/env python3
"""Sample IC2 fluid currents, block displacement and decay in an isolated 1.12.2 Forge world."""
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
    root = probe.ROOT / ".work/legacy-currents"
    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="flow-", dir=root) as folder:
        home = Path(folder)
        output = args.output or root / (home.name + ".tsv")
        if args.check and output.resolve() == args.check.resolve():
            parser.error("Keep measurements separate from the reference")
        forge = args.forge_dir.resolve() / "forge-1.12.2-14.23.5.2859-universal.jar"
        print("Testing", args.jar, hashlib.sha256(args.jar.read_bytes()).hexdigest(), flush=True)
        probe.prepare(home, args.jar.resolve(), forge, args.jdk.resolve(), "LegacyCurrentProbe.java")
        cases = (Path(__file__).parent / "currents-input.tsv").read_bytes()
        (home / "cases.tsv").write_bytes(cases)
        probe.run_server(home, forge, args.jdk.resolve(), root / (home.name + ".log"))
        data = home / "currents.tsv"
        rows = data.read_text().splitlines()
        if len(rows) != len(cases.splitlines()) or any(len(row.split("\t")) != 9 for row in rows):
            raise SystemExit("Incomplete current observations")
        output.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(data, output)
        if args.check and output.read_bytes() != args.check.read_bytes():
            raise SystemExit("Current measurements differ: " + str(output))
        print(f"Recorded {len(rows)-1} current observations in {output}")
        contacts = output.with_suffix(".contacts.tsv")
        values = (home / "contacts.tsv").read_bytes()
        if len(values.splitlines()) != 1297:
            raise SystemExit("Incomplete lava contact observations")
        if args.check and args.check.with_suffix(".contacts.tsv").read_bytes() != values:
            raise SystemExit("Lava contact measurements differ")
        contacts.write_bytes(values)
        print(f"Recorded 1296 lava contacts in {contacts}")


if __name__ == "__main__":
    main()
