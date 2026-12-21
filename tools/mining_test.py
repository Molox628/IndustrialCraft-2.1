"""Mining checks for the local test chunk. Call with the same frozen server console as equipment_test."""
from equipment_test import require


def verify(game):
    game.batch(
        "setblock 2 119 2 minecraft:stone",
        "setblock 2 120 2 ic2:miner{ic2Energy:1000}",
        "item replace block 2 120 2 container.0 with ic2:diamond_drill[minecraft:custom_data={ic2Charge:30000}]",
        "item replace block 2 120 2 container.1 with ic2:mining_pipe",
        "item replace block 2 120 2 container.3 with ic2:re_battery[minecraft:custom_data={ic2Charge:2000}]",
        # Index 544 is the centre of the first 33-by-33 OD layer. One charge permits one extraction.
        "setblock 7 119 2 minecraft:diamond_ore",
        "setblock 7 120 3 minecraft:chest",
        'setblock 7 120 2 ic2:advanced_miner{ic2Energy:512,ic2Scanner:"OD",ic2Cursor:544,ic2Mode:1}',
        "item replace block 7 120 2 container.2 with ic2:scanner[minecraft:custom_data={ic2Charge:100000}]",
        "item replace block 7 120 2 container.9 with minecraft:diamond",
        # StackUtil.checkItemEquality compares identifying components, ignoring charge and wear.
        "setblock 3 119 3 diamond_ore",
        "setblock 4 119 3 iron_ore",
        "setblock 3 120 2 chest",
        'setblock 3 120 3 ic2:advanced_miner{ic2Energy:512,ic2Scanner:"OD",ic2Cursor:544,ic2Mode:1}',
        "item replace block 3 120 3 container.2 with ic2:scanner[custom_data={ic2Charge:100000}]",
        "item replace block 3 120 3 container.9 with diamond[custom_data={marker:7}]",
        "item replace block 3 120 3 container.10 with raw_iron[custom_data={ic2Charge:87,damage:2}]",
        "fill 11 118 1 13 119 3 minecraft:glass",
        "setblock 12 119 2 minecraft:water",
        "setblock 12 120 2 ic2:pump[facing=down]",
        "item replace block 12 120 2 container.0 with ic2:fluid_cell",
        "item replace block 12 120 2 container.3 with ic2:re_battery[minecraft:custom_data={ic2Charge:500}]",
    )
    game.sprint(60)
    require(game, "IC2_MINING_FILTER_COMPONENTS", "data get block 3 120 3", "data get block 3 120 2",
            "execute if block 3 119 3 diamond_ore if block 4 119 3 air"
            " if block 3 120 3 ic2:advanced_miner{ic2Cursor:546,ic2Energy:0}"
            " if items block 3 120 3 container.2 ic2:scanner[custom_data~{ic2Charge:99872}]"
            " if items block 3 120 3 container.9 diamond[custom_data~{marker:7}]"
            " if items block 3 120 2 container.0 raw_iron run say IC2_MINING_FILTER_COMPONENTS")
    # 50 × 20 EU for drilling, 2 EU for lifting one level and 80 EU for the drill itself.
    require(game, "IC2_DRILL_OK", "data get block 2 120 2",
            "execute if block 2 119 2 ic2:mining_pipe[tip=true]"
            " if block 2 120 2 ic2:miner{ic2Energy:1000}"
            " unless items block 2 120 2 container.1 *"
            " if items block 2 120 2 container.3 ic2:re_battery[minecraft:custom_data~{ic2Charge:918}]"
            " if items block 2 120 2 container.9 minecraft:cobblestone run say IC2_DRILL_OK")
    require(game, "IC2_ADVANCED_MINER_OK", "data get block 7 120 2",
            "execute if block 7 119 2 minecraft:air"
            " if block 7 120 2 ic2:advanced_miner{ic2Energy:0,ic2Cursor:545}"
            " if items block 7 120 2 container.2 ic2:scanner[minecraft:custom_data~{ic2Charge:99936}]"
            " if items block 7 120 2 container.9 minecraft:diamond"
            " if items block 7 120 3 container.0 minecraft:diamond"
            " unless items block 7 120 2 container.24 * run say IC2_ADVANCED_MINER_OK")
    require(game, "IC2_PUMP_OK", "data get block 12 120 2",
            "execute if block 12 119 2 minecraft:air"
            " if block 12 120 2 ic2:pump{ic2Energy:40,ic2Amount:0}"
            " unless items block 12 120 2 container.0 *"
            " if items block 12 120 2 container.1 ic2:water_cell"
            " if items block 12 120 2 container.3 ic2:re_battery[minecraft:custom_data~{ic2Charge:440}]"
            " run say IC2_PUMP_OK")
    game.batch("item replace block 2 120 2 container.0 with minecraft:air")
    game.sprint(25)
    require(game, "IC2_WITHDRAW_OK", "data get block 2 120 2",
            "execute if block 2 119 2 minecraft:air if block 2 120 2 ic2:miner{ic2Energy:1000}"
            " if items block 2 120 2 container.3 ic2:re_battery[minecraft:custom_data~{ic2Charge:858}]"
            " if items block 2 120 2 container.10 ic2:mining_pipe run say IC2_WITHDRAW_OK")
    game.batch("fill 1 118 1 14 120 3 minecraft:air")
    print("PASS drill, pipe return, advanced whitelist, pump, cell filling and EU costs", flush=True)
    check_upgrades(game)
    check_mining_materials(game)
    check_lateral_pump(game)
    check_portable_tanks(game)
    check_fluid_paths(game)


