"""Operate the same reactor core in a sealed vessel and in the open in disposable test worlds."""
from equipment_test import require


CENTER = "8 192 8"
CORE = "ic2:nuclear_reactor"
CHAMBERS = ("7 192 8", "9 192 8", "8 191 8", "8 193 8", "8 192 7", "8 192 9")
FIELD = "@e[type=item,x=2,y=186,z=2,dx=12,dy=12,dz=12]"


def check(game, marker, expected, command=""):
    name = "IC2_CORE_" + marker
    extra = " " + command if command else ""
    require(game, name, "data get block " + CENTER,
            f"execute if block {CENTER} {CORE}{expected}{extra} run say {name}")


def vessel(game):
    # A running rod still spins the generator and Geiger loop when no heat is vented.
    game.batch("fill 6 190 6 10 194 10 ic2:reactor_vessel outline",
               f"setblock {CENTER} {CORE}{{ic2Coolant:10}}",
               *("setblock " + p + " ic2:reactor_chamber" for p in CHAMBERS),
               "setblock 8 194 8 ic2:reactor_redstone_port",
               "setblock 8 195 8 redstone_block",
               f"item replace block {CENTER} container.0 with ic2:uranium_fuel_rod")
    game.advance(1)
    check(game, "DRY", "[lit=true]{ic2Fluid:1b,ic2Heat:4,ic2Output:0.0d,ic2HuOutput:0,ic2Coolant:10,ic2HotCoolant:0}")
    # Passive cooling alone must not turn on the Geiger loop or reactor indicator.
    game.batch("setblock 8 195 8 air", f"item replace block {CENTER} container.1 with ic2:reactor_heat_vent")
    game.advance(20)
    check(game, "PASSIVE", "[lit=false]{ic2Heat:0,ic2Output:0.0d,ic2HuOutput:160,ic2Coolant:2,ic2HotCoolant:8}")
    game.batch("setblock 8 195 8 redstone_block")
    game.advance(20)
    check(game, "EMPTY", "[lit=true]{ic2Heat:3,ic2Output:0.0d,ic2HuOutput:40,ic2Coolant:0,ic2HotCoolant:10}")
    # An adjacent full vessel with one common wall prevents both cores from accepting fluids.
    game.batch("fill 10 190 6 14 194 10 ic2:reactor_vessel outline",
               "setblock 12 192 8 ic2:nuclear_reactor",
               *("setblock " + str(int(p.split()[0])+4) + " " + p.split(" ",1)[1] + " ic2:reactor_chamber"
                 for p in CHAMBERS), "setblock 8 195 8 air")
    game.advance(20)
    check(game, "CONFLICT", "{ic2Fluid:0b,ic2HotCoolant:10}", "if block 12 192 8 ic2:nuclear_reactor{ic2Fluid:0b}")
    game.batch("fill 11 190 6 14 194 10 air")
    game.advance(20)
    check(game, "RECONNECTED", "{ic2Fluid:1b,ic2Coolant:0,ic2HotCoolant:10}")
    game.batch("fill 6 190 6 10 194 10 air", "kill " + FIELD)
    print("PASS reactor vessel, no EU, active indicator, 160+40 HU, 10 mB conserved, overlapping wall and reconnection",flush=True)


