#!/usr/bin/env python3
import argparse
import hashlib
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import sys
import tempfile
import time
import uuid
import zipfile

ROOT = Path(__file__).resolve().parents[2]
HERE = ROOT / ".work/asset-test"
DEPS = ROOT/".work/deps"
MD = ROOT/"neoforge/build/moddev"
JAVA = Path(os.environ["JAVA_HOME"])/"bin/java"
NAME = "industrialcraft-2-2.8.222-ex112.jar"
DIGEST = "f96b1886b6d060b308fb811029d5c5cc76deb17b835aa368dcb6071f2de290d4"


def sha(file):
    return hashlib.sha256(file.read_bytes()).hexdigest()


def dependencies(loader):
    if loader=="fabric":
        paths=(ROOT/".work/client-classpath.txt").read_text().strip().split(os.pathsep)
        entries = [str(DEPS/"loader/fabric-loader-0.20.1.jar"),str(ROOT/".work/gradle-home/caches/fabric-loom/26.4/minecraft-client.jar")]
        entries += [p for p in paths if not Path(p).name.startswith(("ic2-api-","minecraft-merged-","dev-launch-injector-","mixinextras-fabric-"))]
        assets=Path((MD/"clientRunProgramArgs.txt").read_text().split("--assetsDir\n",1)[1].splitlines()[0])
        args=["-XstartOnFirstThread","-cp",os.pathsep.join(entries),"net.fabricmc.loader.impl.launch.knot.KnotClient",
              "--accessToken","0","--assetsDir",str(assets),"--assetIndex","36","--version","26.4"]
    else:
        paths=(MD/"clientRunClasspath.txt").read_text().splitlines()[-1].split(os.pathsep)
        entries=[p for p in paths if not any(part in p for part in
                 ("/neoforge/build/classes/","/neoforge/build/resources/","/common/build/libs/","/build/libs/ic2-api-"))]
        args=["-cp",os.pathsep.join(entries),"@"+str(MD/"clientRunVmArgs.txt"),"net.neoforged.devlaunch.Main",
              "@"+str(MD/"clientRunProgramArgs.txt")]
    for path in entries:
        if not Path(path).exists(): raise FileNotFoundError(path)
    return entries,args


