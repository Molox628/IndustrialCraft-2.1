#!/usr/bin/env python3
"""Run the built IC2 jars on local Minecraft 26.4 dedicated servers with JDK 25."""
import argparse
import csv
import os
import re
import shutil
import subprocess
import tempfile
import time
from contextlib import contextmanager
from dataclasses import dataclass
from pathlib import Path

import extra_machines
import equipment_test
import industrial_test
import workbench_test
import generation_test
import injector_test
import device_ui_test
import commerce_test
import matter_test
import scanner_test
import recycler_test
import recipe_policy_test
import mining_test
import crops_test
import automation_test
import device_test
import special_test
import paint_test
import legacydevices_test
import progression_test
import boats_test
import dynamite_test
import integrity_test
import fuel_test
import wrench_test
import rotor_test
import storage_test
import canner_test
import fluids_test
from fluids import build_probe
import production_trace
import blast_test
import criticality_test
import construction_test
import luminator_test
import processing_test
import advanced_test
import transport_gui_test

PROJECT = Path(__file__).resolve().parents[1]
DEPS = PROJECT / ".work/deps"
REFERENCE = PROJECT / "reference"
if not REFERENCE.is_dir():
    REFERENCE = PROJECT.parent / "ic2_1.12.2/tools/reference"
NEOFORGE = "26.4.0.34-beta"
PROPERTIES = """server-ip=127.0.0.1
server-port=0
pause-when-empty-seconds=-1
white-list=true
enforce-whitelist=true
view-distance=3
simulation-distance=3
level-type=minecraft:flat
generator-settings={"layers":[{"block":"minecraft:stone","height":2}],"biome":"minecraft:plains"}
generate-structures=false
level-seed=174
"""


def prepare(home, target, java):
    mods = home / "mods"
    mods.mkdir()
    # Servers import before opening a world. Never put the legacy JAR on the mod classpath.
    original = os.getenv("IC2_ORIGINAL_JAR")
    if original:
        dest = home / "ic2/import"
        dest.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(original, dest / "industrialcraft-2-2.8.222-ex112.jar")
    elif not (home / "ic2/server-2.8.222.zip").is_file():
        raise ValueError("Set IC2_ORIGINAL_JAR for a new disposable server profile")
    shutil.copyfile(PROJECT / "build/libs" / f"ic2-26.4-{target}.jar", mods / "ic2.jar")
    command = [str(java), "-Xmx2G", "-XX:ActiveProcessorCount=4", "-Duser.language=en",
               "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=1",
               "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=1"]
    shutil.copy(DEPS / f"architectury-{target}-23.2.3.jar", mods)
    if target == "neoforge":
        install = Path(os.environ.get("NEOFORGE_SERVER_HOME", PROJECT / ".work/neoforge")).resolve()
        (home / "libraries").symlink_to(install / "libraries", target_is_directory=True)
        command.append(f"@libraries/net/neoforged/neoforge/{NEOFORGE}/unix_args.txt")
    else:
        shutil.copy(DEPS / "fabric-api-0.169.4+26.4.jar", mods)
        vanilla = DEPS / "vanilla"
        loader = DEPS / "loader"
        classpath = os.pathsep.join(str(p) for p in (vanilla / "*", loader / "*"))
        command += ["-cp", classpath, "net.fabricmc.loader.impl.launch.knot.KnotServer"]
    (home / "server.properties").write_text(PROPERTIES)
    (home / "eula.txt").write_text("eula=true\n")
    return command + ["--nogui"]


class Console:
    def __init__(self, process, reader):
        self.process = process
        self.reader = reader
        self.sequence = 0

    def send(self, command):
        self.process.stdin.write(command + "\n")
        self.process.stdin.flush()

    def until(self, text, timeout=30):
        deadline = time.monotonic() + timeout
        output = ""
        while time.monotonic() < deadline:
            output += self.reader.read()
            if text in output:
                return output
            if self.process.poll() is not None:
                raise RuntimeError(f"Server exited with {self.process.returncode} while waiting for {text!r}")
            time.sleep(0.05)
        raise RuntimeError(f"Timed out waiting for {text!r}")

    def batch(self, *commands):
        self.sequence += 1
        marker = f"IC2_SYNC_{self.sequence}_END"
        for cmd in commands:
            self.send(cmd)
        self.send("say " + marker)
        return self.until("[Server] " + marker)

    def sprint(self, ticks):
        self.send(f"tick sprint {ticks}")
        self.until("Sprint completed")
        if "The game is frozen" not in self.batch("tick query"):
            raise RuntimeError("Server did not return to a frozen tick after sprint")

    def advance(self, ticks):
        """Advance a frozen world by an exact number of simulation ticks."""
        if ticks < 1:
            raise ValueError("Expected at least one tick")
        start = transport_gui_test.game_time(self)
        target = start + ticks
        # 26.4 may run the first unfrozen tick before counting the sprint budget.
        if ticks > 1:
            self.sprint(ticks - 1)
        end = transport_gui_test.game_time(self)
        if end == target - 1:
            self.batch("tick step 1")
            deadline = time.monotonic() + 5
            while end < target and time.monotonic() < deadline:
                end = transport_gui_test.game_time(self)
        if end != target:
            raise RuntimeError(f"Expected {ticks} simulation ticks, observed {start} → {end}")