def check_upgrades(game):
    game.batch(
        # A lateral cut crosses a single block of air before reaching the ore.
        "setblock 2 119 8 ic2:mining_pipe[tip=true]",
        "setblock 4 119 8 minecraft:diamond_ore",
        "setblock 2 120 8 ic2:miner{ic2Energy:1000}",
        "setblock 2 120 9 minecraft:chest",
        "item replace block 2 120 8 container.0 with ic2:diamond_drill[minecraft:custom_data={ic2Charge:30000}]",
        "item replace block 2 120 8 container.2 with ic2:scanner[minecraft:custom_data={ic2Charge:100000}]",
        "item replace block 2 120 8 container.3 with ic2:re_battery[minecraft:custom_data={ic2Charge:3000}]",
        "item replace block 2 120 8 container.4 with ic2:ejector_upgrade",
        "setblock 7 119 8 minecraft:diamond_ore",
        "setblock 7 120 9 minecraft:chest",
        'setblock 7 120 8 ic2:advanced_miner{ic2Energy:512,ic2Scanner:"OD",ic2Cursor:544,ic2Mode:3}',
        "item replace block 7 120 8 container.2 with ic2:scanner[minecraft:custom_data={ic2Charge:100000}]",
        "item replace block 7 120 8 container.4 with ic2:redstone_inverter_upgrade",
        "item replace block 7 120 8 container.9 with minecraft:diamond_ore",
        "fill 11 118 7 13 119 9 minecraft:glass",
        "setblock 12 119 8 minecraft:water",
        "setblock 12 120 8 ic2:pump[facing=down]",
        "setblock 12 120 9 ic2:iron_tank",
        "item replace block 12 120 8 container.3 with ic2:re_battery[minecraft:custom_data={ic2Charge:500}]",
        "item replace block 12 120 8 container.4 with ic2:overclocker_upgrade",
        "item replace block 12 120 8 container.5 with ic2:fluid_ejector_upgrade",
        # The previous port stored overflow drops in slots 24..35. They must be returned exactly once.
        "setblock 7 120 13 minecraft:chest",
        'setblock 7 120 12 ic2:advanced_miner{Items:[{Slot:24b,id:"minecraft:diamond",count:7}]}',
    )
    game.sprint(15)
    require(game, "IC2_MINING_WAIT", "data get block 2 120 8", "data get block 7 120 8",
            "execute if block 2 120 8 ic2:miner{ic2Job:\"AIR\",ic2LastX:0}"
            " if block 7 120 8 ic2:advanced_miner{ic2Cursor:544,ic2Energy:512}"
            " if block 7 119 8 minecraft:diamond_ore run say IC2_MINING_WAIT")
    game.batch("setblock 8 120 8 minecraft:redstone_block")
    game.sprint(75)
    require(game, "IC2_MINING_ORE", "data get block 2 120 8", "data get block 2 120 9",
            "execute if block 4 119 8 air if items block 2 120 9 container.0 minecraft:diamond"
            " if items block 2 120 8 container.0 ic2:diamond_drill"
            " if items block 2 120 8 container.2 ic2:scanner"
            " if items block 2 120 8 container.3 ic2:re_battery[minecraft:custom_data~{ic2Charge:1808}]"
            " run say IC2_MINING_ORE")
    require(game, "IC2_MINING_SILK", "data get block 7 120 8", "data get block 7 120 9", "data get block 7 120 13",
            "execute if block 7 119 8 air if items block 7 120 9 container.0 minecraft:diamond_ore"
            " unless items block 7 120 12 container.24 *"
            ' if block 7 120 13 minecraft:chest{Items:[{Slot:0b,id:"minecraft:diamond",count:7}]}'
            " run say IC2_MINING_SILK")
    require(game, "IC2_MINING_TRANSFER", "data get block 12 120 8", "data get block 12 120 9",
            "execute if block 12 119 8 air if block 12 120 8 ic2:pump{ic2Energy:48,ic2Amount:0,ic2PumpDuration:14}"
            ' if block 12 120 9 ic2:iron_tank{ic2FluidId:"minecraft:water",ic2Amount:1000}'
            " if items block 12 120 8 container.3 ic2:re_battery[minecraft:custom_data~{ic2Charge:424}]"
            " run say IC2_MINING_TRANSFER")
    game.batch("fill 1 118 7 14 120 13 air", "kill @e[type=item,x=0,y=117,z=0,dx=15,dy=5,dz=15]")
    print("PASS lateral path, item ejection, Silk Touch, inverter, legacy overflow and overclocked pump", flush=True)


