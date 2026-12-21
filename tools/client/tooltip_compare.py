#!/usr/bin/env python3
"""Compare plain item tooltip text in catalog order. Include native text and technical lines."""
import argparse
from collections import Counter, defaultdict
import csv
from pathlib import Path
import sys

CATALOG = Path(__file__).resolve().parents[2] / "common/src/main/resources/ic2/creative.tsv"
MODES = ("normal", "advanced")


def read(path, size):
    groups = defaultdict(list)
    with path.open(encoding="utf-8") as source:
        for row in csv.DictReader(source, delimiter="\t", quoting=csv.QUOTE_NONE):
            slot, mode = int(row["index"]), row["mode"]
            lines = groups[slot, mode]
            if int(row["line"]) != len(lines) or slot not in range(size) or mode not in MODES:
                raise ValueError(f"Bad tooltip sequence at {path} {row}")
            lines.append(row["text"])
    if len(groups) != size * len(MODES):
        raise ValueError(f"Incomplete tooltip capture {path}: {len(groups)} entries")
    return groups


def compare(a, b):
    if a == b:
        return "exact"
    if a[1:] == b[1:]:
        return "title"
    if len(a) > 1 and len(b) == 1:
        return "missing_body"
    if len(b) > 1 and len(a) == 1:
        return "extra_body"
    return "different"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("legacy", type=Path)
    parser.add_argument("current", type=Path)
    parser.add_argument("--check",action="store_true",help="require measured machine, tool and upgrade descriptions")
    parser.add_argument("--catalog", type=Path, default=CATALOG)
    args = parser.parse_args()
    items = args.catalog.read_text(encoding="utf-8").splitlines()
    if len(items) != 628:
        raise ValueError("Expected 628 creative tab entries")
    legacy, current = [read(path, len(items)) for path in (args.legacy, args.current)]
    out = csv.writer(sys.stdout, delimiter="\t", lineterminator="\n")
    out.writerow(("index", "item", "mode", "comparison", "original", "actual"))
    required={"cutter","forge_hammer","wrench_new","upgrade_kit","crystal_memory","frequency_transmitter",
              "scanner","advanced_scanner","cropnalyzer"}
    exempt={"mass_fabricator","uu_assembly_bench","tank"}
    mismatches=[]
    for mode in MODES:
        counts = Counter()
        for index, item in enumerate(items):
            a, b = legacy[index, mode], current[index, mode]
            verdict = compare(a, b)
            key=item.split("\t")[0]
            name=key.removeprefix("ic2:")
            # The storage tanks and two unused Classic machines have localized text where
            # the original hardcoded English. Technical F3+H fields vary by Minecraft version.
            expected = name in required or name.endswith(("_upgrade","_block_cutting_blade")) or (index<110 and name not in exempt)
            if args.check and mode=="normal" and expected:
                # The precision wrench has six control lines before the native attribute section.
                # Leave differences in the latter visible in the full report above.
                if name=="wrench_new":
                    if len(a)<7 or a[:7]!=b[:7]:
                        mismatches.append((index,name))
                elif verdict!="exact":
                    mismatches.append((index,name))
            counts[verdict] += 1
            out.writerow((index, item.split("\t")[0], mode, verdict, " | ".join(a), " | ".join(b)))
        print(mode, dict(counts), file=sys.stderr)
    if mismatches:
        raise SystemExit(f"Description regressions: {mismatches}")


if __name__ == "__main__":
    main()
