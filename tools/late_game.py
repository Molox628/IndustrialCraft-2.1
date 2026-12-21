"""Closed-inventory checks, called by worldgen_test in disposable normal-overworld saves."""
import csv
import json
from pathlib import Path
import time
from zipfile import ZipFile

import chest_loot
import ingredients

SOURCE = Path(__file__).resolve().parent


def prepare(home, scrap):
    (home/"late.scratch").touch()
    ingredients.prepare(home)
    if scrap:
        (home/"scrap.scratch").touch()
    tables = chest_loot.convert(chest_loot.FIXTURE.read_text())
    (home/"loot.scratch").write_text("".join("ic2:chests/"+name+"\n" for name in tables))
    with ZipFile(home/"mods/ic2.jar") as jar:
        for name,table in tables.items():
            if json.loads(jar.read("data/ic2/loot_table/chests/"+name+".json"))!=table:
                raise AssertionError("Incorrect IC2 loot weights or counts "+name)
    price, = (row.split("\t")[1] for row in (SOURCE/"legacy/crafting-prices.tsv").read_text().splitlines()
              if row.startswith("minecraft:diamond@0*1\t"))
    (home/"diamond.scratch").write_text(price)


def check_reload(game):
    for iteration in (1,2):
        if iteration==2:
            game.send("reload")
        for _ in range(150):
            messages = game.batch("ic2_check_chests")
            if "IC2_CHESTS_FAIL" in messages:
                raise RuntimeError(messages[-1000:])
            if f"IC2_CHESTS_PASS_{iteration}" in messages:
                break
            time.sleep(0.1)
        else:
            raise RuntimeError("Loot table reload timeout")


