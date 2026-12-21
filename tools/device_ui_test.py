"""Inventory and fluid invariants for DeviceMenu's machines on a frozen 26.4 server."""
from equipment_test import require


def verify(game):
    clear = "fill 1 316 9 14 319 14 air"
    game.batch(clear,
        # A save from the coolant-only implementation has no fluid names. One free mB allows exactly 20 HU.
        'setblock 2 317 9 ic2:liquid_heat_exchanger[facing=up]{ic2HotCoolant:2000,ic2Coolant:1999}',
        *(f'item replace block 2 317 9 container.{i} with ic2:heat_conductor' for i in range(10)),
        'setblock 4 317 9 ic2:liquid_heat_exchanger[facing=down]',
        'item replace block 4 317 9 container.0 with ic2:heat_conductor',
        'item replace block 4 317 9 container.1 with ic2:heat_conductor',
        'item replace block 4 317 9 container.10 with minecraft:lava_bucket',
        'setblock 6 317 9 ic2:liquid_heat_exchanger{ic2HotCoolant:1500}',
        'item replace block 6 317 9 container.10 with ic2:hot_coolant_cell',
        'setblock 8 317 9 ic2:liquid_heat_exchanger{ic2HotCoolant:100,ic2Coolant:1,ic2ColdFluid:"ic2:pahoehoe_lava"}',
        'item replace block 8 317 9 container.0 with ic2:heat_conductor',
        'item replace block 8 317 9 container.1 with ic2:heat_conductor',
        'setblock 10 317 9 ic2:liquid_heat_exchanger{ic2Coolant:1000,Items:[{Slot:13b,id:"minecraft:stone",count:1}]}',
        'item replace block 10 317 9 container.12 with ic2:fluid_cell',
        'setblock 12 317 9 ic2:liquid_heat_exchanger{ic2Coolant:1000}',
        'item replace block 12 317 9 container.14 with ic2:fluid_ejector_upgrade[minecraft:custom_data={dir:1b}]',
        'setblock 12 316 9 ic2:iron_tank',
        'setblock 12 318 9 ic2:iron_tank',
        'setblock 14 317 9 ic2:liquid_heat_exchanger{Items:[{Slot:11b,id:"minecraft:stone",count:1}]}',
        'item replace block 14 317 9 container.10 with ic2:hot_coolant_cell')
    game.batch(
        # Former hidden cell slots are retained for withdrawal. Only a pair of tanks can start a new cycle.
        'setblock 1 318 12 ic2:electrolyzer{ic2Energy:32,ic2Water:40,ic2Progress:199}',
        'setblock 1 317 12 ic2:iron_tank',
        'setblock 1 319 12 ic2:bronze_tank',
        'setblock 4 318 12 ic2:electrolyzer{ic2Energy:32,ic2Water:40,ic2Progress:199}',
        'setblock 4 317 12 ic2:iron_tank',
        'setblock 4 319 12 ic2:bronze_pipe_medium',
        'setblock 6 317 12 ic2:electrolyzer{Items:[{Slot:0b,id:"ic2:water_cell",count:1},'
        '{Slot:1b,id:"ic2:fluid_cell",count:1}]}',
        'item replace block 6 317 12 container.5 with ic2:fluid_pulling_upgrade[minecraft:custom_data={dir:6b}]',
        'setblock 7 317 12 ic2:iron_tank{ic2FluidId:"minecraft:water",ic2Amount:100}',
        'setblock 2 317 14 ic2:magnetizer',
        'item replace block 2 317 14 container.5 with ic2:energy_storage_upgrade',
        'item replace block 2 317 14 container.3 with minecraft:redstone',
        'setblock 9 317 12 ic2:nuke',
        'item replace block 9 317 12 container.0 with ic2:itnt 8',
        'setblock 9 316 12 hopper[facing=down]',
        'setblock 9 317 14 ic2:personal_chest',
        'item replace block 9 317 14 container.53 with minecraft:diamond',
        'setblock 9 316 14 hopper[facing=down]')
    game.batch(
        'setblock 4 317 14 ic2:coke_kiln_hatch[facing=north]',
        'setblock 4 318 14 hopper[facing=down]',
        'item replace block 4 318 14 container.0 with minecraft:coal',
        'setblock 6 317 14 ic2:coke_kiln_hatch[facing=up]',
        'setblock 6 318 14 hopper[facing=down]',
        'item replace block 6 318 14 container.0 with minecraft:coal',
        'setblock 6 319 9 ic2:coke_kiln_grate[facing=down]{ic2Amount:50}',
        'setblock 6 319 10 ic2:bronze_pipe_medium{Items:[{Slot:2b,id:"ic2:pump_lv_cover",count:1}]}',
        'setblock 8 319 9 ic2:coke_kiln_grate[facing=south]{ic2Amount:50}',
        'setblock 8 319 10 ic2:bronze_pipe_medium{Items:[{Slot:2b,id:"ic2:pump_lv_cover",count:1}]}',
        # A full grate pauses the last step. The subsequent input swap must not inherit coal progress.
        'fill 11 316 11 13 318 13 ic2:refractory_bricks',
        'setblock 12 317 12 air',
        'setblock 12 318 12 ic2:coke_kiln_hatch',
        'setblock 12 316 12 ic2:coke_kiln_grate{ic2Amount:64000}',
        'setblock 12 317 11 ic2:coke_kiln[facing=north]{ic2Progress:1780,ic2KilnRecipe:"coal"}',
        'item replace block 12 318 12 container.0 with minecraft:coal')
    game.sprint(24)
    require(game,"IC2_EXCHANGER_RESERVATIONS",
        *(f"data get block {i} 317 9" for i in (2,4,6,8)),
        'execute if block 2 317 9 ic2:liquid_heat_exchanger[facing=up,lit=true]{ic2Heat:20,ic2HotCoolant:1999,'
        'ic2Coolant:2000,ic2ColdFluid:"ic2:coolant"} '
        'if block 4 317 9 ic2:liquid_heat_exchanger[facing=down]{ic2Heat:20,ic2HotCoolant:999,'
        'ic2HotFluid:"minecraft:lava",ic2Coolant:1,ic2ColdFluid:"ic2:pahoehoe_lava"} '
        'unless items block 4 317 9 container.10 * if items block 4 317 9 container.11 minecraft:bucket '
        'if block 6 317 9 ic2:liquid_heat_exchanger{ic2HotCoolant:2000} '
        'if items block 6 317 9 container.10 ic2:universal_cell[ic2:cell_contents={fluid:"ic2:hot_coolant",amount:500,auto_model:true}] unless items block 6 317 9 container.11 * '
        'if block 8 317 9 ic2:liquid_heat_exchanger{ic2Heat:0,ic2HotCoolant:100,ic2Coolant:1} '
        'run say IC2_EXCHANGER_RESERVATIONS')
    require(game,"IC2_EXCHANGER_CONTAINERS",
        *(f"data get block {i} 317 9" for i in (10,12,14)),
        'data get block 12 316 9','data get block 12 318 9',
        'execute if block 10 317 9 ic2:liquid_heat_exchanger{ic2Coolant:1000} '
        'if items block 10 317 9 container.12 ic2:fluid_cell if items block 10 317 9 container.13 minecraft:stone '
        'if block 12 317 9 ic2:liquid_heat_exchanger{ic2Coolant:0} '
        'if block 12 316 9 ic2:iron_tank{ic2Amount:1000,ic2FluidId:"ic2:coolant"} '
        'if block 12 318 9 ic2:iron_tank{ic2Amount:0} '
        'if block 14 317 9 ic2:liquid_heat_exchanger{ic2HotCoolant:0} '
        'if items block 14 317 9 container.10 ic2:hot_coolant_cell if items block 14 317 9 container.11 minecraft:stone '
        'run say IC2_EXCHANGER_CONTAINERS')
    require(game,"IC2_DEVICE_EU",
        *(f"data get block {i} 318 12" for i in (1,4)),
        "data get block 6 317 12","data get block 2 317 14",
        'execute if block 1 318 12 ic2:electrolyzer{ic2Energy:0,ic2Water:0,ic2Progress:0} '
        'if block 1 317 12 ic2:iron_tank{ic2Amount:26,ic2FluidId:"ic2:hydrogen"} '
        'if block 1 319 12 ic2:bronze_tank{ic2Amount:13,ic2FluidId:"ic2:oxygen"} '
        'if block 4 318 12 ic2:electrolyzer{ic2Energy:32,ic2Water:40,ic2Progress:0} '
        'if block 4 317 12 ic2:iron_tank{ic2Amount:0} '
        'if block 6 317 12 ic2:electrolyzer{ic2Water:100} if block 7 317 12 ic2:iron_tank{ic2Amount:0} '
        'if items block 6 317 12 container.0 ic2:water_cell if items block 6 317 12 container.1 ic2:fluid_cell '
        'if block 2 317 14 ic2:magnetizer{ic2Energy:800} unless items block 2 317 14 container.3 * '
        'run say IC2_DEVICE_EU')
    require(game,"IC2_DEVICE_FACES",
        'data get block 4 318 14','data get block 6 317 14','data get block 8 319 10','data get block 12 317 11',
        'execute if items block 4 318 14 container.0 minecraft:coal unless items block 4 317 14 container.0 * '
        'unless items block 6 318 14 container.0 * if items block 6 317 14 container.0 minecraft:coal '
        'if block 6 319 9 ic2:coke_kiln_grate{ic2Amount:50} if block 6 319 10 ic2:bronze_pipe_medium{ic2Amount:0} '
        'if block 8 319 9 ic2:coke_kiln_grate{ic2Amount:0} if block 8 319 10 ic2:bronze_pipe_medium{ic2Amount:50} '
        'if block 12 317 11 ic2:coke_kiln{ic2Progress:1780} if items block 12 318 12 container.0 minecraft:coal '
        'if items block 9 317 14 container.53 minecraft:diamond unless items block 9 316 14 container.* * '
        'if block 9 317 12 ic2:nuke{Items:[{Slot:0b,id:"ic2:itnt",count:8}]} '
        'unless items block 9 316 12 container.* * run say IC2_DEVICE_FACES')
    game.batch('item replace block 12 318 12 container.0 with minecraft:oak_log',
               'data merge block 12 316 12 {ic2Amount:0}',
               'item replace block 10 317 9 container.13 with air',
               'item replace block 14 317 9 container.11 with air')
    game.sprint(24)
    require(game,"IC2_DEVICE_RESUME",
        'data get block 12 317 11','data get block 10 317 9','data get block 14 317 9',
        'execute if block 12 317 11 ic2:coke_kiln[lit=true]{ic2KilnRecipe:"log"} '
        'unless items block 12 317 11 container.1 * if items block 12 318 12 container.0 minecraft:oak_log '
        'if block 12 316 12 ic2:coke_kiln_grate{ic2Amount:0} '
        'if block 10 317 9 ic2:liquid_heat_exchanger{ic2Coolant:0} unless items block 10 317 9 container.12 * '
        'if items block 10 317 9 container.13 ic2:coolant_cell '
        'if block 14 317 9 ic2:liquid_heat_exchanger{ic2HotCoolant:1000} unless items block 14 317 9 container.10 * '
        'if items block 14 317 9 container.11 ic2:fluid_cell run say IC2_DEVICE_RESUME')
    game.batch('data merge block 12 317 11 {ic2Progress:1780}')
    game.sprint(24)
    require(game,"IC2_DEVICE_CHARCOAL",
        'data get block 12 317 11','data get block 12 316 12',
        'execute if items block 12 317 11 container.1 minecraft:charcoal '
        'unless items block 12 318 12 container.0 * if block 12 316 12 ic2:coke_kiln_grate{ic2Amount:250} '
        'run say IC2_DEVICE_CHARCOAL')
    game.batch(clear,
        # The old square loader radius migrates even when the network cannot afford the next tick.
        'setblock 2 317 9 ic2:chunk_loader{ic2Radius:1,ic2Energy:9}',
        'setblock 4 317 9 ic2:chunk_loader{ic2Radius:2,ic2Energy:24}',
        'setblock 6 317 9 ic2:chunk_loader{ic2Chunks:[I;0,0,0],ic2Energy:1}',
        'setblock 8 317 9 ic2:liquid_heat_exchanger{ic2Coolant:1000,Items:[{Slot:12b,id:"ic2:jetpack",count:1}]}',
        'setblock 10 317 9 ic2:liquid_heat_exchanger{ic2Coolant:1000}',
        'item replace block 10 317 9 container.12 with ic2:fluid_cell[minecraft:custom_data={mark:11}]',
        'setblock 12 317 9 ic2:liquid_heat_exchanger{ic2Coolant:1000,Items:[{Slot:12b,id:"ic2:foam_sprayer",count:1}]}')
    game.sprint(4)
    require(game,"IC2_DEVICE_TICKETS",
        *(f"data get block {i} 317 9" for i in (2,4,6,8,10,12)),
        'execute if block 2 317 9 ic2:chunk_loader[lit=false]{ic2Energy:0,ic2Chunks:[I;-1073741824,459649,0]} '
        'if block 4 317 9 ic2:chunk_loader[lit=false]{ic2Energy:24} '
        'if block 6 317 9 ic2:chunk_loader[lit=false]{ic2Energy:0,ic2Chunks:[I;0,256,0]} '
        'if block 8 317 9 ic2:liquid_heat_exchanger{ic2Coolant:1000} if items block 8 317 9 container.12 ic2:jetpack '
        'unless items block 8 317 9 container.13 * if block 10 317 9 ic2:liquid_heat_exchanger{ic2Coolant:0} '
        'if items block 10 317 9 container.13 ic2:coolant_cell[minecraft:custom_data~{mark:11}] '
        'if block 12 317 9 ic2:liquid_heat_exchanger{ic2Coolant:1000} if items block 12 317 9 container.12 ic2:foam_sprayer '
        'unless items block 12 317 9 container.13 * run say IC2_DEVICE_TICKETS')
    game.batch(clear)
    # A lone, unpowered magnetizer still has a visible connection to the pole.
    # Horizontal fences suppress every magnetizer arm, including on opposite sides.
    game.batch(
        'setblock 5 316 11 ic2:iron_fence',
        'setblock 4 316 11 minecraft:stone',
        'setblock 6 316 11 minecraft:iron_bars',
        'setblock 5 316 10 ic2:magnetizer[facing=north]',
        'setblock 5 316 12 ic2:magnetizer[facing=north]',
        'summon minecraft:armor_stand 5.5 318.25 11.5 {Tags:["ic2_fence_probe"]}')
    game.sprint(16)
    require(game,"IC2_FENCE_POLE",
        'data get entity @e[tag=ic2_fence_probe,limit=1] Pos',
        'execute if block 5 316 11 ic2:iron_fence[north=false,south=true,east=false,west=false] '
        'positioned 5.5 317.5 11.5 if entity @e[tag=ic2_fence_probe,distance=..0.02] run say IC2_FENCE_POLE')
    game.batch(
        'kill @e[tag=ic2_fence_probe]',
        'setblock 5 316 10 ic2:magnetizer[facing=south]',
        'setblock 4 316 11 ic2:iron_fence',
        'setblock 6 316 11 minecraft:oak_fence')
    require(game,"IC2_FENCE_BRANCH",
        'execute if block 5 316 11 ic2:iron_fence[north=false,south=false,east=true,west=true] '
        'if block 4 316 11 ic2:iron_fence[east=true] run say IC2_FENCE_BRANCH')
    game.batch(
        'setblock 4 316 11 air',
        'setblock 6 316 11 air',
        'setblock 11 316 11 ic2:iron_fence[waterlogged=true]',
        'setblock 11 316 12 ic2:iron_fence')
    require(game,"IC2_FENCE_RECONNECT",
        'execute if block 5 316 11 ic2:iron_fence[north=true,south=true,east=false,west=false] '
        'if block 11 316 11 ic2:iron_fence[waterlogged=true,south=true] '
        'if block 11 316 12 ic2:iron_fence[waterlogged=false,north=true] run say IC2_FENCE_RECONNECT')
    game.batch(clear)
    print("PASS device face filters, protected slots, kiln resume, electrolysis, upgrades, liquid heat exchange, "
          "fence connections and collision", flush=True)
