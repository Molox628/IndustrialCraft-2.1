#!/usr/bin/env python3
"""Exercise offline first start, cached restart and real crafting on temporary 26.4 servers."""
import argparse
import hashlib
import os
from pathlib import Path
import sys
import tempfile
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from server_test import PROJECT, prepare, server
import crafting_test
import special_test

NAME = "industrialcraft-2-2.8.222-ex112.jar"
ORIGINAL = "f96b1886b6d060b308fb811029d5c5cc76deb17b835aa368dcb6071f2de290d4"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def verify(target, logs):
    with tempfile.TemporaryDirectory(dir=logs) as td:
        home = Path(td)
        args = prepare(home, target, Path(os.environ["JAVA_HOME"]) / "bin/java")
        source = home / "ic2/import" / NAME
        if sha(source) != ORIGINAL:
            raise ValueError("Use the original 2.8.222 production JAR")
        cache = home / "ic2/server-2.8.222.zip"
        saved = home / "input.fixture"
        source.rename(saved)
        print("TEST_JAR", target, sha(home / "mods/ic2.jar"), flush=True)
        def supply(console):
            console.until("ic2.1 waiting before world load", 100)
            if (home / "world").exists() or cache.exists():
                raise RuntimeError("Opened the world without data")
            source.write_bytes(b"incomplete")
            console.until("ic2.1 requires the original", 40)
            if (home / "world").exists() or cache.exists():
                raise RuntimeError("Accepted a truncated file")
            print("PASS", target, "missing and truncated input, world still closed", flush=True)
            saved.replace(source)

        with server(home, args, logs / (target + "-fresh.log"), before_ready=supply) as game:
            if sha(source) != ORIGINAL:
                raise AssertionError("User input changed")
            with zipfile.ZipFile(cache) as z:
                if len(z.infolist()) != 457 or any(n.startswith("assets/") for n in z.namelist()):
                    raise AssertionError("Dedicated cache must contain only game data")
                with zipfile.ZipFile(home / "mods/ic2.jar") as mod:
                    for line in mod.read("ic2/import-data.tsv").decode().splitlines():
                        key, length, digest = line.split("\t")
                        value = z.read(key)
                        if len(value) != int(length) or hashlib.sha256(value).hexdigest() != digest:
                            raise AssertionError(key)
            print("PASS", target, "457 entries verified in server cache", flush=True)
            crafting_test.verify(game, home)
            special_test.verify(game)
            stamp = sha(cache), cache.stat().st_mtime_ns
        source.unlink()  # Only the verified private copy in this disposable test profile.
        with server(home, args, logs / (target + "-cached.log")) as game:
            special_test.verify(game)
            if (sha(cache), cache.stat().st_mtime_ns) != stamp or source.exists():
                raise AssertionError("Valid server cache was not reused")
        print("PASS", target, "cached restart without JAR", flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("loader", choices=["fabric", "neoforge", "both"])
    parser.add_argument("--accept-eula", action="store_true")
    args = parser.parse_args()
    if not args.accept_eula:
        parser.error("Use --accept-eula only after accepting https://www.minecraft.net/eula")
    if not os.getenv("IC2_ORIGINAL_JAR"):
        parser.error("Set IC2_ORIGINAL_JAR")
    os.environ.pop("IC2_CURSEFORGE_API_KEY", None)
    reports = PROJECT / "build/reports"
    reports.mkdir(parents=True, exist_ok=True)
    logs = Path(tempfile.mkdtemp(prefix="server-import-", dir=reports))
    print("Logs", logs, flush=True)
    for loader in (("fabric", "neoforge") if args.loader == "both" else (args.loader,)):
        verify(loader, logs)
