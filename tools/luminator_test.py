"""Real server power, inversion, placement, signal and drop checks for the flat luminator."""
from equipment_test import require
from construction_test import AREA, count


def verify(game):
    game.batch("scoreboard objectives add ic2_parts dummy", "kill "+AREA,
        "fill 1 224 1 14 232 14 air", "fill 1 224 1 14 224 14 stone",
        "setblock 2 225 3 ic2:batbox[facing=east]{ic2Energy:128}",
        "setblock 3 225 3 ic2:insulated_tin_cable",
        "setblock 4 225 3 ic2:luminator_flat[facing=east]",
        "setblock 5 225 3 minecraft:comparator[facing=west]",
        "setblock 2 225 8 ic2:batbox[facing=east]{ic2Energy:128}",
        "setblock 3 225 8 ic2:luminator_flat[facing=up]",
        "setblock 8 225 3 ic2:luminator_flat[facing=up]{ic2QuarterEu:20,invert:1b}",
        "setblock 8 225 8 ic2:luminator_flat[facing=up]{ic2QuarterEu:20,invert:1b}",
        "setblock 9 225 8 redstone_block",
        "setblock 12 225 8 ic2:luminator_flat[facing=up]{ic2QuarterEu:40001,invert:1b}")
    game.sprint(10)
    require(game,"IC2_LAMP_REAR",
        *(f"data get block {x} 225 {z}" for x,z in [(2,3),(4,3),(5,3),(2,8),(3,8),(8,3),(8,8),(12,8)]),
        "execute if block 4 225 3 ic2:luminator_flat[lit=false]{ic2QuarterEu:20}"
        " if block 5 225 3 minecraft:comparator[powered=true]{OutputSignal:15}"
        " if block 3 225 8 ic2:luminator_flat[lit=false]{ic2QuarterEu:0}"
        " if block 2 225 8 ic2:batbox{ic2Energy:128}"
        " if block 8 225 3 ic2:luminator_flat[lit=true]"
        " if block 8 225 8 ic2:luminator_flat[lit=false]{ic2QuarterEu:20}"
        " if block 12 225 8 ic2:luminator_flat[lit=false]{ic2QuarterEu:0} run say IC2_LAMP_REAR")
    game.batch("setblock 9 225 8 air", "setblock 4 226 3 redstone_block")
    game.sprint(25)
    require(game,"IC2_LAMP_DRAIN",
        "data get block 2 225 3", "data get block 4 225 3", "data get block 8 225 8",
        "execute if block 4 225 3 ic2:luminator_flat[lit=true]"
        " if block 8 225 3 ic2:luminator_flat[lit=false]{ic2QuarterEu:0}"
        " if block 8 225 8 ic2:luminator_flat[lit=false]{ic2QuarterEu:0} run say IC2_LAMP_DRAIN")
    # Loss of support must detach once, even when several neighbour updates arrive in the same tick.
    game.batch("setblock 3 225 3 air","setblock 4 226 3 air","setblock 3 225 3 stone")
    game.sprint(3)
    require(game,"IC2_LAMP_DETACHED", "execute if block 4 225 3 air run say IC2_LAMP_DETACHED")
    count(game,"ic2:luminator_flat",1,"IC2_ONE_LAMP")
    game.batch("fill 1 225 1 14 232 14 air","fill 1 224 1 14 224 14 air","kill "+AREA,
               "scoreboard objectives remove ic2_parts")
    print("PASS luminator rear cable, comparator, inversion, 5 EU, oversize rejection, one drop",flush=True)
