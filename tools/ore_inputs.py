"""Read the captured 1.12.2 OreDictionary slots and validate their modern item tags."""
from collections import defaultdict
import json
from pathlib import Path
import re

from crafting_examples import examples, ingredient, ore_choice, read_tsv
from private_reference import CRAFTING, RECIPES, available, have_recipes

ROOT = Path(__file__).resolve().parents[1]
TOOLS = ROOT/"tools"
REFERENCE = TOOLS/"legacy/ore-inputs.tsv"
DATA = ROOT/"common/src/main/resources/data/ic2"


def legacy_samples():
    """Use a different inert, otherwise unrelated stack for each ore name."""
    colors = "white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black".split()
    kinds = [("concrete","concrete"), ("concrete_powder","concrete_powder"),
             ("stained_hardened_clay","terracotta"), ("stained_glass","stained_glass"),
             ("stained_glass_pane","stained_glass_pane")]
    rows = [r for r in read_tsv(CRAFTING) if not r["special"]]
    names = sorted({k for row in rows for k in re.findall(r"ore:(\w+)",row["inputs"])})
    proxies = {}
    for i,name in enumerate(names):
        old,modern = kinds[i//16]
        proxies[name] = f"minecraft:{old}\t{i%16}\tminecraft:{colors[i%16]}_{modern}"
    exact = {ore_choice(name):name for name in names}
    for row in rows:
        slots = [v for v in json.loads(row["inputs"]) if v is not None]
        for i,spec in enumerate(slots):
            ore = re.findall(r"ore:(\w+)",json.dumps(spec))
            if not ore:
                key = exact.get(ingredient(spec))
                if not key:
                    continue
            else:
                key, = ore
            if row["id"]=="ic2:107" and key=="plankWood":
                for meta,name in [(1,"spruce"),(3,"jungle")]:
                    yield f'ic2:107\t{i}\tplankWood\tminecraft:planks\t{meta}\tminecraft:{name}_planks\ttrue'
            yield f'{row["id"]}\t{i}\t{key}\t{proxies[key]}\t{str(bool(ore)).lower()}'

TAGS = {
    "plankWood":"minecraft:planks", "logWood":"minecraft:logs",
    "treeLeaves":"minecraft:leaves", "treeSapling":"minecraft:saplings",
    "circuitBasic":"c:circuits/basic", "circuitAdvanced":"c:circuits/advanced",
    "stickWood":"c:rods/wooden",
}
FALLBACKS = {"#minecraft:planks":"minecraft:oak_planks", "#minecraft:logs":"minecraft:oak_log",
             "#minecraft:wool":"minecraft:white_wool", "#minecraft:leaves":"minecraft:oak_leaves",
             "#minecraft:saplings":"minecraft:oak_sapling"}


def snake(key):
    return re.sub(r"([a-z0-9])([A-Z])",r"\1_\2",key).lower()


def common(key):
    if key in TAGS:
        return TAGS[key]
    prefix = re.fullmatch(r"(plate|ingot|gem|dust|dye|nugget)([A-Z].*)",key)
    if prefix:
        return "c:"+prefix[1]+"s/"+snake(prefix[2])
    return "c:"+snake(key)


def variants(value):
    if isinstance(value,list):
        return {v for entry in value for v in variants(entry)}
    if value.startswith("#ic2:"):
        entries = json.loads((DATA/f"tags/item/{value[5:]}.json").read_text())["values"]
        return variants([v for v in entries if isinstance(v,str)])
    return {FALLBACKS.get(value,value)}


def match(recipe,grid):
    if "pattern" in recipe:
        slots = {3*y+x:c for y,row in enumerate(recipe["pattern"]) for x,c in enumerate(row) if c!=" "}
        if grid.keys()==slots.keys() and all(item in variants(recipe["key"][slots[i]]) for i,item in grid.items()):
            return list(slots.values())
    else:
        assigned = []
        for item in grid.values():
            index = next((i for i,entry in enumerate(recipe["ingredients"]) if i not in assigned and item in variants(entry)),None)
            if index is None:
                return None
            assigned.append(index)
        if len(assigned)==len(recipe["ingredients"]):
            return assigned


def plans():
    # Identify the exact symbol or shapeless index from the full occupied grid,
    # including its output count. Similar items in unrelated recipes stay literal.
    recipes = defaultdict(list)
    for path in sorted(RECIPES.rglob("*.json")):
        row = json.loads(path.read_text())
        if "key" in row or "ingredients" in row:
            recipes[(row["result"]["id"],row["result"].get("count",1))].append((path,row))
    slots=defaultdict(dict)
    for line in read_tsv(REFERENCE):
        if line["accepted"]=="true":
            slots[line["key"]][int(line["ordinal"])]=line["ore"]
    for key,grid,out,count in examples():
        if key not in slots or key=="ic2:90":
            continue
        matches=[(p,r,m) for p,r in recipes[(out,count)] if (m:=match(r,grid))]
        if len(matches)!=1:
            raise ValueError(f"{key}: {out} candidates {[p.name for p,_,_ in matches]}; {grid}")
        path,row,indexes=matches[0]
        expected={}
        for ordinal,symbol in enumerate(indexes):
            ore=slots[key].get(ordinal)
            if expected.setdefault(symbol,ore)!=ore:
                raise ValueError(f"{key}: {symbol} mixes literal and OreDictionary inputs")
        yield key,path,row,{symbol:ore for symbol,ore in expected.items() if ore}


def update(write):
    def save(path,value):
        if path.is_file() and json.loads(path.read_text())==value:
            return
        if not write:
            raise SystemExit("Stale OreDictionary ingredients: "+str(path))
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_text(json.dumps(value,indent=2,ensure_ascii=False)+"\n")

    # The original explicitly provided both the IC2-only and ore-name forms
    # of several nuclear recipes. Their complete grids identify one modern file.
    merged = {}
    for key,path,row,bindings in plans():
        if path not in merged:
            merged[path]=(row,{})
        slots=merged[path][1]
        for slot,name in bindings.items():
            if slots.setdefault(slot,name)!=name:
                raise ValueError(f"{key} ambiguous slot {slot}")
    tags={}
    for path,(row,slots) in merged.items():
        symbols=row.get("key",row.get("ingredients"))
        replacements=[]
        for slot,name in slots.items():
            old=symbols[slot]
            if name in ("plankWood","logWood"):
                tag="#"+common(name)
            elif name in ("circuitBasic","circuitAdvanced","treeLeaves","treeSapling","gemDiamond"):
                # The circuit slots have a separate strict-mode switch. The other
                # three private tags already include their own and common variants.
                continue
            else:
                base=[ore_choice(name)]
                file=snake(name)
                if name in ("dustCopper","dustTin") and path.stem=="bronze_dust_2":
                    metal=name[4:].lower()
                    base+=["ic2:crushed_"+metal,"ic2:purified_"+metal]
                    file="blend_"+metal
                alt={"dyeBlue":"lapis_lazuli","dyeBrown":"cocoa_beans","dyeWhite":"bone_meal","dyeBlack":"ink_sac"}
                if name in alt:
                    base.append("minecraft:"+alt[name])
                if set(base)!=variants(old):
                    raise ValueError(f"{path}: {name} would lose {old}")
                values=base+[dict(id="#"+common(name),required=False)]
                if tags.setdefault(file,values)!=values:
                    raise ValueError("Inconsistent fallback for "+name)
                tag="#ic2:recipe_ore/"+file
            symbols[slot]=tag
            replacements.append((old,tag))
        save(path,row)
        advancement=DATA/"advancement/recipes"/path.relative_to(RECIPES)
        if not advancement.is_file():
            continue
        goal=json.loads(advancement.read_text())
        trigger=goal["criteria"].get("has_ingredient",{})
        for predicate in trigger.get("conditions",{}).get("items",[]):
            for old,tag in replacements:
                if predicate.get("items")==old:
                    predicate["items"]=tag
        save(advancement,goal)
    for file,values in tags.items():
        save(DATA/f"tags/item/recipe_ore/{file}.json",dict(values=values))
    print("Matched OreDictionary recipes",len(merged),"private material tags",len(tags))


def substitutions(home,profile):
    from zipfile import ZipFile
    original=list(read_tsv(REFERENCE))
    assert len(original)==1130
    examples_by_id={k:(tuple(grid.items()),out,count) for k,grid,out,count in examples()}
    # An exact slot may have an OreDictionary counterpart in a second recipe
    # (notably the four nuclear pellet variants). Test the entire recipe set.
    accepted={(examples_by_id[r["key"]],r["ordinal"],r["ore"]) for r in original if r["accepted"]=="true"}
    proxies={}
    rows=[]
    for r in original:
        key,name,proxy=r["key"],r["ore"],r["item"]
        shape,out,count=examples_by_id[key]
        grid=dict(shape)
        slot=sorted(grid)[int(r["ordinal"])]
        grid[slot]=proxy
        literal=r["original"]=="minecraft:planks"
        if not literal and proxies.setdefault(name,proxy)!=proxy:
            raise ValueError(f"Inconsistent proxy for {name}")
        enabled=literal or profile!="clean" and (examples_by_id[key],r["ordinal"],name) in accepted
        if profile=="disabled" and (key=="ic2:90" or name in ("circuitBasic","circuitAdvanced")):
            enabled=False
        rows.append((key,name,common(name),",".join(grid.get(i,"-") for i in range(9)),
                     out+"*"+str(count),str(enabled).lower()))
    copper=proxies["ingotCopper"]
    for key,item,expected in [("vanilla","minecraft:copper_ingot",True),("ic2:90",copper,profile=="addon")]:
        rows.append((key,"ingotCopper",common("ingotCopper"),",".join([item]*9),
                     "minecraft:copper_block*1",str(expected).lower()))
    (home/"ore.scratch").write_text("".join("\t".join(values)+"\n" for values in rows))
    (home/"copper.scratch").write_text(copper)
    if profile!="clean":
        with ZipFile(home/"mods/world-probe.jar","a") as jar:
            for name,proxy in proxies.items():
                namespace,path=common(name).split(":")
                jar.writestr(f"data/{namespace}/tags/item/{path}.json",json.dumps({"values":[proxy]}))
    if profile=="disabled":
        (home/"disabled.scratch").touch()
        (home/"config").mkdir(exist_ok=True)
        (home/"config/IC2.ini").write_text("[recipes]\nrequireIc2Circuits=true\ndisable=minecraft:copper_block\n")
    if profile=="addon":
        (home/"addon.scratch").touch()


def exercise(game,home):
    from equipment_test import require
    import time
    for reload in (False,True):
        if reload:
            game.send("reload")
        for _ in range(180):
            answer=game.batch("ic2_measure_world")
            if "IC2_WORLD_PASS" in answer:
                break
            if "IC2_WORLD_FAIL" in answer:
                raise RuntimeError(answer)
            time.sleep(.1)
        else:
            raise RuntimeError("OreDictionary verification timed out")
    game.batch("forceload add 0 0")
    proxy=(home/"copper.scratch").read_text()
    for index,count in enumerate((0,1,9)):
        pos=f"{3+index*3} 164 3"
        grid=[proxy if i<count else "minecraft:copper_ingot" for i in range(9)]
        game.batch(f"setblock {pos} ic2:batch_crafter{{ic2Energy:80}}",
                   *(f"item replace block {pos} container.{i} with {item}" for i,item in enumerate(grid)))
        game.advance(45)
        if not count or (home/"addon.scratch").exists():
            tests=f"if block {pos} ic2:batch_crafter{{ic2Energy:0}} if items block {pos} container.18 minecraft:copper_block[count=1]"
            tests+="".join(f" unless items block {pos} container.{slot} *" for slot in range(9))
        else:
            tests=f"if block {pos} ic2:batch_crafter{{ic2Energy:80}} unless items block {pos} container.18 *"
            tests+="".join(f" if items block {pos} container.{slot} {item}[count=1]" for slot,item in enumerate(grid))
        require(game,"IC2_BATCH_COPPER",f"data get block {pos}",f"execute {tests} run say IC2_BATCH_COPPER")


def verify(targets,profiles):
    import os
    import shutil
    import tempfile
    import worldgen_test as wg
    java=Path(os.environ["JAVA_HOME"])/"bin/java"
    parent=ROOT/"build/reports"
    parent.mkdir(parents=True,exist_ok=True)
    report=Path(tempfile.mkdtemp(prefix="ore-inputs-",dir=parent))
    print(report,flush=True)
    for target in targets:
        jar=(ROOT/f"build/libs/ic2-26.4-{target}.jar").read_bytes()
        for profile in profiles:
            label=f"{target}-{profile}"
            with tempfile.TemporaryDirectory(prefix=label+"-",dir=report) as folder:
                home=Path(folder)
                cmd=wg.prepare(home,target,java)
                (home/"mods/ic2.jar").write_bytes(jar)
                wg.install(home,target,java)
                substitutions(home,profile)
                (home/"world.scratch").write_text("1")
                try:
                    wg.launch(home,cmd,report/(label+".log"))
                finally:
                    if (home/"ore-results.tsv").exists():
                        shutil.copyfile(home/"ore-results.tsv",report/(label+".tsv"))
            rows=list(read_tsv(report/(label+".tsv")))
            if len(rows)!=1132 or any(row["pass"]!="true" for row in rows):
                raise AssertionError("Incomplete OreDictionary verification "+label)
            print(f"PASS {label} IC2_ORE_INPUTS {len(rows)} grids before/after reload, 3 batch crafts",flush=True)


if __name__=="__main__":
    import argparse
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write",action="store_true")
    parser.add_argument("--test",choices=("fabric","neoforge","both"))
    parser.add_argument("--profile",action="append",choices=("clean","addon","disabled"))
    parser.add_argument("--accept-eula",action="store_true",help="Accept https://www.minecraft.net/eula for disposable servers")
    args=parser.parse_args()
    if not available(CRAFTING) or not have_recipes():
        raise SystemExit(0)
    update(args.write)
    if args.test:
        if not args.accept_eula:
            parser.error("Running a server requires --accept-eula")
        verify(("fabric","neoforge") if args.test=="both" else [args.test],args.profile or ["clean","addon","disabled"])
