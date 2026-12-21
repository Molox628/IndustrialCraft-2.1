#!/usr/bin/env python3
"""Record container slot behaviour on a disposable 1.12.2 Forge server."""
from pathlib import Path
import argparse
import hashlib
import shutil
import tempfile
import probe


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("jar", type=Path)
    parser.add_argument("--accept-eula", required=True, action="store_true",
                        help="Accept https://www.minecraft.net/eula for the disposable server")
    parser.add_argument("--output", type=Path)
    parser.add_argument("--check", type=Path)
    parser.add_argument("--forge-dir", type=Path, default=probe.CACHE)
    parser.add_argument("--jdk", type=Path, default=probe.JDK)
    args = parser.parse_args()
    root = probe.ROOT / ".work/cells9/legacy"
    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="cells-", dir=root) as folder:
        home = Path(folder)
        output = args.output or root / (home.name + ".tsv")
        if args.check and output.resolve() == args.check.resolve():
            parser.error("Keep measurements separate from the reference")
        forge = args.forge_dir.resolve() / "forge-1.12.2-14.23.5.2859-universal.jar"
        jdk = args.jdk.resolve()
        print("Testing", args.jar, hashlib.sha256(args.jar.read_bytes()).hexdigest(), flush=True)
        probe.prepare(home, args.jar.resolve(), forge, jdk, "LegacyCellProbe.java")
        probe.run_server(home, forge, jdk, root / (home.name + ".log"))
        log = (root / (home.name + ".log")).read_text(errors="replace")
        observations = [line.split("IC2_EXCHANGE_MEASURE ")[1] for line in log.splitlines() if "IC2_EXCHANGE_MEASURE " in line]
        if len(observations)!=6: raise SystemExit("Missing heat exchanger results")
        for row in observations: print("Heat exchanger",row)
        data = home / "cells.tsv"
        rows = data.read_text().splitlines()
        if len(rows) != 673 or any(len(row.split("\t")) != 10 for row in rows):
            raise SystemExit("Incomplete cell measurements")
        output.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(data, output)
        if args.check and output.read_bytes() != args.check.read_bytes():
            raise SystemExit("Cell observations differ: " + str(output))
        print(f"Recorded {len(rows)-1} cell fixtures in {output}")


if __name__ == "__main__":
    main()
