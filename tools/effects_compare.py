"""Compare a 2.8.222 JAR or resource tree with a 26.4 JAR or resource tree. Read only."""
import argparse
from contextlib import closing, contextmanager
import json
import os
from pathlib import Path
from zipfile import ZipFile

if __package__:
    from .asset_index import archive, assets
else:
    from asset_index import archive, assets

ROOT = Path(__file__).resolve().parents[1]
ASSETS = "assets/ic2/"
MODELS = ASSETS + "models/block/"
TEXTURES = ASSETS + "textures/"
FACES = ("north", "south", "west", "east", "up", "down")


class Resources:
    def __init__(self, path, *, original=False):
        # Accept both a resource root and its assets/ic2 directory for the face checker.
        if path.is_dir() and path.parts[-2:] == ("assets", "ic2"):
            path = path.parents[1]
        self.path = path
        self.archive = None if path.is_dir() else (archive(path) if original else ZipFile(path))
        self.files = set(self.archive.namelist()) if self.archive else set()
        self.external = {}

    def has_file(self, name):
        return name in self.files if self.archive else (self.path / name).is_file()

    def paths(self, prefix, suffix):
        names = self.files if self.archive else (
            p.relative_to(self.path).as_posix() for p in (self.path / prefix).rglob("*" + suffix)
        )
        return sorted(p for p in set(names).union(self.external) if p.startswith(prefix) and p.endswith(suffix))

    def read(self, name):
        if name in self.external:
            return self.external[name]
        return self.archive.read(name) if self.archive else (self.path / name).read_bytes()

    def json(self, name):
        return json.loads(self.read(name))

    def close(self):
        if self.archive:
            self.archive.close()

    def import_assets(self, original):
        manifest = "ic2/legacy-assets.tsv"
        if self.has_file(manifest):
            # Resolve the port's own mappings, verifying lengths and hashes before comparing.
            # Reject collisions so a packaged texture cannot get hidden by the imported one.
            mapped = assets(self.read(manifest).decode("utf-8"), original)
            for name in mapped:
                check(not self.has_file(name), f"Unexpected bundled asset {name}")
            self.external = mapped


def resource_arguments(parser):
    parser.add_argument("original", type=Path, nargs="?", default=os.getenv("IC2_ORIGINAL_JAR"),
                        help="local 2.8.222 JAR or resource tree (defaults to IC2_ORIGINAL_JAR)")
    parser.add_argument("port", type=Path, nargs="?", default=ROOT / "common/src/main/resources",
                        help="26.4 JAR or resource tree (defaults to the current sources)")


@contextmanager
def comparison(original, port):
    if not original or not original.exists():
        raise SystemExit("Pass the original 2.8.222 JAR or set IC2_ORIGINAL_JAR")
    with closing(Resources(original, original=True)) as old, closing(Resources(port)) as new:
        new.import_assets(old)
        yield old, new


def check(condition, message):
    if not condition:
        raise ValueError(message)


def compare_sounds(old, new):
    paths = old.paths("ic2/sounds/", ".ogg")
    mapping = dict(line.split("\t") for line in new.read("ic2/audio.tsv").decode().splitlines())
    # Gradle moves the definitions out of the active resource namespace until setup completes.
    relocated = "ic2/legacy-sounds.json"
    definitions = new.json(relocated if new.has_file(relocated) else ASSETS + "sounds.json")
    check(len(paths) == len(mapping) == 66, "Expected 66 legacy audio clips")
    for path in paths:
        name = mapping[path[len("ic2/sounds/"):]]
        key, = definitions[name]["sounds"]
        if isinstance(key, dict):
            key = key["name"]
        check(key.startswith("ic2:"), key)
        check(old.read(path) == new.read(ASSETS + "sounds/" + key[4:] + ".ogg"), path)
    print(f"PASS {len(paths)} OGG files and sound references")


def compare_strips(old, new):
    # No Experimental machine instantiates the steam prototypes or the plasma launcher.
    # The declared molten-metal fluid variants likewise have no registered instance.
    unused = {"burning_box_front_active", "smelter_front", "molten_metal", "plasma_launcher"}
    candidates = new.paths(TEXTURES, ".png.mcmeta")
    count = 0
    for filename in old.paths(TEXTURES, ".png.mcmeta"):
        if Path(filename).name.removesuffix(".png.mcmeta") in unused:
            continue
        matches = [path for path in candidates if new.read(path[:-7]) == old.read(filename[:-7])
                   and new.read(path) == old.read(filename)]
        check(matches, filename)
        count += 1
    check(count == 29, "Unexpected animation count")
    print(f"PASS {count} animated PNG strips and frame metadata")


def textures(resources, path):
    result = {}
    visited = set()
    while path:
        check(path not in visited, "Model cycle " + path)
        visited.add(path)
        data = resources.json(path)
        result = {**data.get("textures", {}), **result}
        parent = data.get("parent", "")
        path = ASSETS + "models/" + parent[4:] + ".json" if parent.startswith("ic2:") else None
    output = {}
    for face in FACES:
        alias = {"up": "top", "down": "bottom"}.get(face, "side")
        key = result.get(face, result.get(alias, result.get("all", result.get("wire"))))
        check(key, (face, result))
        seen = set()
        while key.startswith("#"):
            check(key not in seen, "Texture cycle " + key)
            seen.add(key)
            key = result[key[1:]]
        output[face] = resources.read(TEXTURES + key[4:] + ".png")
    return output


def compare_models(old, new):
    count = faces = 0
    for active in old.paths(MODELS, "_active.json"):
        name = Path(active).stem.removesuffix("_active")
        if name in ("burning_box", "cropmatron"):
            continue  # Unregistered steam prototype and unused variant of a single-state block.
        definition = new.json(ASSETS + "blockstates/" + name + ".json")
        for lit in (False, True):
            legacy = active if lit else active.replace("_active.json", ".json")
            value = str(lit).lower()
            if "multipart" in definition:
                states = [entry["apply"]["model"] for entry in definition["multipart"]
                          if entry["when"].get("lit") == value]
            else:
                states = [entry["model"] for properties, entry in definition["variants"].items()
                          if "lit=" + value in properties]
            check(states, (name, lit))
            expected = textures(old, legacy)
            for ref in set(states):
                current = textures(new, ASSETS + "models/" + ref[4:] + ".json")
                # With a downward-facing chargepad its connector moves to the bottom
                # and the horizontal front becomes another back panel.
                target = expected
                if name.startswith("chargepad_") and ref.endswith("_down"):
                    target = dict(expected, down=expected["north"], north=expected["south"])
                check(target == current, (legacy, ref, [f for f in FACES if target[f] != current[f]]))
                faces += len(FACES)
            count += 1
    check(count == 124, "Unexpected model count")
    print(f"PASS {count} block model states, {faces} face textures")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    resource_arguments(parser)
    args = parser.parse_args()
    with comparison(args.original, args.port) as (old, new):
        compare_sounds(old, new)
        compare_strips(old, new)
        compare_models(old, new)


if __name__ == "__main__":
    main()
