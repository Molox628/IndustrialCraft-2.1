"""World fluids, automated buckets and source collection in a sealed layer of the test chunk."""
from equipment_test import require


BUCKETS = ("uu_matter", "construction_foam", "coolant", "creosote", "hot_coolant", "pahoehoe_lava",
           "biomass", "biogas", "distilled_water", "superheated_steam", "steam", "hot_water", "weed_ex",
           "air", "hydrogen", "oxygen", "heavy_water")


def verify(game):
    check_dispensers(game)
    # Each filled bucket drains to the matching tank, then returns via a separate empty bucket.
    positions = [(f"{1 + 2 * (i % 7)} 211 {1 + 2 * (i // 7)}", name) for i, name in enumerate(BUCKETS)]
    game.batch(*(command for pos, name in positions for command in (
        f"setblock {pos} ic2:iron_tank",
        f"item replace block {pos} container.0 with ic2:{name}_bucket")))
    game.sprint(3)
    require(game, "IC2_BUCKET_DRAIN", *(f"data get block {p}" for p, _ in positions),
            "execute" + "".join(f' if block {p} ic2:iron_tank{{ic2FluidId:"ic2:{name}",ic2Amount:1000}}'
                                 f" if items block {p} container.1 minecraft:bucket" for p, name in positions)
            + " run say IC2_BUCKET_DRAIN")
    game.batch(*(f"item replace block {p} container.2 with minecraft:bucket" for p, _ in positions))
    game.sprint(3)
    require(game, "IC2_BUCKET_FILL", *(f"data get block {p}" for p, _ in positions),
            "execute" + "".join(f" if block {p} ic2:iron_tank{{ic2Amount:0}}"
                                 f" if items block {p} container.3 ic2:{name}_bucket" for p, name in positions)
            + " run say IC2_BUCKET_FILL")

    # A source above the intake, a source below it and a pahoehoe/water contact.
    game.batch("fill 1 210 7 14 212 14 minecraft:glass",
               "setblock 4 211 12 air", "setblock 4 210 12 ic2:hydrogen",
               "setblock 5 211 12 ic2:pump[facing=west]",
               "item replace block 5 211 12 container.0 with ic2:fluid_cell",
               "setblock 3 211 8 air", "setblock 3 212 8 ic2:coolant",
               "setblock 10 211 8 minecraft:water", "setblock 9 211 8 ic2:pahoehoe_lava",
               "setblock 10 211 12 air", "setblock 11 211 12 dispenser[facing=west]",
               "item replace block 11 211 12 container.0 with ic2:distilled_water_bucket",
               "setblock 11 212 12 redstone_block")
    game.sprint(18)
    require(game, "IC2_FLUID_WORLD",
            "data get block 11 211 12",
            "execute if block 4 210 12 ic2:hydrogen[level=0] if block 4 211 12 ic2:hydrogen[level=1]"
            " if block 3 212 8 ic2:coolant[level=0] if block 3 211 8 ic2:coolant[level=1]"
            " if block 9 211 8 ic2:basalt if block 10 211 12 ic2:distilled_water[level=0]"
            " if items block 11 211 12 container.0 minecraft:bucket run say IC2_FLUID_WORLD")
    game.batch("item replace block 5 211 12 container.3 with ic2:re_battery[minecraft:custom_data={ic2Charge:500}]",
               "setblock 11 212 12 glass")
    game.sprint(35)
    require(game, "IC2_GAS_PUMP", "data get block 5 211 12",
            "execute if block 4 210 12 air if block 4 211 12 air"
            " if items block 5 211 12 container.1 ic2:hydrogen_cell run say IC2_GAS_PUMP")
    # Repeat the dispenser cycle using a cell rather than a bucket.
    game.batch("item replace block 11 211 12 container.0 with ic2:fluid_cell",
               "setblock 11 212 12 redstone_block",
               "setblock 7 212 12 air", "setblock 7 211 12 ic2:construction_foam",
               'summon minecraft:cow 7.5 211 12.5 {Tags:["ic2_foam"],NoAI:1b,NoGravity:1b}')
    game.sprint(7)
    require(game, "IC2_CELL_FILL", "data get block 11 211 12",
            "execute if block 10 211 12 air if items block 11 211 12 container.0 ic2:distilled_water_cell"
            " run say IC2_CELL_FILL")
    require(game, "IC2_FOAM", "data get entity @e[tag=ic2_foam,limit=1]",
            'execute if data entity @e[tag=ic2_foam,limit=1] active_effects[{id:"minecraft:slowness"}]'
            " run say IC2_FOAM")
    game.batch("setblock 11 212 12 glass", "setblock 11 212 12 redstone_block")
    game.sprint(7)
    require(game, "IC2_CELL_DRAIN", "data get block 11 211 12",
            "execute if block 10 211 12 ic2:distilled_water[level=0]"
            " if items block 11 211 12 container.0 ic2:fluid_cell run say IC2_CELL_DRAIN")
    game.batch("kill @e[tag=ic2_foam]", "fill 0 210 0 15 212 15 air",
               "kill @e[type=item,x=0,y=210,z=0,dx=15,dy=2,dz=15]")
    print("PASS 17 bucket/tank round trips, gas pump, coolant, basalt, foam and dispenser cells", flush=True)


