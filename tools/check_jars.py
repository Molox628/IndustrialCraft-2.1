#!/usr/bin/env python3
"""Verify both production jars, shared content, models, recipe references, and API isolation."""
import csv
from hashlib import sha256
import asset_index
import os
import io
import json
from pathlib import Path
import re
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
LIBS = ROOT / "build/libs"
INDEX = "ic2/import-data.tsv"
FIXTURES = ROOT / "common/build/import-fixtures"
RECIPE = "data/ic2/recipe/"
TABLES = {"ic2/" + name + ".tsv" for name in
          ("guidef", "legacy-assembly", "machine-recipes", "scrapbox", "uu-graph", "uu-scan")}
INDEX_SHA = "df772207a56bcbe07b839d25414e86a240def7d35210fbad6660e314e6f9eae8"
NEO, FABRIC = "META-INF/neoforge.mods.toml", "fabric.mod.json"
MACHINES = {"batbox","generator","macerator","compressor","extractor","electric_furnace","canner",
            "metal_former","ore_washing_plant","centrifuge","block_cutter","recycler","iron_furnace",
            "blast_furnace","electric_heat_generator"}


def check(ok, detail):
    if not ok:
        raise SystemExit(f"FAIL {detail}")


def import_index(raw):
    """The manifest is public. The converted files it describes must stay local."""
    check(raw, "missing " + INDEX)
    mapped = {}
    for line in raw.decode("utf-8").splitlines():
        fields = line.split("\t")
        check(len(fields) == 3, "malformed import index")
        path, length, digest = fields
        check(path in TABLES or re.fullmatch(r"data/ic2/recipe/(?:[a-z0-9_]+/)?[a-z0-9_]+\.json", path),
              "unexpected import path " + path)
        check(path not in mapped and length.isdecimal() and int(length) > 0
              and re.fullmatch(r"[0-9a-f]{64}", digest), "invalid import index entry " + path)
        mapped[path] = (int(length), digest)
    check(len(mapped) == 457 and TABLES <= mapped.keys(), "incomplete import index")
    check(sha256(raw).hexdigest() == INDEX_SHA, "unexpected import index fingerprint")
    return mapped


def imported_files(index):
    if not os.getenv("IC2_ORIGINAL_JAR"):
        return {}
    files = {}
    for path, (size, digest) in index.items():
        fixture = FIXTURES / path
        check(fixture.is_file() and not fixture.is_symlink(), "missing local import fixture " + path)
        data = fixture.read_bytes()
        check(len(data) == size and sha256(data).hexdigest() == digest, "incorrect import fixture " + path)
        files[path] = data
    print(f"PASS {len(files)} local data files verified by length and SHA-256")
    return files


