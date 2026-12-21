"""Check all 18 painter recipes and physical cable connections on the frozen server."""
from equipment_test import require

COLORS = ("black blue brown cyan gray green light_blue light_gray lime magenta "
          "orange pink purple red white yellow").split()


def verify(game):
    # Different colours must separate the two physical arms as well as the EU route.
    game.batch(
        "setblock 2 197 3 ic2:batbox[facing=east]{ic2Energy:320}",
        "setblock 3 197 3 ic2:insulated_tin_cable[color=red]",
        "setblock 4 197 3 ic2:glass_cable[color=blue]",
        "setblock 5 197 3 ic2:cesu[facing=east]",
        "setblock 2 197 9 ic2:batbox[facing=east]{ic2Energy:320}",
        "setblock 3 197 9 ic2:insulated_copper_cable[color=light_blue]",
        "setblock 4 197 9 ic2:double_insulated_gold_cable[color=light_blue]",
        "setblock 5 197 9 ic2:cesu[facing=east]",
        # Detector samples at ticks 32 and 64; 40 MFSU packets cover exactly one sample.
        "setblock 8 197 3 ic2:mfsu[facing=east]{ic2Energy:81920}",
        "setblock 9 197 3 ic2:detector_cable",
        "setblock 10 197 3 ic2:mfsu[facing=east]",
        # A 128 EU packet exceeds a tin wire's rating. No block item is dropped.
        "setblock 8 197 6 ic2:cesu[facing=east]{ic2Energy:128}",
        "setblock 9 197 6 ic2:tin_cable",
        "setblock 10 197 6 ic2:cesu[facing=east]",
        # A powered splitter must isolate the line even with a hardened shell on the next conductor.
        "setblock 8 197 9 ic2:batbox[facing=east]{ic2Energy:320}",
        "setblock 9 197 9 ic2:splitter_cable",
        "setblock 9 198 9 minecraft:redstone_block",
        "setblock 10 197 9 ic2:insulated_copper_cable[color=blue]{ic2Foam:2,ic2FoamColor:14,ic2Surface:1}",
        "setblock 11 197 9 ic2:cesu[facing=east]",
    )
    crafts = {
        "13 201 2": ("painter", {1: "minecraft:white_wool", 2: "minecraft:red_wool",
                                4: "minecraft:iron_ingot", 5: "minecraft:blue_wool", 6: "minecraft:iron_ingot"}),
        "13 201 6": ("painter", {0: "ic2:painter_red[minecraft:damage=31]"}),
    }
    for index, color in enumerate(COLORS):
        pos = f"{2 + (index % 4) * 3} 201 {2 + (index // 4) * 3}"
        crafts[pos] = ("painter_" + color, {0: "ic2:painter", 1: "minecraft:" + color + "_dye"})

    commands = []
    for pos, (_, inputs) in crafts.items():
        commands.append(f"setblock {pos} ic2:batch_crafter{{ic2Energy:80}}")
        commands.extend(f"item replace block {pos} container.{slot} with {item}" for slot, item in inputs.items())
    game.batch(*commands)
    game.sprint(45)
    require(game, "IC2_PAINT_ISOLATION_OK",
            "data get block 5 197 3", "data get block 5 197 9",
            "execute if block 3 197 3 ic2:insulated_tin_cable[color=red,east=false]"
            " if block 4 197 3 ic2:glass_cable[color=blue,west=false]"
            " if block 2 197 3 ic2:batbox{ic2Energy:320} if block 5 197 3 ic2:cesu{ic2Energy:0}"
            " if block 3 197 9 ic2:insulated_copper_cable[east=true]"
            " if block 4 197 9 ic2:double_insulated_gold_cable[west=true]"
            " if block 5 197 9 ic2:cesu{ic2Energy:320} run say IC2_PAINT_ISOLATION_OK")
    require(game, "IC2_PAINT_CRAFT_OK", *(f"data get block {pos}" for pos in crafts),
            "execute" + "".join(f" if items block {pos} container.18 ic2:{product}"
                                for pos, (product, _) in crafts.items()) + " run say IC2_PAINT_CRAFT_OK")
    inspect = [f"data get block {x} 197 {z}" for x in range(8,12) for z in (3,9) if (x,z)!=(11,3)]
    require(game, "IC2_WIRE_POWERED", *inspect,
            "execute if block 9 197 3 ic2:detector_cable[lit=true,east=true,west=true]{ic2Signal:3}"
            " if block 10 197 3 ic2:mfsu{ic2Energy:81920}"
            " if block 9 197 6 minecraft:air if block 10 197 6 ic2:cesu{ic2Energy:128}"
            ' unless entity @e[type=item,x=9,y=197,z=6,distance=..3,nbt={Item:{id:"ic2:tin_cable"}}]'
            " if block 9 197 9 ic2:splitter_cable[lit=false]"
            " if block 8 197 9 ic2:batbox{ic2Energy:320} if block 11 197 9 ic2:cesu{ic2Energy:0}"
            " run say IC2_WIRE_POWERED")
    game.batch("setblock 4 197 3 ic2:glass_cable[color=black]", "setblock 9 198 9 minecraft:air")
    game.sprint(24)
    require(game, "IC2_WIRE_RELEASED", *inspect,
            "execute if block 9 197 3 ic2:detector_cable[lit=false] unless data block 9 197 3 ic2Signal"
            " if block 9 197 9 ic2:splitter_cable[lit=true]"
            " if block 10 197 9 ic2:insulated_copper_cable[east=true,west=true,color=blue]"
            "{ic2Foam:2,ic2FoamColor:14,ic2Surface:1}"
            " if block 8 197 9 ic2:batbox{ic2Energy:0} if block 11 197 9 ic2:cesu{ic2Energy:320}"
            " run say IC2_WIRE_RELEASED")
    require(game, "IC2_PAINT_RESET_OK", "data get block 5 197 3",
            "execute if block 3 197 3 ic2:insulated_tin_cable[color=red,east=true]"
            " if block 4 197 3 ic2:glass_cable[color=black,west=true]"
            " if block 2 197 3 ic2:batbox{ic2Energy:0} if block 5 197 3 ic2:cesu{ic2Energy:320}"
            " run say IC2_PAINT_RESET_OK")
    game.batch("fill 1 196 1 14 203 14 minecraft:air")
    print("PASS 18 painter recipes, colour isolation, neutral reset, foam, melting, active detector and splitter EU transfer", flush=True)