def check_mining_materials(game):
    for x, block, drill in [(2, "chest", "diamond_drill"), (5, "obsidian", "drill"), (8, "obsidian", "diamond_drill")]:
        game.batch(
            f"setblock {x} 119 9 {block}",
            f"setblock {x} 120 9 ic2:miner{{ic2Energy:1000}}",
            f"item replace block {x} 120 9 container.0 with ic2:{drill}[custom_data={{ic2Charge:30000}}]",
            f"item replace block {x} 120 9 container.1 with ic2:mining_pipe",
            f"item replace block {x} 120 9 container.3 with ic2:re_battery[custom_data={{ic2Charge:500}}]",
        )
    game.batch(
        "item replace block 2 119 9 container.0 with diamond 4",
        "setblock 11 119 9 ic2:mining_pipe[tip=true]",
        "setblock 12 119 9 chest",
        "item replace block 12 119 9 container.0 with diamond 5",
        "setblock 13 119 9 bedrock",
        "setblock 14 119 9 diamond_ore",
        "setblock 11 120 10 chest",
        'setblock 11 120 9 ic2:advanced_miner{ic2Energy:512,ic2Scanner:"OD",ic2Cursor:544}',
        "item replace block 11 120 9 container.2 with ic2:scanner[custom_data={ic2Charge:100000}]",
    )
    game.sprint(60)
    require(game, "IC2_MINING_MATERIALS", "data get block 2 120 9", "data get block 5 120 9", "data get block 8 120 9",
            'execute if block 2 119 9 chest{Items:[{Slot:0b,id:"minecraft:diamond",count:4}]}'
            ' if block 2 120 9 ic2:miner{ic2Energy:1000,ic2Job:"NONE"}'
            ' if block 5 119 9 obsidian if block 5 120 9 ic2:miner{ic2Energy:1000,ic2Job:"NONE"}'
            " if block 8 119 9 ic2:mining_pipe[tip=true] if items block 8 120 9 container.9 obsidian"
            " run say IC2_MINING_MATERIALS")
    require(game, "IC2_MINING_SKIP", "data get block 11 120 9", "data get block 11 120 10",
            "execute if block 11 119 9 ic2:mining_pipe[tip=true]"
            ' if block 12 119 9 chest{Items:[{Slot:0b,id:"minecraft:diamond",count:5}]}'
            " if block 13 119 9 bedrock if block 14 119 9 air"
            ' if block 11 120 10 chest{Items:[{Slot:0b,id:"minecraft:diamond",count:1}]}'
            " if block 11 120 9 ic2:advanced_miner{ic2Cursor:548,ic2Energy:0}"
            " if items block 11 120 9 container.2 ic2:scanner[custom_data~{ic2Charge:99744}] run say IC2_MINING_SKIP")
    game.batch("fill 1 119 9 14 120 10 air", "kill @e[type=item,x=0,y=117,z=0,dx=15,dy=5,dz=15]")
    print("PASS drill harvest tiers, protected chests, pipes and bedrock, four scanner debits and one extraction", flush=True)


