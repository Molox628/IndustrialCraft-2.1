"""Verify the five dynamic IC2 recipes and their stack components on the 26.4 dedicated server."""
import csv
from pathlib import Path
import re


def run_checks(game, setup, checks):
    game.batch(*setup)
    game.sprint(7)
    output = game.batch(*(f"execute {check} run say {label}" for label, (check, _, _) in checks.items()))
    for label, (check, src, dst) in checks.items():
        if "[Server] " + label not in output:
            state = game.batch(f"data get block {src}", f"data get block {dst}")
            raise RuntimeError(f"{label} failed\n{check}\n{state}\n{output}")


def verify(game):
    with (Path(__file__).parent / "legacy/crafting-dynamic.tsv").open(encoding="utf-8") as stream:
        reference = {int(row["id"].split(":")[1]): row for row in csv.DictReader(stream, delimiter="\t")}
    if set(reference) != {423, 424, 425, 433, 434}:
        raise ValueError("Incomplete IC2 dynamic recipe reference")

    def field(index, tag, key):
        return re.search(r"\b" + key + r":(\d+)", reference[index][tag]).group(1)

    cases = []
    for index, material in ((423, "redstone"), (424, "redstone"), (425, "lapis_lazuli")):
        part = reference[index]["output"].split("@")[0]
        before = field(index, "inputs", "advDmg")
        after = field(index, "outputNbt", "advDmg")
        cases.append((str(index), [f"{part}[damage={before},custom_data={{owner:17}}]", material],
                      f"{part}[damage={after},custom_data~{{owner:17}}]"))

    red = field(433, "outputNbt", "color")
    attached = field(434, "outputNbt", "hasIC2Jetpack") + "b"
    plate = "ic2:jetpack_attachment_plate"
    pack = "ic2:jetpack_electric"
    host = "minecraft:iron_chestplate"
    charged = pack + "[custom_data={ic2Charge:120}]"
    fitted = host + "[damage=12,custom_data~{hasIC2Jetpack:1b,ic2Charge:120,owner:51}]"
    shard, alloy, carbon = "ic2:iridium_shard", "ic2:alloy", "ic2:carbon_plate"
    cases.extend([
        ("433", ["ic2:quantum_helmet[custom_data={ic2Charge:853}]", "red_dye"],
         f"ic2:quantum_helmet[dyed_color={red},custom_data~{{ic2Charge:853}}]"),
        ("434", [host, pack, plate], host + "[custom_data~{hasIC2Jetpack:" + attached + "}]"),
        ("326", [shard, alloy, shard, carbon, "ic2:steel_plate", carbon, shard, alloy, shard], plate),
        ("MULTI", ["ic2:lzh_condensator[damage=99999]", "lapis_lazuli", "lapis_lazuli"],
         "ic2:lzh_condensator[damage=19999]"),
        ("CLAMP", ["redstone", "ic2:rsh_condensator[damage=9]"], "ic2:rsh_condensator[damage=0]"),
        ("MIX", ["blue_dye", f"ic2:quantum_leggings[dyed_color={red}]"],
         "ic2:quantum_leggings[dyed_color=11359128]"),
        ("CLEAR", [f"ic2:quantum_chestplate[dyed_color={red},custom_data={{ic2Charge:500}}]"],
         "ic2:quantum_chestplate[!dyed_color,custom_data~{ic2Charge:500}]"),
        ("ATTACH", [plate, host + "[damage=12,custom_data={owner:51}]", charged], fitted),
        ("NANO", [charged, "ic2:nano_chestplate[custom_data={ic2Charge:999930}]", plate],
         "ic2:nano_chestplate[custom_data~{hasIC2Jetpack:1b,ic2Charge:1000000}]"),
        ("REPEAT", [host + "[custom_data={hasIC2Jetpack:1b}]", pack, plate], None),
        ("BLACKLIST", ["ic2:quantum_chestplate", pack, plate], None),
        ("INVALID_MIX", ["ic2:lzh_condensator[damage=99999]", "lapis_lazuli", "redstone"], None),
        ("INVALID_ARMOR", ["ic2:nano_helmet", "red_dye"], None),
    ])

    setup, checks = [], {}
    for i, (label, grid, expected) in enumerate(cases):
        x, z = 2 + 4 * (i % 4), 1 + 3 * (i // 4)
        src, dst = f"{x} 191 {z}", f"{x + 1} 191 {z}"
        setup.extend((f"setblock {dst} barrel", f"setblock {src} crafter[orientation=east_up]"))
        for slot, item in enumerate(grid):
            setup.append(f"item replace block {src} container.{slot} with {item}")
        setup.append(f"setblock {x} 190 {z} redstone_block")
        if expected:
            condition = f"if items block {dst} container.0 {expected} unless items block {src} container.* *"
        else:
            condition = f"unless items block {dst} container.* *" + "".join(
                f" if items block {src} container.{slot} {item}" for slot, item in enumerate(grid))
        checks[f"IC2_SPECIAL_{label}_OK"] = (condition, src, dst)

    run_checks(game, setup, checks)

    # Feed the actual crafted chestplate into the BatBox. It must retain armour wear and user data.
    dst = checks["IC2_SPECIAL_ATTACH_OK"][2]
    game.batch("setblock 2 194 2 ic2:batbox{ic2Energy:180}",
               f"item replace block 2 194 2 container.0 from block {dst} container.0")
    game.sprint(5)
    output = game.batch("data get block 2 194 2",
                        "execute if block 2 194 2 ic2:batbox{ic2Energy:0}"
                        " if items block 2 194 2 container.0 minecraft:iron_chestplate"
                        "[damage=12,custom_data~{hasIC2Jetpack:1b,ic2Charge:300,owner:51}]"
                        " run say IC2_SPECIAL_CHARGE_OK")
    if "[Server] IC2_SPECIAL_CHARGE_OK" not in output:
        raise RuntimeError("Jetpack charging failed\n" + output)
    game.batch("fill 0 190 0 15 195 15 air", "kill @e[type=item,y=189,dy=7,x=0,dx=15,z=0,dz=15]")
    print(f"PASS {len(cases)} special crafting grids and attached jetpack charging", flush=True)
    verify_fluids(game)


def verify_fluids(game):
    """Seven fluid recipes with cells and all six water/lava recipes with vanilla buckets."""
    from crafting_examples import examples
    from private_reference import available, CRAFTING
    if not available(CRAFTING):
        return

    replacements = {"minecraft:water_bucket": "ic2:water_cell", "minecraft:lava_bucket": "ic2:lava_cell"}
    ids = {167, 280, 335, 379, 380, 385, 421}
    jobs = []
    for key, original, target, amount in examples():
        index = int(key[4:])
        if index not in ids:
            continue
        cells = {slot: replacements.get(item, item) for slot, item in original.items()}
        n = sum(item in {"ic2:water_cell", "ic2:lava_cell", "ic2:coolant_cell"} for item in cells.values())
        jobs.append((f"{index}_CELL", cells, target, amount, n, 0))
        if index != 280:
            jobs.append((f"{index}_BUCKET", original, target, amount, 0, n))
        if index == 421:
            mixed = {slot: original[slot] if slot % 2 else cell for slot, cell in cells.items()}
            jobs.append(("421_MIXED", mixed, target, amount, 2, 2))
    if len(jobs) != 14:
        raise ValueError("Missing IC2 fluid recipes in legacy snapshot")
    setup, checks = [], {}
    for i, (label, grid, target, count, cells, buckets) in enumerate(jobs):
        x, z = 2 + 4 * (i % 4), 1 + 3 * (i // 4)
        src, dst = f"{x} 191 {z}", f"{x + 1} 191 {z}"
        setup.extend((f"setblock {dst} barrel", f"setblock {src} crafter[orientation=east_up]"))
        for slot, item in grid.items():
            if label == "280_CELL" and item == "ic2:coolant_cell":
                item += "[custom_data={owner:23}]"
            setup.append(f"item replace block {src} container.{slot} with {item}")
        setup.append(f"setblock {x} 190 {z} redstone_block")
        check = f'if data block {dst} Items[{{id:"{target}",count:{count}}}]'
        for item, value in (("ic2:fluid_cell", cells), ("minecraft:bucket", buckets)):
            if value:
                check += f' if data block {dst} Items[{{id:"{item}",count:{value}}}]'
            else:
                check += f' unless items block {dst} container.* {item}'
        if label == "280_CELL":
            check += f" if items block {dst} container.* ic2:fluid_cell[custom_data~{{owner:23}}]"
        check += f" unless items block {src} container.* *"
        checks[f"IC2_FLUID_{label}_OK"] = (check, src, dst)

    run_checks(game, setup, checks)
    game.batch("fill 0 190 0 15 191 15 air", "kill @e[type=item,y=189,dy=3,x=0,dx=15,z=0,dz=15]")
    print(f"PASS {len(jobs)} grids with empty fluid cells, buckets and mixed remainders", flush=True)
