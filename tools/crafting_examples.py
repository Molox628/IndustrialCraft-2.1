"""Build a concrete 26.4 crafting grid from each original Forge 1.12.2 recipe."""
import csv
import json
from pathlib import Path
import re

from crafting_coverage import read_tsv, original_target
from private_reference import CRAFTING, available

TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parent
REFERENCE = ROOT / 'reference' if (ROOT / 'reference').is_dir() else ROOT.parent / 'ic2_1.12.2/tools/reference'
VARS = {("ic2:" + v["family"], v["meta"]): v["candidate"] for v in read_tsv(TOOLS / 'variants.tsv')}
TE = {r[2]: r[1] for r in csv.reader((REFERENCE/'registries.tsv').read_text().splitlines(), delimiter='\t')
      if r[0]=='TE_BLOCKS' and r[2]!='-1'}
# One representative for tags and wildcard inputs. Selection is independent of the port's recipe JSON.
ORE = dict(logWood="minecraft:oak_log", plankWood="minecraft:oak_planks", treeLeaves="minecraft:oak_leaves",
           treeSapling="minecraft:oak_sapling", stickWood="minecraft:stick", chestWood="minecraft:chest",
           gemDiamond="minecraft:diamond", gemIridium="ic2:iridium_ore", nuggetIridium="ic2:iridium_shard",
           nuggetUranium235="ic2:tiny_uranium_235", ingotPlutonium="ic2:plutonium", ingotUranium="ic2:uranium_238",
           craftingToolForgeHammer="ic2:forge_hammer", craftingToolWireCutter="ic2:cutter", itemRubber="ic2:rubber",
           materialScrap="ic2:scrap", circuitBasic="ic2:circuit", circuitAdvanced="ic2:advanced_circuit",
           dustHydratedCoal="ic2:coal_fuel_dust")
VANILLA = dict(wool="white_wool", brick_block="bricks", carpet="white_carpet", reeds="sugar_cane",
               tallgrass="short_grass", trapdoor="oak_trapdoor")


def ore_choice(key):
    if key in ORE:
        return ORE[key]
    kind, material = re.fullmatch(r'(plate|ingot|dust|dye)([A-Z].*)', key).groups()
    material = re.sub(r'([a-z])([A-Z])',r'\1_\2',material).lower()
    ns = "minecraft" if kind == 'dye' or (kind == 'ingot' and material in ('iron','copper')) else 'ic2'
    return f"{ns}:{material}_{kind}"


def ingredient(value):
    if value is None:
        return None
    if isinstance(value, list):
        return ingredient(value[0])
    spec = value.removeprefix('exact:')
    key, amount, tag = re.fullmatch(r'(.+?)\*(\d+)(.*)',spec).groups()
    base, _, meta = key.partition('@')
    if base.startswith('fluid:'):
        assert amount == '1000'
        return {'water':'minecraft:water_bucket','lava':'minecraft:lava_bucket',
                'ic2coolant':'ic2:coolant_cell'}[base[6:]]
    if amount != '1':
        raise ValueError(value)
    if base.startswith('ore:'):
        return ore_choice(base[4:])
    if base.startswith('minecraft:'):
        if base == 'minecraft:dye':
            return 'minecraft:' + {'14':'orange_dye','15':'bone_meal','4':'lapis_lazuli'}[meta]
        return 'minecraft:' + VANILLA.get(base[10:],base[10:])
    if base == 'ic2:fence':
        return 'ic2:iron_fence'
    if key == "ic2:tfbp@32767":
        return "ic2:tfbp_cultivation"
    if key == "ic2:painter@32767":
        return 'ic2:painter_blue'
    return original_target(dict(output=key+'*1',outputNbt=tag),VARS,TE)[0]


def examples():
    for row in read_tsv(CRAFTING):
        if row['special']:
            continue
        target,count = original_target(row,VARS,TE)
        entries = json.loads(row['inputs'])
        width = int(row['width']) or 3
        grid = {i//width*3 + i%width:ingredient(v) for i,v in enumerate(entries) if v is not None}
        yield row['id'], grid, target, count


if __name__ == '__main__':
    if not available(CRAFTING):
        raise SystemExit(0)
    from collections import Counter
    items = {f"ic2:{p.stem}" for p in (ROOT / 'common/src/main/resources/assets/ic2/items').glob('*.json')}
    print('Examples', len(list(examples())))
    for label, names in [('inputs',[v for _,grid,_,_ in examples() for v in grid.values()]),
                         ('outputs',[t for _,_,t,_ in examples()])]:
        print('Unresolved',label,Counter(v for v in names if v.startswith('ic2:') and v not in items))
