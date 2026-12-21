#!/usr/bin/env python3
"""Verify the public export, optionally checking byte matches against a private IC2 JAR."""
import argparse
from hashlib import sha256
import json
import os
from pathlib import Path, PurePosixPath
import subprocess
from zipfile import ZipFile

from asset_index import archive
from check_jars import INDEX, RECIPE, TABLES, import_index, imported_files

ROOT = Path(__file__).resolve().parents[1]
DIST = ROOT / "build/distributions/ic2.1-26.4-sources.zip"
WRAPPER = "gradle/wrapper/gradle-wrapper.jar"
WRAPPER_SHA = "238e777fcddd7e34f9708186085def2abd6e08e658505b38718d79d74c21abd5"
SOURCE_INDEX = "common/src/main/resources/" + INDEX
REQUIRED = {SOURCE_INDEX, "COVERAGE.tsv", "tools/check_jars.py", "tools/private_reference.py", WRAPPER, ".gitattributes", "README.md", "NOTICE.md", "build.gradle", ".github/workflows/verify.yml",
            "gradlew", ".gitignore", "reference/registries.tsv", "tools/check_publication.py"}
# Detect relocated captures too, even in a clean public checkout with no private inputs.
CAPTURES = {
    "machine-recipes.tsv": "6abd54328918e909061fba76fa65792093014c05d933837fe8e9f674bd72e980",
    "crafting.tsv": "e9ebe013bbf0576cf3365f8661f30832699d77c2bf69f7c7b8c3b9dfe323286f",
    "crafting-uu-rules.tsv": "72b4d66f1fcf5180e74afd419fdd8b84ec0405ca07995e5668cfe777adb6178a",
    "crafting-uu-input.tsv": "f9466c9160c2246d110e41f9964138ce6ca37d2a2ac26864c22fc6e329743447",
    "crafting-patterns.tsv": "5a19133c1f59b2395f680e23bdc6058c2b878fe73ec6909e3859d028bc202b0a",
    "screens.tsv": "48b3edc41ff14fbd748b63c9d64f26e613c9fb9a4a99ed878d2e8c2980745ca1",
    "slot-rules.tsv": "9d887654d0909396610187a978faf668528b5638119dae754741b12edbac8e00",
}
PRIVATE_TABLES = set(CAPTURES) | {PurePosixPath(name).name for name in TABLES}
PRIVATE = {"build", ".work", ".gradle", ".git", ".idea", "run", "logs", "__pycache__", "saves"}
FORBIDDEN = (RECIPE, "assets/ic2/textures/", "assets/ic2/sounds/", "assets/ic2/guidef/", "assets/ic2/lang_ic2/",
             "assets/ic2/config/", "ic2/import/", "ic2/classic-", "ic2/core/", "industrialcraft-2-2.")


def require(ok, message):
    if not ok:
        raise SystemExit(f"FAIL {message}")


def baseline(path):
    if not path:
        return set(), set(), set()
    with archive(path) as jar:
        hashes = {sha256(jar.read(info)).hexdigest() for info in jar.infolist() if info.file_size}
        comments = {line.strip() for line in jar.read("assets/ic2/config/general.ini").decode().splitlines()
                    if line.strip().startswith(";") and len(line.strip()) > 12}
        labels = set()
        for locale in ("en_us", "ru_ru"):
            lines = jar.read(f"assets/ic2/lang_ic2/{locale}.properties").decode().splitlines()
            labels.update(line.split("=", 1)[1].strip() for line in lines if "=" in line and not line.startswith("#"))
        return hashes, comments, labels


def inspect(name, data, source, reference, private_hashes):
    path = PurePosixPath(name)
    require(not path.is_absolute() and ".." not in path.parts and "\\" not in name
            and path.as_posix() == name and not PRIVATE.intersection(path.parts), name)
    require(not any(s in name for s in FORBIDDEN) and path.name not in PRIVATE_TABLES, name)
    digest = sha256(data).hexdigest()
    require(digest not in private_hashes, f"matched private data in {name}")
    require(not path.name.startswith(".env") and not name.endswith((".zip", ".ogg", ".png.mcmeta", ".log",
            ".pem", ".key", ".jks", ".p12", ".pyc", ".bak", ".xml")), name)
    if name.endswith(".jar"):
        require(source and name == WRAPPER and digest == WRAPPER_SHA, name)
    elif data.startswith(b"PK\x03\x04"):
        raise SystemExit(f"FAIL unexpected archive {name}")
    if name.endswith(".png") or data.startswith(b"\x89PNG"):
        require(name == ("common/src/main/resources/" if source else "") + "ic2/pending.png", name)
    if data.startswith(b"\xca\xfe\xba\xbe") or name.endswith(".class"):
        require(not source and name.startswith(("ic2/port/", "ic2/api/")), name)
    require(not data.startswith(b"OggS"), name)
    hashes, comments, labels = reference
    if hashes:
        require(digest not in hashes, f"matched original file {name}")
        if name.endswith("/general.ini"):
            require(not comments.intersection(s.strip() for s in data.decode().splitlines()), f"config prose {name}")
        if name.endswith(".json") and ("assets/ic2/lang/" in name or name.endswith(("-en_us.json", "-ru_ru.json"))):
            matches = labels.intersection(json.loads(data).values())
            require(not matches, f"{len(matches)} legacy language values in {name}")


def check_zip(path, source, reference):
    names = set()
    with ZipFile(path) as archive_file:
        index_path = "ic2.1/" + SOURCE_INDEX if source else INDEX
        require(index_path in archive_file.namelist(), "missing import manifest in " + path.name)
        index = import_index(archive_file.read(index_path))
        private_hashes = set(CAPTURES.values()) | {digest for _, digest in index.values()}
        if source:
            imported_files(index)
        for info in archive_file.infolist():
            if info.is_dir():
                continue
            name = info.filename
            if source:
                require(name.startswith("ic2.1/"), name)
                name = name[len("ic2.1/"):]
            require(name not in names and (info.external_attr >> 28) != 10, f"duplicate or link {name}")
            names.add(name)
            inspect(name, archive_file.read(info), source, reference, private_hashes)
    if source:
        require(REQUIRED <= names, f"missing sources {sorted(REQUIRED - names)}")
    print(f"PASS {path.name} ({len(names)} files, {len(index)} local imports excluded)")
    return names


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tracked", action="store_true", help="also require an exact Git file list")
    parser.add_argument("--original", default=os.getenv("IC2_ORIGINAL_JAR"))
    args = parser.parse_args()
    ref = baseline(args.original)
    expected = check_zip(DIST, True, ref)
    for loader in ("fabric", "neoforge"):
        check_zip(ROOT / f"build/libs/ic2-26.4-{loader}.jar", False, ref)
    if ref[0]:
        print("PASS original file hashes, config comments and translation values")
    else:
        print("Local byte comparison requires IC2_ORIGINAL_JAR")
    if args.tracked:
        paths = subprocess.check_output(["git", "ls-files", "-z"], cwd=ROOT).decode().split("\0")
        tracked = set(filter(None, paths))
        require(expected == tracked, f"Git and source archive differ: {sorted(tracked ^ expected)[:10]}")
        require(subprocess.run(["git", "diff", "--quiet", "--"], cwd=ROOT).returncode == 0,
                "Tracked files have unstaged edits")
        with ZipFile(DIST) as source:
            for name in tracked:
                path = ROOT / name
                require(not path.is_symlink(), name)
                require(path.read_bytes() == source.read("ic2.1/" + name), f"source archive is stale: {name}")
        print("PASS Git and source archive match")


if __name__ == "__main__":
    main()
