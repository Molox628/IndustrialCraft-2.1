"""Check success markers from the two 26.4 server logs against original recipe keys."""
import argparse
import csv
from pathlib import Path
import re
import sys

from crafting_coverage import read_tsv
from crafting_examples import examples, TOOLS
from private_reference import CRAFTING, available


def report(fabric, neoforge, stream):
    recipes = read_tsv(CRAFTING)
    grids = {key: (item, count) for key, _, item, count in examples()}
    dynamic = {row["id"]: row for row in read_tsv(TOOLS / "legacy/crafting-dynamic.tsv")}
    all_keys = {r["id"] for r in recipes}
    if len(recipes) != 435 or len(all_keys) != 435 or len(grids) != 430 or len(dynamic) != 5 or set(grids) | set(dynamic) != all_keys:
        raise ValueError("The original registry and the server scenarios disagree")
    results = []
    for log in (fabric, neoforge):
        raw = log.read_text(encoding="utf-8")
        results.append(set(re.findall(r"\[Server\] ((?:GRID|IC2_SPECIAL)_\d+_OK)\s*$", raw, re.M)))
    writer = csv.writer(stream, delimiter="\t", lineterminator="\n")
    writer.writerow(["legacy_id", "legacy_example", "expected_26_4", "server_marker", "fabric", "neoforge"])
    passed = 0
    for row in recipes:
        key = row["id"]
        src = dynamic.get(key, row)["output"]
        if key in grids:
            item, count = grids[key]
            expected = f"{item}*{count}"
            name = "GRID"
        else:
            expected = src.split("@")[0] + "*" + src.rsplit("*", 1)[1]
            name = "IC2_SPECIAL"
        marker = name + "_" + key.split(":")[1] + "_OK"
        flags = ["PASS" if marker in seen else "MISSING" for seen in results]
        writer.writerow([key, src, expected, marker, *flags])
        passed += flags == ["PASS", "PASS"]
    return passed


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("fabric", type=Path)
    parser.add_argument("neoforge", type=Path)
    args = parser.parse_args()
    if not available(CRAFTING):
        raise SystemExit(0)
    count = report(args.fabric, args.neoforge, sys.stdout)
    print(f"Matched {count}/435 reference crafting examples on both servers", file=sys.stderr)
    sys.exit(0 if count == 435 else 1)
