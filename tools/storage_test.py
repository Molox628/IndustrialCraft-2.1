"""Exercise managed slots, directional EU, redstone and pad outputs on a frozen server."""
from equipment_test import require


def verify(game):
    game.batch(
        # The upper CESU must retain its packet. The top of a chargepad is never an input.
        "setblock 4 282 3 ic2:cesu[facing=down]{ic2Energy:128}",
        "setblock 3 281 3 ic2:cesu[facing=east]{ic2Energy:384}",
        "setblock 4 281 3 ic2:chargepad_cesu[facing=down]{ic2Mode:1}",
        "setblock 4 280 3 ic2:mfe[facing=east]",
        "setblock 5 281 3 minecraft:redstone_lamp",
        "setblock 8 281 3 ic2:chargepad_batbox[facing=east]{ic2Energy:96}",
        "setblock 9 281 3 ic2:cesu[facing=east]",
        "setblock 8 281 4 minecraft:redstone_lamp",
        # Fixed step-down must ignore the powered top. Step-up reassembles the four packets.
        "setblock 3 285 3 ic2:cesu[facing=east]{ic2Energy:256}",
        "setblock 4 285 3 ic2:lv_transformer[facing=west]{ic2Mode:1}",
        "setblock 4 286 3 minecraft:redstone_block",
        "setblock 5 285 3 ic2:lv_transformer[facing=east]{ic2Mode:2}",
        "setblock 6 285 3 ic2:cesu[facing=east]",
        "setblock 9 285 3 ic2:mv_transformer[facing=east]{ic2Energy:512}",
        "setblock 9 286 3 minecraft:redstone_block",
        "setblock 10 285 3 ic2:mfe[facing=east]",
        # The mode 6 threshold is strict. One packet above the boundary can leave.
        "setblock 3 285 9 ic2:cesu[facing=east]{ic2Mode:6,ic2Energy:297568}",
        "setblock 3 286 9 minecraft:redstone_block",
        # Reserve exactly eleven packets. A sprint may include an extra tick before the freeze.
        "setblock 4 285 9 ic2:mfe[facing=east]{ic2Energy:3998592}",
        "setblock 7 285 9 ic2:mfsu{ic2Energy:39999920,ic2Mode:1}",
        "setblock 8 285 9 minecraft:redstone_lamp",
        "item replace block 7 285 9 container.1 with ic2:lapotron_crystal[minecraft:custom_data={ic2Charge:200}]",
    )
    game.batch(
        # Real hoppers must not access the backing inventory of a transformer or a wrong-tier socket.
        "setblock 3 290 4 ic2:ev_transformer",
        "setblock 3 291 4 minecraft:hopper[facing=down]",
        "item replace block 3 291 4 container.0 with ic2:re_battery",
        "setblock 6 290 4 ic2:chargepad_cesu",
        "setblock 6 291 4 minecraft:hopper[facing=down]",
        "item replace block 6 291 4 container.0 with ic2:energy_crystal",
        "setblock 9 290 4 ic2:chargepad_mfe",
        "setblock 9 291 4 minecraft:hopper[facing=down]",
        "item replace block 9 291 4 container.0 with ic2:re_battery",
        "item replace block 9 290 4 container.1 with minecraft:redstone 2",
        "setblock 12 290 4 ic2:chargepad_mfsu",
        "item replace block 12 290 4 container.1 with ic2:energium_dust",
        "item replace block 12 290 4 container.0 with ic2:lapotron_crystal",
    )
    game.sprint(32)
    require(game, "IC2_PAD_PORTS", "data get block 4 281 3", "data get block 4 280 3",
            "execute if block 4 282 3 ic2:cesu{ic2Energy:128} if block 3 281 3 ic2:cesu{ic2Energy:0}"
            " if block 4 281 3 ic2:chargepad_cesu[lit=false,facing=down]{ic2Mode:1,ic2Energy:0}"
            " if block 4 280 3 ic2:mfe{ic2Energy:384} if block 5 281 3 minecraft:redstone_lamp[lit=true]"
            " if block 8 281 3 ic2:chargepad_batbox{ic2Energy:0} if block 9 281 3 ic2:cesu{ic2Energy:96}"
            " if block 8 281 4 minecraft:redstone_lamp[lit=false] run say IC2_PAD_PORTS")
    require(game, "IC2_FIXED_TRANSFORMERS", *(f"data get block {x} 285 3" for x in (3, 4, 5, 6, 9, 10)),
            "execute if block 3 285 3 ic2:cesu{ic2Energy:0}"
            " if block 4 285 3 ic2:lv_transformer[lit=false]{ic2Mode:1,ic2Energy:0}"
            " if block 5 285 3 ic2:lv_transformer[lit=true]{ic2Mode:2,ic2Energy:0}"
            " if block 6 285 3 ic2:cesu{ic2Energy:256}"
            " if block 9 285 3 ic2:mv_transformer[lit=true]{ic2Mode:0,ic2Energy:0}"
            " if block 10 285 3 ic2:mfe{ic2Energy:512} run say IC2_FIXED_TRANSFORMERS")
    require(game, "IC2_STORAGE_THRESHOLD", "data get block 3 285 9", "data get block 7 285 9",
            "execute if block 3 285 9 ic2:cesu{ic2Energy:297440,ic2Mode:6}"
            " if block 4 285 9 ic2:mfe{ic2Energy:3998720} if block 7 285 9 ic2:mfsu{ic2Energy:40000000}"
            " if items block 7 285 9 container.1 ic2:lapotron_crystal[minecraft:custom_data~{ic2Charge:120}]"
            " if block 8 285 9 minecraft:redstone_lamp[lit=true] run say IC2_STORAGE_THRESHOLD")
    require(game, "IC2_STORAGE_SOCKETS", *(f"data get block {x} 290 4" for x in (3, 6, 9, 12)),
            "execute if items block 3 291 4 container.0 ic2:re_battery"
            " if items block 6 291 4 container.0 ic2:energy_crystal"
            " unless items block 9 291 4 container.0 * unless items block 9 290 4 container.1 *"
            " if block 9 290 4 ic2:chargepad_mfe{ic2Energy:0}"
            " if items block 9 290 4 container.0 ic2:re_battery[minecraft:custom_data~{ic2Charge:1600}]"
            " unless items block 12 290 4 container.1 * if block 12 290 4 ic2:chargepad_mfsu{ic2Energy:0}"
            " if items block 12 290 4 container.0 ic2:lapotron_crystal[minecraft:custom_data~{ic2Charge:16000}]"
            " run say IC2_STORAGE_SOCKETS")
    game.batch("setblock 9 286 3 minecraft:air", "setblock 3 286 9 minecraft:air",
               "data merge block 4 281 3 {ic2Mode:0}")
    game.sprint(20)
    require(game, "IC2_POWER_RESUME", "data get block 9 285 3", "data get block 3 285 9", "data get block 4 285 9", "data get block 4 281 3",
            "execute if block 9 285 3 ic2:mv_transformer[lit=false]{ic2Mode:0}"
            " if block 3 285 9 ic2:cesu{ic2Energy:296160} if block 4 285 9 ic2:mfe{ic2Energy:4000000}"
            " if block 5 281 3 minecraft:redstone_lamp[lit=false] run say IC2_POWER_RESUME")
    game.batch("fill 1 280 1 14 292 14 minecraft:air")
    print("PASS storage tiers, transformer modes, chargepad faces, redstone and hopper access", flush=True)
