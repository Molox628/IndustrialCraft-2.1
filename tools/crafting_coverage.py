"""Cross-reference crafting outputs and occupied slots. No inference of ingredient equivalence."""
from collections import defaultdict
import csv
import json
import re

from private_reference import private_path


def read_tsv(path):
    with path.open(encoding="utf-8") as source:
        return list(csv.DictReader(source, delimiter="\t", quoting=csv.QUOTE_NONE))


def original_target(row, variants, te):
    if row["output"] == "empty":
        return "", 0
    key, meta, count = re.fullmatch(r"([\w:]+)@(\d+)\*(\d+)", row["output"]).groups()
    target = key
    if key == "ic2:te":
        name = te[meta]
        target = "ic2:" + ("scanner_machine" if name == "scanner" else name)
    elif (key, meta) in variants:
        target = variants[key, meta]
    elif key == "ic2:painter" and meta != "0":
        colors = "black blue brown cyan gray green light_blue light_gray lime magenta orange pink purple red white yellow".split()
        target = "ic2:painter_" + colors[int(meta)-1]
    elif key == "ic2:sheet":
        target = "ic2:" + ["resin", "rubber", "wool"][int(meta)] + "_sheet"
    elif key == "ic2:boat":
        target = "ic2:" + ["broken_rubber", "rubber", "carbon", "electric"][int(meta)] + "_boat"
    elif key == "ic2:cover":
        target = "ic2:pump_" + ["lv","mv"][int(meta)] + "_cover"
    elif key == "ic2:cable":
        metal = ["copper", "glass", "gold", "iron", "tin", "detector", "splitter"][int(meta)]
        level = int(re.search(r"insulation:(\d+)b", row["outputNbt"])[1])
        prefix = ["", "insulated_", "double_insulated_", "triple_insulated_"][level]
        target = f"ic2:{prefix}{metal}_cable"
    elif key == "ic2:pipe":
        metal = ["bronze", "steel"][int(meta)]
        size = ["tiny", "small", "medium", "large"][int(re.search(r"size:(\d+)b", row["outputNbt"])[1])]
        target = f"ic2:{metal}_pipe_{size}"
    elif key == "ic2:fluid_cell" and row["outputNbt"]:
        fluid = re.search(r'FluidName:"(\w+)"', row["outputNbt"])[1]
        target = "ic2:" + fluid.removeprefix("ic2") + "_cell"
    elif key == "ic2:glass" and meta == "0":
        target = "ic2:reinforced_glass"
    return target, int(count)


def layout(recipe):
    if "pattern" in recipe:
        return tuple(tuple(char != " " for char in line) for line in recipe["pattern"])
    return len(recipe["ingredients"])


def audit(tools, original, recipes, items, crafting=None):
    variants = {("ic2:" + v["family"], v["meta"]): v["candidate"] for v in read_tsv(tools / "variants.tsv")}
    te = {r[2]: r[1] for r in original if r[0] == "TE_BLOCKS" and r[2] != "-1"}
    candidates = defaultdict(list)
    for name, recipe in recipes.items():
        if recipe["type"] in ("minecraft:crafting_shaped", "minecraft:crafting_shapeless", "ic2:crafting_tool", "ic2:charged", "ic2:charged_shapeless", "ic2:cell_shaped", "ic2:cell_shapeless"):
            candidates[recipe["result"]["id"]].append(name)
    special = {"ic2:423": "repair_rsh", "ic2:424": "repair_lzh_redstone",
               "ic2:425": "repair_lzh_lapis", "ic2:433": "dye_quantum", "ic2:434": "attach_jetpack"}
    out = {}
    for row in read_tsv(crafting or private_path("tools/legacy/crafting.tsv")):
        key = row["id"]
        if key in out:
            raise ValueError(f"Duplicate crafting reference {key}")
        target, count = original_target(row, variants, te)
        stack = row["output"]
        if key in special:
            name = "special/"+special[key]
            if recipes.get(name,{}).get("type") != "ic2:"+name:
                raise ValueError(f"Missing recipe for {key}: {name}")
            status, matches = ("recharge" if target else "dynamic"), [name]
        elif key in ("ic2:90","ic2:180") and target in ("minecraft:copper_block","minecraft:copper_ingot"):
            status, matches = "vanilla_copper", []
        elif target.startswith("ic2:") and target[4:] not in items:
            status, matches = "item_review", []
        elif target not in candidates:
            status, matches = "no_craft_json", []
        else:
            grid = json.loads(row["inputs"])
            width, height = int(row["width"]), int(row["height"])
            if width:
                if len(grid) != width * height:
                    raise ValueError(f"Bad crafting grid {key}")
                mask = tuple(tuple(v is not None for v in grid[i:i+width]) for i in range(0,len(grid),width))
            else:
                mask = len(grid)
            same_count = [p for p in candidates[target] if recipes[p]["result"].get("count", 1) == count]
            same_slots = [p for p in same_count if layout(recipes[p]) == mask]
            status = "slot_pattern" if same_slots else "slot_diff" if same_count else "count_diff"
            matches = same_slots or same_count or candidates[target]
        out[key] = (status, target.removeprefix("ic2:"), stack, matches)
    return out
