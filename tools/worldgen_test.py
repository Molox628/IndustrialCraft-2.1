#!/usr/bin/env python3
"""Compare naturally generated IC2 resources in disposable dedicated servers. No player saves."""
import argparse
import csv
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

import late_game
from server_test import PROJECT, DEPS, Console, prepare

SOURCE = Path(__file__).resolve().parent
BIOMES = ("normal","forest","swamp","jungle","taiga","plains")


def install(home, target, java):
    cp = [home/"mods/ic2.jar", DEPS/"minecraft-merged.jar", DEPS/f"architectury-{target}-23.2.3.jar", DEPS/"vanilla/*"]
    if target=="fabric":
        cp.append(DEPS/"loader/*")
        bridge = """package ic2test.world;
public final class Entry implements net.fabricmc.api.ModInitializer {
    public void onInitialize() { WorldProbe.register(); }
}"""
    else:
        libraries = Path(os.environ.get("NEOFORGE_SERVER_HOME", PROJECT/".work/neoforge")) / "libraries"
        cp += [p for p in libraries.rglob("*.jar") if "net/minecraft/server/" not in str(p)
               and not p.name.endswith(("-fatjar.jar", "-server.jar", "-client.jar"))]
        bridge = """package ic2test.world;
@net.neoforged.fml.common.Mod("ic2_world_probe")
public final class Entry {
    public Entry() { WorldProbe.register(); }
}"""
    (home/"Entry.java").write_text(bridge)
    classes = home/"classes"
    subprocess.run([java.with_name("javac"), "-proc:none", "-cp", os.pathsep.join(map(str,cp)),
                    "-d",classes,*sorted((SOURCE/"worldgen").glob("*.java")),home/"Entry.java"],check=True)
    with ZipFile(home/"mods/world-probe.jar", "w", compression=ZIP_DEFLATED) as jar:
        for path in sorted(classes.rglob("*.class")):
            jar.write(path,path.relative_to(classes).as_posix())
        # A dedicated 26.4 server reads generator-settings for flat presets only.
        with ZipFile(DEPS/"minecraft-merged.jar") as vanilla:
            preset=json.loads(vanilla.read("data/minecraft/worldgen/world_preset/single_biome_surface.json"))
            empty=json.loads(vanilla.read("data/minecraft/worldgen/biome/plains.json"))
        empty.update(features=[],carvers=[])
        jar.writestr("data/ic2_world_probe/worldgen/biome/stone.json",json.dumps(empty))
        jar.writestr("data/minecraft/tags/worldgen/biome/is_overworld.json",json.dumps({"values":["ic2_world_probe:stone"]}))
        for biome in BIOMES[1:]:
            preset["dimensions"]["minecraft:overworld"]["generator"]["biome_source"]["biome"]="minecraft:"+biome
            jar.writestr(f"data/ic2_world_probe/worldgen/world_preset/{biome}.json",json.dumps(preset))
        preset["dimensions"]["minecraft:overworld"]["generator"]["biome_source"]={
            "type":"minecraft:checkerboard","biomes":["minecraft:swamp","minecraft:plains"],"scale":0}
        jar.writestr("data/ic2_world_probe/worldgen/world_preset/mixed.json",json.dumps(preset))
        if target=="fabric":
            jar.writestr("fabric.mod.json",json.dumps({
                "schemaVersion":1, "id":"ic2_world_probe", "version":"1.0.0", "environment":"server",
                "entrypoints":{"main":["ic2test.world.Entry"]}, "depends":{"ic2":"*","architectury":"*"}
            }))
        else:
            jar.writestr("META-INF/neoforge.mods.toml", """modLoader="javafml"
loaderVersion="[1,)"
license="All Rights Reserved"
[[mods]]
modId="ic2_world_probe"
version="1.0.0"
displayName="IC2 terrain observations"
[[dependencies.ic2_world_probe]]
modId="ic2"
type="required"
versionRange="[0,)"
ordering="AFTER"
side="SERVER"
""")


