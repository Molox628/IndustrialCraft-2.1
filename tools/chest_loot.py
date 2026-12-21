#!/usr/bin/env python3
"""Convert Ic2Loot's 12 named 1.12.2 pools. Without --source use the bundled original weights."""
import argparse
import csv
import io
import json
from pathlib import Path

TOOLS = Path(__file__).resolve().parent
FIXTURE = TOOLS/"legacy/chest-pools.tsv"
OUTPUT = TOOLS.parent/"common/src/main/resources/data/ic2/loot_table/chests"
REMAP = {
    ("ic2:ingot", 1): "ic2:bronze_ingot",
    ("ic2:ingot", 2): "minecraft:copper_ingot",
    ("ic2:ingot", 6): "ic2:tin_ingot",
    ("ic2:misc_resource", 1): "ic2:iridium_ore",
    ("ic2:misc_resource", 2): "ic2:iridium_shard",
    ("ic2:sapling", 0): "ic2:rubber_sapling",
}


def limits(value):
    return (value,value) if isinstance(value,int) else (value["min"],value["max"])


def original(folder):
    text = io.StringIO()
    writer = csv.writer(text, delimiter="\t", lineterminator="\n")
    writer.writerow("table rolls_min rolls_max item data weight count_min count_max".split())
    files = sorted(folder.glob("*.json"))
    if len(files)!=12:
        raise ValueError(f"Expected the 12 original IC2 chest tables in {folder}")
    for file in files:
        pool, = json.loads(file.read_text())["pools"]
        assert pool["name"]=="ic2" and set(pool)=={"name","entries","rolls"}
        for item in pool["entries"]:
            assert item["type"] in ("item","empty")
            meta, count = 0, 1
            for modifier in item.get("functions",[]):
                if modifier["function"]=="set_count":
                    count = modifier["count"]
                elif modifier["function"]=="set_data":
                    meta = modifier["data"]
                else:
                    raise ValueError(modifier)
            writer.writerow([file.stem,*limits(pool["rolls"]),item.get("name","-"),meta,
                             item["weight"],*limits(count)])
    return text.getvalue()


def uniform(low, high):
    return low if low==high else {"type":"minecraft:uniform","min":low,"max":high}


def convert(text):
    pools = {}
    for row in csv.DictReader(io.StringIO(text),delimiter="\t"):
        rolls = uniform(int(row["rolls_min"]),int(row["rolls_max"]))
        pool = pools.setdefault(row["table"],{"rolls":rolls,"entries":[]})
        assert pool["rolls"]==rolls
        name, meta = row["item"],int(row["data"])
        item = {"type":"minecraft:empty" if name=="-" else "minecraft:item","weight":int(row["weight"])}
        if name!="-":
            if meta and (name,meta) not in REMAP:
                raise ValueError(row)
            item["name"] = REMAP.get((name,meta),name)
            count = uniform(int(row["count_min"]),int(row["count_max"]))
            if count!=1:
                item["modifier"] = {"type":"minecraft:set_count","count":count}
        pool["entries"].append(item)
    if len(pools)!=12:
        raise ValueError("Incomplete loot fixture")
    return {name:{"type":"minecraft:chest","pools":[pool]} for name,pool in pools.items()}


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--source",type=Path,help="1.12.2 assets/ic2/loot_tables/chests")
    cli.add_argument("--check",action="store_true")
    args = cli.parse_args()
    fixture = original(args.source) if args.source else FIXTURE.read_text()
    if args.check and fixture!=FIXTURE.read_text():
        raise SystemExit("Loot fixture differs from the original")
    if not args.check:
        OUTPUT.mkdir(parents=True,exist_ok=True)
        if args.source:
            FIXTURE.write_text(fixture)
    for name,table in convert(fixture).items():
        file = OUTPUT/(name+".json")
        if args.check:
            if json.loads(file.read_text())!=table:
                raise SystemExit(f"Incorrect loot entries in {file}")
        else:
            file.write_text(json.dumps(table,indent=2)+"\n")
    print("PASS 12 IC2 loot pools")


if __name__=="__main__":
    main()
