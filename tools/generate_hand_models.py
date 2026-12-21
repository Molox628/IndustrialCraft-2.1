#!/usr/bin/env python3
"""Restore Forge's explicit left-hand transforms after all subsystem resource generators."""
import argparse
import csv
import json
from pathlib import Path

from client.hand_compare import poses, VANILLA_BLOCKS

TOOLS = Path(__file__).resolve().parent
RESOURCE = TOOLS.parent / "common/src/main/resources"
PREFIX = "assets/ic2/"

# In the original Forge block and fluid models both physical hands used the right-hand matrix.
# 26.4 mirrors translation X, rotation Y and rotation Z on the left, so pre-invert just these axes.
BLOCK = {"rotation": [75, -45, 0], "translation": [0, 2.5, 0], "scale": [.375] * 3}
FLUID = {"rotation": [0, 90, -25], "translation": [-1.13, 3.2, 1.13], "scale": [.68] * 3}


def model_names(item):
    if item["type"] == "minecraft:select":
        for case in item["cases"]:
            yield from model_names(case["model"])
        yield from model_names(item["fallback"])
    elif item["type"] == "minecraft:model" and item["model"].startswith("ic2:"):
        yield item["model"][4:]
    else:
        raise SystemExit(f"Unexpected hand model {item}")


def assignments(read):
    captured = poses(TOOLS / "legacy/hand-poses.tsv")
    with (TOOLS / "legacy/creative.tsv").open(encoding="utf-8") as source:
        old = [row["item"] for row in csv.DictReader(source, delimiter="\t")]
    ids = [row.split("\t")[0] for row in (RESOURCE / "ic2/creative.tsv").read_text().splitlines()]
    if len(ids) != 628 or len(ids) != len(old):
        raise SystemExit("Unexpected creative inventory size")
    result = {}
    for (i, view), (legacy, left) in captured.items():
        if legacy != old[i]:
            raise SystemExit(f"Legacy item order differs at {i}")
        if "LEFT" not in view or ids[i] in VANILLA_BLOCKS:
            continue
        right = captured[i, view.replace("LEFT", "RIGHT")][1]
        # No correction for the ordinary mirrored variants or for a symmetric matrix.
        if max(abs(a - b) for a, b in zip(left, right)) > 1e-5 or abs(left[2]) < 1e-5:
            continue
        if view == "THIRD_PERSON_LEFT_HAND" and abs(left[2] + .85) < 1e-5:
            continue  # minecraft:item/handheld already supplies that left-hand transform.
        if view == "THIRD_PERSON_LEFT_HAND" and abs(left[2] - .265165) < 1e-5:
            correction = ("thirdperson_lefthand", BLOCK)
        elif view == "FIRST_PERSON_LEFT_HAND" and abs(left[2] + .68) < 1e-5:
            correction = ("firstperson_lefthand", FLUID)
        else:
            raise SystemExit(f"Unrecognised legacy matrix at {i} / {view}")
        if not ids[i].startswith("ic2:"):
            raise SystemExit(f"Cannot override an external model for {ids[i]}")
        item = read(PREFIX + "items/" + ids[i][4:] + ".json")
        for name in model_names(item["model"]):
            path = PREFIX + "models/" + name + ".json"
            if result.setdefault(path, correction) != correction:
                raise SystemExit(f"Ambiguous pose for {path}")
    if len(result) != 160 or sum(value == FLUID for _, value in result.values()) != 18:
        raise SystemExit("Expected 142 block and 18 fluid models")
    return result


def update(read, write=None):
    changed = []
    for path, (view, expected) in assignments(read).items():
        model = read(path)
        display = model.setdefault("display", {})
        if display.get(view) != expected:
            display[view] = expected
            changed.append((path, model))
    if changed and write is None:
        raise SystemExit(f"Wrong left-hand pose in {len(changed)} models including {changed[0][0]}")
    for path, model in changed:
        write(path, model)
    return len(changed)


def verify(resources):
    update(lambda name: json.loads(resources[name]))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="read only, fail on missing corrections")
    args = parser.parse_args()

    def write(path, model):
        (RESOURCE / path).write_text(json.dumps(model, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    count = update(lambda path: json.loads((RESOURCE / path).read_bytes()), None if args.check else write)
    print(f"PASS 142 block and 18 fluid poses, {count} updated")


if __name__ == "__main__":
    main()
