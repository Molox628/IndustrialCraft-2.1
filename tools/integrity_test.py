"""Resource accounting on a real server, independent of frame rate and merged item entities."""
from equipment_test import require


def before_restart(game):
    game.batch(
        'setblock 4 221 4 ic2:mass_fabricator{eu:1000000,consumedScrap:999488,scrap:600,'
        'Items:[{Slot:1b,id:"ic2:matter",count:64}]}',
        'setblock 8 221 4 ic2:mass_fabricator{eu:1000000,consumedScrap:1000000,scrap:88,'
        'Items:[{Slot:0b,id:"ic2:scrap_box",count:2},{Slot:1b,id:"ic2:matter",count:64}]}',
    )


def still_blocked(game):
    for x in (4, 8):
        require(game, f"IC2_BLOCKED_{x}", f"data get block {x} 221 4",
                f'execute if block {x} 221 4 ic2:mass_fabricator'+
                '{eu:1000000,consumedScrap:1000000,scrap:88,Items:[{Slot:1b,id:"ic2:matter",count:64}]}'
                f' run say IC2_BLOCKED_{x}')


def resume(game):
    still_blocked(game)
    game.batch("setblock 4 222 4 redstone_block",
               "item replace block 4 221 4 container.1 with ic2:matter 63",
               "setblock 8 220 4 hopper[facing=down]")
    game.sprint(18)
    require(game, "IC2_UU_PAUSED", "data get block 4 221 4",
            'execute if block 4 221 4 ic2:mass_fabricator{eu:1000000,consumedScrap:1000000,scrap:88,'
            'Items:[{Slot:1b,id:"ic2:matter",count:63}]} run say IC2_UU_PAUSED')
    game.batch("setblock 4 222 4 air")
    game.sprint(560)
    require(game, "IC2_EXACTLY_ONCE", "data get block 4 221 4", "data get block 8 221 4",
            "data get block 8 220 4",
            'execute if block 4 221 4 ic2:mass_fabricator{eu:0,consumedScrap:0,scrap:88,'
            'Items:[{Slot:1b,id:"ic2:matter",count:64}]}'
            ' if block 8 221 4 ic2:mass_fabricator{eu:0,consumedScrap:0,scrap:88,'
            'Items:[{Slot:0b,id:"ic2:scrap_box",count:2}]} unless items block 8 221 4 container.1 *'
            ' if block 8 220 4 hopper{Items:[{Slot:0b,id:"ic2:matter",count:64},{Slot:1b,id:"ic2:matter",count:1}]}'
            ' unless items block 8 220 4 container.2 * run say IC2_EXACTLY_ONCE')
    print("PASS paid UU after restart, blocked output, signal pause, hopper and no repeated charge", flush=True)


CENTER = "8 233 8"
NEIGHBORS = ("7 233 8", "9 233 8", "8 232 8", "8 234 8", "8 233 7", "8 233 9")
AREA = "@e[type=item,x=1,y=228,z=1,dx=14,dy=12,dz=14]"


def drops(game, name, item, number):
    # Count stack sizes. Item entities can merge between the drop and the assertion.
    items = AREA[:-1] + ',nbt={Item:{id:"ic2:' + item + '"}}]'
    require(game, "IC2_DROPS_" + name, "scoreboard players set total ic2_items 0",
            f"execute as {items} store result score @s ic2_items run data get entity @s Item.count",
            f"execute as {items} run scoreboard players operation total ic2_items += @s ic2_items",
            "scoreboard players get total ic2_items",
            f"execute if score total ic2_items matches {number} run say IC2_DROPS_{name}")


