"""Measure IC2 reactor component behaviour in a fresh 1.12.2 Forge server."""
from pathlib import Path
import argparse
import hashlib
import shutil
import tempfile
import probe

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("jar",type=Path)
parser.add_argument("--accept-eula",required=True,action="store_true",help="Accept https://www.minecraft.net/eula for this disposable server")
parser.add_argument("--output",type=Path,default=probe.WORK/"chambers.tsv")
parser.add_argument("--check",type=Path)
parser.add_argument("--forge-dir",type=Path,default=probe.CACHE)
parser.add_argument("--jdk",type=Path,default=probe.JDK)
args=parser.parse_args()
if args.check and args.output.resolve()==args.check.resolve():
    parser.error("Keep the reference separate from the output")
probe.WORK.mkdir(parents=True,exist_ok=True)
with tempfile.TemporaryDirectory(prefix="chambers-",dir=probe.WORK) as folder:
    home=Path(folder)
    forge=args.forge_dir.resolve()/"forge-1.12.2-14.23.5.2859-universal.jar"
    jdk=args.jdk.resolve()
    print("Testing",args.jar,hashlib.sha256(args.jar.read_bytes()).hexdigest(),flush=True)
    probe.prepare(home,args.jar.resolve(),forge,jdk,"ChamberProbe.java")
    probe.run_server(home,forge,jdk,probe.WORK/(home.name+".log"))
    args.output.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(home/"chambers.tsv",args.output)
    count=len(args.output.read_text().splitlines())-1
    if count!=265: raise RuntimeError("Incomplete reactor series")
    if args.check and args.output.read_bytes()!=args.check.read_bytes():
        raise SystemExit("Reactor measurements differ")
    print("PASS",count,"reactor observations")
