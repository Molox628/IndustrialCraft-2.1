#!/usr/bin/env python3
"""Replay recipe examples through the player crafting menu on two local IC² servers."""
import argparse
import csv
import hashlib
from importlib.util import spec_from_file_location,module_from_spec
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

HERE=Path(__file__).resolve().parent


def install(home,target,java,project):
    # Reuse the isolated test-mod builder in the project's fresh-world harness.
    root=home/"bench"
    root.mkdir()
    (root/"start").mkdir()
    shutil.copyfile(project/"tools/fresh_test.py",root/"fresh_test.py")
    shutil.copyfile(HERE/"Starter.java",root/"start/Starter.java")
    spec=spec_from_file_location("bench_test",root/"fresh_test.py")
    helper=module_from_spec(spec)
    spec.loader.exec_module(helper)
    helper.install(home,target,java)


def play(dest,project,target):
    from server_test import prepare,Console
    from crafting_examples import examples,read_tsv
    from private_reference import CRAFTING, available
    if not available(CRAFTING):
        return
    raw={r["id"]:r for r in read_tsv(CRAFTING)}
    java=Path(os.environ["JAVA_HOME"])/"bin/java"
    with tempfile.TemporaryDirectory(prefix=target+"-",dir=dest) as tmp:
        home=Path(tmp)
        command=prepare(home,target,java)
        jar=home/"mods/ic2.jar"
        digest=hashlib.sha256(jar.read_bytes()).hexdigest()
        print(target,digest,flush=True)
        with (home/"bench.tsv").open("w") as f:
            for key,grid,result,count in examples():
                cols=[key,result,str(count),raw[key]["hidden"],raw[key]["consuming"]]
                cells=[grid.get(i,"-") for i in range(9)]
                f.write("\t".join(cols+cells)+"\n")
        shutil.copyfile(home/"bench.tsv",dest/"input.tsv")
        install(home,target,java,project)
        log=dest/(target+".log")
        with log.open("w") as out,log.open(encoding="utf-8",errors="replace") as handle:
            job=subprocess.Popen(command,cwd=home,stdin=subprocess.PIPE,stdout=out,stderr=subprocess.STDOUT,text=True)
            server=Console(job,handle)
            try:
                server.until("IC2_BENCH_END",170)
            finally:
                if job.poll() is None:
                    try:
                        server.send("stop")
                        job.wait(timeout=40)
                    except (BrokenPipeError,subprocess.TimeoutExpired):
                        job.kill()
                        job.wait()
                job.stdin.close()
                if (home/"out.tsv").is_file():
                    shutil.copyfile(home/"out.tsv",dest/(target+".tsv"))
        if job.returncode or "IC2_BENCH_DONE" not in log.read_text(errors="replace"):
            raise SystemExit("Check "+str(log))
        rows=list(csv.DictReader((dest/(target+".tsv")).open(),delimiter="\t"))
        errors=[r for r in rows if r["status"]!="pass"]
        from collections import Counter
        print(target,len(rows),"samples",Counter(r["mode"] for r in rows),"errors",len(errors),flush=True)
        for e in errors[:5]: print(e,flush=True)
        (dest/(target+"-sha256.txt")).write_text(digest+"  ic2-26.4-"+target+".jar\n")
        return bool(errors) or len(rows)!=2302


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--project",required=True,type=Path)
    parser.add_argument("--target",choices=("fabric","neoforge","both"),default="both")
    parser.add_argument("--accept-eula",action="store_true")
    parser.add_argument("--dest",type=Path,default=HERE/"results")
    args=parser.parse_args()
    if not args.accept_eula:
        parser.error("Read https://aka.ms/MinecraftEULA before --accept-eula")
    project=args.project.resolve()
    sys.path.insert(0,str(project/"tools"))
    args.dest.mkdir(parents=True,exist_ok=True)
    errors=[play(args.dest.resolve(),project,target) for target in (("fabric","neoforge") if args.target=="both" else (args.target,))]
    sys.exit(int(any(errors)))