def launch(home, command, output):
    print("Temporary server log", output, flush=True)
    with output.open("w") as writer, output.open(encoding="utf-8", errors="replace") as reader:
        proc = subprocess.Popen(command, cwd=home, stdin=subprocess.PIPE, stdout=writer,
                                stderr=subprocess.STDOUT, text=True)
        game = Console(proc, reader)
        try:
            startup = game.until("Done (", 150)
            for line in startup.splitlines():
                if "/ERROR" in line and "ic2" in line.lower():
                    raise RuntimeError(line)
            game.send("tick freeze")
            if (home/"ore.scratch").exists():
                from ore_inputs import exercise
                exercise(game,home)
                return
            if (home/"late.scratch").exists():
                late_game.check_reload(game)
            game.send("ic2_measure_world")
            game.send("say IC2_MEASURE_END")
            messages = game.until("[Server] IC2_MEASURE_END", 150)
            if "IC2_WORLD_PASS" not in messages:
                raise RuntimeError(messages[-1500:])
        finally:
            if proc.poll() is None:
                try:
                    game.send("stop")
                    proc.wait(timeout=90)
                except (BrokenPipeError, subprocess.TimeoutExpired):
                    proc.kill()
                    proc.wait()
            proc.stdin.close()
        if proc.returncode:
            raise RuntimeError(f"Server exited with {proc.returncode}, see {output}")


def properties(home, biome, seed, radius):
    (home/"world.scratch").write_text(str(radius))
    path = home/"server.properties"
    conf = [line for line in path.read_text().splitlines()
            if not line.startswith(("generator-settings=", "level-type=", "level-seed="))]
    conf += [f"level-seed={seed}", "max-tick-time=180000", "spawn-protection=0"]
    if biome == "stone":
        profile = {"biome":"ic2_world_probe:stone", "features":True, "lakes":False,
                   "layers":[{"block":"minecraft:air","height":64},{"block":"minecraft:stone","height":63}],
                   "structure_overrides":[]}
        conf.extend(["level-type=minecraft:flat", "generator-settings="+json.dumps(profile)])
    elif biome == "normal":
        conf.append("level-type=minecraft:normal")
    else:
        conf.append("level-type=ic2_world_probe:"+biome)
    path.write_text("\n".join(conf)+"\n")


def read_table(path):
    with path.open() as f:
        return list(csv.DictReader(f, delimiter="\t"))


def observations(path, radius, biome):
    rows = read_table(path)
    chunks = [row for row in rows if row["type"] == "chunk"]
    heights = {int(row["x"]):row for row in rows if row["type"] == "height"}
    if len(chunks) != (radius*2+1)**2 or len({(r["x"],r["z"]) for r in chunks}) != len(chunks):
        raise AssertionError("Missing or duplicate chunks")
    expected = "ic2_world_probe:stone" if biome == "stone" else "minecraft:"+biome
    if biome not in ("normal","mixed") and {r["biome"] for r in chunks} != {expected}:
        raise AssertionError("Incorrect server preset")
    totals = {k:sum(int(r[k]) for r in chunks) for k in list(chunks[0])[4:]}
    for name,total in totals.items():
        if total != sum(int(r[name]) for r in heights.values()):
            raise AssertionError("Inconsistent height observations for "+name)
    return chunks, heights, totals


def report_row(report, stem, totals):
    summary = report/"summary.tsv"
    if not summary.exists():
        summary.write_text("profile\t"+"\t".join(totals)+"\n")
    with summary.open("a") as f:
        f.write(stem+"\t"+"\t".join(map(str,totals.values()))+"\n")
    print(stem, totals, flush=True)


ORES = ("tin_ore", "lead_ore", "uranium_ore")
INI = {
    # FlatLevelSource has sea level -63. Use the fixed base 64 to reproduce Forge's 63-block sea.
    "stone":"[worldgen]\nnormalizeHeight=false\n[worldgen / copper]\nadditional=true\n",
    "disabled":"[worldgen]\noreDensityFactor=0\nrubberTreeBlacklist=0\n",
    "narrow":"""[worldgen]
rubberTree=false
oreDensityFactor=0.5
[worldgen / lead]
enabled=false
[worldgen / uranium]
enabled=false
[worldgen / tin]
count=8
size=5
distribution=triangle
minHeight=45
maxHeight=51
""",
}


