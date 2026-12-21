"""Exercise saved wrench-side masks and actual fluid routing on the frozen server."""
from equipment_test import require


def verify(game):
    # Ordinals in the six-bit mask are down, up, north, south, west, east.
    # Closing only one pipe's east face must also stop the neighbour drawing from it.
    game.batch(
        'setblock 3 254 3 ic2:bronze_pipe_tiny{ic2FluidId:"minecraft:water",ic2Amount:300,ic2BlockedFaces:32}',
        'setblock 4 254 3 ic2:bronze_pipe_tiny',
        'setblock 3 254 7 ic2:bronze_pipe_tiny{ic2FluidId:"minecraft:water",ic2Amount:300}',
        'setblock 4 254 7 ic2:bronze_pipe_tiny{ic2BlockedFaces:16}',
        'setblock 3 254 11 ic2:bronze_pipe_tiny{ic2FluidId:"minecraft:water",ic2Amount:300}',
        'setblock 4 254 11 ic2:bronze_pipe_tiny',
        'setblock 10 254 8 ic2:fluid_regulator[facing=east]{ic2Rate:125,ic2Energy:30,ic2Mode:1b}',
        'setblock 11 254 8 ic2:bronze_pipe_tiny{ic2BlockedFaces:16}',
        'item replace block 10 254 8 container.0 with ic2:water_cell',
    )
    game.sprint(16)
    inspect = [f"data get block {x} 254 {z}" for x in (3, 4) for z in (3, 7, 11)]
    inspect.extend(["data get block 10 254 8", "data get block 11 254 8"])
    require(game, "IC2_WRENCH_CLOSED_OK", *inspect,
            "execute if block 3 254 3 ic2:bronze_pipe_tiny[east=false]{ic2Amount:300,ic2BlockedFaces:32}"
            " if block 4 254 3 ic2:bronze_pipe_tiny[west=false]{ic2Amount:0}"
            " if block 3 254 7 ic2:bronze_pipe_tiny[east=false]{ic2Amount:300}"
            " if block 4 254 7 ic2:bronze_pipe_tiny[west=false]{ic2Amount:0,ic2BlockedFaces:16}"
            " if block 3 254 11 ic2:bronze_pipe_tiny[east=true]{ic2Amount:150}"
            " if block 4 254 11 ic2:bronze_pipe_tiny[west=true]{ic2Amount:150}"
            " if block 10 254 8 ic2:fluid_regulator{ic2Energy:30,ic2Amount:1000}"
            " if block 11 254 8 ic2:bronze_pipe_tiny[west=false]{ic2Amount:0} run say IC2_WRENCH_CLOSED_OK")
    game.batch("data merge block 3 254 3 {ic2BlockedFaces:0}",
               "data merge block 4 254 7 {ic2BlockedFaces:0}",
               "data merge block 11 254 8 {ic2BlockedFaces:0}")
    game.sprint(16)
    require(game, "IC2_WRENCH_OPEN_OK", *inspect,
            "execute if block 3 254 3 ic2:bronze_pipe_tiny[east=true]{ic2Amount:150}"
            " if block 4 254 3 ic2:bronze_pipe_tiny[west=true]{ic2Amount:150}"
            " if block 3 254 7 ic2:bronze_pipe_tiny[east=true]{ic2Amount:150}"
            " if block 4 254 7 ic2:bronze_pipe_tiny[west=true]{ic2Amount:150}"
            " if block 11 254 8 ic2:bronze_pipe_tiny[west=true]"
            " unless block 10 254 8 ic2:fluid_regulator{ic2Energy:30} run say IC2_WRENCH_OPEN_OK")
    game.batch("fill 2 253 2 12 255 12 minecraft:air")
    print("PASS pipe face masks, two-way cut-off, unmasked saves, regulator and fluid conservation", flush=True)

    # A plain pipe cannot drain a passive tank. Two different tube diameters
    # still equalize the same mB amount, and the tiny pipe exports 20 mB/t total.
    # A sprint of N ticks runs N+1 world ticks before the server returns to freeze.
    game.batch(
        'setblock 3 254 3 ic2:bronze_tank{ic2FluidId:"minecraft:water",ic2Amount:4000}',
        'setblock 4 254 3 ic2:bronze_pipe_medium',
        'setblock 5 254 3 ic2:iron_tank',
        'setblock 3 254 7 ic2:bronze_pipe_tiny{ic2FluidId:"minecraft:water",ic2Amount:300}',
        'setblock 4 254 7 ic2:steel_pipe_large',
        'setblock 3 254 11 ic2:iron_tank',
        'setblock 4 254 11 ic2:bronze_pipe_tiny{ic2FluidId:"minecraft:water",ic2Amount:300}',
        'setblock 5 254 11 ic2:steel_tank')
    game.sprint(1)
    inspect = [f"data get block {x} 254 {z}" for x in (3, 4, 5) for z in (3, 7, 11) if (x, z) != (5, 7)]
    require(game, "IC2_PASSIVE_PIPE_OK", *inspect,
            "execute if block 3 254 3 ic2:bronze_tank{ic2Amount:4000}"
            " if block 4 254 3 ic2:bronze_pipe_medium{ic2Amount:0}"
            " if block 5 254 3 ic2:iron_tank{ic2Amount:0}"
            " if block 3 254 7 ic2:bronze_pipe_tiny{ic2Amount:150}"
            " if block 4 254 7 ic2:steel_pipe_large{ic2Amount:150}"
            " if block 3 254 11 ic2:iron_tank{ic2Amount:20}"
            " if block 4 254 11 ic2:bronze_pipe_tiny{ic2Amount:260}"
            " if block 5 254 11 ic2:steel_tank{ic2Amount:20} run say IC2_PASSIVE_PIPE_OK")
    game.batch('data merge block 4 254 3 {Items:[{Slot:4b,id:"ic2:pump_lv_cover",count:1}]}')
    game.sprint(4)
    require(game, "IC2_PUMP_PIPE_OK", *inspect,
            "execute if block 3 254 3 ic2:bronze_tank{ic2Amount:3840}"
            " if block 4 254 3 ic2:bronze_pipe_medium{ic2Amount:0}"
            " if block 5 254 3 ic2:iron_tank{ic2Amount:160} run say IC2_PUMP_PIPE_OK")
    game.batch("fill 2 253 2 12 255 12 minecraft:air")
    print("PASS passive pipe, equal mB, split rate, pump-only intake and conservation", flush=True)
