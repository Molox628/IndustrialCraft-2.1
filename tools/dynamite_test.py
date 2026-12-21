"""Dynamite tests in a forced chunk of the disposable, frozen server world."""
from equipment_test import require


def verify(game):
    recipes = [
        ("dynamite", 8, ["ic2:itnt", "minecraft:string"]),
        ("dynamite_sticky", 8, ["ic2:dynamite"] * 4 + ["ic2:resin"] + ["ic2:dynamite"] * 4),
        ("remote", 1, [None, "ic2:insulated_copper_cable", None, "minecraft:glowstone_dust",
                       "ic2:circuit", "minecraft:glowstone_dust"] + ["minecraft:tnt"] * 3),
        ("remote", 1, [None, "ic2:insulated_copper_cable", None, "ic2:tin_casing",
                       "ic2:lapis_dust", "ic2:tin_casing", None, "ic2:frequency_transmitter"]),
    ]
    commands, checks = [], []
    for n, (product, count, slots) in enumerate(recipes):
        pos = f"{2 + 3 * n} 238 2"
        commands.append(f"setblock {pos} ic2:batch_crafter{{ic2Energy:80}}")
        commands.extend(f"item replace block {pos} container.{slot} with {item}"
                        for slot, item in enumerate(slots) if item)
        checks.append(f' if data block {pos} Items[{{Slot:18b,id:"ic2:{product}",count:{count}}}]')
    game.batch(*commands)
    game.sprint(45)
    require(game, "IC2_DYNAMITE_CRAFT_OK",
            *(f"data get block {x} 238 2" for x in (2, 5, 8, 11)),
            "execute" + "".join(checks) + " run say IC2_DYNAMITE_CRAFT_OK")

    # PointExplosion destroys stone but spares obsidian. Only a secondary explosion
    # at x=5 can reach the dirt at x=6. An unsupported stick simply disappears.
    game.batch(
        "setblock 4 227 4 minecraft:stone",
        "setblock 5 227 4 minecraft:obsidian",
        "setblock 3 228 4 minecraft:stone",
        "setblock 6 228 4 minecraft:dirt",
        "setblock 4 228 4 ic2:dynamite[facing=up]",
        "setblock 5 228 4 ic2:dynamite[facing=up,linked=true]{ic2Link:33L}",
        "setblock 11 228 4 minecraft:stone",
        "setblock 12 228 4 ic2:dynamite[facing=east,linked=true]{ic2Link:42L}",
    )
    game.sprint(2)
    require(game, "IC2_DYNAMITE_LINK_OK",
            "execute if block 12 228 4 ic2:dynamite[facing=east,linked=true]{ic2Link:42L}"
            " if block 5 228 4 ic2:dynamite[linked=true]{ic2Link:33L} run say IC2_DYNAMITE_LINK_OK")
    game.batch("setblock 11 228 4 minecraft:air", "setblock 4 228 3 minecraft:redstone_block")
    game.sprint(2)
    require(game, "IC2_DYNAMITE_PRIME_OK",
            "execute if block 12 228 4 minecraft:air if block 4 228 4 minecraft:air"
            " if entity @e[type=ic2:dynamite_sticky] run say IC2_DYNAMITE_PRIME_OK")
    game.sprint(50)
    require(game, "IC2_DYNAMITE_CHAIN_OK",
            # The top of the surviving obsidian can be ignited by PointExplosion.
            "fill 5 228 4 5 228 4 minecraft:air replace minecraft:fire",
            "execute if block 3 228 4 minecraft:air if block 5 228 4 minecraft:air"
            " if block 6 228 4 minecraft:air if block 5 227 4 minecraft:obsidian"
            " unless entity @e[type=ic2:dynamite_sticky] run say IC2_DYNAMITE_CHAIN_OK")

    # Contain both dispenser shots. Adhesive dynamite should finish much sooner
    # than an ordinary 100-tick bouncing projectile.
    for x, item in ((3, "dynamite"), (11, "dynamite_sticky")):
        game.batch(
            f"fill {x-2} 226 8 {x+2} 236 12 minecraft:obsidian hollow",
            f"setblock {x} 234 10 minecraft:dispenser[facing=down]",
            f"item replace block {x} 234 10 container.0 with ic2:{item}",
            f"setblock {x} 235 10 minecraft:redstone_block",
        )
    game.sprint(10)
    require(game, "IC2_DYNAMITE_SHOT_OK",
            "data get block 3 234 10", "data get block 11 234 10",
            "execute if entity @e[type=ic2:dynamite] if entity @e[type=ic2:dynamite_sticky]"
            " unless items block 3 234 10 container.0 * unless items block 11 234 10 container.0 *"
            " run say IC2_DYNAMITE_SHOT_OK")
    game.sprint(45)
    require(game, "IC2_DYNAMITE_ADHESIVE_OK",
            "execute if entity @e[type=ic2:dynamite] unless entity @e[type=ic2:dynamite_sticky]"
            " run say IC2_DYNAMITE_ADHESIVE_OK")
    game.sprint(60)
    require(game, "IC2_DYNAMITE_DONE",
            "execute unless entity @e[type=ic2:dynamite] unless entity @e[type=ic2:dynamite_sticky]"
            " run say IC2_DYNAMITE_DONE")
    game.batch("fill 1 222 1 14 240 14 minecraft:air")

    # Repeat from persisted fuses. A positive fuse reaching zero detonates at the
    # beginning of the following tick. A wet free shot gains exactly 1999 ticks.
    anchor = (4 << 38) | (4 << 12) | 228
    timeout = (11 << 38) | (11 << 12) | 228
    game.batch(
        "fill 9 227 2 13 231 6 minecraft:obsidian",
        "fill 10 228 3 12 230 5 minecraft:water",
        "setblock 4 228 4 minecraft:obsidian",
        "setblock 3 229 4 minecraft:stone",
        "setblock 11 228 11 minecraft:obsidian",
        "setblock 12 229 11 minecraft:stone",
        'summon ic2:dynamite 11.5 229.5 4.5 {Tags:["ic2_wet"],ic2Fuse:3}',
        'summon ic2:dynamite_sticky 4.5 229.05 4.5 {Tags:["ic2_stuck"],ic2Fuse:5,ic2Anchor:%dL}' % anchor,
        'summon ic2:dynamite_sticky 11.5 229.05 11.5 {Tags:["ic2_expired"],ic2Fuse:7000,'
        'ic2GroundTicks:199,ic2Anchor:%dL}' % timeout)
    game.advance(1)
    require(game, "IC2_DYNAMITE_WET",
            "data get entity @e[tag=ic2_wet,limit=1] ic2Fuse",
            "data get entity @e[tag=ic2_stuck,limit=1] ic2Fuse",
            "execute if entity @e[tag=ic2_wet,nbt={ic2Fuse:2002}]"
            " if entity @e[tag=ic2_stuck,nbt={ic2Fuse:1,ic2GroundTicks:1}]"
            " unless entity @e[tag=ic2_expired] if block 12 229 11 minecraft:stone"
            " run say IC2_DYNAMITE_WET")
    game.advance(1)
    require(game, "IC2_DYNAMITE_LAST",
            "execute if entity @e[tag=ic2_stuck,nbt={ic2Fuse:-3}] if block 3 229 4 minecraft:stone"
            " if entity @e[tag=ic2_wet,nbt={ic2Fuse:4001}] run say IC2_DYNAMITE_LAST")
    game.advance(1)
    require(game, "IC2_DYNAMITE_SPENT",
            "execute unless entity @e[tag=ic2_stuck] unless block 3 229 4 minecraft:stone"
            " if block 4 228 4 minecraft:obsidian if entity @e[tag=ic2_wet,nbt={ic2Fuse:6000}]"
            " run say IC2_DYNAMITE_SPENT")
    game.batch("kill @e[tag=ic2_wet]", "kill @e[type=item,x=0,y=222,z=0,dx=15,dy=18,dz=15]",
               "fill 1 222 1 14 240 14 minecraft:air")
    print("PASS dynamite recipes, links, support, redstone, chain, blast resistance, dispenser shots, wet and saved fuses",
          flush=True)
