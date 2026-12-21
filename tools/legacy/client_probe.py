"""Capture 1.12.2 IC2 creative stacks, GUI rasters and slot layout from disposable profiles on Apple silicon."""
import argparse
import json
from pathlib import Path
import os
import platform
import shutil
import subprocess
import tempfile
import zipfile

TOOLS=Path(__file__).resolve().parent
ROOT=TOOLS.parents[1]
LEGACY=ROOT.parent/"ic2_1.12.2"
FORGE="1.12.2-14.23.5.2859"


def lib(prism, artifact, classifier=None):
    group, name, version, *suffix=artifact.split(":")
    if classifier: suffix=[classifier]
    return prism/"libraries"/group.replace(".","/")/name/version/("-".join([name,version]+suffix)+".jar")


def classpath(prism, natives):
    jars=[]
    for key, version in [("net.minecraftforge","14.23.5.2859"),("org.lwjgl","2.9.4-nightly-20150209"),("net.minecraft","1.12.2")]:
        for desc in json.loads((prism/"meta"/key/(version+".json")).read_text())["libraries"]:
            entry=desc["name"]
            if entry in ("com.mojang:text2speech:1.10.3","ca.weblite:java-objc-bridge:1.0.0"): continue
            if "natives" in desc:
                which=desc["natives"].get("osx-arm64")
                if not which: continue
                with zipfile.ZipFile(lib(prism,entry,which)) as z:
                    for file in z.namelist():
                        if file.endswith((".dylib",".jnilib")):
                            (natives/Path(file).name).write_bytes(z.read(file))
            else:
                location=lib(prism,entry)
                if not location.is_file(): raise FileNotFoundError(location)
                if location not in jars: jars.append(location)
    jars.append(lib(prism,"com.mojang:minecraft:1.12.2:client"))
    return jars


def launch(args):
    if (platform.system(),platform.machine())!=("Darwin","arm64"):
        raise SystemExit("This local launcher uses the macOS arm64 LWJGL2 natives.")
    args.out.mkdir(parents=True,exist_ok=False)
    log=args.out/"client.log"
    with tempfile.TemporaryDirectory(prefix="reference-",dir=args.out) as tmp:
        home=Path(tmp)
        natives=home/"natives"
        classes=home/"classes"
        mods=home/"mods"
        for directory in (classes,natives,mods): directory.mkdir()
        jars=classpath(args.prism,natives)
        mapped=next((args.legacy/".work/gradle-home/caches/forge_gradle/minecraft_user_repo").rglob("*20171003-1.12.jar"))
        dev=next((args.legacy/"build/dev").glob("*-rebuilt-dev.jar"))
        mapper=next((args.legacy/".work/gradle-home/caches/modules-2").rglob("SpecialSource-1.11.4-shaded.jar"))
        mapping=args.legacy/"build/createMcpToSrg/output.srg"
        java=args.jdk/"bin/java"
        run=lambda argv:subprocess.run(list(map(str,argv)),cwd=home,check=True)
        run([args.jdk/"bin/javac","-proc:none","-encoding","UTF-8","-d",classes,
             "-cp",os.pathsep.join(map(str,[dev,mapped]+jars)),TOOLS/"ClientProbe.java"])
        run([args.jdk/"bin/jar","cf","probe-dev.jar","-C",classes,"."])
        run([java,"-jar",mapper,"-i","probe-dev.jar","-o",mods/"reference.jar","-m",mapping,"--quiet"])
        (home/"reference.scratch").touch()
        (home/"screens.txt").write_text("\n".join(args.machines)+"\n" if args.machines else "")
        (home/"options.txt").write_text(f"lang:{args.language}\nrenderDistance:3\nmaxFps:45\npauseOnLostFocus:false\n"
                                         "guiScale:2\nsoundCategory_master:0.0\nenableVsync:false\ntutorialStep:none\n")
        shutil.copyfile(args.ic2,mods/"industrialcraft.jar")
        cmd=[java,"-Xmx2G","-Djava.library.path="+str(natives),"-Dorg.lwjgl.librarypath="+str(natives),
             "-Dlog4j2.formatMsgNoLookups=true","-Dfml.disableVersionCheck=true","-Duser.language=en",
             "-Dhttps.proxyHost=127.0.0.1","-Dhttps.proxyPort=1","-Dhttp.proxyHost=127.0.0.1","-Dhttp.proxyPort=1",
             "-Dic2.captureGauges="+str(args.gauges).lower(),
             "-Dic2.captureHands="+str(args.hands).lower(),
             "-Dic2.capturePoses="+str(args.poses).lower(),
             "-Dic2.captureEquipment="+str(args.equipment).lower(),
             "-Dic2.captureObscurator="+str(args.obscurator).lower(),
             "-Dic2.captureReference=true","-Dic2.captureIcons="+str(args.icons).lower(),"-Dic2.captureSurvey="+str(args.survey).lower(),"-cp",os.pathsep.join(map(str,jars)),"net.minecraft.launchwrapper.Launch",
             "--tweakClass","net.minecraftforge.fml.common.launcher.FMLTweaker","--username","IC2Reference",
             "--accessToken","0","--version","1.12.2","--userType","legacy","--gameDir",home,
             "--assetsDir",args.prism/"assets","--assetIndex","1.12","--width","1000","--height","650"]
        with log.open("wb") as log_file:
            proc=subprocess.Popen(cmd,cwd=home,stdout=log_file,stderr=subprocess.STDOUT)
            try:
                proc.wait(timeout=110+(25 if args.equipment else 0)+(25 if args.hands else 0)+len(args.machines)*(12 if args.gauges else 5))
            except subprocess.TimeoutExpired:
                proc.terminate()
                try: proc.wait(timeout=15)
                except subprocess.TimeoutExpired: proc.kill(); proc.wait()
        for path in ["creative.tsv","screens.tsv","scanner.tsv","hand-poses.tsv","battery-icons.tsv",
                     "mode-icons.tsv","tooltips.tsv","slot-rules.tsv","screenshots","reference.pass","crash-reports"]:
            if (home/path).exists(): shutil.move(home/path,args.out/path)
        if not (args.out/"reference.pass").is_file():
            raise SystemExit("Reference capture incomplete. See "+str(log))
        print("Captured",args.out)


if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("ic2",type=lambda x:Path(x).resolve())
    p.add_argument("--prism",type=Path,default=Path.home()/"Library/Application Support/PrismLauncher")
    p.add_argument("--legacy",type=Path,default=LEGACY)
    p.add_argument("--jdk",type=Path,default=LEGACY/".work/jdk8")
    p.add_argument("--out",type=lambda x:Path(x).resolve(),required=True)
    p.add_argument("--language",choices=["ru_ru","en_us"],default="ru_ru")
    p.add_argument("--icons",action="store_true",help="also render the creative samples in three fixed grids")
    p.add_argument("--gauges",action="store_true",help="capture 11 fill levels of the selected machine gauges")
    p.add_argument("--hands",action="store_true",help="capture six pairs of items in real survival hands")
    p.add_argument("--poses",action="store_true",help="record all 628 baked item transforms in four hand contexts")
    p.add_argument("--equipment",action="store_true",help="capture 12 real survival armour and HUD states after the machine survey")
    p.add_argument("--obscurator",action="store_true",help="render all six sides of an IC2 ore on a charged obscurator")
    p.add_argument("--survey",action="store_true",help="log and skip blocks without a GUI")
    p.add_argument("--machines",nargs="*",default=["generator","batbox","macerator","nuclear_reactor"])
    launch(p.parse_args())
