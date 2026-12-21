"""Additional 1.12.2 ingredient alternatives. Probe each substitution in the full crafting grid."""
import csv
from pathlib import Path

from crafting_examples import examples
from private_reference import CRAFTING, RECIPES, available, have_recipes

ROOT = Path(__file__).resolve().parents[1]
REFERENCE = ROOT/"tools/legacy/ingredients.tsv"


def samples():
    with REFERENCE.open() as source:
        return list(csv.DictReader(source, delimiter="\t"))


def prepare(home):
    if not available(CRAFTING):
        return
    grids = {key: (grid,target,count) for key,grid,target,count in examples()}
    tests = []
    for row in samples():
        key = row["key"]
        grid,target,count = grids[key]
        slot = sorted(grid)[int(row["ordinal"])]
        family = row["family"]
        for item in ([row["item"],"ic2:partial_water_cell"] if family=="wet_cell" else [row["item"]]):
            # In 1.12 both states were NBT variants of one item. Never throw away water
            # or return an extra cell by using a filled one where the chassis is required.
            accepted = row["accepted"]=="true" and family!="wet_cell"
            if family=="wet_cell" and grid[slot]!="ic2:fluid_cell":
                raise AssertionError((row,grid))
            slots = [item if i==slot else grid.get(i,"-") for i in range(9)]
            tests.append("\t".join([key, family, str(slot), row["damage"], str(accepted).lower(),
                                    target, str(count), ",".join(slots)]))
    (home/"ingredients.scratch").write_text("\n".join(tests)+"\n")


DATA = ROOT/"common/src/main/resources/data/ic2"
# The legacy tags compare individual metadata values on one item. Explicit lists avoid
# accepting e.g. suspicious sand or arbitrary stone-like blocks in a modern world.
VARIANTS = {
    "stone": ["stone", "granite", "polished_granite", "diorite", "polished_diorite", "andesite", "polished_andesite"],
    "dirt": ["dirt", "coarse_dirt", "podzol"],
    "sand": ["sand", "red_sand"],
    "short_grass": ["short_grass", "fern", "dead_bush"],
    "diamond": ["diamond", "ic2:industrial_diamond"],
    "leaves": ["#minecraft:leaves", "ic2:rubber_leaves"],
    "saplings": ["#minecraft:saplings", "ic2:rubber_sapling"],
}


def update(write):
    if not have_recipes():
        return
    import json

    def save(path, data):
        if path.is_file() and json.loads(path.read_text())==data:
            return
        if not write:
            raise SystemExit("Outdated ingredient data: "+str(path))
        path.parent.mkdir(exist_ok=True, parents=True)
        path.write_text(json.dumps(data, indent=2, ensure_ascii=False)+"\n")

    aliases = {}
    for name,items in VARIANTS.items():
        entries = [v if ":" in v else "minecraft:"+v for v in items]
        if name=="diamond":
            entries.append(dict(id="#c:gems/diamond",required=False))
        save(DATA/f"tags/item/recipe_input/{name}.json", dict(values=entries))
        aliases[entries[0]] = "#ic2:recipe_input/"+name

    def convert(value):
        if isinstance(value, list):
            return [convert(v) for v in value]
        if isinstance(value, dict):
            return {k:convert(v) for k,v in value.items()}
        return aliases.get(value,value)

    # Only direct ItemStack inputs enforce zero damage. A wildcard OreDictionary
    # hammer or cutter is handled separately by the crafting_tool serializer.
    worn = {r["item"] for r in samples() if r["family"]=="worn"}
    exact = set()
    variants = set()
    for path in RECIPES.rglob("*.json"):
        row = json.loads(path.read_text())
        for field in ("key","ingredients"):
            if field not in row:
                continue
            row[field] = convert(row[field])
            values = json.dumps(row[field])
            if "#ic2:recipe_input/" in values:
                variants.add(path.stem)
            if row["type"]!="ic2:crafting_tool" and any(json.dumps(item) in values for item in worn):
                exact.add(path.stem)
                row["type"] = "ic2:charged" if field=="key" else "ic2:charged_shapeless"
        save(path,row)
    for path in (DATA/"advancement/recipes").rglob("*.json"):
        row = json.loads(path.read_text())
        if "has_ingredient" in row["criteria"]:
            trigger = row["criteria"]["has_ingredient"]
            trigger["conditions"] = convert(trigger["conditions"])
        save(path,row)
    assert len(exact)==16 and len(variants)==17, (exact,variants)
    print("Exact damage recipes",len(exact),"alternate ingredients",len(variants))


if __name__=="__main__":
    import argparse
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write", action="store_true")
    update(parser.parse_args().write)
