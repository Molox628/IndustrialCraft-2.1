#!/usr/bin/env python3
"""Repeat the generator and lamp observations on an unmodified JAR in a disposable Forge 1.12.2 world."""
import argparse
from pathlib import Path
import tempfile
import probe


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("--forge-dir", type=Path, default=probe.CACHE)
    parser.add_argument("--jdk", type=Path, default=probe.JDK)
    parser.add_argument("--output", type=Path, help="Also write a fresh copy of the table to this path")
    parser.add_argument("--accept-eula", action="store_true", required=True, help="Accept https://aka.ms/MinecraftEULA")
    args = parser.parse_args()
    root = probe.ROOT / ".work/legacy-effects"
    root.mkdir(parents=True, exist_ok=True)
    forge = args.forge_dir.resolve() / "forge-1.12.2-14.23.5.2859-universal.jar"
    with tempfile.TemporaryDirectory(prefix="server-", dir=root) as temp:
        home = Path(temp)
        probe.prepare(home, args.jar.resolve(), forge, args.jdk.resolve(), "LegacyEffectsProbe.java")
        probe.run_server(home, forge, args.jdk.resolve(), root / (home.name + ".log"))
        data = (home / "effects.tsv").read_bytes()
    expected = Path(__file__).with_suffix(".tsv").read_bytes()
    if args.output:
        args.output.write_bytes(data)
    if data != expected:
        raise SystemExit("Legacy effects differ from effects.tsv")
    print(f"PASS {len(data.splitlines()) - 1} generator and lamp observations")


if __name__ == "__main__":
    main()