def radiation(game):
    # Two motionless targets inside the 7-block cube and a control outside it.
    game.batch(f"setblock {CENTER} {CORE}{{ic2Heat:6999}}",
               *('summon minecraft:cow ' + x + ' 192 8.5 {NoGravity:1b,NoAI:1b,Tags:["core_' + tag + '"]}'
                 for x,tag in [("6.5","bare"),("10.5","suit"),("13.5","far")]),
               *("item replace entity @e[tag=core_suit,limit=1] armor." + slot + " with ic2:" + item
                 for slot,item in [("head","hazmat_helmet"),("chest","hazmat_chestplate"),
                                   ("legs","hazmat_leggings"),("feet","rubber_boots")]))
    # Forge 1.12.2 IC2DamageSource.radiation bypasses armour for both the heat pulse
    # and an existing effect. The HHHH row of armor.tsv records the unreduced hit.
    # Keep all three controls alive through 20 pulses of at most 3 damage.
    for tag in ("bare","suit","far"):
        entity=f"@e[tag=core_{tag},limit=1]"
        game.batch(f"attribute {entity} minecraft:max_health base set 100",
                   f"data merge entity {entity} {{Health:100.0f}}")
    suit=" ".join("if items entity @e[tag=core_suit,limit=1] armor."+slot+" ic2:"+item
                  for slot,item in [("head","hazmat_helmet"),("chest","hazmat_chestplate"),
                                    ("legs","hazmat_leggings"),("feet","rubber_boots")])
    game.sprint(240)
    require(game,"IC2_CORE_BELOW",
            "execute if entity @e[tag=core_bare,nbt={Health:100.0f}] if entity @e[tag=core_suit,nbt={Health:100.0f}]"
            " if entity @e[tag=core_far,nbt={Health:100.0f}] "+suit+" run say IC2_CORE_BELOW")
    game.batch(f"data merge block {CENTER} {{ic2Heat:7000}}")
    game.sprint(400)
    require(game,"IC2_CORE_EXPOSED",
            *("data get entity @e[tag=core_"+tag+",limit=1] Health" for tag in ("bare","suit","far")),
            "execute if entity @e[tag=core_bare] if entity @e[tag=core_suit]"
            " unless entity @e[tag=core_bare,nbt={Health:100.0f}] unless entity @e[tag=core_suit,nbt={Health:100.0f}]"
            " if entity @e[tag=core_far,nbt={Health:100.0f}] "+suit+" run say IC2_CORE_EXPOSED")
    game.batch("kill @e[tag=core_bare]", "kill @e[tag=core_suit]", "kill @e[tag=core_far]", f"setblock {CENTER} air")
    game.sprint(24)
    game.batch("kill " + FIELD)
    print("PASS reactor radiation at 6999/7000 heat, bare and suited targets hit, distant target untouched",flush=True)


def meltdown(game):
    # Enclose the test. No core, chamber, fuel or upgrade is allowed back in the world on meltdown.
    game.batch("fill 5 189 5 11 195 11 bedrock outline",
               f"setblock {CENTER} {CORE}{{ic2Heat:11499}}",
               *("setblock " + p + " ic2:reactor_chamber" for p in CHAMBERS),
               f"item replace block {CENTER} container.0 with ic2:plating",
               f"item replace block {CENTER} container.1 with ic2:containment_plating",
               f"item replace block {CENTER} container.8 with ic2:quad_mox_fuel_rod",
               "setblock 8 194 8 glass")
    game.advance(1)
    check(game,"PLATES","[lit=true]{ic2MaxHeat:11500,ic2Heat:11499,ic2Enabled:0b}",
          "unless entity " + FIELD)
    game.batch("data merge block 8 192 8 {ic2Heat:11500}", "setblock 8 194 8 glass")
    game.advance(20)
    require(game,"IC2_CORE_MELT","data get block " + CENTER, "data get entity @e[type=item,limit=1]",
            "execute if block 8 192 8 air if block 8 194 8 air if block 8 195 8 bedrock"
            + "".join(" if block " + p + " air" for p in CHAMBERS)
            + " unless entity " + FIELD + " run say IC2_CORE_MELT")
    game.advance(22)
    require(game,"IC2_CORE_RECHECK","execute unless entity " + FIELD + " run say IC2_CORE_RECHECK")
    game.batch("fill 5 189 5 11 195 11 air")
    print("PASS reactor 11499/11500, six chambers, glass broken, no loose fuel, plating, chamber or core drops",flush=True)


def stack(slot, code):
    # Slot indices on disk have a fixed stride of 9 even in a 3-column reactor.
    name, _, damage = code.partition("@")
    wear = ',components:{"minecraft:damage":' + damage + '}' if damage and damage != "0" else ""
    return '{Slot:' + str(slot) + 'b,id:"ic2:' + name + '",count:1' + wear + '}'