def check_lateral_pump(game):
    # At each tip the first ore lies behind water, the second along a dry tunnel.
    # Separate the three OD ranges with bedrock and prevent flow around the source.
    for x, liquid, amount in [(3, "water", 7000), (8, "water", 7001), (13, "lava", 7000)]:
        game.batch(
            f"fill {x-1} 118 8 {x-1} 119 10 bedrock",
            f"setblock {x+2} 119 9 bedrock",
            f"setblock {x-2} 119 9 diamond_ore",
            f"setblock {x+1} 119 9 gold_ore",
            f"setblock {x} 119 9 ic2:mining_pipe[tip=true]",
            f"setblock {x-1} 119 9 water",
            f"setblock {x} 120 9 ic2:miner{{ic2Energy:1000}}",
            f"item replace block {x} 120 9 container.0 with ic2:diamond_drill[custom_data={{ic2Charge:30000}}]",
            f"item replace block {x} 120 9 container.2 with ic2:scanner[custom_data={{ic2Charge:100000}}]",
            f"item replace block {x} 120 9 container.3 with ic2:re_battery[custom_data={{ic2Charge:5000}}]",
            f'setblock {x} 120 10 ic2:pump{{ic2Energy:40,ic2Fluid:"minecraft:{liquid}",ic2Amount:{amount}}}',
        )
    game.advance(10)
    require(game, "IC2_MINING_PUMP_SPACE", "data get block 3 120 10", "data get block 8 120 9",
            'execute if block 3 120 10 ic2:pump{ic2Job:"PUMP",ic2Amount:7000}'
            ' if block 8 120 9 ic2:miner{ic2Job:"DIAMOND"} if block 13 120 9 ic2:miner{ic2Job:"DIAMOND"}'
            " run say IC2_MINING_PUMP_SPACE")
    # Remove a pump mid-cycle. The new one has 999 mB free, so no source may be claimed.
    game.batch("setblock 3 120 10 air",
               'setblock 3 120 10 ic2:pump{ic2Energy:40,ic2Fluid:"minecraft:water",ic2Amount:7001}')
    game.sprint(65)
    for x, liquid, amount in [(3, "water", 7001), (8, "water", 7001), (13, "lava", 7000)]:
        require(game, "IC2_MINING_DRY", f"data get block {x} 120 9", f"data get block {x} 120 10",
                f"execute if block {x-2} 119 9 diamond_ore if block {x-1} 119 9 water if block {x+1} 119 9 air"
                f' if block {x} 120 10 ic2:pump{{ic2Fluid:"minecraft:{liquid}",ic2Amount:{amount}}}'
                f' if block {x} 120 9 ic2:miner{{Items:[{{Slot:9b,id:"minecraft:raw_gold",count:1}}]}}'
                f" unless items block {x} 120 9 container.10 * run say IC2_MINING_DRY")
    # At exactly one bucket of free space, repeat without touching any of the miners.
    game.batch("data merge block 3 120 10 {ic2Amount:7000}",
               'data merge block 13 120 10 {ic2Fluid:"minecraft:water"}')
    game.sprint(115)
    for x in (3, 13):
        require(game, "IC2_MINING_WET", f"data get block {x} 120 9", f"data get block {x} 120 10",
                f"execute if block {x-2} 119 9 air if block {x-1} 119 9 air"
                f' if block {x} 120 10 ic2:pump{{ic2Fluid:"minecraft:water",ic2Amount:8000}}'
                f' if block {x} 120 9 ic2:miner{{Items:[{{Slot:9b,id:"minecraft:raw_gold",count:1}},'
                '{Slot:10b,id:"minecraft:diamond",count:1}]}'
                f" unless items block {x} 120 9 container.11 * run say IC2_MINING_WET")
    game.batch("fill 1 118 8 15 120 10 air", "kill @e[type=item,x=0,y=117,z=0,dx=15,dy=5,dz=15]")
    print("PASS lateral route at 999/1000 mB, wrong fluid, pump replacement, one source and two ores", flush=True)


