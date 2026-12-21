#!/usr/bin/env python3
"""Measure real UU transfer through 32 small bronze pipes on two local IC² servers."""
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
    root=home/"flow"
    root.mkdir()
    (root/"start").mkdir()
    shutil.copyfile(project/"tools/fresh_test.py",root/"fresh_test.py")
    shutil.copyfile(HERE/"Starter.java",root/"start/Starter.java")
    spec=spec_from_file_location("flow_test",root/"fresh_test.py")
    helper=module_from_spec(spec)
    spec.loader.exec_module(helper)
    helper.install(home,target,java)



LAYOUTS=[
 ("adjacent",1,0,True,False),
 ("one_ejector",3,1,True,False),
 ("one_cover",5,1,False,True),
 ("one_both",7,1,True,True),
 ("long_ejector",9,32,True,False),
 ("long_cover",11,32,False,True),
 ("long_both",13,32,True,True),
 ("passive",15,32,False,False),
 ("all_covers",3,32,False,True),
 ("all_both",7,32,True,True),
 ("all_spaced",11,32,False,True),
]


def lay(game,home):
    with (home/"layouts.tsv").open("w") as f:
        for layout in LAYOUTS:
            key,z,n,eject,cover=layout
            f.write("\t".join(map(str,layout))+"\n")
            ops=[]
            base=100 if key.startswith("all_") else 200
            for x in range(1,16 if n==32 else 2,2):
                pos=f"{x} {base-1} {z}"
                ops.append(f"setblock {pos} ic2:matter_generator"+"{tank:"+("128" if n==32 else "1038")+"}")
                if eject:ops.append(f"item replace block {pos} container.5 with ic2:fluid_ejector_upgrade")
            for i in range(n):
                x=1+min(i,14)
                y=base+max(i-14,0)
                pos=f"{x} {y} {z}"
                fluid='{ic2FluidId:"ic2:uu_matter",ic2Amount:14}' if i==14 else ''
                ops.append(f"setblock {pos} ic2:bronze_pipe_small"+fluid)
                if cover and y==base and x%2==1:
                    ops.append(f"item replace block {pos} container.0 with ic2:pump_lv_cover")
                if key.startswith("all_") and i>0 and (key!="all_spaced" or i%4==0):
                    side=4 if i<=14 else 0
                    ops.append(f"item replace block {pos} container.{side} with ic2:pump_lv_cover")
            sink=f"15 {base+18} {z}" if n==32 else f"1 {200+n} {z}"
            ops.append(f"setblock {sink} ic2:replicator")
            game.batch(*ops)
    (home/"begin.scratch").touch()
    game.until("IC2_FLOW_READY",12)


def check(file):
    data={name:[] for name,*_ in LAYOUTS}
    with file.open() as f:
        for r in csv.DictReader(f,delimiter="\t"):
            i=int(r["tick"])
            layout=r["layout"]
            series=data[layout]
            assert i==len(series)
            sources=[int(x) for x in r["sources"].split(",")]
            pipes=[int(x) for x in r["segments"].split(",") if x]
            a,b,c=map(int,(r["generators_mB"],r["pipes_mB"],r["replicator_mB"]))
            assert a==sum(sources) and b==sum(pipes) and min(a,b,c)>=0
            assert a+b+c==int(r["total_mB"])==1038
            assert not series or series[-1][2]<=c
            assert (n:=next(x[2] for x in LAYOUTS if x[0]==layout))==len(pipes)
            assert (8 if n==32 else 1)==len(sources)
            if not i:
                assert c==0 and a==(1024 if n==32 else 1038)
            if layout=="passive":assert a>=1024 and c<=14 and (not series or series[-1][0]<=a)
            series.append((a,b,c))
    with file.with_suffix(".summary.tsv").open("w") as f:
        f.write("layout\tfirst_delivery\tfull_delivery\ttick_200_mB\ttick_1000_mB\ttick_6000_mB\tend_sources\tend_pipes\n")
        for key,v in data.items():
            assert len(v)==6001
            first=next((i for i,r in enumerate(v) if r[2]),"-")
            full=next((i for i,r in enumerate(v) if r[2]==1038),"-")
            line="\t".join(map(str,[key,first,full,v[200][2],v[1000][2],v[-1][2],*v[-1][:2]]))
            print(line,flush=True)
            f.write(line+"\n")
            if key=="adjacent":assert full==21
            if key in ("all_covers","all_both"):assert full==26
            if key=="all_spaced":assert full!="-" and full<=1000


def play(dest,project,target):
    from server_test import prepare,server
    java=Path(os.environ["JAVA_HOME"])/"bin/java"
    with tempfile.TemporaryDirectory(prefix=target+"-",dir=dest) as tmp:
        home=Path(tmp)
        command=prepare(home,target,java)
        digest=hashlib.sha256((home/"mods/ic2.jar").read_bytes()).hexdigest()
        install(home,target,java,project)
        (home/"probe.scratch").touch()
        log=dest/(target+".log")
        print(target,digest,flush=True)
        with server(home,command,log) as game:
            lay(game,home)
            for ticks in (200,800,2500,2500):game.advance(ticks)
        assert "IC2_FLOW_DONE" in log.read_text() and "IC2_FLOW_FAIL" not in log.read_text()
        file=dest/(target+".tsv")
        shutil.copyfile(home/"readings.tsv",file)
        check(file)
        (dest/(target+"-sha256.txt")).write_text(digest+"  ic2-26.4-"+target+".jar\n")
        print("PASS 11 layouts x 6001 observations",target,flush=True)
        return False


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
