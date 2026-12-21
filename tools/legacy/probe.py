#!/usr/bin/env python3
"""Export the numbered IC2 crafting registry from a disposable Forge 1.12.2 server."""
import argparse
from collections import Counter
import csv
import hashlib
import json
import math
import os
from pathlib import Path
import shutil
import socket
import subprocess
import sys
import tempfile
import time
from zipfile import ZipFile

TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from private_reference import CRAFTING, available

ORIGINAL = Path(os.environ["IC2_ORIGINAL_JAR"]).resolve() if os.environ.get("IC2_ORIGINAL_JAR") else None
CACHE = Path(os.environ.get("IC2_FORGE_DIR", ORIGINAL.parent if ORIGINAL else ROOT / ".work/forge-1.12.2"))
JDK = ROOT.parent / "ic2_1.12.2/.work/jdk8"
WORK = ROOT / ".work/legacy-probe"
ENV = {k: v for k, v in os.environ.items()
       if k not in ("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "CLASSPATH")}


def prepare(game, jar, forge, jdk, source="CraftingProbe.java"):
    mods, classes = game / "mods", game / "classes"
    mods.mkdir()
    classes.mkdir()
    shutil.copyfile(jar, mods / "industrialcraft-2.jar")
    subprocess.run([jdk / "bin/javac", "-encoding", "UTF-8", "-proc:none", "-cp", forge,
                    "-d", classes, TOOLS / source], env=ENV, cwd=game, check=True)
    with ZipFile(mods / "ic2-crafting-probe.jar", "w") as probe:
        for path in classes.rglob("*.class"):
            probe.write(path, path.relative_to(classes))
    shutil.copyfile(TOOLS / "creative-en.tsv", game / "creative.tsv")
    (game / "crafting.scratch").touch()
    (game / "eula.txt").write_text("eula=true\n")
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = sock.getsockname()[1]
    (game / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={port}\n"
        "level-type=FLAT\ngenerate-structures=false\nview-distance=3\n"
        "online-mode=false\nwhite-list=true\nspawn-protection=0\nlevel-seed=42\n"
    )


def run_server(game, forge, jdk, log):
    args = [jdk / "bin/java", "-Xmx960m", "-Dlog4j2.formatMsgNoLookups=true",
            "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=1",
            "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=1",
            "-Dfml.disableVersionCheck=true", "-Dfml.queryResult=confirm",
            "-jar", forge, "nogui"]
    marker = game / "crafting.pass"
    with log.open("wb") as stream, subprocess.Popen(
            args, cwd=game, env=ENV, stdin=subprocess.PIPE,
            stdout=stream, stderr=subprocess.STDOUT) as process:
        try:
            deadline = time.monotonic() + 150
            while process.poll() is None and not marker.exists() and time.monotonic() < deadline:
                time.sleep(.2)
        finally:
            if process.poll() is None:
                try:
                    process.communicate(input=b"stop\n", timeout=25)
                except subprocess.TimeoutExpired:
                    process.kill()
                    process.wait()
        if process.returncode or not marker.exists():
            raise SystemExit(f"Forge probe failed, exit code {process.returncode}. See {log}")


def validate(path):
    with path.open(encoding="utf-8", newline="") as file:
        rows = list(csv.DictReader(file, delimiter="\t", quoting=csv.QUOTE_NONE))
    if [row["id"] for row in rows] != [f"ic2:{n}" for n in range(435)]:
        raise SystemExit("Unexpected crafting registry, expected ic2:0 through ic2:434")
    for row in rows:
        if None in row or any(value is None for value in row.values()):
            raise SystemExit("Malformed row " + row["id"])
        slots = json.loads(row["inputs"])
        width, height = int(row["width"]), int(row["height"])
        if not isinstance(slots, list) or width and width * height != len(slots):
            raise SystemExit("Invalid grid for " + row["id"])
    print("Classes", dict(Counter(row["recipeClass"] for row in rows)))
    print("Recipes", len(rows), "with static outputs", sum(row["output"] != "empty" for row in rows))


def reports(base):
    return {k:base if not k else base.with_name(f"{base.stem}-{k}.tsv")
            for k in ("","dynamic","fuels","prices","patterns","uu-rules","uu-input")}


def reference_reports(base):
    # The live probe exports a single directory. Only a subset of its
    # measurements is distributed with this project.
    if base.resolve() not in (CRAFTING, TOOLS / "crafting.tsv"):
        return reports(base)
    result = reports(TOOLS / "crafting.tsv")
    captures = reports(CRAFTING)
    for key in ("", "patterns", "uu-rules", "uu-input"):
        result[key] = captures[key]
    return result


def rows(path):
    with path.open(encoding="utf-8", newline="") as source:
        return list(csv.DictReader(source, delimiter="\t", quoting=csv.QUOTE_NONE))


def check_graph(reference, actual):
    # Forge can resolve equal-depth edges in different orders. Compare the computed
    # costs with the same tolerance as ExperimentalUuTest (and require matching infinities).
    def pairs(key):
        left, right = rows(reference[key]), rows(actual[key])
        if len(left) != len(right):
            raise SystemExit(f"Row count mismatch in {key}: {len(left)} vs {len(right)}")
        return zip(left, right)
    prices = {}
    for before, after in pairs("prices"):
        key, value = after["pattern"], float(after["value"])
        if key in prices or key != before["pattern"] or not math.isclose(
                value, float(before["value"]), rel_tol=1e-10, abs_tol=1e-8):
            raise SystemExit(f"Unexpected price {before} -> {after}")
        prices[key] = value
    print("PASS", len(prices), "UU costs including unreachable patterns")
    if not reference["patterns"].is_file():
        return
    tied = []
    def address(item):
        name, rest = item.rsplit("@", 1)
        return name, int(rest.split("*", 1)[0])
    for before, after in pairs("patterns"):
        if (before["index"], before["stack"]) != (after["index"], after["stack"]):
            raise SystemExit(f"Pattern input changed {before} -> {after}")
        first, second = before["pattern"], after["pattern"]
        if first != second:
            if first not in prices or second not in prices:
                raise SystemExit(f"Pattern lost or invented {before} -> {after}")
            name, centre = address(after["stack"])
            old_id, old_meta = address(first)
            new_id, new_meta = address(second)
            if old_id != name or new_id != name or abs(centre-old_meta) != abs(centre-new_meta):
                raise SystemExit(f"Pattern mismatch {before} -> {after}")
            tied.append(after["index"])
        if second != "empty" and (second not in prices or float(after["value"]) != prices[second]):
            raise SystemExit(f"Pattern and graph disagree {after}")
    print("PASS scanner samples. Equidistant metadata selected differently:", ", ".join(tied) or "none")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", nargs="?", type=Path, default=ORIGINAL, help="IC2 2.8.222 production JAR (or IC2_ORIGINAL_JAR)")
    parser.add_argument("--accept-eula", action="store_true", required=True,
                        help="accept https://www.minecraft.net/eula for this temporary server")
    parser.add_argument("--forge-dir", type=Path, default=CACHE)
    parser.add_argument("--jdk", type=Path, default=JDK if JDK.is_dir() else Path(os.environ.get("JAVA_HOME", "")))
    parser.add_argument("--output", type=Path, default=WORK / "crafting.tsv")
    parser.add_argument("--check", type=Path, help="compare crafting, fuel and UU reports with the reference tables")
    args = parser.parse_args()
    if args.jar is None:
        parser.error("Pass the original JAR or set IC2_ORIGINAL_JAR")
    cache, jdk = args.forge_dir.resolve(), args.jdk.resolve()
    forge = cache / "forge-1.12.2-14.23.5.2859-universal.jar"
    for path in (args.jar, jdk / "bin/java", jdk / "bin/javac", forge,
                 cache / "minecraft_server.1.12.2.jar", cache / "libraries"):
        if not path.exists():
            parser.error(f"Missing {path}")
    version = subprocess.check_output([jdk / "bin/javac", "-version"], env=ENV, stderr=subprocess.STDOUT)
    if not version.startswith(b"javac 1.8."):
        parser.error("Provide JDK 8 via --jdk")
    outputs = reports(args.output)
    if args.check:
        references = reference_reports(args.check)
        if {p.resolve() for p in references.values()} & {p.resolve() for p in outputs.values()}:
            parser.error("Use different reference and output paths")
        if references[""] == CRAFTING:
            available(*(references[key] for key in ("", "patterns", "uu-rules", "uu-input")))
        for key in ("", "dynamic"):
            if references[key] != CRAFTING and not references[key].is_file():
                parser.error(f"Missing reference {references[key]}")
    WORK.mkdir(exist_ok=True, parents=True)
    with tempfile.TemporaryDirectory(prefix="game-", dir=WORK) as folder:
        game = Path(folder)
        log = WORK / (game.name + ".log")
        print("Testing", args.jar, "SHA-256", hashlib.sha256(args.jar.read_bytes()).hexdigest(), flush=True)
        prepare(game, args.jar, forge, jdk)
        run_server(game, forge, jdk, log)
        report = game / "crafting.tsv"
        validate(report)
        args.output.parent.mkdir(exist_ok=True, parents=True)
        for name, path in outputs.items():
            shutil.copyfile(game / ((name or "crafting") + ".tsv"), path)
        print("Exported", *outputs.values())
    if args.check:
        for key in ("","dynamic","fuels","uu-rules","uu-input"):
            reference, actual = references[key], outputs[key]
            if reference.is_file():
                if reference.read_bytes() != actual.read_bytes():
                    raise SystemExit(f"Different reports. Compare {reference} and {actual}")
                print("PASS identical", reference.name)
        if references["prices"].is_file():
            check_graph(references, outputs)


if __name__ == "__main__":
    main()