def check_portable_tanks(game):
    game.batch(
        # EmptyFullToOutput must keep a partial fill in place and move a full tank exactly once.
        'setblock 2 120 8 ic2:pump{ic2Fluid:"ic2:biogas",ic2Amount:512}',
        'item replace block 2 120 8 container.0 with ic2:jetpack[minecraft:custom_data={ic2Tank:300,marker:21}]',
        'setblock 5 120 8 ic2:pump{ic2Fluid:"ic2:construction_foam",ic2Amount:51}',
        'item replace block 5 120 8 container.0 with ic2:foam_sprayer[minecraft:custom_data={ic2Foam:79,ic2FoamRemainder:50,marker:22}]',
        'item replace block 5 120 8 container.1 with ic2:water_cell',
        'setblock 8 120 8 ic2:pump{ic2Fluid:"minecraft:water",ic2Amount:1000}',
        'item replace block 8 120 8 container.0 with ic2:jetpack',
        'setblock 11 120 8 ic2:pump{ic2Fluid:"ic2:construction_foam",ic2Amount:300}',
        'item replace block 11 120 8 container.0 with ic2:cf_pack[minecraft:custom_data={ic2Tank:79700,marker:23}]',
        'setblock 13 120 8 ic2:cropmatron',
        'item replace block 13 120 8 container.7 with ic2:weed_ex_cell',
        'item replace block 13 120 8 container.8 with ic2:water_cell',
    )
    game.sprint(2)
    require(game, "IC2_PORTABLE_TANK", "data get block 2 120 8", "data get block 5 120 8",
            "data get block 8 120 8", "data get block 11 120 8", "data get block 13 120 8",
            "execute if block 2 120 8 ic2:pump{ic2Amount:0}"
            " if items block 2 120 8 container.0 ic2:jetpack[minecraft:custom_data~{ic2Tank:812,marker:21}]"
            " unless items block 2 120 8 container.1 *"
            " if block 5 120 8 ic2:pump{ic2Amount:51}"
            " if items block 5 120 8 container.0 ic2:foam_sprayer[minecraft:custom_data~{ic2Foam:79,ic2FoamRemainder:50}]"
            " if block 8 120 8 ic2:pump{ic2Amount:1000}"
            " if items block 8 120 8 container.0 ic2:jetpack"
            " if block 11 120 8 ic2:pump{ic2Amount:0}"
            " unless items block 11 120 8 container.0 *"
            " if items block 11 120 8 container.1 ic2:cf_pack[minecraft:custom_data~{ic2Tank:80000,marker:23}]"
            " if block 13 120 8 ic2:cropmatron{water:0,weedEx:0}"
            " if items block 13 120 8 container.7 ic2:weed_ex_cell"
            " if items block 13 120 8 container.8 ic2:water_cell run say IC2_PORTABLE_TANK")
    game.batch("item replace block 5 120 8 container.1 with minecraft:air")
    game.sprint(2)
    require(game, "IC2_SPRAYER_FILLED", "data get block 5 120 8",
            "execute if block 5 120 8 ic2:pump{ic2Amount:1} unless items block 5 120 8 container.0 *"
            " if items block 5 120 8 container.1 ic2:foam_sprayer[minecraft:custom_data~{ic2Foam:80,ic2FoamRemainder:0,marker:22}]"
            " run say IC2_SPRAYER_FILLED")
    game.batch("fill 1 118 7 14 120 13 air", "kill @e[type=item,x=0,y=117,z=0,dx=15,dy=5,dz=15]")
    print("PASS pump partial and complete portable tanks, blocked return, type safety and components", flush=True)


