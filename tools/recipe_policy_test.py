"""Disabled outputs, independent namespace filters and machine conservation across /reload."""
import time
import json
from zipfile import ZipFile
from equipment_test import require


def configure(home):
    config=home / "config/IC2.ini"
    config.parent.mkdir(exist_ok=True)
    with config.open("a", encoding="utf-8") as stream:
        stream.write("""
[balance]
disableEnderChest=true
[recipes]
requireIc2Circuits=true
allowCoinCrafting=false
disable=minecraft:bucket,IC2:te@47,ic2:slag,minecraft:stone
purge=minecraft:tnt,minecraft:iron_ingot,ic2:generator
""")


def addon(home):
    # Stand-ins from another data pack. Never put these test ingredients in IC2 itself.
    with ZipFile(home / "mods/ic2-cell-probe.jar","a") as jar:
        for kind,id in (("basic","paper"),("advanced","feather")):
            jar.writestr(f"data/c/tags/item/circuits/{kind}.json",
                         json.dumps({"values":["minecraft:"+id]}))


def circuits(game, strict=False):
    for trial in range(2):
        if trial: game.send("reload")
        for _ in range(160):
            output=game.batch("ic2_test_circuits_"+str(strict).lower())
            if "IC2_CIRCUITS_FAIL" in output:
                raise RuntimeError(output)
            if "IC2_CIRCUITS_PASS" in output: break
            time.sleep(.1)
        else: raise RuntimeError("Circuit tags failed to load")
    print("PASS circuit compatibility and reload strict="+str(strict), flush=True)


def verify(game):
    circuits(game,True)
    game.batch('setblock 3 145 3 ic2:metal_former{ic2Mode:2,ic2Energy:2000}',
               'item replace block 3 145 3 container.0 with ic2:iron_casing',
               'setblock 6 145 3 ic2:uu_assembly_bench{eu:80,pattern:16,stencil:1b}',
               'item replace block 6 145 3 container.10 with ic2:matter')
    for trial in range(2):
        if trial:
            game.send("reload")
        for _ in range(160):
            output=game.batch("ic2_test_recipe_settings")
            if "IC2_RECIPE_POLICY_FAIL" in output:
                raise RuntimeError(output)
            if "IC2_RECIPE_POLICY_PASS" in output:
                break
            time.sleep(.1)
        else:
            raise RuntimeError("Recipe manager did not pass on reload")
        game.sprint(220)
        require(game,"IC2_DISABLED_SAFE","data get block 3 145 3","data get block 6 145 3",
                "execute if block 3 145 3 ic2:metal_former{ic2Mode:2,ic2Energy:2000,ic2Progress:0}"
                " if items block 3 145 3 container.0 ic2:iron_casing"
                " unless items block 3 145 3 container.* ic2:coin"
                " if block 6 145 3 ic2:uu_assembly_bench{eu:80,progress:0}"
                " if items block 6 145 3 container.10 ic2:matter"
                " unless items block 6 145 3 container.* minecraft:stone run say IC2_DISABLED_SAFE")
    print("PASS recipe settings, tin vs iron buckets, coin press, machine byproduct, solid UU and reload",flush=True)
