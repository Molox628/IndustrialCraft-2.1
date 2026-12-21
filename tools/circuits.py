"""Update the 1.12.2 OreDictionary circuit slots, preserving exact item outputs."""
import argparse
import csv
import json
from pathlib import Path

from private_reference import CRAFTING, RECIPES, available, have_recipes

ROOT=Path(__file__).resolve().parents[1]
DATA=ROOT/"common/src/main/resources/data"
CHIPS={"ic2:circuit":"basic","ic2:advanced_circuit":"advanced"}


def update(write):
    if not available(CRAFTING) or not have_recipes():
        return

    def save(path,data):
        if path.is_file() and data==json.loads(path.read_text()): return
        if not write: raise SystemExit("Outdated circuit ingredients: "+str(path))
        path.parent.mkdir(exist_ok=True,parents=True)
        path.write_text(json.dumps(data,indent=2,ensure_ascii=False)+"\n")

    for item,level in CHIPS.items():
        save(DATA/f"c/tags/item/circuits/{level}.json",dict(values=[item]))
        save(DATA/f"ic2/tags/item/recipe_circuits/{level}.json",dict(values=[item,dict(id=f"#c:circuits/{level}",required=False)]))

    def convert(value):
        if isinstance(value,list): return [convert(v) for v in value]
        if isinstance(value,dict): return {k:convert(v) for k,v in value.items()}
        return "#ic2:recipe_circuits/"+CHIPS[value] if value in CHIPS else value

    counts={k:0 for k in CHIPS.values()}
    for path in RECIPES.rglob("*.json"):
        row=json.loads(path.read_text())
        for field in ("key","ingredients"):
            if field not in row: continue
            row[field]=convert(row[field])
            for level in counts:
                if '"#ic2:recipe_circuits/'+level+'"' in json.dumps(row[field]): counts[level]+=1
        save(path,row)
    for path in (DATA/"ic2/advancement/recipes").rglob("*.json"):
        row=json.loads(path.read_text())
        if "has_ingredient" in row["criteria"]:
            entry=row["criteria"]["has_ingredient"]
            entry["conditions"]=convert(entry["conditions"])
        save(path,row)
    with CRAFTING.open(encoding="utf-8") as f:
        recipes=list(csv.DictReader(f,delimiter="\t",quoting=csv.QUOTE_NONE))
    for level,count in counts.items():
        assert sum("ore:circuit"+level.title()+"*" in r["inputs"] for r in recipes)==count,counts
    print("Circuit recipes",counts)


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write",action="store_true")
    update(parser.parse_args().write)
