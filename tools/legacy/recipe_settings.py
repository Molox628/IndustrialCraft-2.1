#!/usr/bin/env python3
"""Record filtered recipe effects on a separate IC2 Experimental 1.12.2 server."""
import argparse
import csv
import hashlib
import math
from pathlib import Path
from collections import Counter
import json
import tempfile
import probe
import sys

sys.path.insert(0, str(probe.ROOT / "tools"))
from private_reference import available, private_path

CONFIG = """[balance]
disableEnderChest = true
[recipes]
allowCoinCrafting = false
disable = minecraft:bucket, ic2:te@47, ic2:misc_resource#slag, minecraft:stone
purge = minecraft:tnt, minecraft:iron_ingot, ic2:te@3
"""
SELECTION = ("ic2:crafting@38", "ic2:te@3", "ic2:te@47", "ic2:misc_resource@5",
             "minecraft:bucket@0", "minecraft:iron_ingot@0", "minecraft:tnt@0",
             "minecraft:ender_chest@0", "minecraft:stone@0", "minecraft:diamond@0")


RULES = private_path("tools/legacy/crafting-uu-rules.tsv")
BASE = probe.TOOLS / "crafting-prices.tsv"


def all_outputs():
    with RULES.open() as source:
        rules = csv.DictReader(source,delimiter="\t",quoting=csv.QUOTE_NONE)
        return sorted({entry.split("*")[0] for row in rules for entry in json.loads(row["outputs"])})


def origins(path):
    # IC2 can craft vanilla items. Forge also expands vanilla ingredients with IC2 items.
    # Measure which transformations disappear when Rezepte sees every output disabled.
    allowed = Counter(path.read_text().splitlines()[1:])
    letters = []
    for row in RULES.read_text().splitlines()[1:]:
        resolver = row.split("\t",1)[0]
        if resolver == "RecyclerResolver":
            letters.append("S")
        elif allowed[row]:
            allowed[row] -= 1
            letters.append("V" if resolver=="RecipeResolver" else "R")
        else:
            assert resolver in ("MachineRecipeResolver","RecipeResolver","VanillaSmeltingResolver"), resolver
            letters.append("I")
    assert [row for row in allowed.elements() if not row.startswith("RecyclerResolver\t")]==[]
    assert Counter(letters) == dict(I=685,V=433,S=1,R=139), Counter(letters)
    return [hashlib.sha256(RULES.read_bytes()).hexdigest(), "".join(letters)]


def differences(path):
    with path.open() as source:
        prices = {r["pattern"]:r["value"] for r in csv.DictReader(source,delimiter="\t")}
    rows = ["pattern\tvalue"]
    with BASE.open() as source:
        for row in csv.DictReader(source,delimiter="\t"):
            key = row["pattern"]
            price = prices.pop(key,"Infinity")
            if not math.isclose(float(price),float(row["value"]),rel_tol=1e-10,abs_tol=1e-8):
                # Forge resolves equal paths in varying orders. Keep 12 significant
                # digits, two more than the comparison tolerance in ExperimentalUuTest.
                if math.isfinite(float(price)):
                    price=format(float(price),".12g")
                rows.append(f"{key}\t{price}")
    assert not prices
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("--accept-eula", action="store_true", required=True)
    parser.add_argument("--forge-dir", type=Path, default=probe.CACHE)
    parser.add_argument("--jdk", type=Path, default=probe.JDK)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--check", type=Path)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--origins",action="store_true")
    mode.add_argument("--changes",action="store_true")
    args = parser.parse_args()
    if args.origins and not available(RULES):
        return
    root = probe.ROOT / ".work/recipe-options"
    root.mkdir(parents=True, exist_ok=True)
    if args.check and args.output.resolve()==args.check.resolve():
        parser.error("Keep measurements separate from the reference")
    with tempfile.TemporaryDirectory(prefix="run-", dir=root) as folder:
        home = Path(folder)
        forge = args.forge_dir.resolve() / "forge-1.12.2-14.23.5.2859-universal.jar"
        print("Testing", args.jar, hashlib.sha256(args.jar.read_bytes()).hexdigest(), flush=True)
        probe.prepare(home, args.jar.resolve(), forge, args.jdk.resolve())
        (home/"config").mkdir(exist_ok=True)
        settings = "[recipes]\ndisable="+",".join(all_outputs())+"\n" if args.origins else CONFIG
        (home/"config/IC2.ini").write_text(settings,encoding="utf-8")
        probe.run_server(home, forge, args.jdk.resolve(), root / (home.name + ".log"))
        with (home/"prices.tsv").open() as source:
            prices = {r["pattern"].split("*")[0]:r["value"] for r in csv.DictReader(source,delimiter="\t")}
        with (home/"crafting.tsv").open() as source:
            results = [r["output"].split("*")[0] for r in csv.DictReader(source,delimiter="\t")]
        lines = ["pattern\tic2Crafting\tuuPrice"]
        for key in SELECTION:
            lines.append(f"{key}\t{results.count(key)}\t{prices.get(key,'Infinity')}")
        if args.origins:
            lines=origins(home/"uu-rules.tsv")
        if args.changes:
            lines=differences(home/"prices.tsv")
        args.output.parent.mkdir(parents=True,exist_ok=True)
        args.output.write_text("\n".join(lines)+"\n")
        if args.check and args.check.read_bytes()!=args.output.read_bytes():
            raise SystemExit(f"Different output set or prices: {args.output}")
        print(f"Recorded {len(lines)-1} rows in {args.output}")


if __name__=="__main__":
    main()