def check_fluid_paths(game):
    # Isolate a vertical pool, a coupled miner and an ordinary flowing-water drill site.
    game.batch(
        "fill 1 116 1 14 121 4 minecraft:glass",
        "fill 3 118 2 3 120 2 water",
        "setblock 2 118 2 ic2:pump[facing=east]{ic2Energy:40}",
        "setblock 6 119 2 water",
        "setblock 6 120 2 ic2:miner{ic2Energy:1000}",
        "item replace block 6 120 2 container.0 with ic2:drill[minecraft:custom_data={ic2Charge:30000}]",
        "item replace block 6 120 2 container.1 with ic2:mining_pipe",
        "setblock 8 120 2 water",
        "setblock 7 120 2 ic2:pump[facing=east]{ic2Energy:40}",
        "item replace block 7 120 2 container.0 with ic2:fluid_cell",
        "setblock 12 119 2 water", "setblock 11 119 2 water[level=1]",
        "setblock 11 120 2 ic2:miner{ic2Energy:1000}",
        "item replace block 11 120 2 container.0 with ic2:diamond_drill[minecraft:custom_data={ic2Charge:30000}]",
        "item replace block 11 120 2 container.1 with ic2:mining_pipe",
        "item replace block 11 120 2 container.3 with ic2:re_battery[minecraft:custom_data={ic2Charge:2000}]",
        # Room for 300 mB is sufficient for a port, never for removing an entire block.
        'setblock 2 119 8 ic2:pump{ic2Fluid:"minecraft:water",ic2Amount:1000}',
        'setblock 2 120 8 ic2:pump[facing=down]{ic2Energy:40,ic2Fluid:"minecraft:water",ic2Amount:7700}',
        'setblock 5 119 8 ic2:pump{ic2Fluid:"minecraft:lava",ic2Amount:1000}',
        'setblock 5 120 8 ic2:pump[facing=down]{ic2Energy:40,ic2Fluid:"minecraft:water",ic2Amount:1}',
        "fill 7 118 7 12 119 9 glass", "setblock 8 119 8 oak_slab[waterlogged=true]",
        "setblock 8 120 8 ic2:pump[facing=down]{ic2Energy:40}",
        "setblock 11 119 8 water",
        'setblock 11 120 8 ic2:pump[facing=down]{ic2Energy:40,ic2Fluid:"minecraft:water",ic2Amount:7001}',
    )
    # Wait for a steady state. A second cycle takes one tick then stalls below its 20 EU reserve.
    game.sprint(25)
    require(game, "IC2_PUMP_TOP", "data get block 2 118 2",
            "execute if block 3 120 2 air if block 3 119 2 water if block 3 118 2 water"
            " if block 2 118 2 ic2:pump{ic2Energy:19,ic2Progress:1,ic2Amount:1000} run say IC2_PUMP_TOP")
    require(game, "IC2_PUMP_PARTIAL", "data get block 2 120 8", "data get block 2 119 8",
            "execute if block 2 119 8 ic2:pump{ic2Amount:700} if block 2 120 8 ic2:pump{ic2Amount:8000}"
            " if block 5 119 8 ic2:pump{ic2Amount:1000} if block 5 120 8 ic2:pump{ic2Amount:1,ic2Energy:40}"
            " if block 8 119 8 oak_slab[waterlogged=true] if block 8 120 8 ic2:pump{ic2Amount:0,ic2Energy:40}"
            " if block 11 119 8 water if block 11 120 8 ic2:pump{ic2Amount:7001,ic2Energy:40}"
            " run say IC2_PUMP_PARTIAL")
    game.sprint(39)
    require(game, "IC2_PUMP_LINK", "data get block 6 120 2", "data get block 7 120 2",
            "execute if block 6 119 2 ic2:mining_pipe[tip=true] if block 6 120 2 ic2:miner{ic2Energy:940}"
            " if items block 7 120 2 container.1 ic2:water_cell if block 8 120 2 water run say IC2_PUMP_LINK")
    require(game, "IC2_FLOW_DRILL", "data get block 11 120 2",
            "execute if block 11 119 2 ic2:mining_pipe[tip=true] if block 12 119 2 water"
            " if items block 11 120 2 container.3 ic2:re_battery[minecraft:custom_data~{ic2Charge:918}]"
            " run say IC2_FLOW_DRILL")
    game.batch("fill 1 116 1 14 121 9 air", "kill @e[type=item,x=0,y=115,z=0,dx=15,dy=7,dz=10]")
    print("PASS upper source, paired pump, flowing water, waterlogged blocks, partial pump drain and contamination", flush=True)


def configure_ores(home):
    """Only invoked for the disposable --only ores profile. Keep the normal suite on stock IC2.ini."""
    folder = home / "config"
    folder.mkdir(exist_ok=True)
    with (folder / "IC2.ini").open("x", encoding="utf-8") as cfg:
        cfg.write("[balance]\nminerDischargeTier = 2\n[misc]\nadditionalValuableOres = minecraft:stone@1, minecraft:log2@*, "
                  "#minecraft:planks, minecraft:clay_ball, minecraft:cobblestone@0, ic2:resource#bronze_block\n")