@contextmanager
def server(home, command, log, from_forge=False, before_ready=None):
    print(f"Server log: {log}", flush=True)
    with log.open("w") as writer, log.open(encoding="utf-8", errors="replace") as reader:
        proc = subprocess.Popen(command, cwd=home, stdin=subprocess.PIPE, stdout=writer,
                                stderr=subprocess.STDOUT, text=True)
        console = Console(proc, reader)
        try:
            if before_ready is not None:
                before_ready(console)
            startup = console.until("Done (", 150)
            # NeoForge combines packs. A Forge save refers to both obsolete pack names.
            legacy_packs = from_forge and "Missing data pack mod:forge" in startup
            for line in startup.splitlines():
                if (("Missing data pack mod:ic2" in line and not legacy_packs) or "Missing metadata in pack mod:ic2" in line
                        or "/ERROR" in line and "ic2" in line.lower()):
                    raise RuntimeError(f"IC2 data pack failed to load\n{line}")
            console.send("forceload add 8 8")
            for _ in range(100):
                if "[Server] IC2_READY" in console.batch("execute if loaded 8 65 8 run say IC2_READY"):
                    break
                time.sleep(0.1)
            else:
                raise RuntimeError("Test chunk did not load")
            if "The game is frozen" not in console.batch("tick freeze", "tick query"):
                raise RuntimeError("Failed to freeze simulation")
            loot = console.batch("loot spawn 2 70 2 loot ic2:blocks/generator",
                                 "execute positioned 2 70 2 if entity @e[type=item,distance=..2,"
                                 'nbt={Item:{id:"ic2:generator"}}] run say IC2_LOOT_OK')
            if "[Server] IC2_LOOT_OK" not in loot:
                raise RuntimeError(f"Generator loot table failed\n{loot}")
            yield console
            console.send("save-all flush")
            console.until("Saved the game", 60)
        finally:
            if proc.poll() is None:
                try:
                    console.send("stop")
                    proc.wait(timeout=45)
                except (BrokenPipeError, subprocess.TimeoutExpired):
                    proc.kill()
                    proc.wait()
            proc.stdin.close()
        if proc.returncode:
            raise RuntimeError(f"Server exited with {proc.returncode}")


