"""Turbines, directional kU transfer, rotor wear and hopper I/O in a disposable flat save."""
from equipment_test import require


def verify(game):
    # The test tank encloses a single blade plane. A seven-block rotor requires
    # only 5 x 5 in a river but the full 7 x 7 when the biome changes to ocean.
    game.batch("fillbiome 0 260 0 15 275 15 minecraft:river",
               "fill 8 264 4 10 272 12 minecraft:stone",
               "fill 9 266 6 9 270 10 minecraft:water",
               "setblock 8 268 8 ic2:water_kinetic_generator[facing=east]",
               "setblock 7 268 8 ic2:kinetic_generator[facing=east]",
               "setblock 6 268 8 ic2:batbox[facing=west]",
               "setblock 8 268 7 ic2:kinetic_generator[facing=south]",
               "setblock 8 269 8 minecraft:hopper[facing=down]",
               "item replace block 8 269 8 container.0 with ic2:rotor_wood",
               "setblock 3 274 3 ic2:wind_kinetic_generator[facing=south]",
               "setblock 3 274 4 minecraft:stone",
               "setblock 3 275 3 minecraft:hopper[facing=down]",
               "item replace block 3 275 3 container.0 with ic2:rotor_wood[minecraft:damage=17]")
    # Fixed iron paddles turn at the same nominal speed as the windmill when fed a bucket,
    # and at 1/25 speed for one water block. No rotor item goes into these generators.
    game.batch("setblock 3 261 3 ic2:wind_generator[facing=up]",
               "setblock 6 261 3 ic2:water_generator[facing=north]",
               "item replace block 6 261 3 container.0 with minecraft:water_bucket",
               "setblock 9 261 3 ic2:water_generator[facing=south]",
               "setblock 12 261 3 ic2:water_generator[facing=east]",
               "fill 11 262 2 13 262 4 minecraft:stone",
               "setblock 12 262 3 minecraft:water")
    game.sprint(35)
    require(game,"IC2_FIXED_ROTORS",*(f"data get block {x} 261 3" for x in (3,6,9,12)),
            "execute if block 3 261 3 ic2:wind_generator{ic2RotorSpeed:20.0f}"
            " if block 6 261 3 ic2:water_generator{ic2RotorSpeed:20.0f,ic2Rate:1}"
            " if block 9 261 3 ic2:water_generator{ic2RotorSpeed:0.0f}"
            " unless block 12 261 3 ic2:water_generator{ic2RotorSpeed:0.0f}"
            " unless block 12 261 3 ic2:water_generator{ic2RotorSpeed:20.0f}"
            " run say IC2_FIXED_ROTORS")
    require(game, "IC2_ROTOR_INPUT",
            "data get block 8 268 8", "data get block 3 274 3",
            "execute if items block 8 269 8 container.0 ic2:rotor_wood"
            " unless items block 8 268 8 container.0 *"
            " if items block 3 274 3 container.0 ic2:rotor_wood[minecraft:damage=17]"
            " run say IC2_ROTOR_INPUT")
    game.batch("setblock 3 273 3 minecraft:hopper[facing=down]",
               "item replace block 8 269 8 container.0 with ic2:rotor_iron")
    game.sprint(45)
    # The turbine samples every 20 ticks. Hopper insertion can lose the first tick.
    require(game, "IC2_ROTOR_RIVER",
            "data get block 8 268 8", "data get block 6 268 8", "data get block 8 268 7",
            *("execute if items block 3 273 3 container.0 ic2:rotor_wood[minecraft:damage=17]"
              " unless items block 3 274 3 container.0 *"
              f" if items block 8 268 8 container.0 ic2:rotor_iron[minecraft:damage={wear}]"
              " if block 6 268 8 ic2:batbox unless block 6 268 8 ic2:batbox{ic2Energy:0}"
              " if block 8 268 7 ic2:kinetic_generator{ic2Energy:0}"
              " run say IC2_ROTOR_RIVER" for wear in (2, 3)))
    game.batch("fillbiome 0 260 0 15 275 15 minecraft:ocean",
               "item replace block 8 268 8 container.0 with ic2:rotor_bronze[minecraft:damage=86398]")
    game.sprint(25)
    require(game, "IC2_ROTOR_CLEARANCE",
            "data get block 8 268 8",
            "execute if items block 8 268 8 container.0 ic2:rotor_bronze[minecraft:damage=86398]"
            " run say IC2_ROTOR_CLEARANCE")
    # Ocean wear is two per sample even at slack tide and with a blocked intake.
    game.batch("fill 9 265 5 9 271 11 minecraft:water")
    game.sprint(22)
    require(game, "IC2_ROTOR_BREAK", "data get block 8 268 8",
            "execute if block 8 268 8 ic2:water_kinetic_generator unless items block 8 268 8 container.0 *"
            " run say IC2_ROTOR_BREAK")
    game.batch("fill 9 265 5 9 271 11 minecraft:stone",
               "fill 1 260 1 14 278 14 minecraft:air",
               "kill @e[type=item,x=0,y=260,z=0,dx=15,dy=18,dz=15]",
               "fillbiome 0 260 0 15 275 15 minecraft:plains")
    print("PASS fixed iron rotors, interchangeable blades, hoppers, river output face, clearance and ocean wear", flush=True)