def read_jar(loader):
    with ZipFile(LIBS / f"ic2-26.4-{loader}.jar") as jar:
        files = {entry.filename: jar.read(entry) for entry in jar.infolist() if not entry.is_dir()}
    index = import_index(files.get(INDEX))
    check(not (files.keys() & index.keys()) and not any(p.startswith(RECIPE) for p in files),
          f"{loader} contains imported data")
    for path in files:
        if path.endswith((".class", ".jar")):
            check(path.startswith(("ic2/port/","ic2/api/")) and path.endswith(".class"), f"{loader} bundled {path}")
    entry = "ic2.port.fabric.FabricIndustrial" if loader=="fabric" else "ic2.port.neoforge.NeoIndustrial"
    check(entry.replace(".", "/") + ".class" in files, f"{loader} entrypoint")
    check("ic2/port/client/IndustrialJei.class" in files and "ic2.mixins.json" in files, "JEI and mixins")
    check("META-INF/services/ic2.api.recipe.MachineRecipes" in files,"missing public recipe provider")
    if loader=="fabric":
        check(FABRIC in files and NEO not in files,"Fabric metadata")
        mod=json.loads(files[FABRIC])
        deps=mod["depends"]
        check(mod["schemaVersion"]==1 and mod["id"]=="ic2" and mod["entrypoints"]["main"]==[entry]
              and deps["minecraft"]=="26.4" and deps["fabricloader"]==">=0.20.1"
              and deps["architectury"]=="23.2.3" and "fabric-api" in deps,"Fabric mod ID or dependencies")
        for name in ("client","jei_mod_plugin"):
            for cls in mod["entrypoints"][name]:
                check(cls.replace(".","/")+".class" in files,cls)
    else:
        check(NEO in files and FABRIC not in files and "META-INF/mods.toml" not in files,"NeoForge metadata")
        pack=json.loads(files["pack.mcmeta"])["pack"]
        check(pack["min_format"]<=104 and pack["max_format"]>=129,"NeoForge pack formats")
        sections=re.split(r"\[\[dependencies\.ic2\]\]",files[NEO].decode())
        mod,*deps=[dict(re.findall(r'(?m)^\s*(\w+)\s*=\s*"([^"]*)"',s)) for s in sections]
        ranges={d["modId"]:d["versionRange"] for d in deps}
        check(mod["modLoader"]=="javafml" and mod["modId"]=="ic2" and ranges.get("minecraft")=="[26.4]"
              and ranges.get("neoforge")=="[26.4.0.34-beta,)" and ranges.get("architectury")=="[23.2.3,23.3)",
              "NeoForge mod ID or dependencies")
    check(mod.get("name", mod.get("displayName")) == "ic2.1", f"{loader} branding")
    print(f"PASS {loader} metadata, entrypoint, mixins, API and {len(index)} external data references")
    return mod["version"],{k:v for k,v in files.items() if k.startswith(("assets/","data/","ic2/","META-INF/services/"))
                            and not k.endswith(".class")}


def strings(obj):
    if isinstance(obj,dict):
        for value in obj.values():
            yield from strings(value)
    elif isinstance(obj,list):
        for value in obj:
            yield from strings(value)
    elif isinstance(obj,str):
        yield obj


def with_local_resources(files):
    # Verify the production files first. Recreate the client's merged view only for model checks.
    check("ic2/legacy-sounds.json" in files, "missing IC2 audio map")
    check("assets/ic2/sounds.json" not in files, "audio events exposed before import")
    check(not any(p.startswith(("assets/ic2/textures/", "assets/ic2/sounds/", "assets/ic2/guidef/"))
                  for p in files), "legacy assets present in production JAR")
    combined = dict(files)
    index = files["ic2/legacy-assets.tsv"].decode()
    jar = os.getenv("IC2_ORIGINAL_JAR")
    if jar:
        with asset_index.archive(jar) as source:
            external = asset_index.assets(index, source)
        print("PASS 1589 external resources verified against local IC2 JAR")
    else:
        external = asset_index.assets(index)
        print("PASS 1589 resource references, binary checks require IC2_ORIGINAL_JAR")
    check(not (files.keys() & external.keys()), "originals in mod")
    combined.update(external)
    combined.update(imported_files(import_index(files[INDEX])))
    return combined