@dataclass(frozen=True)
class Line:
    z: int
    name: str
    ingredient: str
    product: str
    cost: int
    duration: int

    def pos(self, x):
        return f"{x} 65 {self.z}"

    def build(self, game):
        for x, block in enumerate(("generator", "batbox[facing=east]", self.name), 5):
            game.send(f"setblock {self.pos(x)} ic2:{block}")
        game.send(f"item replace block {self.pos(5)} container.0 with minecraft:coal 1")

    def feed(self, game):
        game.send(f"item replace block {self.pos(7)} container.0 with minecraft:{self.ingredient} 1")
        if self.name == "canner":
            game.send(f"item replace block {self.pos(7)} container.2 with ic2:tin_can 2")

    def check(self, game, batches):
        # All reads are made while frozen. Minecraft checks the real persisted item stacks.
        machine = self.pos(7)
        condition = f"execute unless items block {self.pos(5)} container.0 *"
        if batches:
            condition += f" unless items block {machine} container.0 *"
            condition += f' if data block {machine} Items[{{Slot:1b,id:"ic2:{self.product}",count:{2*batches}}}]'
            if self.name == "canner":
                condition += f" unless items block {machine} container.2 *"
        else:
            condition += f' if data block {machine} Items[{{Slot:0b,id:"minecraft:{self.ingredient}",count:1}}]'
            condition += f" unless items block {machine} container.1 *"
            if self.name == "canner":
                condition += f' if data block {machine} Items[{{Slot:2b,id:"ic2:tin_can",count:2}}]'
        output = game.batch(*(f"data get block {self.pos(x)}" for x in (5, 6, 7)),
                            condition + " run say IC2_INVENTORY_OK")
        if "[Server] IC2_INVENTORY_OK" not in output:
            raise RuntimeError(f"{self.name} incorrect inventory after {batches} batches\n{output}")
        states = []
        for x in (5, 6, 7):
            prefix = f"{x}, 65, {self.z} has the following block data: "
            data = next((line.split(prefix, 1)[1] for line in output.splitlines() if prefix in line), "")
            states.append({k: int(v) for k, v in re.findall(r'"?ic2(Energy|Fuel|Progress)"?:\s*(-?\d+)', data)})
        generator, battery, processor = states
        try:
            energy = sum(s["Energy"] for s in states)
            fuel = generator["Fuel"]
            progress = processor["Progress"]
        except KeyError as err:
            raise RuntimeError(f"{self.name} missing ic2{err.args[0]} in block data\n{output}") from err
        if batches == 0 and self.name == "macerator":
            # Commands and level loading can add ticks. The generator burns one fuel unit per tick.
            tick = 400 - fuel
            reference = REFERENCE / "generator-macerator.tsv"
            with reference.open(encoding="utf-8") as stream:
                rows = list(csv.reader(stream, delimiter="\t"))
            actual = [tick, fuel, generator["Energy"], battery["Energy"], processor["Energy"], progress, 1, 0]
            if not 1 <= tick <= 440 or list(map(int, rows[tick])) != actual:
                raise RuntimeError(f"Original IC2 line differs at tick {tick}, measured {actual}")
        if batches == 0:
            if not (0 < progress < self.duration and 0 < fuel < 400):
                raise RuntimeError(f"{self.name} expected unfinished work, got {states}")
        elif progress or fuel or battery["Energy"] <= 0:
            raise RuntimeError(f"{self.name} expected finished work and charged BatBox, got {states}")
        # One coal supplies 400 ticks at 10 EU. Include both the unburned fuel and work already paid for.
        total = energy + fuel * 10 + (batches * self.duration + progress) * self.cost
        if total != 4000 or any(s["Energy"] < 0 for s in states):
            raise RuntimeError(f"{self.name} energy balance {total} EU instead of 4000 EU, got {states}")
        print(f"{self.name} batches={batches} progress={progress} fuel={fuel} stored={energy} EU", flush=True)
        return progress


def check_direction_and_hoppers(game):
    output = game.batch(
        *(f"data get block {pos}" for pos in ("11 65 5", "12 65 5", "13 65 5", "13 66 5", "13 64 5")),
        "execute if block 11 65 5 ic2:generator{ic2Energy:4000} if block 12 65 5 ic2:batbox{ic2Energy:0} "
        "if block 13 65 5 ic2:macerator[lit=false]{ic2Energy:0,ic2Progress:0} "
        "if items block 13 65 5 container.0 minecraft:raw_copper unless items block 13 64 5 container.0 * "
        "run say IC2_WRONG_FACE")
    if "[Server] IC2_WRONG_FACE" not in output:
        raise RuntimeError(f"Incorrect input side or hopper insertion\n{output}")
    game.send("setblock 12 65 5 ic2:batbox[facing=east]")
    game.sprint(50)
    if "[Server] IC2_RUNNING" not in game.batch(
            "execute if block 13 65 5 ic2:macerator[lit=true] run say IC2_RUNNING"):
        raise RuntimeError("Macerator did not activate after changing the output face")
    game.sprint(300)
    output = game.batch(
        *(f"data get block {pos}" for pos in ("11 65 5", "12 65 5", "13 65 5", "13 66 5", "13 64 5")),
        "execute if block 12 65 5 ic2:batbox{ic2Energy:2200} "
        "if block 13 65 5 ic2:macerator[lit=false]{ic2Energy:1200} "
        "unless items block 13 65 5 container.0 * unless items block 13 65 5 container.1 * "
        'if data block 13 64 5 Items[{Slot:0b,id:"ic2:crushed_copper",count:2}] run say IC2_HOPPER_OK')
    if "[Server] IC2_HOPPER_OK" not in output:
        raise RuntimeError(f"Unexpected output or energy after hopper extraction\n{output}")
    print("PASS BatBox output face, lit states, top and bottom hoppers", flush=True)


