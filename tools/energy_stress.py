#!/usr/bin/env python3
"""Measure real IC² networks on a new, disposable, local server and test chunk lifecycle."""
import argparse
import hashlib
import json
import math
import os
from pathlib import Path
import re
import shutil
import statistics
import subprocess
import tempfile
import time
from zipfile import ZipFile, ZIP_DEFLATED

from server_test import DEPS, PROJECT, prepare, server

SOURCE = Path(__file__).resolve().parent / "stress"
AREA = "1024 1024 1055 1055"
HEIGHTS = (160, 162)


def install(home, target, java):
    cp = [home / "mods/ic2.jar", DEPS / "minecraft-merged.jar",
          DEPS / f"architectury-{target}-23.2.3.jar", DEPS / "vanilla/*"]
    if target == "fabric":
        cp.append(DEPS / "loader/*")
        entry = "FabricStress"
    else:
        libraries = Path(os.environ.get("NEOFORGE_SERVER_HOME", PROJECT / ".work/neoforge")) / "libraries"
        cp += [p for p in libraries.rglob("*.jar") if "net/minecraft/server/" not in str(p)
               and not p.name.endswith(("-fatjar.jar", "-server.jar", "-client.jar"))]
        entry = "NeoStress"
    classes = home / "stress-classes"
    subprocess.run([java.with_name("javac"), "-proc:none", "-cp", os.pathsep.join(map(str, cp)),
                    "-d", classes, SOURCE / "Stress.java", SOURCE / f"{entry}.java"], check=True)
    with ZipFile(home / "mods/ic2-stress.jar", "w", ZIP_DEFLATED) as jar:
        for path in sorted(classes.rglob("*.class")):
            jar.write(path, path.relative_to(classes).as_posix())
        if target == "fabric":
            jar.writestr("fabric.mod.json", json.dumps({
                "schemaVersion": 1, "id": "ic2_stress", "version": "1.0.0", "environment": "server",
                "entrypoints": {"main": ["ic2stress.FabricStress"]}, "depends": {"ic2": "*", "architectury": "*"}
            }))
        else:
            jar.writestr("META-INF/neoforge.mods.toml", """modLoader="javafml"
loaderVersion="[1,)"
license="All Rights Reserved"
[[mods]]
modId="ic2_stress"
version="1.0.0"
displayName="IC2 server stress test"
[[dependencies.ic2_stress]]
modId="ic2"
type="required"
versionRange="[0,)"
ordering="AFTER"
side="SERVER"
""")
    (home / "ic2-stress.scratch").touch()


def check(game, phase):
    result = game.batch("ic2_stress_" + phase)
    marker = "IC2_STRESS_PASS " + phase + " "
    if marker not in result:
        raise RuntimeError(f"EU stress failed at {phase}\n{result}")
    msg = result.split(marker, 1)[1].splitlines()[0]
    print(phase, msg, flush=True)
    return msg


def load(game):
    game.batch("forceload add " + AREA)
    wait_loaded(game)


def wait_loaded(game, columns=(1024, 1040)):
    test = "execute " + " ".join(f"if loaded {x} 160 {z}" for x in columns for z in (1024, 1040))
    for _ in range(150):
        if "[Server] IC2_MESH_READY" in game.batch(test + " run say IC2_MESH_READY"):
            return
        time.sleep(0.1)
    raise RuntimeError("Could not load stress area")


def build(game):
    for y in HEIGHTS:
        game.batch(f"fill 1025 {y} 1024 1054 {y} 1055 ic2:insulated_copper_cable",
                   f"setblock 1055 {y} 1040 ic2:mfsu[facing=east]",
                   *(f"setblock 1024 {y} {z} ic2:cesu[facing=east]{{ic2Energy:280000}}" for z in range(1024, 1056, 2)))


def measure(game, window, ticks):
    check(game, window)
    game.advance(ticks)
    check(game, "finish")


