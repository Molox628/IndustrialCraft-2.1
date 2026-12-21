#!/usr/bin/env python3
"""Validate visible sub-models, including states omitted by a single inventory screenshot."""
import json
from pathlib import Path
from zipfile import ZipFile
import sys
import generate_hand_models

PREFIX = "assets/ic2/"
HORIZONTAL = ("north", "east", "south", "west")
FLUIDS = ("air biogas biomass construction_foam coolant creosote distilled_water heavy_water hot_coolant "
          "hot_water hydrogen milk oxygen pahoehoe_lava steam superheated_steam uu_matter weed_ex lava water").split()


def check(condition, name):
    if not condition:
        raise SystemExit(f"FAIL model {name}")


def verify(files):
    generate_hand_models.verify(files)

    def read(path):
        return json.loads(files[PREFIX + path + ".json"])

    def item(name):
        return read("items/" + name)["model"]

    def model(ref):
        check(ref.startswith("ic2:"), ref)
        return read("models/" + ref[4:])

    for name in ("forge_hammer", "cutter", "wrench", "wrench_new", "wind_meter", "foam_sprayer"):
        parent = "minecraft:item/handheld" if name in {"wind_meter", "foam_sprayer"} else "minecraft:item/generated"
        check(model(item(name)["model"])["parent"] == parent, name + " hand pose")
    for name in ("re_battery", "advanced_re_battery", "energy_crystal", "lapotron_crystal",
                 "charging_re_battery", "advanced_charging_re_battery", "charging_energy_crystal",
                 "charging_lapotron_crystal"):
        selector = item(name)
        check(selector["type"] == "minecraft:range_dispatch" and selector["property"] == "ic2:battery_stage",
              name + " charge source")
        check([entry["threshold"] for entry in selector["entries"]] == [1, 2, 3, 4], name + " stage numbers")
        variants = [selector["fallback"]] + [entry["model"] for entry in selector["entries"]]
        for stage, variant in enumerate(variants):
            check(model(variant["model"])["textures"]["layer0"] == f"ic2:item/energy/{name}_{stage}",
                  name + " battery sprite " + str(stage))
    saber = item("nano_saber")
    check(saber["type"] == "minecraft:condition" and saber["property"] == "ic2:saber_active", "saber switch")
    for key, expected in (("on_true", "nano_saber_active"), ("on_false", "nano_saber")):
        check(model(saber[key]["model"])["textures"]["layer0"] == "ic2:item/" + expected, "saber sprite")
    for prefix in ("", "advanced_", "fluid_"):
        for action in ("ejector", "pulling"):
            name = prefix + action + "_upgrade"
            selector = item(name)
            check(selector["type"] == "minecraft:range_dispatch" and selector["property"] == "ic2:upgrade_direction",
                  name + " direction")
            check([entry["threshold"] for entry in selector["entries"]] == [1, 2, 3, 4, 5, 6], name + " sides")
            variants = [selector["fallback"]] + [entry["model"] for entry in selector["entries"]]
            for choice, side in zip(variants, ("", "_down", "_up", "_north", "_south", "_west", "_east")):
                check(model(choice["model"])["textures"]["layer0"] == "ic2:item/" + name + side, name + side)
    toolbox = item("tool_box")
    check(toolbox["type"] == "minecraft:condition" and toolbox["property"] == "ic2:toolbox_open",
          "toolbox view selection")
    for key, variant in (("on_false", "tool_box"), ("on_true", "tool_box_open")):
        check(model(toolbox[key]["model"]) == {
            "parent": "minecraft:item/generated", "textures": {"layer0": "ic2:item/" + variant}},
            "toolbox sprite " + variant)
    case = item("fluid_cell")
    check(case["model"] == "ic2:item/fluid_cell", "empty cell")
    check(item("universal_cell") == {"type": "minecraft:composite",
                                    "models": [case, {"type": "ic2:cell_window"}]}, "dynamic cell window")
    check(item("obscurator") == {"type": "minecraft:composite", "models": [
        {"type": "minecraft:model", "model": "ic2:item/obscurator"},
        {"type": "ic2:obscurator_preview"}]}, "obscurator and sample")
    walls = read("blockstates/wall")["variants"]
    check(len(walls) == 28 and read("blockstates/printed_wall")["variants"] == walls,
          "16 ordinary wall colours plus 12 legacy materials before and after printing")
    check(PREFIX + "items/printed_wall.json" not in files, "no separate item for the tile")
    for index, sample in enumerate(("stone", "cobblestone", "stone_bricks", "bricks", "oak_planks", "spruce_planks",
                                    "dirt", "sandstone", "quartz_block", "polished_andesite", "iron_block", "deepslate"), 1):
        check(walls[f"surface={index}"]["model"] == "minecraft:block/" + sample, "old wall " + sample)
    for color in ("black blue brown cyan gray green light_blue light_gray lime magenta orange pink purple red white yellow").split():
        check(walls[f"color={color},surface=0"]["model"] == "ic2:block/wall_" + color, "wall " + color)
    opening, = model("ic2:item/fluid/cell_window")["elements"]
    check(opening["from"] == [7, 3, 7.6] and opening["to"] == [9, 13, 8.4], "cell aperture")
    check(set(opening["faces"]) == {"north", "south"} and
          all(face["texture"] == "#fluid" for face in opening["faces"].values()), "cell faces")
    for fluid in FLUIDS:
        cell = ("cf" if fluid == "construction_foam" else fluid) + "_cell"
        layers = item(cell)
        check(layers["type"] == "minecraft:composite" and len(layers["models"]) == 2, cell)
        base, fill = layers["models"]
        check(base == case, f"{cell} case")
        layer = model(fill["model"])
        check(layer["parent"] == "ic2:item/fluid/cell_window", f"{cell} aperture")
        actual = layer["textures"]["fluid"]
        if fluid == "water":
            sheet = item("water_sheet")
            check(actual == model(sheet["model"])["textures"]["layer0"] and
                  fill["tints"] == sheet["tints"], "water sheet and water cell")
        elif fluid == "lava":
            check(actual == "minecraft:block/lava_still", cell)
        else:
            check(actual == "ic2:block/fluid/" + fluid + "_still", cell)
            meta = files[PREFIX + "textures/" + actual[4:] + ".png.mcmeta"]
            check(meta is None or "animation" in json.loads(meta), f"{cell} animation")
    for cell in ("water_cell", "weed_ex_cell"):
        check(item("partial_" + cell) == item(cell), "partial_" + cell)

    for part in ("coke_kiln", "coke_kiln_hatch", "coke_kiln_grate"):
        states = read("blockstates/" + part)["variants"]
        turns = {face: (0, i * 90) for i, face in enumerate(HORIZONTAL)}
        if part != "coke_kiln":
            turns.update(up=(270, 0), down=(90, 0))
        for face, rotation in turns.items():
            for lit in ("true", "false"):
                key = f"facing={face},lit={lit}"
                state = states[key]
                check(state["uvlock"] and (state.get("x", 0), state.get("y", 0)) == rotation, part + " " + key)
                textures = model(state["model"])["textures"]
                active = lit == "true" and part == "coke_kiln"
                check(textures["north"] == "ic2:block/" + part + ("_active" if active else ""), part + " front")
                check(all(textures[k] == "ic2:block/refractory_bricks"
                          for k in ("up", "down", "east", "south", "west", "particle")), part + " brickwork")

    for material, color in (("wooden", 10454093), ("iron", 13158600), ("bronze", 16744448), ("steel", 8421504)):
        box = item(material + "_storage_box")
        gui, = box["cases"]
        check(gui["when"] == "gui" and box["fallback"]["tints"][0]["value"] == color, material + " box")
        faces = model(gui["model"]["model"])["elements"][0]["faces"]
        check(len(gui["model"]["tints"]) == 3 and {f["tintindex"] for f in faces.values()} == {0, 1, 2},
              material + " GUI lighting")
    check(model(item("personal_chest")["model"])["elements"] == model("ic2:block/personal_chest")["elements"],
          "cabinet body")
    pipe = model(item("mining_pipe")["model"])["display"]["gui"]
    check(pipe["scale"] == [.625] * 3 and pipe["rotation"] == [30, 225, 0], "mining pipe")
    post, *arms = read("blockstates/iron_fence")["multipart"]
    check("when" not in post and len(arms) == 4, "iron fence")
    for i, side in enumerate(HORIZONTAL):
        arm, = [entry["apply"] for entry in arms if entry["when"] == {side: "true"}]
        check(arm["uvlock"] and arm.get("y", 0) == 90 * i and arm["model"] == "ic2:block/iron_fence_side", side)
    print("PASS 6 tool poses, 160 left-hand poses, 40 battery sprites, 44 mode sprites, 2 toolbox states, 20 fluid cells, 2 partial cells, 32 kiln states, storage boxes, cabinet, mining pipe, fence, obscurator and walls")


if __name__ == "__main__":
    from asset_index import assets, INDEX
    if len(sys.argv) == 1:
        files = assets(INDEX.read_text())
        directory = Path(__file__).resolve().parents[1] / "common/src/main/resources"
        files.update({file.relative_to(directory).as_posix(): file.read_bytes() for file in (directory / PREFIX).rglob("*")
                      if file.suffix in (".json", ".mcmeta")})
        verify(files)
    for filename in sys.argv[1:]:
        with ZipFile(filename) as jar:
            files = assets(jar.read("ic2/legacy-assets.tsv").decode())
            files.update({name: jar.read(name) for name in jar.namelist() if name.startswith(PREFIX)
                          and name.endswith((".json", ".mcmeta"))})
            verify(files)