def verify(game):
    for x, face, dy in ((4,"up",1), (10,"down",-1)):
        game.batch(f"setblock {x} 249 7 ic2:batbox[facing={face}]"+'{ic2Energy:320}',
                   f"setblock {x} 248 7 ic2:macerator", f"setblock {x} 250 7 ic2:macerator")
        game.sprint(18)
        require(game, f"IC2_VERTICAL_{face}",f"data get block {x} 249 7",
                f"execute if block {x} 249 7 ic2:batbox"+"{ic2Energy:0}"
                f" if block {x} {249+dy} 7 ic2:macerator"+"{ic2Energy:320}"
                f" if block {x} {249-dy} 7 ic2:macerator"+"{ic2Energy:0}"
                f" run say IC2_VERTICAL_{face}")
    print("PASS BatBox isolated up and down outputs, 320 EU each",flush=True)
    game.batch("setblock 2 249 11 ic2:batbox",
               "item replace block 2 249 11 container.1 with ic2:energium_dust 3",
               "setblock 5 249 11 ic2:macerator",
               "item replace block 5 249 11 container.3 with minecraft:redstone",
               "setblock 8 249 11 ic2:batbox{ic2Energy:40000}",
               "item replace block 8 249 11 container.1 with ic2:single_use_battery 2",
               "setblock 11 249 11 ic2:batbox{ic2Energy:100}",
               "item replace block 11 249 11 container.0 with ic2:re_battery[minecraft:custom_data={ic2Charge:9900}]",
               "setblock 11 248 11 minecraft:hopper[facing=down]",
               "setblock 14 249 11 ic2:batbox",
               "item replace block 14 249 11 container.1 with ic2:re_battery[minecraft:custom_data={ic2Charge:100}]",
               "setblock 14 248 11 minecraft:hopper[facing=down]")
    game.sprint(24)
    require(game,"IC2_DISPOSABLES",*(f"data get block {x} 249 11" for x in [2,5,8]),
            'execute if block 2 249 11 ic2:batbox{ic2Energy:40000} unless items block 2 249 11 container.1 *'
            ' if block 5 249 11 ic2:macerator{ic2Energy:800} unless items block 5 249 11 container.3 *'
            ' if block 8 249 11 ic2:batbox{ic2Energy:40000,Items:[{Slot:1b,id:"ic2:single_use_battery",count:2}]}'
            ' run say IC2_DISPOSABLES')
    require(game,"IC2_COMPLETED_CELLS",*(f"data get block {x} {y} 11" for x in [11,14] for y in [249,248]),
            'execute if block 11 249 11 ic2:batbox{ic2Energy:0} unless items block 11 249 11 container.0 *'
            ' if items block 11 248 11 container.0 ic2:re_battery[minecraft:custom_data~{ic2Charge:10000}]'
            ' if block 14 249 11 ic2:batbox{ic2Energy:100} unless items block 14 249 11 container.1 *'
            ' if items block 14 248 11 container.0 ic2:re_battery run say IC2_COMPLETED_CELLS')
    game.batch("fill 2 248 11 14 249 11 air")
    print("PASS one-use sources, no debit at capacity, both completed RE batteries extracted once",flush=True)
    game.batch("scoreboard objectives add ic2_items dummy", "fill 2 229 2 14 229 14 stone",
               "setblock 7 233 8 ic2:reactor_chamber", "setblock 8 233 8 ic2:reactor_chamber",
               "setblock 9 233 8 ic2:reactor_chamber", "setblock 9 233 8 gold_block",
               *(f"setblock 7 233 7 {b}" for b in ("stone", "air") * 3))
    game.sprint(6)
    require(game, "IC2_REPLACEMENT", "execute if block 9 233 8 gold_block if block 7 233 8 air"
            " if block 8 233 8 air run say IC2_REPLACEMENT")
    drops(game, "UNSUPPORTED", "reactor_chamber", 2)
    game.batch("kill " + AREA, "setblock " + CENTER + " ic2:nuclear_reactor",
               *("setblock " + p + " ic2:reactor_chamber" for p in NEIGHBORS),
               "item replace block 8 233 8 container.0 with ic2:uranium_fuel_rod",
               "item replace block 8 233 8 container.1 with ic2:heat_vent")
    game.sprint(4)
    drops(game, "ATTACHED", "reactor_chamber", 0)
    game.batch("setblock 7 233 8 air destroy")
    game.sprint(3)
    drops(game, "SINGLE", "reactor_chamber", 1)
    drops(game, "FUEL_STAYS", "uranium_fuel_rod", 0)
    require(game, "IC2_CORE_INTACT", "data get block 8 233 8",
            "execute if items block 8 233 8 container.0 ic2:uranium_fuel_rod"
            " if items block 8 233 8 container.1 ic2:heat_vent run say IC2_CORE_INTACT")
    game.batch("kill " + AREA, "setblock 7 233 8 ic2:reactor_chamber",
               "setblock 8 233 8 air destroy", "setblock 8 233 8 air destroy")
    game.sprint(6)
    drops(game, "SIX", "reactor_chamber", 6)
    drops(game, "FUEL_ONCE", "uranium_fuel_rod", 1)
    drops(game, "VENT_ONCE", "heat_vent", 1)
    game.batch("kill " + AREA, "setblock 8 233 8 ic2:nuclear_reactor","setblock 7 233 8 ic2:reactor_chamber",
               "item replace block 8 233 8 container.3 with ic2:heat_vent",
               "item replace block 8 233 8 container.9 with ic2:uranium_fuel_rod")
    game.sprint(22)
    game.batch("setblock 7 233 8 air destroy")
    game.sprint(42)
    drops(game, "SHRINK", "heat_vent", 1)
    drops(game, "UNCHANGED", "uranium_fuel_rod", 0)
    require(game,"IC2_SHRINK","data get block 8 233 8",
            "execute unless items block 8 233 8 container.3 * if items block 8 233 8 container.9 ic2:uranium_fuel_rod run say IC2_SHRINK")
    game.batch("fill 2 229 2 14 236 14 air","kill "+AREA,"scoreboard objectives remove ic2_items")
    game.batch("fill 6 231 6 10 235 10 ic2:reactor_vessel outline",
               'setblock 8 233 8 ic2:nuclear_reactor{ic2Coolant:500,ic2HotCoolant:1000}',
               *("setblock " + p + " ic2:reactor_chamber" for p in NEIGHBORS))
    game.sprint(24)
    # The command's container.N slot range ends at 53. Use the saved inventory to seed the four extra ports.
    game.batch('data merge block 8 233 8 {Items:[{Slot:54b,id:"ic2:coolant_cell",count:1},'
               '{Slot:55b,id:"ic2:fluid_cell",count:1}]}')
    game.sprint(46)
    require(game, "IC2_REACTOR_CELLS","data get block 8 233 8",
            'execute if block 8 233 8 ic2:nuclear_reactor{ic2Fluid:1b,ic2Coolant:1500,ic2HotCoolant:0,'
            'Items:[{Slot:56b,id:"ic2:fluid_cell",count:1},{Slot:57b,id:"ic2:hot_coolant_cell",count:1}]}'
            ' unless data block 8 233 8 Items[{Slot:54b}] unless data block 8 233 8 Items[{Slot:55b}] run say IC2_REACTOR_CELLS')
    # Different liquids cannot share a tank. An occupied return slot also blocks the whole transfer.
    game.batch('data merge block 8 233 8 {Items:[{Slot:54b,id:"minecraft:water_bucket",count:1},'
               '{Slot:56b,id:"ic2:fluid_cell",count:1}]}')
    game.sprint(23)
    require(game,"IC2_REACTOR_NO_MIX","data get block 8 233 8",
            'execute if block 8 233 8 ic2:nuclear_reactor{ic2Coolant:1500,ic2WaterInlet:0b,'
            'Items:[{Slot:54b,id:"minecraft:water_bucket",count:1},{Slot:56b,id:"ic2:fluid_cell",count:1}]}'
            ' run say IC2_REACTOR_NO_MIX')
    game.batch('data merge block 8 233 8 {ic2Coolant:0,ic2Heat:5}')
    game.sprint(23)
    require(game,"IC2_REACTOR_BLOCKED","data get block 8 233 8",
            'execute if block 8 233 8 ic2:nuclear_reactor{ic2Coolant:0,ic2Heat:5,'
            'Items:[{Slot:54b,id:"minecraft:water_bucket",count:1},{Slot:56b,id:"ic2:fluid_cell",count:1}]}'
            ' run say IC2_REACTOR_BLOCKED')
    game.batch('data merge block 8 233 8 {Items:[{Slot:0b,id:"ic2:reactor_heat_vent",count:1},'
               '{Slot:54b,id:"minecraft:water_bucket",count:1},{Slot:55b,id:"minecraft:bucket",count:1}]}')
    game.sprint(44)
    require(game,"IC2_REACTOR_WATER","data get block 8 233 8",
            'execute if block 8 233 8 ic2:nuclear_reactor{ic2Coolant:800,ic2HotCoolant:200,ic2Heat:0,'
            'ic2WaterInlet:1b,ic2HotWaterOutlet:1b,Items:[{Slot:55b,id:"minecraft:bucket",count:1},'
            '{Slot:56b,id:"minecraft:bucket",count:1}]} unless data block 8 233 8 Items[{Slot:54b}]'
            ' unless data block 8 233 8 Items[{Slot:57b}] run say IC2_REACTOR_WATER')
    # A second read of the saved inventory and both fluid flags, followed by four more heat passes.
    game.batch('data merge block 8 233 8 {ic2Heat:20}')
    game.sprint(125)
    require(game,"IC2_REACTOR_BOILED","data get block 8 233 8",
            'execute if block 8 233 8 ic2:nuclear_reactor{ic2Coolant:0,ic2HotCoolant:0,ic2Heat:0,'
            'ic2WaterInlet:0b,ic2HotWaterOutlet:0b,Items:[{Slot:57b,id:"ic2:hot_water_bucket",count:1},'
            '{Slot:56b,id:"minecraft:bucket",count:1}]} unless data block 8 233 8 Items[{Slot:54b}]'
            ' unless data block 8 233 8 Items[{Slot:55b}] run say IC2_REACTOR_BOILED')
    print("PASS reactor water 1000 -> 800+200 -> 1000 mB hot water, one bucket returned, occupied outlet",flush=True)
    game.batch("fill 6 231 6 10 235 10 air","kill "+AREA)
    print("PASS reactor grid shrink keeps coordinates, once-only ejection and 4 coolant slots",flush=True)
    print("PASS reactor chamber drops 2/1/6, replacement block intact, fuel and vent accounted once", flush=True)
