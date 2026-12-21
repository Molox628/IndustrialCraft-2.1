#!/usr/bin/env python3
"""Check fractional EU accounting across a real dedicated-server save and restart."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time

from equipment_test import require
from server_test import PROJECT, prepare, server


SOURCES = {2: ("generator", 32), 5: ("batbox[facing=east]", 32), 8: ("cesu[facing=east]", 128)}


def native(game):
    for phase in range(5):
        if phase:
            game.advance(1)
        output = game.batch(f"ic2_check_eu_{phase}")
        if f"IC2_EU_PASS_{phase}" not in output:
            raise RuntimeError(f"EU network probe failed at phase {phase}\n{output}")
    print("PASS EU add-on ports, partial rejection, overload hooks, statistics, stale registrations and replacement",
          flush=True)


def verify_lines(game, restored):
    for z, (name, packet) in SOURCES.items():
        block = name.split("[")[0]
        residue = 10 if restored else 808
        expected = (5 * packet - 1) if restored else 4 * packet
        marker = f"EU_{block}_{'RESTORED' if restored else 'START'}"
        require(game, marker, f"data get block 3 303 {z}", f"data get block 5 303 {z}",
                f"execute if block 3 303 {z} ic2:{block}{{ic2Energy:0,ic2LossMilli:{residue}}}"
                f" if block 5 303 {z} ic2:cesu{{ic2Energy:{expected}}} run say {marker}")


def verify(target, java, logs):
    with tempfile.TemporaryDirectory(prefix=target + "-", dir=logs) as temporary:
        home = Path(temporary)
        command = prepare(home, target, java)
        (home / "config").mkdir(exist_ok=True)
        (home / "config/IC2.ini").write_text(
            "[misc]\nroundEnetLoss = false\n[balance / energy / generator]\ngenerator = 0.1\n")
        with server(home, command, logs / f"{target}-first.log") as game:
            for z, (name, packet) in SOURCES.items():
                game.batch(f"setblock 3 303 {z} ic2:{name}{{ic2Energy:{packet*4},ic2Delay:0}}",
                           f"setblock 4 303 {z} ic2:insulated_copper_cable",
                           f"setblock 5 303 {z} ic2:cesu[facing=east]{{ic2Delay:0}}")
            # With 0.1x production this generator supplies exactly 1 EU/t for 100 ticks.
            game.batch("setblock 3 303 11 ic2:generator{ic2Fuel:100,ic2Delay:0}",
                       "setblock 4 303 11 ic2:insulated_copper_cable",
                       "setblock 5 303 11 ic2:cesu[facing=east]{ic2Delay:0}",
                       "setblock 8 303 11 ic2:generator{ic2Energy:1,ic2Delay:0}",
                       "fill 9 303 11 13 303 11 ic2:insulated_copper_cable",
                       "setblock 14 303 11 ic2:cesu[facing=east]{ic2Delay:0}")
            game.sprint(120)
            verify_lines(game, False)
            require(game, "EU_SMALL", "data get block 3 303 11", "data get block 5 303 11",
                    "execute if block 3 303 11 ic2:generator{ic2Energy:0,ic2Fuel:0,ic2LossMilli:200}"
                    " if block 5 303 11 ic2:cesu{ic2Energy:80}"
                    " if block 8 303 11 ic2:generator{ic2Energy:1} unless data block 8 303 11 ic2LossMilli"
                    " if block 14 303 11 ic2:cesu{ic2Energy:0} run say EU_SMALL")
        with server(home, command, logs / f"{target}-reload.log") as game:
            verify_lines(game, False)
            for z, (_, packet) in SOURCES.items():
                game.batch(f"data merge block 3 303 {z} {{ic2Energy:{packet}}}")
            game.sprint(12)
            verify_lines(game, True)
            # Restore the same position with a new producer. No losses are inherited.
            game.batch("setblock 3 303 11 minecraft:air",
                       "setblock 3 303 11 ic2:generator{ic2Energy:32,ic2Delay:0}")
            game.sprint(8)
            require(game, "EU_FRESH", "data get block 3 303 11", "data get block 5 303 11",
                    "execute if block 3 303 11 ic2:generator{ic2Energy:0,ic2LossMilli:202}"
                    " if block 5 303 11 ic2:cesu{ic2Energy:112} run say EU_FRESH")
        print(f"PASS {target} fractional loss, 1 EU packets, unreachable demand, save, restart and replacement", flush=True)


def verify_range(target, java, logs):
    from fluids import build_probe
    with tempfile.TemporaryDirectory(prefix="range-" + target + "-", dir=logs) as temporary:
        home = Path(temporary)
        command = prepare(home, target, java)
        build_probe.install(home, target, java)
        with server(home, command, logs / f"{target}-range.log") as game:
            game.batch("forceload add 1024 1024")
            for _ in range(120):
                if "[Server] EU_ANCHOR" in game.batch("execute if loaded 1024 303 1024 run say EU_ANCHOR"):
                    break
                time.sleep(0.1)
            else:
                raise RuntimeError("Remote test chunk was not loaded")
            for phase, ticks in enumerate((50, 12, 48, 48, 24, 48, 300, 100, 20)):
                game.sprint(ticks)
                output = game.batch(f"ic2_eu_range_{phase}")
                if f"IC2_RANGE_PASS_{phase}" not in output:
                    raise RuntimeError(f"EU simulation boundary check failed at phase {phase}\n{output}")
        print(f"PASS {target} inactive edge, resume, unload, stale handles and fresh registration", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("target", nargs="?", choices=("fabric", "neoforge", "both"), default="both")
    parser.add_argument("--accept-eula", action="store_true",
                        help="Agree to https://aka.ms/MinecraftEULA for the temporary test servers")
    parser.add_argument("--range-only", action="store_true", help="Test only simulation and unload boundaries")
    options = parser.parse_args()
    if not options.accept_eula:
        parser.error("Read https://aka.ms/MinecraftEULA and pass --accept-eula only if you agree.")
    if not os.environ.get("JAVA_HOME"):
        parser.error("Set JAVA_HOME to JDK 25")
    java = Path(os.environ["JAVA_HOME"]).resolve() / "bin/java"
    version = subprocess.run([java, "-version"], capture_output=True, text=True, check=True)
    if not re.search(r'version "25[."]', version.stderr + version.stdout):
        parser.error(f"Expected JDK 25 at {java}")
    reports = PROJECT / "build/reports"
    reports.mkdir(parents=True, exist_ok=True)
    logs = Path(tempfile.mkdtemp(prefix="energy-", dir=reports))
    for target in (("fabric", "neoforge") if options.target == "both" else [options.target]):
        if not options.range_only:
            verify(target, java, logs)
        verify_range(target, java, logs)


if __name__ == "__main__":
    main()
