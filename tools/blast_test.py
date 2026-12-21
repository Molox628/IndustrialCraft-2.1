"""Temporary server only: trace cancellation, projectile, chain, survival and balance checks."""
from equipment_test import require


def verify(game):
    data=game.batch("ic2_check_explosion")
    if "IC2_EXPLOSION_PASS" not in data:
        raise RuntimeError(data)
    print("PASS IC2 and loader blast cancellation, repeated and excluded positions, 16 original terrain tables, chain, manual ignition and defuse",flush=True)
    # The first dispenser has a free mouth, the second points at a store with a single diamond.
    game.batch("fill 4 191 4 12 191 12 bedrock",
               "setblock 5 192 5 dispenser[facing=east]", "setblock 9 192 5 dispenser[facing=east]",
               "setblock 10 192 5 barrel", "item replace block 10 192 5 container.0 with diamond",
               "item replace block 5 192 5 container.0 with ic2:itnt 2",
               "item replace block 9 192 5 container.0 with ic2:itnt 2",
               "setblock 5 193 5 redstone_block", "setblock 9 193 5 redstone_block")
    game.advance(10)
    require(game,"IC2_ITNT_DISPENSE", "data get block 5 192 5", "data get block 9 192 5",
            "data get entity @e[type=ic2:itnt,limit=1]",
            'execute if block 5 192 5 dispenser{Items:[{Slot:0b,id:"ic2:itnt",count:1}]}'
            ' if block 9 192 5 dispenser{Items:[{Slot:0b,id:"ic2:itnt",count:2}]}'
            " if items block 10 192 5 container.0 diamond if entity @e[type=ic2:itnt]"
            " unless entity @e[type=item,x=4,y=191,z=4,dx=8,dy=3,dz=3] run say IC2_ITNT_DISPENSE")
    game.batch("kill @e[type=ic2:itnt]", "fill 5 192 5 10 193 5 air",
               "kill @e[type=item,x=4,y=191,z=4,dx=8,dy=3,dz=3]",
               "setblock 8 192 8 ic2:itnt{ic2Progress:21}", "setblock 8 192 9 dirt")
    game.advance(3)
    require(game,"IC2_ITNT_MIGRATE","data get entity @e[type=ic2:itnt,limit=1]",
            "execute if block 8 192 8 air if entity @e[type=ic2:itnt,nbt={ic2Fuse:18}] run say IC2_ITNT_MIGRATE")
    game.advance(18)
    require(game,"IC2_ITNT_FINAL","data get entity @e[type=ic2:itnt,limit=1]",
            "execute if block 8 192 9 dirt if entity @e[type=ic2:itnt,nbt={ic2Fuse:0}] run say IC2_ITNT_FINAL")
    game.advance(1)
    require(game,"IC2_ITNT_FIRED","data get entity @e[type=ic2:itnt,limit=1]",
            "execute if block 8 192 9 air unless entity @e[type=ic2:itnt] run say IC2_ITNT_FIRED")
    game.batch("fill 4 191 4 12 191 12 air","kill @e[type=item,x=3,y=190,z=3,dx=10,dy=6,dz=10]")
    print("PASS ITNT dispenser, blocked store, conversion of old 21-tick countdown and final tick",flush=True)


def checkpoint(game):
    # A nonzero range distinguishes a configured shell from an empty or default entity.
    game.batch("fill 4 191 4 12 191 12 bedrock","setblock 8 192 8 ic2:nuke",
               "item replace block 8 192 8 container.0 with ic2:itnt 8",
               "item replace block 8 192 8 container.1 with ic2:uranium_238 1",
               "setblock 8 191 8 redstone_block")
    game.advance(4)
    game.batch("setblock 8 191 8 bedrock","setblock 9 192 8 glass")
    return remaining(game)


def remaining(game):
    import re
    data=game.batch("data get entity @e[type=ic2:nuke,limit=1] ic2Fuse",
                    "execute if block 8 192 8 air if block 9 192 8 glass if entity @e[type=ic2:nuke,nbt={ic2Power:10.0f,ic2Range:8}]"
                    " unless entity @e[type=item,x=4,y=190,z=4,dx=8,dy=5,dz=8] run say IC2_ACTIVE_CHARGE")
    match=re.search(r"following entity data: (\d+)",data)
    if not match or "[Server] IC2_ACTIVE_CHARGE" not in data:
        raise RuntimeError("Lost charge settings or duplicate drop\n"+data)
    return int(match[1])


def spent(game):
    require(game,"IC2_CHARGE_SPENT","execute unless entity @e[type=ic2:nuke] if block 8 191 8 bedrock if block 9 192 8 air"
            " unless entity @e[type=item,x=4,y=190,z=4,dx=8,dy=5,dz=8] run say IC2_CHARGE_SPENT")


def configure_disabled(home):
    file = home / "config/IC2.ini"
    file.parent.mkdir(exist_ok=True)
    with file.open("a",encoding="utf-8") as target:
        target.write("\n[protection]\nenableNuke = false\nreactorExplosionPowerLimit = 0\n")


def disabled(game):
    game.batch("setblock 8 192 8 ic2:nuke[lit=true]{ic2Progress:17}",
               "item replace block 8 192 8 container.0 with ic2:itnt 8",
               "item replace block 8 192 8 container.1 with ic2:uranium_238",
               "setblock 8 191 8 redstone_block",
               "setblock 4 192 8 ic2:nuclear_reactor{ic2Heat:10000}", "setblock 4 193 8 glass")
    game.sprint(320)
    require(game,"IC2_DISABLED_CHARGE","data get block 8 192 8","data get block 4 192 8",
            "execute if block 4 192 8 ic2:nuclear_reactor{ic2Heat:10000} if block 4 193 8 glass"
            ' if block 8 192 8 ic2:nuke[lit=false]{ic2Progress:0,Items:[{Slot:0b,id:"ic2:itnt",count:8},'
            '{Slot:1b,id:"ic2:uranium_238",count:1}]} unless entity @e[type=ic2:nuke]'
            ' unless entity @e[type=item,x=3,y=190,z=3,dx=10,dy=5,dz=10] run say IC2_DISABLED_CHARGE')
    game.batch("fill 4 191 8 8 193 8 air","kill @e[type=item,x=3,y=190,z=3,dx=10,dy=5,dz=10]")
    print("PASS disabled reactor effects, disabled nuke, old countdown unlocked, both inputs retained",flush=True)