def check_configured_ores(game):
    for x, machine, battery in [(2, "miner", "advanced_re_battery"), (5, "miner", "energy_crystal"),
                                (8, "advanced_miner", "lapotron_crystal"), (11, "pump", "advanced_re_battery")]:
        game.batch(f"setblock {x} 120 8 ic2:{machine}",
                   f"item replace block {x} 120 8 container.3 with ic2:{battery}[custom_data={{ic2Charge:20}}]")
    game.sprint(3)
    require(game, "IC2_MINING_TIERS", "data get block 2 120 8", "data get block 8 120 8",
            "execute if block 2 120 8 ic2:miner{ic2Energy:20} if block 5 120 8 ic2:miner{ic2Energy:0}"
            " if block 8 120 8 ic2:advanced_miner{ic2Energy:20} if block 11 120 8 ic2:pump{ic2Energy:0}"
            " if items block 5 120 8 container.3 ic2:energy_crystal[custom_data~{ic2Charge:20}]"
            " if items block 11 120 8 container.3 ic2:advanced_re_battery[custom_data~{ic2Charge:20}]"
            " run say IC2_MINING_TIERS")
    game.batch("fill 1 120 8 12 120 8 air", "kill @e[type=item,x=0,y=118,z=6,dx=14,dy=5,dz=4]")
    print("PASS IC2.ini minerDischargeTier=2, tier 4 advanced miner, pump tier unchanged", flush=True)
    game.batch("fill 2 212 6 7 214 11 minecraft:stone",
               "setblock 2 215 6 minecraft:granite", "setblock 3 215 6 minecraft:acacia_log",
               "setblock 4 215 6 minecraft:oak_planks", "setblock 5 215 6 minecraft:clay",
               "setblock 6 215 6 ic2:bronze_block", "setblock 7 215 6 minecraft:diorite")
    output = game.batch("ic2_check_configured_ores")
    if "IC2_ORES_PASS" not in output:
        raise RuntimeError("Configured scanner results\n" + output)
    game.batch("fill 2 212 6 7 215 11 air",
               "setblock 5 119 8 ic2:mining_pipe[tip=true]",
               "setblock 4 119 8 minecraft:granite", "setblock 6 119 8 minecraft:acacia_log",
               "setblock 5 119 7 minecraft:oak_planks", "setblock 5 119 9 minecraft:clay",
               "setblock 5 119 10 minecraft:diorite",
               "setblock 5 120 8 ic2:miner{ic2Energy:1000}",
               "item replace block 5 120 8 container.0 with ic2:diamond_drill[minecraft:custom_data={ic2Charge:30000}]",
               "item replace block 5 120 8 container.2 with ic2:scanner[minecraft:custom_data={ic2Charge:100000}]",
               "item replace block 5 120 8 container.3 with ic2:re_battery[minecraft:custom_data={ic2Charge:6000}]")
    game.sprint(215)
    require(game, "IC2_CONFIGURED_ORES", "data get block 5 120 8",
            "execute if block 5 119 10 minecraft:diorite if items block 5 120 8 container.* minecraft:granite"
            " if items block 5 120 8 container.* minecraft:acacia_log if items block 5 120 8 container.* minecraft:oak_planks"
            " if items block 5 120 8 container.* minecraft:clay_ball run say IC2_CONFIGURED_ORES")
    game.batch("fill 4 119 7 6 120 10 air", "kill @e[type=item,x=3,y=118,z=6,dx=4,dy=4,dz=6]")
    print("PASS both scanner radii and miner use IC2.ini variants, wildcards, tags, picks and ordinary drops", flush=True)


