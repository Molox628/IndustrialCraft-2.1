"""Real furnaces and generators, including the one-item container return rule in IC2 2.8.222."""
from equipment_test import require


def verify(game):
    y = 258
    examples = ("ic2:scrap", "ic2:reinforced_wood_scaffold", "ic2:rubber_sapling", "ic2:lava_cell",
                "minecraft:lava_bucket", "ic2:lava_cell 2")
    game.batch(*(command for x, fuel in enumerate(examples, 2) for command in (
        f"setblock {x} {y} 2 ic2:iron_furnace",
        f"item replace block {x} {y} 2 container.0 with ic2:tin_dust 3",
        f"item replace block {x} {y} 2 container.2 with {fuel}")),
        "setblock 9 258 2 ic2:generator", "item replace block 9 258 2 container.0 with ic2:rubber_sapling",
        "setblock 11 258 2 ic2:generator", "item replace block 11 258 2 container.0 with ic2:scrap_box",
        'setblock 13 258 2 ic2:generator{Items:[{Slot:0b,id:"ic2:lava_cell",count:1}]}')
    vanilla = ("ic2:coke", "ic2:scrap", "ic2:scrap_box", "ic2:wood_scaffold", "ic2:rubber_sapling",
               "ic2:rubber_wood", "ic2:lava_cell", "minecraft:sugar_cane", "minecraft:cactus")
    game.batch(*(command for x, fuel in enumerate(vanilla, 2) for command in (
        f"setblock {x} {y} 6 minecraft:furnace",
        f"item replace block {x} {y} 6 container.0 with minecraft:sand",
        f"item replace block {x} {y} 6 container.1 with {fuel}")))
    game.sprint(5)
    require(game, "IC2_FUEL_DURATION", *(f"data get block {x} {y} 2" for x in range(2, 8)),
            'execute if block 2 258 2 ic2:iron_furnace{ic2FuelDuration:350}'
            ' if block 3 258 2 ic2:iron_furnace{ic2FuelDuration:300}'
            ' if block 4 258 2 ic2:iron_furnace{ic2FuelDuration:80}'
            ' if block 5 258 2 ic2:iron_furnace{ic2FuelDuration:2000}'
            ' if block 6 258 2 ic2:iron_furnace{ic2FuelDuration:2000}'
            ' if items block 5 258 2 container.2 ic2:fluid_cell'
            ' if items block 6 258 2 container.2 minecraft:bucket'
            ' if block 7 258 2 ic2:iron_furnace{ic2Fuel:0,Items:[{Slot:2b,id:"ic2:lava_cell",count:2}]}'
            ' run say IC2_FUEL_DURATION')
    require(game, "IC2_FUEL_VANILLA", *(f"data get block {x} {y} 6" for x in range(2, 11)),
            "execute " + " ".join(f"if block {x} {y} 6 minecraft:furnace[lit=true]" for x in range(2, 11)) +
            " if items block 8 258 6 container.1 ic2:fluid_cell run say IC2_FUEL_VANILLA")
    game.batch("setblock 5 257 2 minecraft:hopper[facing=down]", "setblock 6 257 2 minecraft:hopper[facing=down]")
    game.sprint(30)
    require(game, "IC2_FUEL_RETURN", *(f"data get block {x} {y} 2" for x in (9,11,13)),
            'execute if block 9 258 2 ic2:generator{ic2Energy:200,ic2Fuel:0}'
            ' if block 11 258 2 ic2:generator{ic2FuelDuration:787}'
            ' if block 13 258 2 ic2:generator{ic2Energy:0,ic2Fuel:0,Items:[{Slot:0b,id:"ic2:lava_cell",count:1}]}'
            ' unless items block 5 258 2 container.2 * unless items block 6 258 2 container.2 *'
            ' if block 5 257 2 minecraft:hopper{Items:[{Slot:0b,id:"ic2:fluid_cell",count:1}]}'
            ' if block 6 257 2 minecraft:hopper{Items:[{Slot:0b,id:"minecraft:bucket",count:1}]}'
            ' run say IC2_FUEL_RETURN')
    game.batch("fill 2 257 2 13 258 6 air")
    print("PASS original burn durations, 9 vanilla furnace fuels, lava restrictions, hoppers and stacked returns", flush=True)
