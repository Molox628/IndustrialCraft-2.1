"""Create an old 26.4 world in a temporary profile and reopen it twice with the current build."""
import argparse
import os
from pathlib import Path
import shutil
import tempfile

from equipment_test import require
import server_test


WALL = "ic2:wall[color=red,surface=4]"
CABLE = "ic2:insulated_copper_cable[color=green]"
SHELL = "{ic2Foam:2,ic2FoamColor:12,ic2Surface:1}"
TOOL = "ic2:obscurator[custom_data={ic2Charge:5000,ic2Surface:4}]"
FACES = ('{ic2Faces:{north:{state:"minecraft:bricks",side:"up",colors:[-1]},'
         'east:{state:"minecraft:oak_log",side:"south",colors:[-1]}}}')
PRINTED = "ic2:printed_wall[color=blue,surface=4]" + FACES
LEGACY = [f"{i} 211 8 ic2:wall[color=cyan,surface={i}]" for i in range(1, 13)]


def check_old(game, marker):
    legacy = " ".join("if block " + spec for spec in LEGACY)
    require(game, marker, "data get block 3 210 6", "data get block 5 210 6",
            f"execute {legacy} if block 3 210 6 {WALL} if block 5 210 6 {CABLE}{SHELL} "
            f"if block 7 210 6 ic2:wall[color=yellow,surface=0] if items block 4 210 6 container.0 {TOOL} run say {marker}")
    plain = game.batch("data get block 3 210 6", "data get block 7 210 6")
    if plain.lower().count("not a block entity") != 2:
        raise AssertionError("Ordinary wall acquired a block entity\n" + plain)


def exercise(target, java, logs, previous):
    # Keep immutable copies of both builds while the same test world starts three times.
    with tempfile.TemporaryDirectory(dir=logs) as temp:
        home = Path(temp)
        command = server_test.prepare(home, target, java)
        installed = home / "mods/ic2.jar"
        active = home / "current.jar"
        installed.rename(active)
        shutil.copyfile(previous / f"ic2-26.4-{target}.jar", installed)
        with server_test.server(home, command, logs / f"{target}-before.log") as game:
            game.batch(f"setblock 3 210 6 {WALL}", f"setblock 5 210 6 {CABLE}{SHELL}",
                       "setblock 7 210 6 ic2:wall[color=yellow,surface=0]",
                       *("setblock " + spec for spec in LEGACY),
                       "setblock 4 210 6 chest", f"item replace block 4 210 6 container.0 with {TOOL}")
            check_old(game, "IC2_BEFORE")
            game.batch("save-all flush")

        active.replace(installed)
        with server_test.server(home, command, logs / f"{target}-after.log") as game:
            check_old(game, "IC2_AFTER")
            require(game, "IC2_PRINT", f"setblock 8 210 6 {PRINTED}",
                    f"data merge block 5 210 6 {FACES}", "data get block 8 210 6", "data get block 5 210 6",
                    f"execute if block 8 210 6 {PRINTED} if block 3 210 6 {WALL} "
                    f"if block 5 210 6 {CABLE}{FACES} run say IC2_PRINT")
            game.batch("save-all flush")

        with server_test.server(home, command, logs / f"{target}-reload.log") as game:
            check_old(game, "IC2_OLD_RELOAD")
            require(game, "IC2_RELOAD", f"execute if block 3 210 6 {WALL} "
                    f"if block 5 210 6 {CABLE}{FACES} if block 8 210 6 {PRINTED} run say IC2_RELOAD")
            dropped = '@e[type=item,x=8,y=210,z=6,distance=..2]'
            first = dropped[:-1] + ',limit=1]'
            require(game, "IC2_DROP", "setblock 8 210 6 air destroy", "setblock 8 210 6 air destroy",
                    "scoreboard objectives add ic2_drop dummy",
                    f"execute store result score #items ic2_drop if entity {dropped}",
                    f"execute as {dropped} run data get entity @s Item",
                    f"execute if score #items ic2_drop matches 1 if data entity {first} "
                    'Item{id:"ic2:wall",count:1,components:{"minecraft:block_state":{color:"blue"}}} '
                    f'unless data entity {first} Item.components."minecraft:block_state".surface '
                    f'unless data entity {first} Item.components."minecraft:block_entity_data" run say IC2_DROP')
    print(f"PASS {target} 12 legacy materials, plain wall, cable, tool, two faces, reload and single drop", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", nargs="?", choices=("fabric", "neoforge", "both"), default="both")
    parser.add_argument("--previous", type=Path, required=True, help="Directory containing trusted 26.4.9 JARs")
    parser.add_argument("--accept-eula", action="store_true", required=True,
                        help="Accept https://aka.ms/MinecraftEULA for these temporary test servers")
    options = parser.parse_args()
    if not os.environ.get("JAVA_HOME"):
        parser.error("Set JAVA_HOME to JDK 25")
    java = Path(os.environ["JAVA_HOME"]).resolve() / "bin/java"
    reports = server_test.PROJECT / "build/reports"
    reports.mkdir(parents=True, exist_ok=True)
    logs = Path(tempfile.mkdtemp(prefix="obscurator-upgrade-", dir=reports))
    for target in (("fabric", "neoforge") if options.target == "both" else (options.target,)):
        exercise(target, java, logs, options.previous.resolve())


if __name__ == "__main__":
    main()
