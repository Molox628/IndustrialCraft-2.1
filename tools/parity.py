#!/usr/bin/env python3
"""Generate the original registry -> port index. A matched name never implies equal behaviour."""
import argparse
from collections import Counter, defaultdict
import csv
import io
import json
import os
from hashlib import sha256
from pathlib import Path
import re
from zipfile import ZipFile, Path as ZipPath

from asset_index import archive
from check_jars import INDEX, RECIPE, import_index, imported_files
from crafting_coverage import audit, read_tsv
from private_reference import private_path

ROOT = Path(__file__).resolve().parents[1]
DEFAULT = ROOT / "reference"
COVERAGE = ROOT / "COVERAGE.tsv"
COVERAGE_SHA = "935bbdc778bf0977918e2b08ed75745d9a83dec640adfbdf3170a9f241025136"
CONFIG_INDEX = ROOT / "tools/te-recipe-sources.tsv"
EXPECTED = dict(BLOCKS=33, ITEMS=169, TE_BLOCKS=114, CROPS=52, ENTITIES=10, RECIPES=435)
RENAME = {"leaves": "rubber_leaves", "sapling": "rubber_sapling", "glass": "reinforced_glass",
          "fence": "iron_fence", "scaffold": "iron_scaffold"}
# These are examples of families, not a guarantee that every legacy subtype exists.
FAMILIES = dict(boat=r".+_boat", cover=r"pump_(lv|mv)_cover", sheet=r"(resin|rubber|wool)_sheet",
                painter=r"painter(_[a-z_]+)?", scaffold=r"(iron|wood)_scaffold", cable=r".+_cable", pipe=r"(bronze|steel)_pipe_.+", crushed=r"crushed_.+",
                purified=r"purified_.+", dust=r".+_dust", plate=r".+_plate", ingot=r".+_ingot",
                casing=r".+_casing", upgrade=r".+_upgrade", tfbp=r"tfbp_.+",
                block_cutting_blade=r".+_block_cutting_blade", booze_mug=r"booze_mug_.+",
                cell=r".+_cell", resource=r".+_(ore|block)")
FLUIDS = set("air biogas biomass construction_foam coolant creosote distilled_water heavy_water hot_coolant "
             "hot_water hydrogen milk oxygen pahoehoe_lava steam superheated_steam uu_matter weed_ex".split())


def require(ok, reason):
    if not ok:
        raise SystemExit("FAIL " + reason)


def table(*rows):
    out = io.StringIO()
    csv.writer(out, delimiter="\t", lineterminator="\n").writerows(rows)
    return out.getvalue()


def te_index(config):
    rows = []
    for name in ("shaped_recipes.ini", "shapeless_recipes.ini"):
        for line, text in enumerate((config / name).read_text(encoding="utf-8").splitlines(), 1):
            match = re.search(r"=\s*ic2:te#([a-z0-9_]+)", text)
            if match and not text.lstrip().startswith((";", "#", "//")):
                rows.append((match[1], name, line))
    return table(("type", "config", "line"), *sorted(rows))


def family(name, available):
    return sorted(k for k in available if re.fullmatch(FAMILIES[name], k))


def mapping(kind, name, blocks, items, crops):
    if kind == "TE_BLOCKS":
        if name == "invalid":
            return "sentinel", []
        if name in ("scanner", "crop"):
            return "renamed", ["scanner_machine" if name == "scanner" else "crop_stick"]
        if name in ("cable", "fluid_pipe"):
            return "family", family("pipe" if name == "fluid_pipe" else name, blocks)
        return ("same_id", [name]) if name in blocks else ("missing", [])
    if kind == "CROPS":
        return ("crop_card", [name]) if name in crops else ("missing", [])
    if kind == "ENTITIES":
        if name in ("carbon_boat","electric_boat","rubber_boat","dynamite","sticky_dynamite"):
            return "entity_id", ["dynamite_sticky" if name=="sticky_dynamite" else name]
        return "entity_review", []
    available = blocks if kind == "BLOCKS" else items
    if name == "te":
        return "see_TE_BLOCKS", []
    if name in FLUIDS:
        cell = ("cf" if name == "construction_foam" else name) + "_cell"
        return ("cell_only", [cell]) if cell in items else ("fluid_review", [])
    if name in ("scaffold","painter"):
        return "family", family(name,available)
    if name in available:
        return "same_id", [name]
    if name in RENAME and RENAME[name] in available:
        return "renamed", [RENAME[name]]
    if name in FAMILIES:
        return "family", family(name, available)
    return "needs_mapping", []