def validate(path, biome, seed, radius, profile):
    chunks, heights, totals = observations(path, radius, biome)
    if profile == "disabled":
        if any(totals[k] for k in (*ORES,"rubber_wood")) or not totals["copper_ore"]:
            raise AssertionError("Density=0 or dimension blacklist affected the wrong resources")
    elif profile == "narrow":
        if any(totals[k] for k in ("lead_ore","uranium_ore","rubber_wood")) or not totals["tin_ore"]:
            raise AssertionError("Individual ore and tree switches ignored")
        if any(int(row["tin_ore"]) and not 41<=y<=51 for y,row in heights.items()):
            raise AssertionError("Tin outside configured height band plus vein radius")
    else:
        if not all(totals[k]>0 for k in ("copper_ore",*ORES)):
            raise AssertionError("Missing generated ore")
        for name, limit in zip(ORES,(40,64,64)):
            if any(int(row[name]) and not 0<=y<=limit for y,row in heights.items()):
                raise AssertionError("Unexpected elevation: "+name)
        if biome=="plains" and totals["rubber_wood"]:
            raise AssertionError("Rubber tree in a plains-only world")
        if seed==42 and radius==6 and biome in ("forest","swamp","mixed","normal") and totals["wet"]==0:
            raise AssertionError("No usable resin holes")
        reference = SOURCE/"legacy"/f"worldgen-{biome}-{seed}.tsv"
        if radius==6 and reference.is_file():
            # Forge's CUSTOMIZED fixedBiome still adds edges and hills.
            original, old_heights, base = observations(reference, radius, "plains" if biome=="stone" else "normal")
            if biome=="stone":
                # Ignore biome names and the new empty build heights. Every measured block must match.
                for current, legacy in zip(chunks,original):
                    for key in ("x","z",*base):
                        if current[key]!=legacy[key]:
                            raise AssertionError(f"{key} differs: {current} versus {legacy}")
                for y, legacy in old_heights.items():
                    if any(heights[y][name]!=legacy[name] for name in base):
                        raise AssertionError(f"Reference mismatch at Y={y}")
            else:
                # Natural terrain, cave systems and the stone denominator vary between MC versions.
                for name in ORES:
                    if not base[name]*0.65 <= totals[name] <= base[name]*1.35:
                        raise AssertionError(f"{name} abundance differs excessively from Forge")
    return totals


def run(home, command, report, stem):
    launch(home, command, report/f"{stem}.log")
    table = report/f"{stem}.tsv"
    shutil.copyfile(home/"world.tsv", table)
    return table


def observe(target, java, profile, seed, radius, report, artifact, scrap=False, workshop=False, quantum=False):
    biome = "normal" if profile=="late" else "swamp" if profile in ("disabled","narrow") else profile
    stem = f"{target}-{profile}-{seed}"
    with tempfile.TemporaryDirectory(prefix=stem+"-", dir=report) as folder:
        home = Path(folder)
        command = prepare(home,target,java)
        (home/"mods/ic2.jar").write_bytes(artifact)
        install(home,target,java)
        properties(home,biome,seed,radius)
        if profile in INI:
            (home/"config").mkdir(exist_ok=True)
            (home/"config/IC2.ini").write_text(INI[profile])
        supplies = biome=="normal" and seed==42 and radius==6
        if profile=="late":
            late_game.prepare(home,scrap)
            if workshop:
                (home/"workshop.scratch").touch()
            if quantum:
                (home/"quantum.scratch").touch()
        elif supplies:
            (home/"supplies.scratch").touch()
        if biome=="mixed":
            (home/"mixed.scratch").touch()
        try:
            tsv = run(home,command,report,stem)
        finally:
            for file in home.glob("late-*.tsv"):
                shutil.copyfile(file,report/f"{target}-{file.name}")
        if profile=="late":
            late_game.verify(home,target)
        elif supplies:
            for name in ("supplies","sources"):
                shutil.copyfile(home/f"{name}.tsv",report/f"{stem}-{name}.tsv")
            for row in read_table(home/"supplies.tsv"):
                if row["action"] in ("tap","machine","regrowth") or row["input"]=="ic2:rubber_leaves":
                    print(*row.values(),flush=True)
        if biome=="mixed":
            shutil.copyfile(home/"mixed.tsv",report/f"{stem}-mixed.tsv")
    report_row(report,stem,validate(tsv,biome,seed,radius,profile))