def place(row, y):
    parts = row["parts"].split(",")
    inv = ",".join(stack(k//3*9+k%3, code) for k,code in enumerate(parts) if code != "-")
    yield f"setblock 8 {y} 8 {CORE}" + "{ic2Heat:" + row["start"] + ",ic2Coolant:5000,Items:[" + inv + "]}"
    if row["fluid"] == "true":
        yield f"fill 6 {y-2} 6 10 {y+2} 10 ic2:reactor_vessel outline"
        for pos in CHAMBERS:
            x, base, z = pos.split()
            yield f"setblock {x} {int(base)-192+y} {z} ic2:reactor_chamber"
        yield f"setblock 8 {y+2} 8 ic2:reactor_redstone_port"
        yield f"setblock 8 {y+3} 8 redstone_block"
    else:
        yield f"setblock 7 {y} 8 redstone_block"


def expected(row, y):
    import struct
    def single(n):
        return struct.unpack("f", struct.pack("f", n))[0]
    fluid = row["fluid"] == "true"
    rate = 0.0 if fluid else single(5 * single(float(row["output"])))
    hot = 2 * int(row["sumEmitted"]) if fluid else 0
    hu = 40 * int(row["emitted"]) if fluid else 0
    fields = (f'ic2Heat:{row["heat"]},ic2MaxHeat:{row["max"]},ic2Enabled:1b,ic2Fluid:{int(fluid)}b,'
              f'ic2Phase:1,ic2Output:{rate}d,ic2HuOutput:{hu},ic2Coolant:{5000-hot},ic2HotCoolant:{hot}')
    center = f"8 {y} 8"
    items, empty = [], []
    for k, code in enumerate(row["result"].split(",")):
        slot = k//3*9+k%3
        if code == "-" and k == 1 and row["case"].startswith("threshold"):
            code = "tritium_fuel_rod@0"
        if code == "-":
            empty.append(f" unless items block {center} container.{slot} *")
        else:
            items.append(stack(slot,code))
    if items:
        fields += ",Items:[" + ",".join(items) + "]"
    key = "IC2_CHAMBER_" + row["case"] + "_" + row["cycle"]
    test = f"execute if block {center} {CORE}" + "{" + fields + "}" + "".join(empty) + " run say " + key
    return key, test


def samples(game):
    import csv
    from pathlib import Path
    with Path(__file__).with_name("legacy").joinpath("chambers.tsv").open() as source:
        rows=list(csv.DictReader(source,delimiter="\t"))
    first = [r for r in rows if r["cycle"] == "1"]
    ends = [r for r in rows if r["cycle"] == "3" and r["case"] in
            {"uranium","dual_uranium","quad_uranium","mox","dual_mox","quad_mox"}]
    if len(first) != 47 or len(ends) != 6:
        raise RuntimeError("Missing chamber observations")
    # Up to eight independent 5x5x5 structures in a disposable forceloaded chunk.
    for cases, ticks in ((first,1),(ends,41)):
        for start in range(0,len(cases),8):
            batch=[(r,160+8*i) for i,r in enumerate(cases[start:start+8])]
            game.batch(*(cmd for r,y in batch for cmd in place(r,y)))
            game.advance(ticks)
            checks=[expected(r,y) for r,y in batch]
            result=game.batch(*(test for _,test in checks))
            for (marker,cmd),(r,y) in zip(checks,batch):
                if "[Server] " + marker not in result:
                    state=game.batch(f"data get block 8 {y} 8")
                    raise RuntimeError(f"{marker} at {y}\n{cmd}\n{state}\n{result}")
            game.batch("fill 6 157 6 10 220 10 air","kill @e[type=item,x=4,y=155,z=4,dx=8,dy=67,dz=8]")
    print("PASS 47 reactor layouts and 6 final fuel cycles in the world, including the tritium retention correction",flush=True)


def verify(game):
    samples(game)
    vessel(game)
    radiation(game)
    meltdown(game)