def check_dispensers(game, native=False):
    """Forge DispenseFluidContainer only picks up fluid blocks. TE tanks get the ordinary item fallback."""
    def tank(amount):
        return f'ic2:iron_tank{{ic2FluidId:"minecraft:water",ic2Amount:{amount}}}'

    # Dispenser X, Z, facing, target, input. Each source carries two named test cells.
    if native:
        # The probe exposes 1377 mB (+13 droplets on Fabric) on the west face of this barrel only.
        blocked = [(9, 9, "east", "barrel", "fluid"), (11, 9, "west", "barrel", "water")]
        success = []
    else:
        blocked = [(2, 8, "east", tank(1000), "fluid"), (7, 8, "east", tank(377), "fluid"),
                   (11, 8, "east", tank(31500), "water"), (2, 13, "east", "glass", "coolant"),
                   (7, 13, "east", "oak_slab[waterlogged=true]", "fluid"),
                   (11, 3, "east", "water[level=1]", "fluid")]
        success = [(2, 3, "east", "ic2:coolant", "fluid", "air", "coolant"),
                   (7, 3, "east", "air", "distilled_water", "ic2:distilled_water[level=0]", "fluid"),
                   (11, 13, "east", "water", "fluid", "air", "water")]

    region = "7 210 7 13 212 11" if native else "1 210 1 14 212 14"
    drops = ('@e[type=item,x=0,y=206,z=0,dx=15,dy=10,dz=15,'
             'nbt={Item:{components:{"minecraft:custom_data":{ic2Disp:1}}}}]')
    checks, inspect, setup = [], [], ["scoreboard objectives add ic2_disp dummy", f"fill {region} glass"]
    expected_drops = len(blocked)
    if not native:
        # A full dispenser must eject the filled cell exactly once, whichever stack it selects.
        expected_drops += 1
        setup.extend(("setblock 13 211 3 water", "setblock 6 211 5 ic2:heavy_water",
                      "setblock 5 211 5 dispenser[facing=east]"))
        setup.extend(f"item replace block 5 211 5 container.{i} with ic2:fluid_cell"
                     "[minecraft:custom_data={ic2Disp:1,disp:99}] 2" for i in range(9))
        setup.append("setblock 5 212 5 redstone_block")
        inspect.extend(("data get block 5 211 5",
                        "execute store result score held ic2_disp if items block 5 211 5 container.* "
                        "ic2:fluid_cell[minecraft:custom_data~{disp:99}]", "scoreboard players get held ic2_disp"))
        checks.extend(("if block 6 211 5 air", "if score held ic2_disp matches 17",
                       'if entity @e[type=item,nbt={Item:{id:"ic2:heavy_water_cell",count:1,'
                       'components:{"minecraft:custom_data":{disp:99}}}}]'))
    targets = set()
    for number, (x, z, facing, block, cell, *filled) in enumerate(blocked + success):
        pos = f"{x} 211 {z}"
        target = f"{x + (1 if facing == 'east' else -1)} 211 {z}"
        if target not in targets and block != "glass":
            setup.append(f"setblock {target} {block}")
            targets.add(target)
        setup.extend((f"setblock {pos} dispenser[facing={facing}]",
                      f"item replace block {pos} container.0 with ic2:{cell}_cell[minecraft:custom_data={{ic2Disp:1,disp:{number}}}] 2",
                      f"setblock {x} 212 {z} redstone_block"))
        inspect.append(f"data get block {pos}")
        checks.append(f"if items block {pos} container.0 ic2:{cell}_cell[count=1,minecraft:custom_data~{{disp:{number}}}]")
        if filled:
            checks.extend((f"if block {target} {filled[0]}",
                           f"if items block {pos} container.1 ic2:{filled[1]}_cell[count=1,minecraft:custom_data~{{disp:{number}}}]"))
        else:
            checks.extend((f"if block {target} {block}", f"unless items block {pos} container.1 *",
                           'if entity @e[type=item,nbt={Item:{id:"ic2:%s_cell",count:1,components:'
                           '{"minecraft:custom_data":{disp:%d}}}}]' % (cell, number)))
    try:
        game.batch(*setup)
        game.sprint(7)
        require(game, "IC2_DISPENSE_CELLS", *inspect, f"execute as {drops} run data get entity @s Item",
                f"execute store result score dropped ic2_disp if entity {drops}",
                f"execute if score dropped ic2_disp matches {expected_drops} " + " ".join(checks) + " run say IC2_DISPENSE_CELLS")
        if native and "IC2_STORAGE=1377 reduced=false" not in game.batch("ic2_probe_storage"):
            raise RuntimeError("Dispenser touched the external tank")
        print("PASS dispenser stacked cells, " + ("native faces" if native else "sources, flow, waterlogging, tanks")
              + ", retained components and exact item counts", flush=True)
    finally:
        game.batch(f"fill {region} air", f"kill {drops}", "scoreboard objectives remove ic2_disp")