def play(loader,args):
    HERE.mkdir(parents=True, exist_ok=True)
    work=Path(tempfile.mkdtemp(prefix="run-",dir=HERE)).resolve()
    home=work/loader
    mods=home/"mods"
    mods.mkdir(parents=True)
    print("PROFILE",home,flush=True)
    (HERE/("last-"+loader)).write_text(str(home)+"\n")
    jar=mods/("ic2-26.4-"+loader+".jar")
    shutil.copyfile(args.libs/jar.name,jar)
    with zipfile.ZipFile(jar) as mod:
        if "ic2/legacy-assets.tsv" not in mod.namelist() or "assets/ic2/textures/block/macerator_front.png" in mod.namelist():
            raise ValueError("Expected a build without bundled legacy resources")
    print("TEST_JAR",jar.name,sha(jar),flush=True)
    if loader=="fabric":
        for f in ("architectury-fabric-23.2.3.jar","fabric-api-0.169.4+26.4.jar"):shutil.copyfile(DEPS/f,mods/f)
    cp,launcher=dependencies(loader)
    env=os.environ.copy()
    for key in ("IC2_CURSEFORGE_API_KEY","IC2_ORIGINAL_JAR","JDK_JAVA_OPTIONS","JAVA_TOOL_OPTIONS","_JAVA_OPTIONS"):
        env.pop(key,None)
    env["PATH"]=str(JAVA.parent)+os.pathsep+env["PATH"]
    env["TMPDIR"]=str(work)
    source=ROOT/"tools/client/build_probe.py"
    subprocess.run([sys.executable,"-B",source,loader,"--classpath",os.pathsep.join([str(DEPS/"minecraft-merged.jar"),str(DEPS/"vanilla/*"),str(DEPS/"loader/*")]+cp+[str(mods/"*")]),
                    "--out",mods/"probe.jar"],check=True,env=env)
    if not args.run:
        print("PROBE_COMPILED",loader)
        return
    if not Path("/usr/bin/sandbox-exec").is_file():raise RuntimeError("Requires local macOS network policy")
    (home/"ic2-local-probe").touch()
    (home/"config").mkdir()
    (home/"config/fml.toml").write_text("earlyWindowControl = false\n")
    (home/"options.txt").write_text("version:5136\nlang:ru_ru\nrenderDistance:3\nguiScale:2\n"
        "onboardAccessibility:false\nskipMultiplayerWarning:true\nsoundCategory_master:0.0\nmaxFps:30\npauseOnLostFocus:false\n")
    if sha(args.original)!=DIGEST: raise ValueError("Wrong original")
    fixture=work/"original.fixture"
    shutil.copyfile(args.original,fixture)
    archive=home/"ic2/classic-2.8.222.zip"
    manual=home/"ic2/import"/NAME
    for stage in ("import","cached"):
        log=work/(stage+".log")
        token=secrets.token_hex(16)
        (home/"ic2-asset-probe").write_text(token+" "+stage+"\n")
        if manual.exists() or archive.exists()!=(stage=="cached"):raise ValueError("unexpected initial state")
        cmd=["/usr/bin/sandbox-exec","-p",'(version 1)(allow default)(deny network-outbound (remote ip "*:*"))',
             str(JAVA),"-Xmx2G","-XX:ActiveProcessorCount=4","-Duser.language=en",
             "-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=1","-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=1",
             "-Dic2.runProbe=true","-Dic2.assetSetup=true","-Dic2.assetStage="+stage,"-Dic2.assetToken="+token,
             "-Dic2.assetProfile="+str(home),*launcher,"--username","AssetTrial","--uuid",str(uuid.uuid4()),
             "--gameDir",str(home),"--width","1056","--height","640"]
        print("LAUNCH",loader,stage,log,flush=True)
        t=time.monotonic()
        with log.open("w") as file:
            res=subprocess.run(cmd,cwd=home,env=env,stdin=subprocess.DEVNULL,stdout=file,stderr=subprocess.STDOUT,timeout=140)
        messages=log.read_text(errors="replace")
        for line in messages.splitlines():
            if "IC2_ASSETS_" in line or "IC2_CLIENT_" in line:print(line,flush=True)
        if res.returncode!=0 or "IC2_CLIENT_PASS assets "+stage not in messages or "IC2_CLIENT_FAIL" in messages:
            raise RuntimeError(f"Failed {loader} {stage} {res.returncode}: {log}")
        for shot in (("missing","rejected","ready") if stage=="import" else ("cached",)):
            if not (home/"screenshots"/f"assets-{shot}.png").is_file():raise RuntimeError("missing shot "+shot)
        if stage=="import":
            if sha(manual)!=DIGEST or sha(fixture)!=DIGEST:raise ValueError("test original not preserved")
            stamp=(sha(archive),archive.stat().st_mtime_ns)
            # Only delete the two known temporary copies after the process has shut down.
            manual.unlink()
            fixture.unlink()
        elif manual.exists() or stamp!=(sha(archive),archive.stat().st_mtime_ns):
            raise RuntimeError("cache not reused")
        print("STAGE_PASS",loader,stage,round(time.monotonic()-t,2),flush=True)
    print("OFFLINE_PASS",loader,"cache",stamp[0],flush=True)


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("loader",choices=("fabric","neoforge","both"))
    p.add_argument("--original",type=Path,default=Path(os.getenv("IC2_ORIGINAL_JAR", Path.home()/"Downloads"/NAME)))
    p.add_argument("--libs",type=Path,default=ROOT/"build/libs")
    p.add_argument("--run",action="store_true",help="explicitly launch clean graphical clients")
    args=p.parse_args()
    for loader in (("fabric","neoforge") if args.loader=="both" else [args.loader]):play(loader,args)