def previous(home, target, java, baseline):
    source = "forge" if target == "neoforge" else "fabric"
    if source == "fabric":
        cmd = prepare(home, source, java)
    else:
        install = Path(os.environ["FORGE_SERVER_HOME"]).resolve()
        (home / "mods").mkdir()
        (home / "libraries").symlink_to(install / "libraries", target_is_directory=True)
        shutil.copy(install / "forge-26.4-67.0.8-shim.jar", home)
        cmd = [str(java), "-Xmx2G", "-XX:ActiveProcessorCount=4", "-Duser.language=en",
               "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=1",
               "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=1",
               "@libraries/net/minecraftforge/forge/26.4-67.0.8/unix_args.txt", "--nogui"]
        (home / "server.properties").write_text(PROPERTIES)
        (home / "eula.txt").write_text("eula=true\n")
    shutil.copyfile(baseline / f"ic2-26.4-{source}.jar", home / "mods/ic2.jar")
    return cmd


def test(target, java, logs, baseline=None):
    lines = [Line(5, "macerator", "raw_copper", "crushed_copper", 2, 300),
             Line(10, "canner", "cookie", "filled_tin_can", 4, 200)]
    with tempfile.TemporaryDirectory(prefix=target + "-", dir=logs) as temp:
        home = Path(temp)
        command = previous(home, target, java, baseline) if baseline else prepare(home, target, java)
        if not baseline: build_probe.install(home,target,java)
        with server(home, command, logs / f"{target}-start.log") as game:
            if not baseline:
                production_trace.verify(game,REFERENCE)
                blast_test.verify(game)
                criticality_test.verify(game)
                build_probe.verify(game)
            for line in lines:
                line.build(game)
                line.feed(game)
            extra_machines.setup(game)
            # Wrong output direction. A hopper loads an unpowered isolated machine.
            game.batch("setblock 11 65 5 ic2:generator", "setblock 12 65 5 ic2:batbox[facing=west]",
                       "setblock 13 65 5 ic2:macerator", "setblock 13 64 5 hopper[facing=down]",
                       "setblock 13 66 5 hopper[facing=down]",
                       "item replace block 11 65 5 container.0 with minecraft:coal 1",
                       "item replace block 13 66 5 container.0 with minecraft:raw_copper 1")
            if not baseline:
                integrity_test.before_restart(game)
                crops_test.save(game)
            game.sprint(100)
            if not baseline:
                integrity_test.still_blocked(game)
            pending = {line: line.check(game, 0) for line in lines}
        if baseline:
            updated = home / "updated"
            updated.mkdir()
            # Only the temporary save crosses the loader boundary, never its mods or configuration.
            (home / "world").rename(updated / "world")
            home = updated
            command = prepare(home, target, java)
        with server(home, command, logs / f"{target}-restart.log",
                    from_forge=baseline and target == "neoforge") as game:
            for line in lines:
                if line.check(game, 0) < pending[line]:
                    raise RuntimeError(f"{line.name} lost progress on restart")
            if baseline:
                output = game.batch("execute if block 7 65 5 ic2:macerator{ic2Version:1} "
                                    "if block 7 65 10 ic2:canner{ic2Version:1} run say IC2_UPGRADED")
                if "[Server] IC2_UPGRADED" not in output:
                    raise RuntimeError(f"Save not upgraded\n{output}")
                print(f"PASS prototype migration to {target}, both unfinished operations recovered", flush=True)
            if not baseline:
                integrity_test.resume(game)
                crops_test.restore(game)
            game.sprint(500)
            extra_machines.verify(game)
            check_direction_and_hoppers(game)
            for line in lines:
                line.check(game, 1)
                line.feed(game)
            game.sprint(400)
            for line in lines:
                line.check(game, 2)
            equipment_test.verify(game)
            industrial_test.verify(game)
            workbench_test.verify(game)
            generation_test.verify(game)
            injector_test.verify(game)
            device_ui_test.verify(game)
            commerce_test.verify(game)
            matter_test.verify(game)
            scanner_test.verify(game)
            mining_test.verify(game)
            crops_test.verify(game)
            automation_test.verify(game)
            device_test.registry(game, home)
            device_test.verify(game)
            special_test.verify(game)
            paint_test.verify(game)
            legacydevices_test.verify(game)
            import crafting_test
            crafting_test.verify(game, home)
            progression_test.verify(game)
            boats_test.verify(game)
            dynamite_test.verify(game)
            integrity_test.verify(game)
            fuel_test.verify(game)
            wrench_test.verify(game)
            rotor_test.verify(game)
            storage_test.verify(game)
            canner_test.verify(game)
            fluids_test.verify(game)
            advanced_test.verify(game)
            transport_gui_test.verify(game)
            construction_test.verify(game)
            luminator_test.verify(game)
            processing_test.verify(game)
        if baseline and target == "neoforge":
            with server(home, command, logs / f"{target}-migrated.log") as game:
                for line in lines:
                    line.check(game, 2)
    print(f"PASS {target} IC2 26.4, five processing machines, restart and second batch without refueling", flush=True)


