#!/usr/bin/env python3
"""Measure real, fully cooled attacks in an isolated Forge 2859 headless world."""
from pathlib import Path
import argparse, hashlib, shutil, tempfile, sys
root = Path(__file__).resolve().parent
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--probe-dir", type=Path, default=root.parent.parent / "legacy")
parser.add_argument("--jar", type=Path, default=Path.home() / "Downloads/industrialcraft-2-2.8.222-ex112.jar")
parser.add_argument("--forge-dir", type=Path)
parser.add_argument("--jdk", type=Path)
parser.add_argument("--accept-eula", action="store_true", required=True)
parser.add_argument("--output", type=Path, default=root / "results")
args = parser.parse_args()
sys.path.insert(0, str(args.probe_dir.resolve()))
import probe
forge = (args.forge_dir or probe.CACHE).resolve() / "forge-1.12.2-14.23.5.2859-universal.jar"
jar = args.jar.resolve()
jdk = (args.jdk or probe.JDK).resolve()
results = args.output.resolve()
results.mkdir(parents=True, exist_ok=True)
source = root / "LegacyImpacts.java"
hashes = [hashlib.sha256(p.read_bytes()).hexdigest() + "  " + p.name for p in (jar, forge, source, root / "run.py", root / "validate.py")]
print(*hashes, sep="\n", flush=True)
with tempfile.TemporaryDirectory(prefix="world-", dir=results) as tmp:
    home = Path(tmp)
    probe.prepare(home, jar, forge, jdk, source)
    probe.run_server(home, forge, jdk, results / "forge.log")
    for name in ("impacts.tsv","errors.txt"):
        shutil.copyfile(home / name, results / name)
        hashes.append(hashlib.sha256((results/name).read_bytes()).hexdigest() + "  " + name)
    (results/"SHA256SUMS").write_text("\n".join(hashes)+"\n")
from validate import validate
validate(results / "impacts.tsv")
