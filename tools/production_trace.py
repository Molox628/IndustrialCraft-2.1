"""Compare 440 production ticks and 24 cycles of nine reactors with the IC2 2.8.222 recordings, across real server restarts."""
from pathlib import Path
import argparse
import os
import re
import tempfile

TRACES = {"LINE":"generator-macerator.tsv","SLOTS":"machine-trace.tsv"}


def capture(game, offset, ticks):
    started=game.batch(f"ic2_trace {offset}")
    if "IC2_TRACE_STARTED" not in started:
        raise RuntimeError(started)
    game.sprint(ticks)
    result=game.batch("ic2_trace_stop")
    stop=re.search(r"IC2_TRACE_STOPPED (\d+)",result)
    if not stop:
        raise RuntimeError(result)
    return int(stop[1])


def compare(name, logs, reference):
    result=Path(logs[0]).parent
    for key,filename in TRACES.items():
        expected=(reference/filename).read_text().splitlines()
        if len(expected)!=441:
            raise RuntimeError("Missing IC2 reference for "+filename)
        actual=[]
        for path in logs:
            actual.extend(re.findall(r"IC2_TRACE_"+key+r" (\d+(?:\t-?\d+)+)",path.read_text(errors="replace")))
        path=result/(name+"-"+filename)
        path.write_text("\n".join([expected[0],*actual])+"\n")
        if len(actual)!=440:
            raise RuntimeError(f"{path} captured {len(actual)} ticks instead of 440")
        for tick,(old,new) in enumerate(zip(expected[1:],actual),1):
            if old==new: continue
            values=zip(expected[0].split("\t"),old.split("\t"),new.split("\t"))
            diff=", ".join(f"{field} expected {a} got {b}" for field,a,b in values if a!=b)
            raise RuntimeError(f"{path}, tick {tick}, {diff}\nIC2 {old}\n26.4 {new}")
        print(f"PASS {name} {filename} all 440 ticks", flush=True)
    # The 1.12.2 probe ran one design at a time. The nine in-world cores run in parallel.
    filename="reactor-trace.tsv"
    expected=(reference/filename).read_text().splitlines()
    if len(expected)!=217: raise RuntimeError("Incomplete original reactor recordings")
    actual=[]
    for log in logs:
        actual.extend(re.findall(r"IC2_TRACE_CORE ([^\r\n]+)",log.read_text(errors="replace")))
    designs=[row.split("\t")[0] for row in expected[1::24]]
    if len(set(designs))!=9: raise RuntimeError("Unexpected reactor fixture order")
    actual.sort(key=lambda row: designs.index(row.split("\t")[0]))
    path=result/(name+"-"+filename)
    path.write_text("\n".join([expected[0],*actual])+"\n")
    if len(actual)!=216: raise RuntimeError(f"{path} captured {len(actual)} of 216 cycles")
    for old,new in zip(expected[1:],actual):
        if old!=new: raise RuntimeError(f"{path}\nIC2 {old}\n26.4 {new}")
    print(f"PASS {name} {filename} all 216 cycles on 9 in-world reactors",flush=True)


def verify(game, reference):
    if capture(game,0,482)!=480: raise RuntimeError("Incomplete production trace")
    path=Path(game.reader.name)
    compare(path.stem,[path],reference)
    game.batch("fill 7 246 8 8 270 8 air","kill @e[type=item,x=6,y=245,z=7,dx=4,dy=27,dz=2]",
               "fill 2 242 8 12 242 8 air","kill @e[type=item,x=1,y=241,z=7,dx=13,dy=3,dz=2]")


def restart(target,java,logs):
    import server_test as st
    import blast_test
    with tempfile.TemporaryDirectory(prefix=target+"-trace-",dir=logs) as temp:
        home=Path(temp)
        command=st.prepare(home,target,java)
        st.build_probe.install(home,target,java)
        paths=[logs/f"{target}-{phase}.log" for phase in ("first","second")]
        with st.server(home,command,paths[0]) as game:
            initial=blast_test.checkpoint(game)
            offset=capture(game,0,124)
            fuse=blast_test.remaining(game)
            if initial-offset!=fuse or fuse<128: raise RuntimeError(f"Unexpected fuse {initial} -> {fuse}")
            if not 120<=offset<=130: raise RuntimeError(f"Unexpected offset {offset}")
            print(f"Checkpoint {target} after tick {offset}",flush=True)
        (home/"resume-ic2-trace").touch()
        with st.server(home,command,paths[1]) as game:
            if blast_test.remaining(game)!=fuse: raise RuntimeError(f"Charge did not resume at {fuse}")
            if capture(game,offset,482-offset)!=480: raise RuntimeError("Incomplete resumed trace")
            blast_test.spent(game)
            print(f"PASS {target} restart at fuse {fuse} with contents, settings and single detonation",flush=True)
        compare(target+"-restart",paths,st.REFERENCE)


if __name__=="__main__":
    import server_test as st
    parser=argparse.ArgumentParser(description=__doc__,allow_abbrev=False)
    parser.add_argument("target",nargs="?",choices=["fabric","neoforge","both"],default="both")
    parser.add_argument("--accept-eula",action="store_true",required=True,
                        help="Accept https://aka.ms/MinecraftEULA for temporary test servers")
    args=parser.parse_args()
    java=Path(os.environ["JAVA_HOME"]).resolve()/"bin/java"
    reports=st.PROJECT/"build/reports"
    reports.mkdir(parents=True,exist_ok=True)
    logs=Path(tempfile.mkdtemp(prefix="trace-restart-",dir=reports))
    for target in (("fabric","neoforge") if args.target=="both" else [args.target]):
        restart(target,java,logs)
