"""Exercise custom hull registrations, lava flotation, normal damage and hard-land drops."""
from equipment_test import require


def verify(game):
    game.batch("fill 1 247 1 14 249 14 minecraft:stone",
               "fill 2 248 2 6 249 6 minecraft:lava",
               "fill 9 248 2 13 249 6 minecraft:water",
               'summon ic2:electric_boat 4.5 250 4.5 {Tags:["ic2_test_boat"]}',
               'summon ic2:carbon_boat 11.5 250 4.5 {Tags:["ic2_test_boat"]}',
               'summon ic2:rubber_boat 4.5 258 11.5 {Tags:["ic2_test_boat"]}',
               'summon ic2:rubber_boat 11.5 251 11.5 {Tags:["ic2_test_boat"]}')
    game.sprint(45)
    require(game, "IC2_BOATS_FLOAT",
            "execute as @e[tag=ic2_test_boat] run data get entity @s Pos",
            "execute positioned 4.5 249.5 4.5 if entity @e[type=ic2:electric_boat,distance=..0.8]"
            " positioned 11.5 249.5 4.5 if entity @e[type=ic2:carbon_boat,distance=..0.8]"
            " positioned 11.5 250 11.5 if entity @e[type=ic2:rubber_boat,distance=..0.8]"
            " run say IC2_BOATS_FLOAT")
    require(game, "IC2_BOATS_BREAK",
            "damage @e[type=ic2:carbon_boat,tag=ic2_test_boat,limit=1] 10 minecraft:generic",
            "damage @e[type=ic2:rubber_boat,tag=ic2_test_boat,limit=1] 10 minecraft:generic",
            "damage @e[type=ic2:electric_boat,tag=ic2_test_boat,limit=1] 10 minecraft:generic",
            'execute positioned 4.5 250 11.5 if entity @e[type=item,distance=..4,nbt={Item:{id:"ic2:broken_rubber_boat"}}]'
            ' positioned 11.5 250 11.5 if entity @e[type=item,distance=..4,nbt={Item:{id:"ic2:rubber_boat"}}]'
            ' positioned 11.5 250 4.5 if entity @e[type=item,distance=..4,nbt={Item:{id:"ic2:carbon_boat"}}]'
            " run say IC2_BOATS_BREAK")
    game.sprint(40)
    require(game, "IC2_BOATS_FIREPROOF",
            'execute positioned 4.5 249 4.5 if entity @e[type=item,distance=..5,nbt={Item:{id:"ic2:electric_boat"}}]'
            " run say IC2_BOATS_FIREPROOF")
    game.batch("kill @e[type=item,x=0,y=247,z=0,dx=15,dy=13,dz=15]", "fill 1 247 1 14 249 14 air")

    # Use a shallow, uniformly flowing lava layer before it schedules its first spread.
    # On the left the submerged boat must eject its passenger on the 60th tick.
    game.batch(
        "fill 1 247 1 14 252 7 minecraft:obsidian",
        "fill 2 248 2 6 252 6 minecraft:lava",
        "fill 9 248 2 13 252 6 minecraft:air",
        "fill 9 248 2 13 249 6 minecraft:lava[level=1]",
        'summon ic2:electric_boat 11.5 250 4.5 {Tags:["ic2_flowing"]}',
        'summon ic2:electric_boat 4.5 248 4.5 {Tags:["ic2_submerged"],'
        'Passengers:[{id:"minecraft:marker",Tags:["ic2_passenger"]}]}',
        "fill 1 249 8 14 249 14 minecraft:stone",
        'summon ic2:electric_boat 4.5 258 11.5 {Tags:["ic2_land"]}',
        'summon ic2:carbon_boat 11.5 258 11.5 {Tags:["ic2_land"]}')
    game.advance(22)
    require(game, "IC2_BOATS_FLOW",
            "data get entity @e[tag=ic2_flowing,limit=1] Pos",
            "execute positioned 11.5 249.41 4.5 if entity @e[tag=ic2_flowing,distance=..0.25] run say IC2_BOATS_FLOW")
    game.advance(37)
    require(game, "IC2_BOATS_PASSENGER",
            "data get entity @e[tag=ic2_submerged,limit=1]",
            'execute if data entity @e[tag=ic2_submerged,limit=1] Passengers[{Tags:["ic2_passenger"]}]'
            " run say IC2_BOATS_PASSENGER")
    game.advance(1)
    require(game, "IC2_BOATS_EJECT",
            "data get entity @e[tag=ic2_submerged,limit=1]",
            "execute if entity @e[tag=ic2_submerged] if entity @e[tag=ic2_passenger]"
            " unless data entity @e[tag=ic2_submerged,limit=1] Passengers[0]"
            " run say IC2_BOATS_EJECT")
    require(game, "IC2_BOATS_LAND",
            'execute unless entity @e[tag=ic2_land] positioned 4.5 250 11.5'
            ' if entity @e[type=item,distance=..4,nbt={Item:{id:"ic2:electric_boat"}}]'
            ' positioned 11.5 250 11.5 if entity @e[type=item,distance=..4,nbt={Item:{id:"ic2:carbon_boat"}}]'
            " run say IC2_BOATS_LAND")
    game.batch("kill @e[tag=ic2_submerged]", "kill @e[tag=ic2_passenger]", "kill @e[tag=ic2_flowing]",
               "kill @e[type=item,x=0,y=247,z=0,dx=15,dy=13,dz=15]", "fill 1 247 1 14 252 14 air")

    # Contact damage runs separately from fluid-height tracking in 26.4. Check the
    # same passenger when safely afloat, when submerged and after dismounting.
    game.batch("fill 1 247 1 14 252 7 minecraft:obsidian",
               "fill 2 248 2 6 252 6 minecraft:air",
               "fill 2 248 2 6 249 6 minecraft:lava",
               "fill 9 248 2 13 252 6 minecraft:lava",
               'summon ic2:electric_boat 4.5 249.52 4.5 {Tags:["ic2_hull"],'
               'Passengers:[{id:"minecraft:pig",NoAI:1b,Tags:["ic2_aboard"]}]}',
               'summon ic2:electric_boat 11.5 248 4.5 {Tags:["ic2_hull"],'
               'Passengers:[{id:"minecraft:pig",NoAI:1b,Tags:["ic2_deep"]}]}')
    game.advance(6)
    require(game, "IC2_BOATS_RIDER",
            "data get entity @e[tag=ic2_aboard,limit=1] Health", "data get entity @e[tag=ic2_deep,limit=1] Health",
            "execute if entity @e[tag=ic2_aboard,nbt={Health:10.0f}] if entity @e[tag=ic2_deep]"
            " unless entity @e[tag=ic2_deep,nbt={Health:10.0f}] run say IC2_BOATS_RIDER")
    game.batch("ride @e[tag=ic2_aboard,limit=1] dismount", "kill @e[tag=ic2_hull]",
               "tp @e[tag=ic2_aboard] 4.5 249.3 4.5")
    game.advance(4)
    require(game, "IC2_BOATS_EXIT",
            "data get entity @e[tag=ic2_aboard,limit=1] Health",
            "execute if entity @e[tag=ic2_aboard] unless entity @e[tag=ic2_aboard,nbt={Health:10.0f}]"
            " run say IC2_BOATS_EXIT")
    game.batch("kill @e[tag=ic2_deep]", "kill @e[tag=ic2_aboard]",
               "kill @e[type=item,x=0,y=247,z=0,dx=15,dy=13,dz=15]", "fill 1 247 1 14 252 7 air")
    print("PASS hulls, flowing lava, rider protection and dismount, 60-tick ejection, falls and fireproof drops",
          flush=True)