FOCUSED = {module.__name__.removesuffix('_test'):module.verify for module in
           (integrity_test, fuel_test, progression_test, wrench_test, construction_test, luminator_test, fluids_test, advanced_test, transport_gui_test, processing_test, rotor_test, storage_test, canner_test,
            matter_test, scanner_test, legacydevices_test, mining_test, crops_test, industrial_test, workbench_test, generation_test,
            automation_test, paint_test, boats_test, dynamite_test, injector_test, device_ui_test, commerce_test)}


FOCUSED["native"]=build_probe.verify
FOCUSED["building"]=build_probe.building
FOCUSED["blast"]=blast_test.verify
FOCUSED["reactor"]=criticality_test.verify
FOCUSED["protection"]=blast_test.disabled
FOCUSED["trace"]=lambda game:production_trace.verify(game,REFERENCE)
FOCUSED["circuits"]=recipe_policy_test.circuits
FOCUSED["recipes"]=recipe_policy_test.verify
FOCUSED["ores"]=mining_test.check_configured_ores
FOCUSED["recycler"]=recycler_test.verify


def focused(target,java,logs,checks):
    with tempfile.TemporaryDirectory(prefix=target+"-focused-",dir=logs) as temp:
        home=Path(temp)
        command=prepare(home,target,java)
        if "recipes" in checks: recipe_policy_test.configure(home)
        if "ores" in checks: mining_test.configure_ores(home)
        if "recycler" in checks: recycler_test.configure(home)
        if "protection" in checks: blast_test.configure_disabled(home)
        if {"circuits","recipes","native","ores","building","trace","blast"}.intersection(checks): build_probe.install(home,target,java)
        if {"recipes","circuits"}.intersection(checks): recipe_policy_test.addon(home)
        with server(home,command,logs/f"{target}-focused.log") as game:
            for check in checks:
                if check=="recycler": recycler_test.verify(game, home)
                else: FOCUSED[check](game)


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("target", nargs="?", choices=["fabric", "neoforge", "both"], default="both")
    parser.add_argument("--accept-eula", action="store_true",
                        help="Agree to https://aka.ms/MinecraftEULA for these temporary test servers")
    parser.add_argument("--upgrade-from", type=Path, help="Directory containing the original 26.4.1 jars")
    parser.add_argument("--only",nargs="+",choices=list(FOCUSED),help="Run a subset in a new test world")
    options = parser.parse_args()
    if options.only and "protection" in options.only and {"reactor","blast"}.intersection(options.only):
        parser.error("Disabled explosions conflict with the default blast and reactor tests. Run separately.")
    if options.only and options.upgrade_from:
        parser.error("A migration always runs the complete suite")
    if not options.accept_eula:
        parser.error("Read https://aka.ms/MinecraftEULA and pass --accept-eula only if you agree.")
    if not os.environ.get("JAVA_HOME"):
        parser.error("Set JAVA_HOME to a JDK 25 installation")
    java = Path(os.environ["JAVA_HOME"]).resolve() / "bin/java"
    version = subprocess.run([java, "-version"], capture_output=True, text=True, check=True)
    if not re.search(r'version "25[."]', version.stderr + version.stdout):
        parser.error(f"Expected JDK 25 at {java}")
    reports = PROJECT / "build/reports"
    reports.mkdir(parents=True, exist_ok=True)
    logs = Path(tempfile.mkdtemp(prefix="servers-", dir=reports))
    for target in (("fabric", "neoforge") if options.target == "both" else [options.target]):
        if options.only:
            focused(target,java,logs,options.only)
        else:
            test(target, java, logs, options.upgrade_from)


if __name__ == "__main__":
    main()