def verify(home,target):
    def read(name):
        with (home/f"late-{name}.tsv").open() as table:
            return list(csv.DictReader(table,delimiter="\t"))

    if (home/"ingredients.scratch").is_file():
        alternatives = read("ingredients")
        if len(alternatives)!=493 or not all(row["pass"]=="true" for row in alternatives):
            raise AssertionError("Ingredient substitutions differ from original or lose fluid")
        print(f"PASS {target} IC2_INGREDIENTS {len(alternatives)} complete grids",flush=True)
    workshop = (home/"workshop.scratch").exists()
    quantum = (home/"quantum.scratch").exists()
    copies = 52 if quantum else 12 if workshop else 0
    chests = read("chests")
    before,after = [{row["vanilla"]:tuple(row.values())[2:] for row in chests if row["iteration"]==seq}
                    for seq in ("1","2")]
    if len(before)!=12 or before!=after or len(chests)!=24:
        raise AssertionError("Chest pools or results changed after reload")
    sample = read("dungeons")[-1]
    if sample["item"] not in ("ic2:iridium_shard","ic2:iridium_ore"):
        raise AssertionError("No genuine dungeon sample")
    amounts = {(row["action"],row["id"]):int(row["count"]) for row in read("ledger")}
    def amount(action,key):
        return amounts.get((action,key),0)

    def require(action,key,expected):
        if amount(action,key)!=expected:
            raise AssertionError((action,key,amount(action,key),expected))

    inventory = {row["id"]:row for row in read("inventory")}
    for key,row in inventory.items():
        left = int(row["deposits"])-int(row["withdrawals"])
        if left!=int(row["left"]) or left!=amount("leftover",key):
            raise AssertionError("Incomplete stock record "+key)
    for item,maximum in (("ic2:forge_hammer",80),("ic2:cutter",60)):
        count = sum(int(row["count"]) for row in read("crafting") if row["output"]==item)
        used = amount("wear",item)
        if count*maximum-used!=int(inventory[item]["remaining_durability"]):
            raise AssertionError("Unpaid tool uses "+item)
        require("craft_return",item,used-amount("broken",item))

    produced = amount("EU","generator")
    consumed = sum(-n for (action,_),n in amounts.items() if action=="EU" and n<0)
    stored = sum(n for (action,_),n in amounts.items() if action=="EU:left")
    if not produced or produced!=consumed+stored:
        raise AssertionError("Unbalanced EU")
    require("EU","generator",amount("fuel","coal")*4000)
    require("ticks","furnace",amount("furnace_fuel","coal")*1600-amount("leftover_fuel","furnace_ticks"))
    require("EU","scanner_machine",-(2 if workshop else 1)*3300*256)
    require("EU","replicator",-(242+1200*copies)*512)
    amplified = (home/"scrap.scratch").exists()
    scrap = 833 if amplified else 0
    require("product:recycler","ic2:scrap",scrap)
    require("EU","recycler",-45*amount("feed:recycler","cobblestone"))
    require("amplifier","bonus_eu",scrap*25000)
    require("EU","matter_generator",scrap*25000-25000000)
    require("product:blast_furnace","ic2:steel_ingot",32)
    require("product:blast_furnace","ic2:slag",32)
    require("product:blast_furnace","ic2:fluid_cell",192)
    require("feed:blast_furnace","ic2:air_cell",192)
    require("product:canner","minecraft:bucket",2)
    require("recovered","ic2:reinforced_stone",5)
    require("portal","active",1)
    require("protected","ic2:uranium_fuel_rod",1+20*copies)
    require("reactor","rod_wear",1)
    require("fluid_mB","ic2:hot_coolant",8)
    require("fluid_mB","ic2:coolant",8)
    require("fluid_mB","ic2:uu_matter",25)
    require("UU_nB","retained",898407)
    require("UU_nB","spent",24101593)
    require("replicated","minecraft:diamond",1)
    require("leftover","minecraft:diamond",0 if workshop else 1)
    require("chest_sample",sample["item"],1)
    if workshop:
        expected = set("diamond_drill chainsaw electric_wrench electric_treetap electric_hoe "
                       "mining_laser nano_saber wind_meter obscurator advanced_scanner meter "
                       "nano_helmet nano_chestplate nano_leggings nano_boots iridium_drill".split())
        expected.update("bronze_"+n for n in "axe sword shovel hoe pickaxe helmet chestplate leggings boots".split())
        if quantum:
            expected.update("quantum_"+n for n in "helmet chestplate leggings boots".split())
        for name in expected:
            require("workshop","ic2:"+name,1)
        require("bronze","ingots",35)
        require("product:ore_washing_plant","ic2:purified_copper",3)
        require("product:ore_washing_plant","ic2:purified_tin",1)
        require("product:ore_washing_plant","minecraft:bucket",4)
        require("product:ore_washing_plant","ic2:small_copper_dust",6)
        require("product:ore_washing_plant","ic2:small_tin_dust",2)
        require("product:ore_washing_plant","ic2:stone_dust",4)
        require("wire_fuel","coal",1)
        require("wire_EU","drill",2200)
        require("wire_EU","storage",1200)
        require("wire_EU","raw_copper",600)
        require("product:solid_heat_generator","ic2:ashes",1)
        require("product:canner","ic2:uranium_fuel_rod",1+20*copies)
        require("load:power_reactor","ic2:quad_uranium_fuel_rod",5*copies)
        require("product:power_reactor","ic2:depleted_quad_uranium",5*copies)
        require("leftover","ic2:depleted_quad_uranium",5*copies)
        require("power_reactor","cycles",50000*copies)
        require("power_reactor","EU",120000000*copies)
        require("power_reactor","uu_mB",120*copies)
        require("replicated","ic2:iridium_ore",copies)
        require("ticks","replicator",242+1200*copies)
        print(f"PASS {target} IC2_WORKSHOP 35 bronze ingots, 4000 wired EU, {len(expected)} gear items, "
              f"{copies*120000000} nuclear EU, {copies} iridium ore copies",flush=True)
    print(f"PASS {target} IC2_CHESTS 12 pools x 512 rolls before/after reload, "
          f'{sample["item"]} at {sample["x"]},{sample["y"]},{sample["z"]}',flush=True)
    print(f"PASS {target} IC2_LATE reactor 8 mB returned, 1 diamond, 242 work ticks, "
          f"scrap={scrap}, EU={produced} spent={consumed} left={stored}",flush=True)