def coverage_index():
    # Without the local Forge capture, only attest the reviewed mapping. Never infer slot equality.
    require(sha256(COVERAGE.read_bytes()).hexdigest() == COVERAGE_SHA, "unreviewed COVERAGE.tsv fingerprint")
    print("PASS reviewed COVERAGE.tsv fingerprint")
    return {row["original"]: (row["lookup_only"], row["candidate_26_4"], row["original_output"],
                              list(filter(None, row["recipe_files_26_4"].split(","))))
            for row in read_tsv(COVERAGE) if row["registry"] == "RECIPES"}


def check_crafting(index, craft, recipes, items):
    require(Counter(row[0] for row in craft.values()) ==
            {"slot_pattern": 428, "dynamic": 2, "recharge": 3, "vanilla_copper": 2},
            "unexpected crafting coverage")
    covered = set()
    for key, (status, target, stack, names) in craft.items():
        if target and not target.startswith("minecraft:"):
            require(target in items, f"{key} output not registered: {target}")
        require(bool(names) == (status != "vanilla_copper"), f"invalid recipe links for {key}")
        for name in names:
            covered.add(name)
            require(RECIPE + name + ".json" in index, f"unknown recipe file for {key}: {name}")
            if not recipes:
                continue
            recipe = recipes[name]
            if status in ("dynamic", "recharge"):
                require(recipe["type"] == "ic2:" + name, f"unexpected dynamic recipe for {key}")
            else:
                result = recipe["result"]
                require(result["id"].removeprefix("ic2:") == target
                        and result.get("count", 1) == int(stack.rsplit("*", 1)[1]), f"wrong result for {key}")
    paths = {p[len(RECIPE):-5] for p in index if p.startswith(RECIPE)}
    smelting = {p for p in paths if p.startswith("smelt_")}
    require(len(smelting) == 26 and paths - covered == smelting | {"special/foreign_copper"},
            "import index and crafting coverage differ")


