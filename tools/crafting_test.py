"""Replay the original crafting registry on the actual dedicated server, one concrete grid per key."""
import json
import re
from zipfile import ZipFile

from crafting_examples import examples, ingredient
from crafting_coverage import read_tsv
from private_reference import CRAFTING, available


def run_grids(game, cases, original):
    failed = []
    for start in range(0,len(cases),32):
        jobs = []
        setup = []
        verify = []
        for index, (key,grid,target,count) in enumerate(cases[start:start+32]):
            x, z, y = 2 + 4*(index%4), 1 + 2*(index//4), 214
            src, dst = f"{x} {y} {z}", f"{x+1} {y} {z}"
            stacks = [{"Slot":i,"id":item,"count":1} for i,item in grid.items()]
            nbt = json.dumps({"Items":stacks},separators=(',',':'))
            marker = 'GRID_' + key.split(':')[-1] + '_OK'
            setup.extend([f"setblock {dst} barrel",f"setblock {src} crafter[orientation=east_up]{nbt}",
                          f"setblock {x} {y-1} {z} redstone_block"])
            check = f'execute if data block {dst} Items[{{id:"{target}",count:{count}}}]'
            row = original[re.match("ic2:[0-9]+",key)[0]]
            check += f' unless items block {src} container.* *'
            if row['consuming']=='true':
                check += f' unless items block {dst} container.1 *'
            else:
                for tool in ("ic2:forge_hammer","ic2:cutter"):
                    if tool in grid.values():
                        check += f' if data block {dst} Items[{{id:"{tool}",components:{{"minecraft:damage":1}}}}]'
            verify.append(check+" run say "+marker)
            jobs.append((key,marker,src,dst))
        game.batch(*setup)
        game.sprint(6)
        results = game.batch(*verify)
        for key, marker, src, dst in jobs:
            if "[Server] "+marker not in results:
                out = game.batch(f"data get block {dst} Items", f"data get block {src} Items")
                failed.append(key)
                print('DIFF', key, ' '.join(re.findall('block data: (.*)',out))[:170],flush=True)
        game.batch("fill 0 213 0 15 214 15 air", "kill @e[type=item,y=212,dy=4,x=0,dx=15,z=0,dz=15]")
    return failed


def extra_grids(original):
    for key,grid,target,count in examples():
        recipe = original[key]
        width = int(recipe["width"])
        if recipe["mirrored"] == "true":
            yield key+"M", {i//3*3+width-1-i%3:v for i,v in grid.items()},target,count
        if not width and list(grid.values()) != list(reversed(grid.values())):
            yield key+"S",dict(enumerate(reversed(grid.values()))),target,count
        for i,entry in enumerate(json.loads(recipe["inputs"])):
            if isinstance(entry,list):
                slot=i//(width or 3)*3+i%(width or 3)
                for j,option in enumerate(entry[1:]):
                    alt = ingredient(option)
                    if alt!=grid[slot]:
                        yield key+f"A{i}_{j}",{**grid,slot:alt},target,count
        old_dyes={"white":"bone_meal","black":"ink_sac","blue":"lapis_lazuli","brown":"cocoa_beans"}
        if target.removeprefix("ic2:painter_") in old_dyes:
            color=target.removeprefix("ic2:painter_")
            dye="minecraft:"+old_dyes[color]
            yield key+"D",{0:"ic2:painter",1:dye},target,count


def verify(game,home,strict=True):
    if not available(CRAFTING):
        return [], []
    original = {row['id']: row for row in read_tsv(CRAFTING)}
    with ZipFile(home/"mods/ic2.jar") as jar:
        items = {"ic2:"+n.split("/")[-1][:-5] for n in jar.namelist() if n.startswith('assets/ic2/items/') and n.endswith('.json')}
    pending, cases = [], []
    for row in examples():
        key,grid,target,count = row
        if any(item.startswith("ic2:") and item not in items for item in [target,*grid.values()]):
            pending.append(key)
        else:
            cases.append(row)
    failed = run_grids(game, cases, original)
    print(f"Crafting grids: {len(cases)-len(failed)} matched, {len(failed)} mismatched, {len(pending)} unresolved", flush=True)
    if strict and (failed or pending or len(cases) != 430):
        raise RuntimeError(f"Crafting differences: {failed}, unresolved: {pending}")
    if strict:
        extra=list(extra_grids(original))
        diff=run_grids(game,extra,original)
        if diff:
            raise RuntimeError(f"Alternate crafting inputs: {diff}")
        print(f"PASS {len(extra)} reflected, reordered and alternate ingredient grids",flush=True)
    return failed, pending