def resources(files):
    import check_visual_models
    check_visual_models.verify(files)
    prefix="assets/ic2/"
    decoded={k:json.loads(v) for k,v in files.items() if k.endswith(".json")}
    def validate_loot(node, path):
        if isinstance(node,dict):
            check(not (node.keys() & {"functions","conditions","function"}),f"obsolete loot key in {path}")
            if "condition" in node:
                check(isinstance(node["condition"],dict) and "type" in node["condition"],f"bad condition in {path}")
            for child in node.values(): validate_loot(child,path)
        elif isinstance(node,list):
            for child in node: validate_loot(child,path)
    for path, doc in decoded.items():
        if path.startswith("data/ic2/loot_table/"): validate_loot(doc,path)
    def group(folder):
        path=prefix+folder+"/"
        return {k[len(path):-5]:v for k,v in decoded.items() if k.startswith(path)}
    blocks,items,models=group("blockstates"),group("items"),group("models")
    check(MACHINES <= blocks.keys(),"missing processor block state")
    for name in MACHINES:
        variants=blocks[name]["variants"]
        for index,face in enumerate(("north","east","south","west")):
            for lit in ("false","true"):
                state=variants[f"facing={face},lit={lit}"]
                check(state.get("y",0)==index*90, f"{name} rotation {face}")
    for name, model in models.items():
        for loc in [model.get("parent"), *model.get("textures",{}).values()]:
            if isinstance(loc,str) and not loc.startswith("#"):
                check(re.fullmatch(r"(?:[a-z0-9_.-]+:)?[a-z0-9_./-]+",loc),
                      f"invalid identifier in model {name}: {loc}")
    for name,definition in list(blocks.items())+list(items.items()):
        for ref in strings(definition):
            if ref.startswith(("ic2:item/","ic2:block/")):
                check(ref[4:] in models, f"{name} references missing model {ref}")
    for name,model in models.items():
        parent=model.get("parent","")
        chain={name}
        while parent.startswith("ic2:"):
            check(parent[4:] in models,f"missing parent {parent}")
            check(parent[4:] not in chain,f"cyclic parent of {name}: {parent}")
            chain.add(parent[4:])
            parent=models[parent[4:]].get("parent","")
        for tex in model.get("textures",{}).values():
            if isinstance(tex,str) and tex.startswith("ic2:"):
                path=prefix+"textures/"+tex[4:]+".png"
                check(path in files and (files[path] is None or files[path].startswith(b"\x89PNG\r\n\x1a\n")), f"{name} texture {path}")
    translations = group("lang")
    mapped = set()
    for row in files["ic2/legacy-lang.tsv"].decode().splitlines():
        if row.startswith("#"):
            continue
        locale, key, source, original, *args = row.split("\t")
        check(locale in translations and (locale, key) not in mapped, f"duplicate or unknown translation {locale}:{key}")
        check(key not in translations[locale] and source and original, f"bundled imported key {locale}:{key}")
        mapped.add((locale, key))
        translations[locale][key] = original
    check(len(mapped) == 2007, "incomplete language mapping")
    print(f"PASS {len(mapped)} external translations")
    for lang,labels in translations.items():
        for name in items:
            check(any(labels.get(f"{kind}.ic2.{name}","").strip() for kind in ("block","item")),f"{lang} label {name}")
    check({"en_us","ru_ru"}<=group("lang").keys(),"missing translations")
    recipes={k:v for k,v in decoded.items() if k.startswith("data/ic2/recipe/")}
    for path,recipe in recipes.items():
        for kind in ("result","ingredient","ingredients","key"):
            for ref in strings(recipe.get(kind)):
                if ref.startswith("ic2:"):
                    check(ref[4:] in items,f"unknown {kind} in {path}: {ref}")
    print(f"PASS {len(blocks)} block definitions, {len(items)} item definitions, {len(models)} models, "
          f"{sum(k.endswith('.png') for k in files)} textures")
    if "ic2/machine-recipes.tsv" not in files:
        check(not recipes and not os.getenv("IC2_ORIGINAL_JAR"), "partial local data import")
        print("451 recipes and 6 data tables indexed. Content validation requires IC2_ORIGINAL_JAR.")
        return
    check(len(recipes) == 451, "incomplete imported recipes")
    rows=list(csv.DictReader(io.StringIO(files["ic2/machine-recipes.tsv"].decode()),delimiter="\t"))
    for row in rows:
        check(row["machine"] in blocks, row["machine"])
        for col in ("input","secondary","outputs"):
            for stack in row[col].split("+"):
                ref=stack.split("*")[0]
                if ref.startswith("ic2:") and not (col=="input" and ref=="ic2:silver_ore"):
                    check(ref[4:] in items,f"missing {ref} for {row['machine']} {col}")
    check({int(r["line"]) for r in rows if r["line"].isdigit()} == set(range(2, 357)), "lost reference recipes")
    print(f"PASS {len(recipes)} recipes and {len(rows)} machine records")


if __name__=="__main__":
    neo_version,neo=read_jar("neoforge")
    fabric_version,fabric=read_jar("fabric")
    check(neo_version and neo_version==fabric_version,"mod version mismatch")
    for path in sorted(neo.keys() | fabric.keys()):
        check(neo.get(path)==fabric.get(path),"resource mismatch "+path)
    print(f"PASS {len(neo)} identical shared resources")
    resources(with_local_resources(neo))
