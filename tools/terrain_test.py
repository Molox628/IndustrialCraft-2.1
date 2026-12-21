"""Dedicated terrain and brewing checks. The temporary marker enables the isolated test commands."""
import argparse
import os
from pathlib import Path
import shutil
import tempfile
import server_test
from fluids import build_probe
from equipment_test import require


def invoke(game,section):
    output=game.batch("ic2_terrain_"+section)
    if "IC2_TERRAIN_PASS_"+section not in output:
        raise RuntimeError(output)


def legacy(game):
    # An older barrel carried only the active flag. Its item could still stack to 64.
    game.batch("setblock 3 211 4 stone",
               "setblock 3 212 4 ic2:barrel[lit=true,facing=east]{type:1,amount:3,wheat:1,hops:1,stage:1,age:785}",
               "setblock 5 212 4 ic2:terraformer{eu:321}",
               "item replace block 5 212 4 container.0 with ic2:tfbp_irrigation",
               "setblock 7 212 4 chest",
               "item replace block 7 212 4 container.0 with ic2:barrel 8")
    game.advance(3)
    check_legacy(game,True)


def check_legacy(game,original):
    shell=("if block 3 212 4 ic2:barrel[lit=true,facing=east]{type:1,amount:3,wheat:1,hops:1,stage:1,age:785}"
           if original else "if block 3 212 4 minecraft:air")
    require(game,"TERRAIN_MIGRATION","data get block 5 212 4","data get block 7 212 4",
            "execute "+shell+" if block 5 212 4 ic2:terraformer{eu:321}"
            " if items block 5 212 4 container.0 ic2:tfbp_irrigation"
            ' if data block 7 212 4 Items[{Slot:0b,id:"ic2:barrel",count:8}] run say TERRAIN_MIGRATION')


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target",choices=["fabric","neoforge","both"],default="both",nargs="?")
    parser.add_argument("--accept-eula",required=True,action="store_true",help="Accept https://www.minecraft.net/eula")
    parser.add_argument("--baseline",type=Path,help="Optional 26.4.10 build/libs for a world upgrade")
    args=parser.parse_args()
    root=server_test.PROJECT/"build/reports"
    root.mkdir(parents=True,exist_ok=True)
    logs=Path(tempfile.mkdtemp(prefix="terrain-",dir=root))
    java=Path(os.environ["JAVA_HOME"]).resolve()/"bin/java"
    for target in (["fabric","neoforge"] if args.target=="both" else [args.target]):
        with tempfile.TemporaryDirectory(prefix=target+"-",dir=logs) as temp:
            home=Path(temp)
            command=server_test.prepare(home,target,java)
            if args.baseline:
                filename=f"ic2-26.4-{target}.jar"
                old=args.baseline.resolve()/filename
                current=server_test.PROJECT/"build/libs"/filename
                if not old.is_file() or old.read_bytes()==current.read_bytes():
                    parser.error(f"Expected a different 26.4.10 baseline at {old}")
                shutil.copyfile(old,home/"mods/ic2.jar")
                with server_test.server(home,command,logs/f"{target}-legacy.log") as game:
                    legacy(game)
                shutil.copyfile(current,home/"mods/ic2.jar")
            build_probe.install(home,target,java)
            (home/"ic2-terrain.scratch").touch()
            with server_test.server(home,command,logs/f"{target}-land.log") as game:
                if args.baseline:
                    check_legacy(game,True)
                    invoke(game,"migration")
                game.batch("setblock 10 215 8 ic2:terraformer{eu:5}")
                for section in ("land","drinks","water","barrel","chip"):
                    invoke(game,section)
                    print(f"PASS {target} {section}",flush=True)
                game.advance(1)
                require(game,"TERRAIN_FAILURE","data get block 10 215 8",
                        "execute if block 10 215 8 ic2:terraformer{eu:4,ic2TerraformCredit:5000000}"
                        " if items block 10 215 8 container.0 ic2_cell_probe:terraform[minecraft:damage=1]"
                        " run say TERRAIN_FAILURE")
            with server_test.server(home,command,logs/f"{target}-reload.log") as game:
                if args.baseline:
                    check_legacy(game,False)
                    print(f"PASS {target} 26.4.10 barrel, old stack, tap and blueprint after two loads",flush=True)
                invoke(game,"reload")
                require(game,"TERRAIN_RELOAD","data get block 10 215 8",
                        "execute if block 10 215 8 ic2:terraformer{eu:4,ic2TerraformCredit:5000000}"
                        " if items block 10 215 8 container.0 ic2_cell_probe:terraform[minecraft:damage=1]"
                        " run say TERRAIN_RELOAD")
                game.batch("data merge block 10 215 8 {eu:20}")
                game.advance(3)
                require(game,"TERRAIN_WEAR","data get block 10 215 8",
                        "execute if block 10 215 8 ic2:terraformer{eu:10} unless items block 10 215 8 container.0 *"
                        " unless data block 10 215 8 ic2TerraformCredit run say TERRAIN_WEAR")
                game.batch("setblock 9 215 8 ic2:batbox[facing=east]{ic2Energy:320,ic2Delay:0}")
                game.advance(35)
                require(game,"TERRAIN_EU","data get block 9 215 8","data get block 10 215 8",
                        "execute if block 9 215 8 ic2:batbox{ic2Energy:0} if block 10 215 8 ic2:terraformer[lit=false]{eu:330}"
                        " run say TERRAIN_EU")
                print(f"PASS {target} mounted barrel, worn tap and recipe after restart, TFBP billing and 320 EU",flush=True)


if __name__=="__main__":
    main()
