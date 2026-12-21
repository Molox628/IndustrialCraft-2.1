"""Runtime item/block references, high-index stacks, electrolysis and multiblock kiln."""
from pathlib import Path
from zipfile import ZipFile
from equipment_test import require


def registry(game, home):
    with ZipFile(home/"mods/ic2.jar") as jar:
        names=jar.namelist()
    game.batch("setblock 4 175 4 minecraft:barrel","setblock 5 175 5 minecraft:air")
    for kind,condition in (("blockstates","block 5 175 5"),("items","items block 4 175 4 container.*")):
        prefix="assets/ic2/"+kind+"/"
        ids=sorted(p[len(prefix):-5] for p in names if p.startswith(prefix) and p.endswith(".json"))
        for start in range(0,len(ids),40):
            batch=ids[start:start+40]
            commands=[f"execute unless {condition} ic2:{name} run say IC2_PRESENT_{name}_END" for name in batch]
            out=game.batch(*commands)
            missing=[name for name in batch if f"[Server] IC2_PRESENT_{name}_END" not in out]
            if missing:
                raise RuntimeError(f"{kind} not present in registry: {missing}\n{out}")
        print(f"PASS {len(ids)} {kind} resolved by the game",flush=True)
    game.batch("setblock 4 175 4 air")


def verify(game):
    game.batch("setblock 3 178 2 ic2:electrolyzer{ic2Energy:6400,ic2Water:40}",
               "setblock 3 177 2 ic2:iron_tank","setblock 3 179 2 ic2:iron_tank",
               "setblock 5 178 6 ic2:electrolyzer{ic2Energy:6400,ic2Water:40}",
               "setblock 5 177 6 ic2:iron_tank",
               "fill 8 176 8 10 178 10 ic2:refractory_bricks","setblock 9 177 9 air",
               "setblock 9 178 9 ic2:coke_kiln_hatch","setblock 9 176 9 ic2:coke_kiln_grate",
               "setblock 9 177 8 ic2:coke_kiln[facing=north]{ic2Progress:1780}",
               "item replace block 9 178 9 container.0 with minecraft:coal 1",
               "setblock 6 178 11 ic2:chunk_loader{ic2Energy:4}",
               "setblock 11 178 3 ic2:chargepad_batbox{ic2Energy:500}",
               "item replace block 11 178 3 container.0 with ic2:re_battery")
    game.sprint(205)
    require(game,"IC2_ELECTROLYSIS",
            *(f"data get block 3 {y} 2" for y in range(177,180)),
            "execute if block 3 178 2 ic2:electrolyzer{ic2Energy:0,ic2Water:0} "
            'if block 3 177 2 ic2:iron_tank{ic2Amount:26,ic2FluidId:"ic2:hydrogen"} '
            'if block 3 179 2 ic2:iron_tank{ic2Amount:13,ic2FluidId:"ic2:oxygen"} '
            "if block 5 178 6 ic2:electrolyzer{ic2Energy:6400,ic2Water:40} run say IC2_ELECTROLYSIS")
    require(game,"IC2_KILN",
            "data get block 9 177 8","data get block 9 176 9",
            "execute if items block 9 177 8 container.1 ic2:coke "
            "unless items block 9 178 9 container.0 * "
            'if block 9 176 9 ic2:coke_kiln_grate{ic2Amount:500,ic2FluidId:"ic2:creosote"} run say IC2_KILN')
    require(game,"IC2_DEVICES","data get block 6 178 11","data get block 11 178 3",
            "execute if block 6 178 11 ic2:chunk_loader[lit=false]{ic2Energy:0} "
            "if items block 11 178 3 container.0 ic2:re_battery[minecraft:custom_data~{ic2Charge:500}] run say IC2_DEVICES")
    game.batch("fill 1 175 1 14 180 14 air")
    print("PASS electrolysis (including blocked output), coke kiln, chargepad and chunk loader drain",flush=True)
