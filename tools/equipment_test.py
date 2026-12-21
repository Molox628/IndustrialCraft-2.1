"""Verify EU devices, cable loss, transformers and armour on a frozen local Minecraft 26.4 server."""


def require(game, marker, *commands):
    output = game.batch(*commands)
    if f"[Server] {marker}" not in output:
        raise RuntimeError(f"Equipment check failed ({marker})\n{output}")


def verify(game):
    # Isolate test fragments from the production lines in the same forced chunk.
    game.batch(
        "setblock 2 90 2 ic2:mfe[facing=east]{ic2Energy:512}",
        "setblock 3 90 2 ic2:mv_transformer[facing=west]",
        "setblock 4 90 2 ic2:lv_transformer[facing=west]",
        "setblock 5 90 2 ic2:batbox[facing=east]",
        "setblock 2 90 5 ic2:batbox[facing=east]{ic2Energy:320}",
        "fill 3 90 5 7 90 5 ic2:insulated_tin_cable",
        "setblock 8 90 5 ic2:cesu[facing=east]",
        "setblock 2 90 8 ic2:cesu{ic2Energy:350}",
        "item replace block 2 90 8 container.0 with ic2:diamond_drill",
        # Inject a T3 tool via the command bypass if the container allows it.
        "setblock 5 90 8 ic2:cesu{ic2Energy:1600}",
        "item replace block 5 90 8 container.0 with ic2:iridium_drill",
        "setblock 8 90 8 ic2:mfe{ic2Energy:2500}",
        "item replace block 8 90 8 container.0 with ic2:iridium_drill",
        "setblock 11 90 8 ic2:mfsu",
        "item replace block 11 90 8 container.1 with ic2:lappack[minecraft:custom_data={ic2Charge:5100}]",
    )
    game.batch(
        "setblock 2 99 4 ic2:batbox[facing=east]{ic2Energy:320,ic2StorageMode:5}",
        "setblock 3 99 4 ic2:cesu[facing=east]",
        "setblock 2 100 4 minecraft:redstone_block",
        "setblock 6 99 4 ic2:batbox[facing=east]{ic2StorageMode:4}",
        "setblock 7 99 4 minecraft:redstone_lamp",
        "setblock 2 94 12 ic2:batbox[facing=east]{ic2Energy:640}",
        "setblock 2 93 12 minecraft:hopper[facing=down]",
        "setblock 2 95 12 minecraft:hopper[facing=down]",
        "item replace block 2 95 12 container.0 with ic2:drill[minecraft:custom_data={ic2Charge:29900}]",
        "setblock 7 94 12 ic2:batbox[facing=east]",
        "setblock 7 93 12 minecraft:hopper[facing=down]",
        "setblock 6 94 12 minecraft:hopper[facing=east]",
        "item replace block 6 94 12 container.0 with ic2:re_battery[minecraft:custom_data={ic2Charge:120}]",
        "setblock 11 94 12 ic2:mfe{ic2Energy:20000}",
        "item replace block 11 94 12 container.0 with ic2:charging_energy_crystal",
    )
    game.sprint(20)
    require(game, "IC2_BATBOX_MODES_OK", "data get block 2 99 4", "data get block 6 99 4",
            "execute if block 2 99 4 ic2:batbox{ic2Energy:320,ic2StorageMode:5}"
            " if block 3 99 4 ic2:cesu{ic2Energy:0} if block 6 99 4 ic2:batbox[lit=true]"
            " if block 7 99 4 minecraft:redstone_lamp[lit=true] run say IC2_BATBOX_MODES_OK")
    game.batch("setblock 2 100 4 minecraft:air")
    game.sprint(12)
    require(game, "IC2_BATBOX_RESUME_OK", "data get block 2 99 4", "data get block 3 99 4",
            "execute if block 2 99 4 ic2:batbox{ic2Energy:0} if block 3 99 4 ic2:cesu{ic2Energy:320}"
            " run say IC2_BATBOX_RESUME_OK")
    game.batch("fill 2 99 4 7 99 4 minecraft:air")
    require(game, "IC2_BATTERY_HOPPERS_OK",
            *(f"data get block {x} {y} 12" for x, y in ((2, 93), (2, 94), (2, 95), (6, 94), (7, 94), (7, 93), (11, 94))),
            "execute if block 2 94 12 ic2:batbox{ic2Energy:540}"
            " if items block 2 93 12 container.0 ic2:drill[minecraft:custom_data~{ic2Charge:30000}]"
            " if block 7 94 12 ic2:batbox{ic2Energy:120}"
            " if items block 7 93 12 container.0 ic2:re_battery"
            " if block 11 94 12 ic2:mfe{ic2Energy:0}"
            " if items block 11 94 12 container.0 ic2:charging_energy_crystal[minecraft:custom_data~{ic2Charge:20000}]"
            " run say IC2_BATTERY_HOPPERS_OK")
    require(game, "IC2_TRANSFORMERS_OK",
            *(f"data get block {x} 90 2" for x in range(2, 6)),
            "execute if block 2 90 2 ic2:mfe{ic2Energy:0}"
            " if block 3 90 2 ic2:mv_transformer{ic2Energy:0}"
            " if block 4 90 2 ic2:lv_transformer{ic2Energy:0}"
            " if block 5 90 2 ic2:batbox{ic2Energy:512} run say IC2_TRANSFORMERS_OK")
    require(game, "IC2_LOSS_OK", "data get block 2 90 5", "data get block 8 90 5",
            "execute if block 2 90 5 ic2:batbox{ic2Energy:0}"
            " if block 8 90 5 ic2:cesu{ic2Energy:310} run say IC2_LOSS_OK")
    require(game, "IC2_TOOLS_OK",
            *(f"data get block {x} 90 8" for x in (2, 5, 8, 11)),
            "execute if block 2 90 8 ic2:cesu{ic2Energy:0}"
            " if items block 2 90 8 container.0 ic2:diamond_drill[minecraft:custom_data~{ic2Charge:350}]"
            " if block 5 90 8 ic2:cesu{ic2Energy:1600}"
            " if block 8 90 8 ic2:mfe{ic2Energy:0}"
            " if items block 8 90 8 container.0 ic2:iridium_drill[minecraft:custom_data~{ic2Charge:2500}]"
            " if block 11 90 8 ic2:mfsu{ic2Energy:5100}"
            " if items block 11 90 8 container.1 ic2:lappack run say IC2_TOOLS_OK")
    # In 1.12.2 only players received the ISpecialArmor pass. A skeleton wears
    # the normal 8 armour + 2 toughness modifiers without drawing on the battery.
    # Let Minecraft apply the equipped attributes before measuring a 4 HP hit.
    target = "@e[type=minecraft:skeleton,tag=ic2_equipment_test,limit=1]"
    game.batch("setblock 9 104 10 minecraft:stone",
            'summon minecraft:skeleton 9 100 10 {Tags:["ic2_equipment_test"],NoAI:1b,NoGravity:1b}',
            f"item replace entity {target} armor.head with minecraft:air",
            f"item replace entity {target} armor.legs with minecraft:air",
            f"item replace entity {target} armor.feet with minecraft:air",
            f"item replace entity {target} armor.chest with ic2:nano_chestplate[minecraft:custom_data={{ic2Charge:100000}}]",
    )
    game.advance(2)
    require(game, "IC2_ARMOR_OK",
            f"damage {target} 4 minecraft:mob_attack",
            f"data get entity {target}",
            f"execute if items entity {target} armor.chest ic2:nano_chestplate[minecraft:custom_data~{{ic2Charge:100000}}] if data entity {target} {{Health:17.024f}}"
            " run say IC2_ARMOR_OK")
    game.batch(f"kill {target}", "setblock 9 104 10 minecraft:air", "fill 1 90 1 14 90 14 minecraft:air", "fill 1 93 12 12 95 12 minecraft:air")
    print("PASS transformers, cable loss, tiered charging, pack discharge and nano armour", flush=True)
