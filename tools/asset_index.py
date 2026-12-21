#!/usr/bin/env python3
"""Check the asset map, optionally verifying every entry against a local distribution."""
import argparse
from collections import Counter
import csv
from hashlib import sha256
from io import BytesIO
import os
from pathlib import Path, PurePosixPath
import re
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
RESOURCES = ROOT / "common/src/main/resources"
INDEX = RESOURCES / "ic2/legacy-assets.tsv"
ORIGINAL_SHA256 = "f96b1886b6d060b308fb811029d5c5cc76deb17b835aa368dcb6071f2de290d4"
EXPECTED = {".png": 1494, ".ogg": 66, ".mcmeta": 29}
FIXTURES = ROOT / "common/build/private-test-assets"


def archive(jar):
    data = Path(jar).read_bytes()
    if sha256(data).hexdigest() != ORIGINAL_SHA256:
        raise SystemExit("Expected the unmodified industrialcraft-2-2.8.222-ex112.jar")
    return ZipFile(BytesIO(data))


def assets(index, original=None):
    mapped = {}
    for dst, src, length, digest in csv.reader(index.splitlines(), delimiter="\t"):
        if (dst in mapped or ".." in dst or not re.fullmatch(
                r"assets/ic2/(textures/[a-z0-9_./-]+\.png(?:\.mcmeta)?|sounds/[a-z0-9_./-]+\.ogg)", dst)
                or not src.startswith(("assets/ic2/textures/", "ic2/sounds/")) or ".." in src
                or not re.fullmatch(r"[0-9a-f]{64}", digest) or int(length) < 1):
            raise ValueError(f"Bad asset map for {dst}")
        # None indicates an externally supplied asset. Never synthesize pixels to pass checks.
        data = original.read(src) if original is not None else None
        if data is not None and (len(data) != int(length) or sha256(data).hexdigest() != digest):
            raise ValueError(f"Invalid content for {dst}")
        mapped[dst] = data
    if Counter(PurePosixPath(k).suffix for k in mapped) != EXPECTED:
        raise ValueError("Incomplete asset map")
    return mapped


# Keep this reference selection independent of the generated table and the Java importer.
PANELS = """
blast_furnace block_cutter centrifuge coke_kiln coke_kiln_grate coke_kiln_hatch
compressor electric_furnace extractor generator geo_generator induction_furnace
iron_furnace kinetic_generator macerator mass_fabricator metal_former nuke
ore_washing_plant personal_chest reactor_fluid_port recycler rt_generator
semifluid_generator solar_generator solid_canner solid_heat_generator
steam_repressurizer stirling_generator water_generator wind_generator
""".split()


def layouts(original):
    return {name: original.read(f"assets/ic2/guidef/{name}.xml") for name in sorted(PANELS)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", nargs="?", default=os.getenv("IC2_ORIGINAL_JAR"))
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check", action="store_true", help="require the original JAR for a full check")
    mode.add_argument("--fixtures", action="store_true", help="fill the private test resource directory")
    args = parser.parse_args()
    index = INDEX.read_text(encoding="utf-8")
    if not args.jar:
        if args.check or args.fixtures:
            parser.error("provide a local IC2_ORIGINAL_JAR")
        print("Asset map entries:", len(assets(index)))
        return
    with archive(args.jar) as source:
        files = assets(index, source)
        files.update({f"assets/ic2/guidef/{name}.xml": data for name, data in layouts(source).items()})
    if args.fixtures:
        for name, data in files.items():
            dest = FIXTURES / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_bytes(data)
    print(f"Verified {len(files)} private test assets")


if __name__ == "__main__":
    main()
