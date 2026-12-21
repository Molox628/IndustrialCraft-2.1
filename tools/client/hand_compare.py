#!/usr/bin/env python3
"""Compare 628 actual item models in each hand, in first- and third-person views."""
import argparse
from collections import Counter
import csv
import math
from pathlib import Path
import sys


VIEWS = tuple(f"{person}_PERSON_{hand}_HAND" for person in ("FIRST", "THIRD") for hand in ("LEFT", "RIGHT"))
EXPECTED = {(index, view) for index in range(628) for view in VIEWS}
VANILLA_BLOCKS = {"minecraft:copper_ore", "minecraft:copper_block"}


def vanilla_mirror(item, view, before, after):
    """Only the two native copper models retain Minecraft's mirror about X."""
    if item not in VANILLA_BLOCKS or view != "THIRD_PERSON_LEFT_HAND":
        return False
    return all(abs((a if (j // 4 == 0) == (j % 4 == 0) else -a) - b) <= 1e-5
               for j, (a, b) in enumerate(zip(before, after)))


def poses(path):
    rows = {}
    with path.open(encoding="utf-8") as stream:
        reader = csv.reader(stream, delimiter="\t")
        expected = ["index", "view", "model"] + [f"m{row}{col}" for row in range(3) for col in range(4)]
        if next(reader) != expected:
            raise SystemExit(f"Unexpected hand pose schema in {path}")
        for index, view, model, *matrix in reader:
            key = (int(index), view)
            coords = tuple(map(float, matrix))
            if key in rows or len(coords) != 12 or not all(map(math.isfinite, coords)):
                raise SystemExit(f"Invalid hand pose {key} in {path}")
            rows[key] = (model, coords)
    if rows.keys() != EXPECTED:
        raise SystemExit(f"Expected all 628 items in four views in {path}")
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("original", type=Path)
    parser.add_argument("current", type=Path)
    policy = parser.add_mutually_exclusive_group()
    policy.add_argument("--strict", action="store_true", help="fail on any unequal matrix")
    policy.add_argument("--check", action="store_true", help="require equality except the two vanilla copper block mirrors")
    args = parser.parse_args()
    old, new = poses(args.original), poses(args.current)
    catalog = Path(__file__).resolve().parents[2] / "common/src/main/resources/ic2/creative.tsv"
    items = [line.split("\t")[0] for line in catalog.read_text().splitlines()]
    changed = Counter()
    distinct = set()
    vanilla = set()
    print("index\titem\tview\tlegacyModel\tmaxDifference\tcoefficient\texpected\tactual")
    for key in sorted(old):
        index, view = key
        name, before = old[key]
        item, after = new[key]
        if item != items[index]:
            raise SystemExit(f"Creative catalog moved at {index}, expected {items[index]}, got {item}")
        delta, position = max((abs(a - b), i) for i, (a, b) in enumerate(zip(before, after)))
        if delta <= 1e-5:
            continue
        print(index, item, view, name, delta, f"m{position//4}{position%4}",
              before[position], after[position], sep="\t")
        distinct.add(index)
        if vanilla_mirror(item, view, before, after):
            vanilla.add(item)
        changed[view] += 1
    total = sum(changed.values())
    print(f"Matches {len(old)-total}/{len(old)}, {len(distinct)} creative entries differ", file=sys.stderr)
    for view in VIEWS:
        print(f"{view} {changed[view]} changed", file=sys.stderr)
    if vanilla:
        print("Native copper mirrors:", ", ".join(sorted(vanilla)), file=sys.stderr)
    if (args.strict and total) or (args.check and total != len(vanilla)):
        raise SystemExit("Baked hand poses differ")


if __name__ == "__main__":
    main()