def check_native_pump(game):
    """Native test barrel. The test mod knows nothing about IC2's block or tank implementation."""
    def check(amount, reduced, conditions):
        result = game.batch("data get block 9 211 9", "data get block 11 211 9",
                            "execute " + conditions + " run ic2_probe_storage")
        if f"IC2_STORAGE={amount} reduced={str(reduced).lower()}" not in result:
            raise RuntimeError("Unexpected native source or pump state\n" + result)

    try:
        game.batch("setblock 10 211 9 barrel",
                   'setblock 9 211 9 ic2:pump[facing=east]{ic2Energy:40,ic2Fluid:"minecraft:lava",ic2Amount:1}',
                   "setblock 11 211 9 ic2:pump[facing=west]{ic2Energy:40}")
        game.sprint(5)
        closed = "if block 11 211 9 ic2:pump{ic2Energy:40,ic2Amount:0}"
        check(1377, False, closed + ' if block 9 211 9 ic2:pump{ic2Energy:40,ic2Fluid:"minecraft:lava",ic2Amount:1}')
        game.batch("setblock 9 211 9 air", "setblock 9 211 9 ic2:pump[facing=east]{ic2Energy:40}")
        game.sprint(7)
        check(1377, False, closed + " if block 9 211 9 ic2:pump{ic2Amount:0}")
        # A changed offer on the commit lookup must abort even a successful partial extraction.
        game.sprint(20)
        check(1377, True, closed + " if block 9 211 9 ic2:pump{ic2Progress:20,ic2Amount:0,ic2Energy:20}")
        # The probe releases its throttle. A full operation and a short one must conserve volume.
        game.sprint(5)
        check(377, True, closed + ' if block 9 211 9 ic2:pump{ic2Fluid:"minecraft:water",ic2Amount:1000,ic2Energy:19}')
        game.batch("data merge block 9 211 9 {ic2Energy:40}")
        game.sprint(25)
        check(0, True, closed + ' if block 9 211 9 ic2:pump{ic2Fluid:"minecraft:water",ic2Amount:1377,ic2Energy:21}')
        print("PASS sided native pump, wrong fluid, rollback after reduced offer, exact 1000 + 377 mB and remainder", flush=True)
    finally:
        game.batch("fill 9 211 9 11 211 9 air")


def check_native_drill(game):
    """An add-on drill quotes 7 EU for 4 ticks and charges the tool 13 EU on commitment."""
    def equip(x, flags):
        game.batch(f"setblock {x} 210 6 stone",
                   f"setblock {x} 211 6 ic2:miner{{ic2Energy:1000}}",
                   f"item replace block {x} 211 6 container.0 with ic2_cell_probe:drill"
                   f"[minecraft:custom_data={{ic2Charge:100{flags}}}]",
                   f"item replace block {x} 211 6 container.1 with ic2:mining_pipe")

    def finished(x):
        # Four work ticks, 2 EU for lifting one block, and replenishing the tool to 100 EU.
        require(game, "IC2_CUSTOM_DRILL", f"data get block {x} 211 6",
                f"execute if block {x} 210 6 ic2:mining_pipe[tip=true]"
                f" if block {x} 211 6 ic2:miner{{ic2Energy:957,ic2Progress:0}}"
                f" if items block {x} 211 6 container.0 ic2_cell_probe:drill[minecraft:custom_data~{{ic2Charge:100,debit:13}}]"
                f" if items block {x} 211 6 container.9 minecraft:cobblestone run say IC2_CUSTOM_DRILL")

    try:
        equip(5, "")
        equip(8, ",reject:1")
        equip(11, ",invalid:1")
        game.sprint(15)
        finished(5)
        require(game, "IC2_DRILL_ROLLBACK", "data get block 8 211 6", "data get block 11 211 6",
                'execute if block 8 210 6 stone if block 8 211 6 ic2:miner{ic2Energy:972,ic2Job:"CUSTOM",ic2Progress:4}'
                " if items block 8 211 6 container.1 ic2:mining_pipe"
                " if items block 8 211 6 container.0 ic2_cell_probe:drill[minecraft:custom_data~{ic2Charge:100}]"
                " unless items block 8 211 6 container.0 ic2_cell_probe:drill[minecraft:custom_data~{debit:13}]"
                " if block 11 210 6 stone if block 11 211 6 ic2:miner{ic2Energy:1000,ic2Progress:0}"
                " run say IC2_DRILL_ROLLBACK")
        # data merge reconstructs the block entity. Keep already paid progress on the same drill.
        game.batch("data merge block 8 211 6 {ic2Delay:1}",
                   "item replace block 8 211 6 container.0 with ic2_cell_probe:drill[minecraft:custom_data={ic2Charge:100}]")
        game.sprint(10)
        finished(8)
        print("PASS 3 built-in drills and native add-on drill, custom work, lift, charge, veto and retry", flush=True)
    finally:
        game.batch("fill 5 210 6 11 211 6 air", "kill @e[type=item,x=4,y=209,z=5,dx=8,dy=3,dz=2]")