def exercise(game, ticks):
    load(game)
    game.advance(100)
    anchor = int(check(game, "init").split("anchor=")[1])
    measure(game, "empty", ticks)
    build(game)
    game.advance(100)
    check(game, "cold")
    measure(game, "active", ticks)
    for _ in range(2):
        # Disconnect in a frozen tick before ticket removal. Asynchronous unload can no longer
        # change the saved EU total, even if the four chunks stop ticking at different times.
        check(game, "live")
        game.batch(*(f"fill 1025 {y} 1024 1025 {y} 1055 air" for y in HEIGHTS))
        game.advance(20)
        check(game, "isolated")
        game.batch("save-all flush", "forceload remove " + AREA)
        game.advance(350)
        check(game, "absent")
        load(game)
        game.advance(60)
        check(game, "reload")
        game.batch(*(f"fill 1025 {y} 1024 1025 {y} 1055 ic2:insulated_copper_cable" for y in HEIGHTS))
        game.advance(40)
        check(game, "reconnect")
        measure(game, "resumed", ticks)
    # Remove tickets under full load. Restore only the source half for a while before
    # restoring all four chunks. The probe independently checks each source on every tick.
    check(game, "watch")
    game.batch("forceload remove " + AREA)
    game.advance(350)
    check(game, "absent")
    edge = f"{anchor} 1024 {anchor} 1055"
    game.batch("forceload add " + edge)
    wait_loaded(game, (anchor,))
    game.advance(60)
    check(game, "edge")
    load(game)
    if anchor < 1024:
        game.batch("forceload remove " + edge)
    game.advance(60)
    check(game, "recover")
    game.batch(*(f"fill 1024 {y} 1024 1055 {y} 1055 air" for y in HEIGHTS))
    game.advance(80)
    check(game, "removed")
    measure(game, "cleared", ticks)


def report(file, ticks):
    groups = {}
    for row in file.read_text().splitlines():
        name, tick, ns = row.split("\t")
        groups.setdefault(name, []).append(int(ns) / 1_000_000)
    expected = {"empty": ticks, "active": ticks, "resumed": ticks * 2, "cleared": ticks}
    if {name: len(seq) for name, seq in groups.items()} != expected:
        raise RuntimeError("Unexpected timing samples")
    for name, values in groups.items():
        values.sort()
        print(f"{name:9} n={len(values)} mean={statistics.mean(values):.4f} ms "
              f"median={statistics.median(values):.4f} ms p95={values[math.ceil(len(values) * .95) - 1]:.4f} ms")


def run(target, java, logs, ticks):
    with tempfile.TemporaryDirectory(prefix=target + "-", dir=logs) as scratch:
        home = Path(scratch)
        command = prepare(home, target, java)
        print(target, "IC2 SHA-256", hashlib.sha256((home / "mods/ic2.jar").read_bytes()).hexdigest(), flush=True)
        install(home, target, java)
        with server(home, command, logs / f"{target}.log") as game:
            exercise(game, ticks)
        samples = logs / f"{target}.tsv"
        shutil.copyfile(home / "timings.tsv", samples)
        report(samples, ticks)
        print(f"PASS {target} 1,954 EU nodes, three unload/reload cycles, debit and delivery verified", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("target", nargs="?", choices=("fabric", "neoforge", "both"), default="both")
    parser.add_argument("--ticks", type=int, default=300, help="Measured ticks per interval, 40..600")
    parser.add_argument("--accept-eula", action="store_true",
                        help="Agree to https://aka.ms/MinecraftEULA for these temporary test servers")
    args = parser.parse_args()
    if not args.accept_eula:
        parser.error("Read https://aka.ms/MinecraftEULA and pass --accept-eula only if you agree.")
    if not 40 <= args.ticks <= 600:
        parser.error("--ticks must be in 40..600 to keep the CESUs charged")
    if not os.environ.get("JAVA_HOME"):
        parser.error("Set JAVA_HOME to JDK 25")
    java = Path(os.environ["JAVA_HOME"]).resolve() / "bin/java"
    version = subprocess.run([java, "-version"], capture_output=True, text=True, check=True)
    if not re.search(r'version "25[."]', version.stderr + version.stdout):
        parser.error(f"Expected JDK 25 at {java}")
    reports = PROJECT / "build/reports"
    reports.mkdir(parents=True, exist_ok=True)
    logs = Path(tempfile.mkdtemp(prefix="energy-stress-", dir=reports))
    for target in (("fabric", "neoforge") if args.target == "both" else [args.target]):
        run(target, java, logs, args.ticks)


if __name__ == "__main__":
    main()