def generate(reference, write=False):
    original = list(csv.reader((reference / "registries.tsv").read_text().splitlines(), delimiter="\t"))
    require(Counter(row[0] for row in original) == EXPECTED, "unexpected 1.12.2 registry sizes")
    require(len({tuple(row) for row in original}) == len(original), "duplicate registry entry")
    source = defaultdict(list)
    for row in csv.DictReader(CONFIG_INDEX.read_text().splitlines(), delimiter="\t"):
        source[row["type"]].append(row["config"] + "#" + row["line"])
    require(len(source) == 101 and sum(map(len, source.values())) == 106, "incomplete te recipe index")
    with ZipFile(ROOT / "build/libs/ic2-26.4-fabric.jar") as jar:
        def names(group):
            prefix = "assets/ic2/" + group + "/"
            return {p[len(prefix):-5] for p in jar.namelist() if p.startswith(prefix) and p.endswith(".json")}
        blocks, items = names("blockstates"), names("items")
        index = import_index(jar.read(INDEX))
        require(index.keys().isdisjoint(jar.namelist()), "imported data bundled in Fabric")
    files = imported_files(index)
    recipes_by_path = {p[len(RECIPE):-5]: json.loads(files[p]) for p in sorted(files) if p.startswith(RECIPE)}
    machine_reference = reference / "machine-recipes.tsv"
    if not machine_reference.is_file():
        machine_reference = private_path("reference/machine-recipes.tsv")
    if files:
        machine_rows = csv.DictReader(files["ic2/machine-recipes.tsv"].decode().splitlines(), delimiter="\t")
        lines = {int(row["line"]) for row in machine_rows if row["line"].isdigit()}
        require(lines == set(range(2, 357)), "unexpected machine recipe line numbers")
        if machine_reference.is_file():
            require(len(machine_reference.read_text().splitlines()) == len(lines) + 1,
                    "machine recipe line numbers do not cover the reference")
            print("PASS 355 original machine recipe line numbers")
        else:
            print("SKIP comparison with private machine capture (355 imported line IDs verified)")
    else:
        print("SKIP machine table contents, set IC2_ORIGINAL_JAR to check local data")
    crop_java = ROOT / "common/src/main/java/ic2/port/crops/Crop.java"
    crops = {c.lower() for c in re.findall(r"(?m)^    ([A-Z_0-9]+)\(\d", crop_java.read_text())}
    require(crops == {r[1][4:] for r in original if r[0] == "CROPS"}, "crop card IDs")
    crafting = private_path("tools/legacy/crafting.tsv")
    if recipes_by_path and crafting.is_file():
        craft = audit(ROOT / "tools", original, recipes_by_path, items, crafting=crafting)
        print("PASS crafting slot masks against private capture")
    else:
        require(not write, "--write requires IC2_ORIGINAL_JAR and a private crafting capture")
        craft = coverage_index()
        print("SKIP crafting slot comparison, requires imported recipes and private capture")
    check_crafting(index, craft, recipes_by_path, items)
    outputs = defaultdict(list)
    if recipes_by_path:
        for path, recipe in recipes_by_path.items():
            result = recipe.get("result", {}).get("id", "")
            if result.startswith("ic2:"):
                outputs[result[4:]].append(path)
    else:
        by_target = defaultdict(set)
        for _, target, _, names in craft.values():
            by_target[target].update(names)
        for target, names in by_target.items():
            outputs[target] = sorted(names)
    require(set(craft) == {r[1] for r in original if r[0] == "RECIPES"}, "crafting IDs")
    config_counts = Counter({("scanner_machine" if name == "scanner" else name): len(refs)
                             for name, refs in source.items()})
    runtime_counts = Counter(target for _, target, stack, _ in craft.values() if stack.startswith("ic2:te@"))
    require(config_counts == runtime_counts, "TE outputs in Forge and the original configs differ")
    dynamic = read_tsv(ROOT / "tools/legacy/crafting-dynamic.tsv")
    sample_ids = {key for key, (status, *_) in craft.items() if status in ("dynamic", "recharge")}
    require(len(dynamic) == 5 and {r["id"] for r in dynamic} == sample_ids and
            all(r["output"] != "empty" and r["outputNbt"] and json.loads(r["inputs"]) for r in dynamic),
            "missing special crafting samples")
    print("RECIPES", dict(Counter(v[0] for v in craft.values())))
    variants = defaultdict(set)
    for row in read_tsv(ROOT / "tools/variants.tsv"):
        if row["candidate"].removeprefix("ic2:") in items:
            variants[row["family"]].add(row["candidate"][4:])
    rows = []
    matched = set()
    for kind, key, *meta in original:
        name = key.split(":")[-1]
        if kind == "RECIPES":
            status, target, stack, recipes = craft[key]
            rows.append((kind, key, "", status, target, "", ",".join(recipes), stack))
            continue
        status, ids = mapping(kind, name, blocks, items, crops)
        if kind in ("ITEMS", "BLOCKS") and name in variants:
            status, ids = "family", sorted(variants[name])
        if status in ("family", "renamed"):
            require(ids and set(ids) <= items, f"missing variant for {kind} {key}")
        if kind == "TE_BLOCKS":
            require(status != "missing", f"unmapped TE {name}")
        refs, recipes = [], []
        if kind == "TE_BLOCKS":
            require(set(ids) <= blocks, f"missing block for {key}")
            if name in source:
                refs = source[name]
                recipes = [p for target in ids for p in outputs.get(target, [])]
                require(recipes, "no recipe producing " + name)
                matched.add(name)
        rows.append((kind, key, ",".join(meta), status, ",".join(ids), ",".join(refs), ",".join(recipes), ""))
    require(matched == source.keys(), "unknown TE in source recipes")
    print(f"Indexed {len(original)} original keys, {len(matched)} TE recipe outputs and {len(index)} import paths")
    print("TE_BLOCKS", dict(Counter(r[3] for r in rows if r[0] == "TE_BLOCKS")))
    return table(("registry", "original", "original_meta", "lookup_only", "candidate_26_4", "original_te_source", "recipe_files_26_4", "original_output"), *rows)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reference", type=Path, default=DEFAULT)
    parser.add_argument("--config", type=Path, help="verify or regenerate TE source locations from 1.12.2 assets/ic2/config")
    parser.add_argument("--write", action="store_true", help="regenerate the checked-in index after reviewing changes")
    args = parser.parse_args()

    def update(path, contents):
        if args.write:
            path.write_text(contents, encoding="utf-8")
        else:
            require(path.read_text(encoding="utf-8") == contents, f"{path.name} out of date. Review and run tools/parity.py --write")

    if args.config:
        update(CONFIG_INDEX, te_index(args.config))
    elif os.getenv("IC2_ORIGINAL_JAR"):
        with archive(os.environ["IC2_ORIGINAL_JAR"]) as original:
            update(CONFIG_INDEX, te_index(ZipPath(original, "assets/ic2/config/")))
    update(COVERAGE, generate(args.reference, args.write))
