"""Measure IC2 explosion footprints in a fresh 1.12.2 Forge server."""
from pathlib import Path
import argparse
import hashlib
import shutil
import tempfile
import probe

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("jar",type=Path)
parser.add_argument("--accept-eula",required=True,action="store_true",help="Accept https://www.minecraft.net/eula for this disposable server")
parser.add_argument("--output",type=Path,default=probe.WORK/"blasts.tsv")
parser.add_argument("--check",type=Path)
parser.add_argument("--forge-dir",type=Path,default=probe.CACHE)
parser.add_argument("--jdk",type=Path,default=probe.JDK)
args=parser.parse_args()
if args.check and args.output.resolve()==args.check.resolve():
    parser.error("Keep the reference separate from the output")
probe.WORK.mkdir(parents=True,exist_ok=True)
with tempfile.TemporaryDirectory(prefix="blasts-",dir=probe.WORK) as folder:
    home=Path(folder)
    forge=args.forge_dir.resolve()/"forge-1.12.2-14.23.5.2859-universal.jar"
    jdk=args.jdk.resolve()
    print("Testing",args.jar,hashlib.sha256(args.jar.read_bytes()).hexdigest(),flush=True)
    probe.prepare(home,args.jar.resolve(),forge,jdk,"BlastProbe.java")
    probe.run_server(home,forge,jdk,probe.WORK/(home.name+".log"))
    args.output.parent.mkdir(parents=True,exist_ok=True)
    shutil.copyfile(home/"blasts.tsv",args.output)
    shutil.copyfile(home/"strengths.tsv",args.output.with_name(args.output.stem+"-strengths.tsv"))
    assert len(args.output.read_text().splitlines())==17
    if args.check:
        if args.output.read_bytes()!=args.check.read_bytes(): raise SystemExit("Explosion observations differ")
        reference=args.check.with_name(args.check.stem+"-strengths.tsv")
        if reference.read_bytes()!=(home/"strengths.tsv").read_bytes(): raise SystemExit("Block strength tables differ")
        print("PASS identical terrain in 16 fixtures and 130 block strengths")
