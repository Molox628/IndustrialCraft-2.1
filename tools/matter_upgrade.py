"""Load a genuine 26.4.11 stalled iridium job with the current build in the same temporary world."""
import argparse
import os
from pathlib import Path
import tempfile
from zipfile import ZipFile

from equipment_test import require
from matter_test import paid_save
import server_test


def stalled_jobs(game):
    for z in (3,6,9):
        start = 614400 if z==6 else 615424
        game.batch(f'setblock 3 132 {z} ic2:pattern_storage{{patterns:["ic2:iridium_ore"]}}',
                   f'setblock 4 132 {z} ic2:replicator{{tank:120,eu:{start},mode:1,current:"ic2:iridium_ore"}}')
    game.advance(1201)
    for z in (3,6,9):
        remaining_eu = 0 if z==6 else 1024
        require(game, "IC2_STALLED_11", f"data get block 4 132 {z}",
                f'execute if block 4 132 {z} ic2:replicator{{tank:0,eu:{remaining_eu},mode:1,'
                'processed:119.99999999999746d,surplus:2.656208586415687E-14d} '
                f'unless items block 4 132 {z} container.1 * run say IC2_STALLED_11')
    # Keep the first original, obstruct the second, slightly reduce the third payment.
    game.batch("item replace block 4 132 6 container.1 with minecraft:stone 64",
               "data merge block 4 132 9 {processed:119.9999999999974d}")


def migration(baseline, target, report):
    java = Path(os.environ["JAVA_HOME"]) / "bin/java"
    original = baseline / f"ic2-26.4-{target}.jar"
    with ZipFile(original) as jar:
        name = "fabric.mod.json" if target=="fabric" else "META-INF/neoforge.mods.toml"
        if b'"2.8.222+26.4.11"' not in jar.read(name):
            raise ValueError(f"Expected 26.4.11 at {original}")
    with tempfile.TemporaryDirectory(prefix=target+"-",dir=report) as folder:
        home = Path(folder)
        command = server_test.prepare(home,target,java)
        jar = home/"mods/ic2.jar"
        updated = jar.read_bytes()
        jar.write_bytes(original.read_bytes())
        with server_test.server(home,command,report/f"{target}-before.log") as game:
            stalled_jobs(game)
        jar.write_bytes(updated)
        with server_test.server(home,command,report/f"{target}-after.log") as game:
            paid_save(game,create=False)
    print(f"PASS {target} IC2_UU_UPGRADE 26.4.11 restart",flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target",choices=("fabric","neoforge","both"))
    parser.add_argument("--baseline",type=Path,required=True,help="Directory containing the two original 26.4.11 jars")
    parser.add_argument("--accept-eula",action="store_true",required=True,
                        help="Accept https://www.minecraft.net/eula for disposable servers")
    args = parser.parse_args()
    parent = server_test.PROJECT/"build/reports"
    parent.mkdir(parents=True,exist_ok=True)
    report = Path(tempfile.mkdtemp(prefix="uu-upgrade-",dir=parent))
    print(report,flush=True)
    for target in ("fabric","neoforge") if args.target=="both" else [args.target]:
        migration(args.baseline,target,report)
