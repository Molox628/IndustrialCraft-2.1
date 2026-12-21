"""In-world integration tests. Use distinct heights within the server harness's forced chunk."""
from equipment_test import require


def verify(game):
    game.batch(
        "setblock 8 74 8 ic2:nuclear_reactor",
        "item replace block 8 74 8 container.0 with ic2:uranium_fuel_rod",
        "setblock 8 73 8 minecraft:redstone_block",
        "setblock 9 74 8 ic2:batbox[facing=east]",
        "setblock 3 74 3 ic2:geo_generator",
        "item replace block 3 74 3 container.0 with minecraft:lava_bucket",
        "setblock 4 74 3 ic2:batbox[facing=east]",
        "setblock 3 74 6 ic2:rt_heat_generator[facing=east]",
        "item replace block 3 74 6 container.0 with ic2:rtg_pellet",
        "setblock 4 74 6 ic2:stirling_generator[facing=west]",
        "setblock 5 74 6 ic2:batbox[facing=east]",
        "setblock 3 74 11 ic2:electric_kinetic_generator[facing=east]{ic2Energy:100}",
        "item replace block 3 74 11 container.0 with ic2:electric_motor",
        "setblock 4 74 11 ic2:kinetic_generator[facing=west]",
        "setblock 5 74 11 ic2:cesu[facing=east]",
        "setblock 9 80 2 ic2:metal_former{ic2Mode:1,ic2Energy:2000}",
        "item replace block 9 80 2 container.0 with ic2:tin_ingot",
        "setblock 9 80 5 ic2:block_cutter{ic2Energy:1800}",
        "item replace block 9 80 5 container.0 with minecraft:iron_block",
        "item replace block 9 80 5 container.2 with ic2:steel_block_cutting_blade",
        "setblock 3 80 3 ic2:bronze_tank",
        "item replace block 3 80 3 container.0 with minecraft:water_bucket",
        # The passive bronze tank needs a pump on the pipe's west face.
        'setblock 4 80 3 ic2:bronze_pipe_medium{Items:[{Slot:4b,id:"ic2:pump_mv_cover",count:1}]}',
        "setblock 5 80 3 ic2:ore_washing_plant{ic2Energy:8000}",
        "item replace block 5 80 3 container.0 with ic2:crushed_copper",
        "setblock 6 80 10 ic2:extractor{ic2Energy:600}",
        "item replace block 6 80 10 container.0 with ic2:resin",
        "item replace block 6 80 10 container.7 with ic2:ejector_upgrade",
        "setblock 7 80 10 ic2:wooden_storage_box",
        "setblock 10 85 11 minecraft:dirt",
        "place feature ic2:rubber_tree 10 86 11")
    game.sprint(18)
    require(game,"IC2_REACTOR_OK",
            "data get block 8 74 8",
            "execute if block 8 74 8 ic2:nuclear_reactor{ic2Heat:4,ic2Output:5.0d} "
            "if block 10 86 11 ic2:rubber_wood run say IC2_REACTOR_OK")
    require(game,"IC2_CONVERSION_OK",
            *(f"data get block {x} 74 {z}" for z in (3,6,11) for x in (3,4,5)),
            "execute if block 3 74 3 ic2:geo_generator{ic2Fluid:964} "
            "if items block 3 74 3 container.1 minecraft:bucket "
            "if block 4 74 3 ic2:batbox{ic2Energy:360} "
            "if block 5 74 11 ic2:cesu{ic2Energy:100} "
            "unless block 5 74 6 ic2:batbox{ic2Energy:0} run say IC2_CONVERSION_OK")
    game.sprint(510)
    require(game,"IC2_WASHED",
            *(f"data get block {x} 80 3" for x in (3,4,5)),
            "execute if block 3 80 3 ic2:bronze_tank{ic2Amount:0} "
            "if block 4 80 3 ic2:bronze_pipe_medium{ic2Amount:0} "
            "if block 5 80 3 ic2:ore_washing_plant{ic2Energy:0,ic2Water:0} "
            "if items block 5 80 3 container.1 ic2:purified_copper "
            'if data block 5 80 3 Items[{Slot:4b,id:"ic2:small_copper_dust",count:2}] '
            "if items block 5 80 3 container.5 ic2:stone_dust run say IC2_WASHED")
    require(game,"IC2_PROCESSED",
            *(f"data get block {pos}" for pos in ("9 80 2","9 80 5","6 80 10","7 80 10")),
            "execute if items block 9 80 2 container.1 ic2:tin_plate "
            'if data block 9 80 5 Items[{Slot:1b,id:"ic2:iron_plate",count:9}] '
            "unless items block 6 80 10 container.1 * "
            'if data block 7 80 10 Items[{Slot:0b,id:"ic2:rubber",count:3}] run say IC2_PROCESSED')
    game.batch("fill 1 73 1 14 86 14 air")
    print("PASS rubber tree, single-rod reactor, lava, HU and KU conversion, washing, forming, cutting and ejection",flush=True)
