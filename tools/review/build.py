#!/usr/bin/env python3
"""Assemble an offline comparison from a verified report and unmodified reference captures."""
import argparse
from collections import defaultdict
import csv
import hashlib
import json
from pathlib import Path
import shutil
import struct
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
LOADERS = ("fabric","neoforge")


def rows(path):
    with path.open(encoding="utf-8") as src:
        return list(csv.DictReader(src, delimiter="\t", quoting=csv.QUOTE_NONE))


def require(ok, message):
    if not ok:
        raise ValueError(message)


def dimensions(path):
    with path.open("rb") as src:
        data = src.read(24)
    require(data[:8] == b"\x89PNG\r\n\x1a\n", path)
    return struct.unpack(">II",data[16:24])


def lines(path):
    result = [[[],[]] for _ in range(628)]
    for row in rows(path):
        text = result[int(row["index"])][("normal","advanced").index(row["mode"])]
        require(int(row["line"]) == len(text), path)
        text.append(row["text"])
    require(all(a and b for a,b in result),path)
    return result


def aggregate(root, references, version):
    original = root/"reference"
    original.mkdir(exist_ok=True)
    files = {}
    copies = []

    def check(path):
        if path not in files:
            files[path] = dimensions(path)
        return files[path]

    def copy(source, dest):
        dest.parent.mkdir(exist_ok=True,parents=True)
        if not dest.exists() or source.read_bytes()!=dest.read_bytes():
            shutil.copyfile(source,dest)
        copies.append(dest)
        return check(dest)

    def get(folder, file):
        for src in references[folder]:
            path = src/file
            if path.exists():
                return copy(path,original/folder/file)
        raise FileNotFoundError(file)

    catalog = lines(root/"legacy-tooltips.tsv")
    defs = {r["machine"]: r for r in rows(root/"original-layout.tsv")}
    require(len(defs)==104, "Expected layouts for 104 screens")
    groups = rows(root/"attributes/normal.tsv") if (root/"attributes/normal.tsv").exists() else None
    lookup = {}
    sets = []

    def pool(text):
        if text not in lookup:
            values = list(map(int,text.split(","))) if text else []
            require(all(0<=v<len(catalog) for v in values),"Invalid item index")
            lookup[text]=len(sets)
            sets.append(values)
        return lookup[text]

    def screenSize(file, logical):
        size = check(file)
        require(all(x>=2*n for x,n in zip(size,logical)),file)
        return size

    title = {}
    for key, row in defs.items():
        require(key.replace("_","").isalnum(),key)
        get("survey",key+".png")
    for page in range(3):
        get("icons",f"icons-{page}.png")
    for src in references["gauges"]:
        for path in sorted(src.glob("*-gauge-*.png")):
            get("gauges",path.name)
    filelist = {}
    for kind in ("hands","equipment"):
        paths = []
        for src in references[kind]:
            for p in sorted(src.glob(kind+"-*.png")):
                if all((root / loader / kind / p.name).exists() for loader in LOADERS):
                    get(kind,p.name)
                    paths.append(p.name)
        require(paths,kind)
        filelist[kind]=paths

    by_loader = {}
    for loader in LOADERS:
        jar = root.parent/"libs"/("ic2-26.4-"+loader+".jar")
        with ZipFile(jar) as archive:
            names = json.loads(archive.read("assets/ic2/lang/ru_ru.json"))
        side = root/loader
        live = lines(side/"icons/tooltips.tsv")
        icons = rows(side/"icons/icons.tsv")
        cases = rows(side/"icons/tooltip-diff.tsv")
        require(len(icons)==628 and len(cases)==1256,loader)
        poses = defaultdict(list)
        for row in rows(side/"icons/hand-diff.tsv"):
            poses[int(row["index"])].append(row["view"])
        sheets = [check(side/"icons"/f"icons-{i}.png") for i in range(3)]
        items = []
        for i,icon in enumerate(icons):
            meta = [cases[i],cases[i+628]]
            require(all(int(t["index"])==i and t["item"]==icon["item"] for t in meta),i)
            require(int(icon["index"])==i,icon)
            for mode,row in enumerate(meta):
                require((catalog[i][mode]==live[i][mode])==(row["comparison"]=="exact"),i)
            title.setdefault(icon["item"].split(":",1)[-1],catalog[i][0][0])
            group = ""
            if groups is not None:
                require(int(groups[i]["index"])==i and groups[i]["item"]==icon["item"],i)
                group=groups[i][loader+"_group"]
            items.append(dict(id=icon["item"],variant=icon["variant"],same=int(icon["exact"]),
                              shape=int(icon["shapeChanged"]),big=int(icon["changedOver32"]),
                              poses=poses[i],group=group,tips=live[i]))
        comparison = {r["machine"]:r for r in rows(side/"survey/comparison.tsv")}
        pixels = {r["machine"]:r for r in rows(side/"survey/pixels.tsv")}
        slotmap = defaultdict(list)
        for slot in rows(side/"rules/slot-rules.tsv"):
            require(not slot["errors"],slot)
            slotmap[slot["machine"]].append([int(slot["slot"]),int(slot["x"]),int(slot["y"]),
                    int(slot["active"]=="true"),int(slot["take"]=="true"),int(slot["limit"]),pool(slot["accepted"])])
        gauges = defaultdict(dict)
        for row in rows(side/"gauges/gauges.tsv"):
            key,pct = row["machine"],row["percent"]
            entry = gauges[key].setdefault(pct,[])
            entry.append([row["gauge"]]+[int(row[k]) for k in
                ("samples","exact","changedOver32","originalFill","actualFill","boundaryMismatch")])
        require(len(gauges)==14 and sum(len(a) for x in gauges.values() for a in x.values())==396,loader)
        panels = []
        for key,row in defs.items():
            dims = [int(row["width"]),int(row["height"])]
            file = key+".png"
            a,b = comparison[key],pixels[key]
            require([int(b[k]) for k in ["width","height"]]==dims,key)
            before=screenSize(original/"survey"/file,dims)
            after=screenSize(side/"survey"/file,dims)
            for pct in gauges[key]:
                name=f"{key}-gauge-{pct}.png"
                require(screenSize(original/"gauges"/name,dims)==before,name)
                require(screenSize(side/"gauges"/name,dims)==after,name)
            k=key.removeprefix("held_")
            label=title.get(k) or names.get(("item" if key!=k else "block")+".ic2."+k)
            require(bool(label),key)
            geometry=(a["sameOrder"]=="yes" and a["comparison"]=="geometry")
            panels.append(dict(id=key,name=label,dims=dims,before=before,after=after,
                               matched=geometry,cells=int(a["activeSlots"]),slots=slotmap[key],
                               same=int(b["exact"]),samples=int(b["samples"]),big=int(b["changedOver32"]),
                               frames=gauges[key]))
        fresh=root/"fresh"
        trace=rows(fresh/(loader+"-fresh-ticks.tsv"))
        require(len(trace)==540,"Incomplete starter trace")
        ticks=[]
        for row in trace:
            values=[int(row[k]) for k in ("phase","step","tick","generator_eu","batbox_eu","mill_eu",
                    "battery_eu","fuel_ticks","progress","raw","crushed","spent_eu","budget_eu")]
            require(sum(values[3:7])+values[7]*10+values[11]==values[12]==4000,values)
            ticks.append(values)
        markers=rows(fresh/(loader+"-fresh-line.tsv"))
        require(len(markers)==8,"Missing checkpoints")
        for section in ("hands","equipment"):
            for name in filelist[section]:
                check(side/section/name)
        for name in ["active","arrival","ready","machines","dark"]:
            check(side/"effects"/f"effects-{name}.png")
        by_loader[loader] = dict(items=items,panels=panels,ticks=ticks,markers=markers,sheets=sheets,
                sha=hashlib.sha256(jar.read_bytes()).hexdigest())
    with (original/"SHA256SUMS").open("w",encoding="utf-8") as fp:
        for p in sorted(set(copies)):
            fp.write(hashlib.sha256(p.read_bytes()).hexdigest()+"  "+p.relative_to(original).as_posix()+"\n")
    return dict(catalog=catalog,sets=sets,version=version,scenes=filelist,ports=by_loader)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("reports",type=Path,help="Directory containing the reports for both platforms")
    parser.add_argument("--version",default="26.4.14")
    for section in ("survey","icons","gauges","hands","equipment"):
        parser.add_argument("--"+section,nargs="+",type=Path,required=True,help="Original screenshot folders")
    args=parser.parse_args()
    root=args.reports.resolve()
    sources={name:getattr(args,name) for name in ("survey","icons","gauges","hands","equipment")}
    data=aggregate(root,sources,args.version)
    html=(HERE/"review.html").read_text(encoding="utf-8")
    payload=json.dumps(data,ensure_ascii=False,separators=(",",":")).replace("<",r"\u003c")
    for name,text in (("/*STYLE*/",(HERE/"review.css").read_text(encoding="utf-8")),
                      ("/*SCRIPT*/",(HERE/"review.js").read_text(encoding="utf-8")),
                      ("/*DATA*/",payload)):
        require(html.count(name)==1,name)
        html=html.replace(name,text)
    (root/"index.html").write_text(html,encoding="utf-8")
    print(f"Saved {root/'index.html'}, {len(html):,} characters, {len(data['sets'])} slot filters")


if __name__=="__main__":
    main()
