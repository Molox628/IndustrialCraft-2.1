#!/usr/bin/env python3
"""Compare the six unrotated texture bindings of Experimental machines with the port.

Pass the original JAR or set IC2_ORIGINAL_JAR. Supply a port JAR to test a build.
An optional --report TSV lists every compared or excluded te.json variant.
"""
import argparse
import csv
import json
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from effects_compare import comparison, resource_arguments

SIDES = ("north", "east", "south", "west", "up", "down")
SKIP = {
    "invalid": "placeholder",
    **{n: "outside Experimental catalog" for n in ("lathe", "crucible", "burning_box", "crusher", "steam_engine")},
    **{n: "dynamic geometry" for n in ("wall", "cable", "detector_cable", "splitter_cable", "crop", "fluid_pipe")},
    "personal_chest": "separate cabinet and moving door",
    "luminator_flat": "single light panel",
}


class Assets:
    def __init__(self, resources):
        self.resources = resources

    def read(self, path):
        return self.resources.read("assets/ic2/" + path)

    def model(self, name):
        return json.loads(self.read(name + ".json"))

    def textures(self, path):
        model = self.model("models/" + path)
        parent = model.get("parent", "").removeprefix("minecraft:")
        textures = self.textures(parent[4:]) if parent.startswith("ic2:") else {}
        textures.update(model.get("textures", {}))
        if parent == "block/cube_all" or parent == "block/cube" and "all" in textures:
            textures.update(dict.fromkeys(SIDES, textures["all"]))
        elif parent in ("block/cube_bottom_top", "block/cube_column"):
            textures.update(dict.fromkeys(SIDES[:4], textures["side"]))
            if parent == "block/cube_column":
                textures.update(up=textures["end"], down=textures["end"])
            else:
                textures.update(up=textures["top"], down=textures["bottom"])
        return textures

    def png(self, ref):
        if not ref.startswith("ic2:"):
            raise ValueError(f"Unresolved IC2 texture {ref} in {self.resources.path}")
        return self.read("textures/" + ref[4:] + ".png")

    def north(self, name, active):
        states = self.model("blockstates/" + name)["variants"]
        selected = {"facing": "north", "lit": str(active).lower()}
        matches = []
        for key, state in states.items():
            values = dict(part.split("=") for part in key.split(",") if part)
            if values.items() <= selected.items():
                matches.append(state)
        if len(matches) != 1 or any(matches[0].get(axis, 0) for axis in ("x", "y")):
            raise ValueError(f"Expected one unrotated north model for {name}, active={active}")
        return matches[0]["model"].removeprefix("ic2:")


def compare(legacy, port):
    rows = []
    for key, old in legacy.model("blockstates/te")["variants"]["type"].items():
        name = key.removesuffix("_active")
        if name in SKIP:
            rows.append((key, "SKIP", old["model"], "", SKIP[name]))
            continue
        bound = port.north("scanner_machine" if name == "scanner" else name, name != key)
        before = legacy.textures("block/" + old["model"].removeprefix("ic2:"))
        after = port.textures(bound)
        bad = [f"{side} {before[side]} != {after[side]}" for side in SIDES
               if legacy.png(before[side]) != port.png(after[side])]
        rows.append((key, "FAIL" if bad else "PASS", old["model"], bound, ", ".join(bad)))
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    resource_arguments(parser)
    parser.add_argument("--report", type=Path)
    args = parser.parse_args()
    with comparison(args.original, args.port) as (old, new):
        rows = compare(Assets(old), Assets(new))
    if args.report:
        args.report.parent.mkdir(parents=True, exist_ok=True)
        with args.report.open("w", encoding="utf-8", newline="") as out:
            writer = csv.writer(out, delimiter="\t", lineterminator="\n")
            writer.writerow(("variant", "status", "original", "port", "detail"))
            writer.writerows(rows)
    failed = [f"{row[0]} {row[-1]}" for row in rows if row[1] == "FAIL"]
    if failed:
        raise SystemExit("FAIL\n" + "\n".join(failed))
    checked = sum(row[1] == "PASS" for row in rows)
    if checked != 169 or len(rows) != 189:
        raise SystemExit(f"Unexpected 2.8.222 coverage {checked}/{len(rows)}")
    print(f"PASS {checked * len(SIDES)} face textures on {checked} variants, {len(rows) - checked} excluded")


if __name__ == "__main__":
    main()
