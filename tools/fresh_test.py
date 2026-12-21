"""Survival actions on real generated terrain, using an empty server-side player and vanilla menus."""
import argparse
import csv
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from zipfile import ZipFile,ZIP_DEFLATED
from server_test import Console,DEPS,PROJECT,prepare


def install(home,target,java):
    cp=[home/"mods/ic2.jar",DEPS/"minecraft-merged.jar",DEPS/f"architectury-{target}-23.2.3.jar",DEPS/"vanilla/*"]
    if target=="fabric":
        cp.append(DEPS/"loader/*")
        bridge="public final class Entry implements net.fabricmc.api.ModInitializer { public void onInitialize() { Starter.register(); } }"
    else:
        libs=home/"libraries"
        cp.extend(p for p in libs.rglob("*.jar") if "net/minecraft/server/" not in str(p)
                  and not p.name.endswith(("-fatjar.jar","-server.jar","-client.jar")))
        bridge='@net.neoforged.fml.common.Mod("ic2_fresh") public final class Entry { public Entry() { Starter.register(); } }'
    (home/"Entry.java").write_text("package ic2test.start;\n"+bridge)
    classes=home/"classes"
    subprocess.run([java.with_name("javac"),"-proc:none","-cp",os.pathsep.join(map(str,cp)),
                    "-d",classes,home/"Entry.java",*sorted((Path(__file__).parent/"start").glob("*.java"))],check=True)
    with ZipFile(home/"mods/early.jar","w",compression=ZIP_DEFLATED) as jar:
        for entry in classes.rglob("*.class"):
            jar.write(entry,entry.relative_to(classes))
        if target=="fabric":
            jar.writestr("fabric.mod.json",'{"schemaVersion":1,"id":"ic2_fresh","version":"1.0.0","environment":"server","entrypoints":{"main":["ic2test.start.Entry"]},"depends":{"ic2":"*","architectury":"*"}}')
        else:
            jar.writestr("META-INF/neoforge.mods.toml",'''modLoader="javafml"
loaderVersion="[1,)"
license="All Rights Reserved"
[[mods]]
modId="ic2_fresh"
version="1.0.0"
displayName="IC2 Survival Probe"
[[dependencies.ic2_fresh]]
modId="ic2"
type="required"
versionRange="[0,)"
ordering="AFTER"
side="SERVER"
''')


def verify(home):
    with (home/"fresh-line.tsv").open() as stream:
        rows=list(csv.DictReader(stream,delimiter="\t"))
    events=[r["event"] for r in rows]
    if events!=["pause","restart_loaded","collected","restart_empty","idle","charged","restart_charged","discharged"]:
        raise AssertionError(events)
    with (home/"fresh-ticks.tsv").open() as stream:
        ticks=list(csv.DictReader(stream,delimiter="\t"))
    expected=[(p,t+1) for p,n in enumerate((110,335,55,40)) for t in range(n)]
    if [(int(t["phase"]),int(t["step"])) for t in ticks]!=expected:
        raise AssertionError("Missing samples or overlapping stages")
    for t in ticks:
        if t["budget_eu"]!="4000" or 2*int(t["raw"])+int(t["crushed"])!=2:
            raise AssertionError(t)
    for phase,start,direction in [(2,0,1),(3,2200,-1)]:
        samples=[int(t["battery_eu"]) for t in ticks if int(t["phase"])==phase]
        warmup=25 if phase==2 else 10
        transfer=[start+direction*min(2200,100*n) for n in range(1,31)]
        if samples!=[start]*warmup+transfer:
            raise AssertionError(f"Expected 100 EU/t while moving charge: {samples}")


def play(target,java,dest):
    with tempfile.TemporaryDirectory(prefix=target+'-',dir=dest) as t:
        home=Path(t)
        command=prepare(home,target,java)
        settings=home/"server.properties"
        props=[r for r in settings.read_text().splitlines()
               if not r.startswith(("generator-settings=","level-type=","level-seed="))]
        props.extend(["level-seed=42","level-type=minecraft:normal","spawn-protection=0","max-tick-time=180000",
                      "difficulty=peaceful","gamemode=survival"])
        settings.write_text("\n".join(props)+"\n")
        install(home,target,java)
        (home/"fresh.scratch").touch()
        for phase in range(4):
            log=dest/(target+f"-{phase}.log")
            with log.open("w") as write,log.open(encoding="utf-8",errors="replace") as read:
                proc=subprocess.Popen(command,cwd=home,stdin=subprocess.PIPE,stdout=write,stderr=subprocess.STDOUT,text=True)
                game=Console(proc,read)
                try:
                    result=game.until("IC2_FRESH_END",220)
                finally:
                    if proc.poll() is None:
                        try:
                            game.send("stop")
                            proc.wait(timeout=60)
                        except (BrokenPipeError,subprocess.TimeoutExpired):
                            proc.kill()
                            proc.wait()
                    proc.stdin.close()
                    for table in home.glob("fresh-*.tsv"):
                        shutil.copyfile(table,dest/(target+"-"+table.name))
            if proc.returncode or f"IC2_FRESH_PASS {phase}" not in result:
                raise SystemExit("Survival run failed: "+str(log))
        verify(home)
        print("PASS",target,"540 server ticks, 3 reloads, 4000 EU, 2 crushed copper",hashlib.sha256((home/"mods/ic2.jar").read_bytes()).hexdigest(),flush=True)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target",choices=("fabric","neoforge","both"))
    parser.add_argument("--accept-eula",action="store_true",required=True,help="Accept https://www.minecraft.net/eula for the disposable server")
    args=parser.parse_args()
    root=PROJECT/"build/reports"
    root.mkdir(parents=True,exist_ok=True)
    dest=Path(tempfile.mkdtemp(prefix="fresh-",dir=root))
    print(dest,flush=True)
    for target in (("fabric","neoforge") if args.target=="both" else (args.target,)):
        play(target,Path(os.environ["JAVA_HOME"])/"bin/java",dest)


if __name__ == "__main__":
    main()