def migration(target, java, previous, report, artifact):
    """Fresh disposable save only. Prove a version change leaves populated chunks untouched."""
    stem = f"{target}-migration"
    radius = 3
    with tempfile.TemporaryDirectory(prefix=stem+"-", dir=report) as folder:
        home = Path(folder)
        command = prepare(home,target,java)
        (home/"mods/ic2.jar").write_bytes(artifact)
        install(home,target,java)
        properties(home,"normal",42,radius)
        jar = f"ic2-26.4-{target}.jar"
        shutil.copyfile(previous/jar,home/"mods/ic2.jar")
        (home/"migration.scratch").touch()
        old = run(home,command,report,stem+"-before")
        stored = home/"stored.tsv"
        positions = stored.read_bytes()
        stored.unlink()
        ini = home/"config/IC2.ini"
        prior = ini.read_bytes()
        (home/"mods/ic2.jar").write_bytes(artifact)
        updated = run(home,command,report,stem+"-after")
        if positions!=stored.read_bytes():
            raise AssertionError("Upgrade changed existing ore or rubber wood positions or block states")
        if prior!=ini.read_bytes():
            raise AssertionError("Upgrade rewrote IC2.ini")
        old_chunks,_,old_totals = observations(old,radius,"normal")
        new_chunks,_,new_totals = observations(updated,radius,"normal")
        for a,b in zip(old_chunks,new_chunks):
            for key in ("x","z","biome","copper_ore",*ORES,"rubber_wood","wet","trees"):
                if a[key]!=b[key]:
                    raise AssertionError(f"Upgrade changed {key}: {a} to {b}")
        audit = report/"migration-checks.tsv"
        if not audit.exists():
            audit.write_text("platform\tprevious_jar_sha256\tblocks\tpositions_and_states_sha256\tconfig_sha256\n")
        with audit.open("a") as out:
            fields = [target,hashlib.sha256((previous/jar).read_bytes()).hexdigest(),str(len(positions.splitlines())),
                      hashlib.sha256(positions).hexdigest(),hashlib.sha256(prior).hexdigest()]
            out.write("\t".join(fields)+"\n")
        (home/"migration.scratch").unlink()
        (home/"offset.txt").write_text("64")
        fresh = run(home,command,report,stem+"-fresh")
        _,_,fresh_totals = observations(fresh,radius,"normal")
        if not all(fresh_totals[k] for k in ORES):
            raise AssertionError("Missing resources in newly generated chunks of an upgraded save")
        for label, totals in (("before",old_totals),("after",new_totals),("fresh",fresh_totals)):
            report_row(report,stem+"-"+label,totals)


def main():
    parser = argparse.ArgumentParser(description=__doc__,allow_abbrev=False)
    parser.add_argument("target",choices=("fabric","neoforge","both"))
    parser.add_argument("--accept-eula",action="store_true",required=True,
                        help="Accept https://www.minecraft.net/eula for the disposable servers")
    parser.add_argument("--biome",action="append",choices=(*BIOMES,"stone","mixed","disabled","narrow"))
    parser.add_argument("--late",action="store_true",help="Run the closed-inventory reactor and replication scenario")
    parser.add_argument("--quantum",action="store_true",help="Extend --workshop to all four quantum armor recipes")
    parser.add_argument("--workshop",action="store_true",help="Extend --late with wiring, alternate materials and equipment")
    parser.add_argument("--scrap",action="store_true",help="Amplify UU using actual recycler output in --late")
    parser.add_argument("--seed",type=int,default=42)
    parser.add_argument("--radius",type=int,choices=range(1,13))
    parser.add_argument("--migration",type=Path,help="Path to previous build/libs directory, no save path accepted")
    args = parser.parse_args()
    if args.quantum:
        args.workshop=True
    if args.workshop:
        args.late=True
    if args.radius is None:
        # The industrial_ores feature and caves compete for stone. Keep one
        # additional ring of real chunks in reserve for these fuel-heavy cases.
        args.radius=11 if args.quantum else 7 if args.workshop else 6
    if args.scrap and not args.late:
        parser.error("--scrap requires --late")
    if args.late:
        args.biome = [*(args.biome or []),"late"]
    if not os.environ.get("JAVA_HOME"):
        parser.error("Set JAVA_HOME to a JDK 25 installation")
    java = Path(os.environ["JAVA_HOME"]).resolve()/"bin/java"
    parent = PROJECT/"build/reports"
    parent.mkdir(parents=True,exist_ok=True)
    report = Path(tempfile.mkdtemp(prefix="worldgen-",dir=parent))
    print(report,flush=True)
    artifacts = report/"artifacts.tsv"
    artifacts.write_text("target\tsha256\n")
    for target in (("fabric","neoforge") if args.target=="both" else (args.target,)):
        jar = PROJECT/"build/libs"/f"ic2-26.4-{target}.jar"
        artifact = jar.read_bytes()
        signature = hashlib.sha256(artifact).hexdigest()
        with artifacts.open("a") as out:
            out.write(f"{target}\t{signature}\n")
        if args.migration:
            migration(target,java,args.migration.resolve(),report,artifact)
        for profile in args.biome or ([] if args.migration else ["normal","stone","forest","swamp","mixed"]):
            observe(target,java,profile,args.seed,args.radius,report,artifact,args.scrap,args.workshop,args.quantum)
    print("PASS world generation",report/"summary.tsv",flush=True)


if __name__=="__main__":
    main()
