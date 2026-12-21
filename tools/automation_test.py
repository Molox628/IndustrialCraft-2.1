"""Verify six automation blocks with vanilla inventories and IC2 tanks, on a frozen local server."""
from equipment_test import require


def verify(game):
    game.batch(
        "setblock 2 162 2 ic2:batch_crafter{ic2Energy:80}",
        "item replace block 2 162 2 container.0 with minecraft:oak_planks",
        "item replace block 2 162 2 container.3 with minecraft:oak_planks",
        "setblock 6 162 2 ic2:sorting_machine{ic2Energy:60}",
        "setblock 7 162 2 minecraft:barrel",
        "setblock 6 161 2 minecraft:barrel",
        # First east filter, two iron ingots per batch. The remaining ingot must not take the default route.
        "item replace block 6 162 2 container.46 with minecraft:iron_ingot 2",
        "item replace block 6 162 2 container.0 with minecraft:iron_ingot 3",
        "item replace block 6 162 2 container.1 with minecraft:diamond",
        "setblock 11 162 2 ic2:weighted_item_distributor[facing=north]{ic2Priority:[I;5,4]}",
        "setblock 12 162 2 minecraft:barrel",
        "setblock 10 162 2 minecraft:barrel",
        "item replace block 11 162 2 container.0 with minecraft:apple 8",
        "setblock 2 162 7 ic2:fluid_regulator[facing=east]{ic2Rate:125,ic2Energy:30,ic2Mode:1b}",
        "setblock 3 162 7 ic2:tank",
        "item replace block 2 162 7 container.0 with ic2:water_cell",
        "setblock 7 162 7 ic2:fluid_distributor[facing=north]",
        "setblock 6 162 7 ic2:tank",
        "setblock 8 162 7 ic2:tank",
        "item replace block 7 162 7 container.0 with ic2:water_cell",
        "setblock 12 162 7 ic2:weighted_fluid_distributor[facing=north]{ic2Priority:[I;5,4]}",
        'setblock 13 162 7 ic2:tank{ic2Amount:23800,ic2FluidId:"minecraft:water"}',
        "setblock 11 162 7 ic2:tank",
        "item replace block 12 162 7 container.0 with ic2:water_cell",
    )
    game.sprint(45)
    require(game, "IC2_AUTOMATION_ITEMS_OK",
            *(f"data get block {x} 162 2" for x in (2, 6, 7, 10, 11, 12)),
            "execute if block 2 162 2 ic2:batch_crafter{ic2Energy:0,ic2Progress:0}"
            ' if data block 2 162 2 Items[{Slot:18b,id:"minecraft:stick",count:4}]'
            " if block 6 162 2 ic2:sorting_machine{ic2Energy:0}"
            ' if data block 6 162 2 Items[{Slot:0b,id:"minecraft:iron_ingot",count:1}]'
            ' if data block 7 162 2 Items[{Slot:0b,id:"minecraft:iron_ingot",count:2}]'
            " if items block 6 161 2 container.0 minecraft:diamond"
            ' if data block 12 162 2 Items[{Slot:0b,id:"minecraft:apple",count:8}]'
            " unless items block 10 162 2 container.0 * run say IC2_AUTOMATION_ITEMS_OK")
    require(game, "IC2_AUTOMATION_FLUID_OK",
            *(f"data get block {x} 162 7" for x in (2, 3, 6, 7, 8, 11, 12, 13)),
            "execute if block 2 162 7 ic2:fluid_regulator{ic2Energy:0,ic2Amount:625}"
            " if block 3 162 7 ic2:tank{ic2Amount:375}"
            " if block 6 162 7 ic2:tank{ic2Amount:500}"
            " if block 8 162 7 ic2:tank{ic2Amount:500}"
            " if block 11 162 7 ic2:tank{ic2Amount:800}"
            " if block 13 162 7 ic2:tank{ic2Amount:24000} run say IC2_AUTOMATION_FLUID_OK")
    game.batch("fill 1 161 1 14 162 8 minecraft:air")
    print("PASS crafting, filtered item batches, priority routes, regulator and fluid distribution", flush=True)
    verify_inventory(game)
    verify_fluid_faces(game)
    verify_portables(game)


def verify_inventory(game):
    """Old recipe maps, real filters, virtual samples, ingredient balancing and non-owning previews."""
    diamonds = ','.join(f'{{Slot:{i}b,id:"minecraft:diamond",count:1}}' for i in (1, 3, 5))
    drill = '{Slot:4b,id:"ic2:drill",count:1,components:{"minecraft:custom_data":{ic2Charge:%d}}}'
    inputs = '{Slot:7b,id:"minecraft:copper_ingot",count:2},{Slot:8b,id:"ic2:forge_hammer",count:1}'
    game.batch(
        # Pre-upgrade names select a valid recipe even if the physical ingredients arrive in only one column.
        'setblock 2 165 2 ic2:batch_crafter{ic2Energy:160,ic2Mode:1b,ic2Pattern0:"minecraft:spruce_planks",'
        'ic2Pattern3:"minecraft:spruce_planks",Items:[{Slot:3b,id:"minecraft:oak_planks",count:8},'
        '{Slot:18b,id:"minecraft:dirt",count:1},{Slot:34b,id:"minecraft:emerald",count:3}]}',
        # The actual drill holds only 123 EU. The preview drill must never become a source of free energy.
        'setblock 6 165 2 ic2:batch_crafter{ic2Energy:80,ic2AutomationVersion:1,ic2Ghosts:{Items:['
        + diamonds + ',' + drill % 9000 + ']},Items:[' + diamonds + ',' + drill % 123 + ']}',
        # Bottom row, nonzero left offset. The hammer must return to slot 8 with one point of wear.
        'setblock 10 165 2 ic2:batch_crafter{ic2Energy:100,ic2AutomationVersion:1,'
        'ic2Ghosts:{Items:[' + inputs + ']},Items:[' + inputs
        + ',{Slot:36b,id:"ic2:overclocker_upgrade",count:2}]}',
        # A recipe with only virtual inputs must never consume power or produce an item.
        'setblock 13 165 2 ic2:batch_crafter{ic2Energy:160,ic2Ghosts:{Items:[' + inputs + ']}}',
        'setblock 2 165 7 ic2:sorting_machine{ic2Energy:60,Items:['
        '{Slot:46b,id:"minecraft:gold_ingot",count:3,components:{"minecraft:custom_data":{batch:9}}}]}',
        'setblock 2 164 7 minecraft:hopper[facing=down]',
        'setblock 3 165 7 minecraft:barrel',
        'setblock 7 165 7 ic2:sorting_machine{ic2Energy:100,ic2AutomationVersion:1,'
        'ic2Ghosts:{Items:[{Slot:28b,id:"minecraft:coal",count:2},{Slot:35b,id:"minecraft:coal",count:2}]},'
        'Items:[{Slot:0b,id:"minecraft:coal",count:5},{Slot:1b,id:"minecraft:coal",count:1,'
        'components:{"minecraft:custom_data":{batch:1}}},{Slot:54b,id:"ic2:transformer_upgrade",count:1}]}',
        'setblock 6 165 7 minecraft:barrel', 'setblock 8 165 7 minecraft:barrel',
        'setblock 7 164 7 minecraft:barrel',
        'setblock 12 165 7 ic2:batch_crafter{ic2AutomationVersion:1,Items:['
        '{Slot:9b,id:"minecraft:bucket",count:1},{Slot:18b,id:"minecraft:stick",count:2},'
        '{Slot:36b,id:"ic2:ejector_upgrade",count:1,components:{"minecraft:custom_data":{dir:6b}}},'
        '{Slot:37b,id:"ic2:ejector_upgrade",count:1,components:{"minecraft:custom_data":{dir:2b}}}]}',
        'setblock 13 165 7 minecraft:barrel', 'setblock 12 166 7 minecraft:barrel')
    game.sprint(44)
    require(game, "IC2_AUTOMATION_PATTERN", *(f"data get block {x} 165 2" for x in (2, 6, 10, 13)),
            'execute if block 2 165 2 ic2:batch_crafter{ic2AutomationVersion:1,ic2Energy:160,ic2Progress:0,'
            'ic2Ghosts:{Items:[{Slot:0b,id:"minecraft:spruce_planks"},{Slot:3b,id:"minecraft:spruce_planks"}]},'
            'Items:[{Slot:0b,id:"minecraft:oak_planks",count:4},{Slot:3b,id:"minecraft:oak_planks",count:4},'
            '{Slot:34b,id:"minecraft:emerald",count:3}]}'
            ' if block 6 165 2 ic2:batch_crafter{ic2Energy:0,ic2Ghosts:{Items:[' + drill % 9000 + ']}}'
            ' if items block 6 165 2 container.18 ic2:diamond_drill[minecraft:custom_data~{ic2Charge:123}]'
            ' unless items block 6 165 2 container.4 *'
            ' if block 10 165 2 ic2:batch_crafter{ic2Energy:0,ic2Duration:20,Items:['
            '{Slot:7b,id:"minecraft:copper_ingot",count:1},{Slot:18b,id:"ic2:copper_plate",count:1}]}'
            ' if items block 10 165 2 container.8 ic2:forge_hammer[minecraft:damage=1]'
            ' unless items block 10 165 2 container.9 *'
            ' if block 13 165 2 ic2:batch_crafter{ic2Energy:160,ic2Progress:0}'
            ' unless items block 13 165 2 container.* * run say IC2_AUTOMATION_PATTERN')
    require(game, "IC2_AUTOMATION_ROUTING", *(f"data get block {x} 165 7" for x in (2, 6, 7, 8, 12, 13)),
            'execute if block 2 165 7 ic2:sorting_machine{ic2Energy:60,ic2AutomationVersion:1,'
            'Items:[{Slot:46b,id:"minecraft:gold_ingot",count:3}],'
            'ic2Ghosts:{Items:[{Slot:35b,id:"minecraft:gold_ingot",count:3,'
            'components:{"minecraft:custom_data":{batch:9}}}]}}'
            ' unless items block 2 164 7 container.* * unless items block 3 165 7 container.* *'
            ' if block 7 165 7 ic2:sorting_machine{ic2Energy:0,Items:[{Slot:0b,id:"minecraft:coal",count:1}]}'
            ' if data block 6 165 7 Items[{id:"minecraft:coal",count:2}]'
            ' if data block 8 165 7 Items[{id:"minecraft:coal",count:2}]'
            ' if items block 7 164 7 container.0 minecraft:coal[minecraft:custom_data~{batch:1}]'
            ' if data block 13 165 7 Items[{id:"minecraft:stick",count:2}]'
            ' if items block 12 166 7 container.0 minecraft:bucket'
            ' unless items block 13 165 7 container.1 * run say IC2_AUTOMATION_ROUTING')
    game.batch('item replace block 2 165 2 container.18 with air',
               'data merge block 2 165 2 {ic2Clock:1}',
               'data merge block 2 165 7 {ic2Ghosts:{Items:[{Slot:35b,id:"minecraft:quartz",count:2}]}}',
               'item replace block 2 165 7 container.0 with minecraft:quartz 2',
               'setblock 2 164 7 air')
    game.sprint(85)
    require(game, "IC2_AUTOMATION_RELOAD", "data get block 2 165 2", "data get block 2 165 7",
            'execute if block 2 165 2 ic2:batch_crafter{ic2Energy:0,Items:['
            '{Slot:0b,id:"minecraft:oak_planks",count:2},{Slot:3b,id:"minecraft:oak_planks",count:2},'
            '{Slot:18b,id:"minecraft:stick",count:8},{Slot:34b,id:"minecraft:emerald",count:3}]}'
            ' if block 2 165 7 ic2:sorting_machine{ic2Energy:20,'
            'Items:[{Slot:46b,id:"minecraft:gold_ingot",count:3}],'
            'ic2Ghosts:{Items:[{Slot:35b,id:"minecraft:quartz",count:2}]}}'
            ' if data block 3 165 7 Items[{id:"minecraft:quartz",count:2}]'
            ' run say IC2_AUTOMATION_RELOAD')
    # Breaking must drop stock and legacy originals, never samples or previews.
    game.batch('setblock 2 165 7 air destroy','setblock 13 165 2 air destroy',
               'scoreboard objectives add ic2_samples dummy')
    area = '@e[type=item,x=1,y=164,z=1,dx=13,dy=3,dz=7'
    gold = area + ',nbt={Item:{id:"minecraft:gold_ingot"}}]'
    require(game, "IC2_AUTOMATION_GHOST", 'scoreboard players set total ic2_samples 0',
            f'execute as {gold} store result score @s ic2_samples run data get entity @s Item.count',
            f'execute as {gold} run scoreboard players operation total ic2_samples += @s ic2_samples',
            'scoreboard players get total ic2_samples',
            'execute if score total ic2_samples matches 3'
            + ''.join(' unless entity ' + area + ',nbt={Item:{id:"' + item + '"}}]'
                      for item in ['minecraft:quartz', 'minecraft:copper_ingot', 'ic2:forge_hammer', 'ic2:copper_plate'])
            + ' run say IC2_AUTOMATION_GHOST')
    game.batch('scoreboard objectives remove ic2_samples',
               'fill 1 164 1 14 166 8 air', 'kill @e[type=item,x=1,y=164,z=1,dx=13,dy=3,dz=7]')
    print("PASS legacy grids, ghost isolation and drops, charged outputs, tool remainders, upgrade sides", flush=True)


def verify_fluid_faces(game):
    """A regulator is a real source. Wrong faces must refuse it before energy is charged."""
    def source(x, z, *, mode=1, rate=1000, energy=10):
        return (f'setblock {x} 169 {z} ic2:fluid_regulator[facing=east]'
                f'{{ic2Energy:{energy},ic2Mode:{mode}b,ic2Rate:{rate},ic2Amount:1000,ic2FluidId:"minecraft:water"}}')
    game.batch(
        source(2, 2), 'setblock 3 169 2 ic2:weighted_fluid_distributor[facing=east]{ic2Priority:[I;5,1]}',
        source(6, 2), 'setblock 7 169 2 ic2:weighted_fluid_distributor[facing=west]{ic2Priority:[I;4,1]}',
        'item replace block 7 169 2 container.2 with ic2:fluid_cell',
        source(10, 2), 'setblock 11 169 2 ic2:fluid_regulator[facing=west]',
        source(2, 7), 'setblock 3 169 7 ic2:fluid_distributor[facing=east]{ic2Mode:1b}',
        'setblock 4 169 7 ic2:steel_tank{ic2Amount:127950,ic2FluidId:"minecraft:water"}',
        source(6, 7), 'setblock 7 169 7 ic2:fluid_distributor[facing=east]',
        source(10, 7, mode=0, rate=250, energy=20), 'setblock 11 169 7 ic2:tank')
    game.sprint(5)
    require(game, "IC2_AUTOMATION_FACES", *(f"data get block {x} 169 2" for x in (2, 3, 6, 7, 10, 11)),
            'execute if block 2 169 2 ic2:fluid_regulator{ic2Amount:1000,ic2Energy:10}'
            ' if block 3 169 2 ic2:weighted_fluid_distributor{ic2Amount:0,ic2Priority:[I;1]}'
            ' if block 6 169 2 ic2:fluid_regulator{ic2Amount:0,ic2Energy:0}'
            ' if block 7 169 2 ic2:weighted_fluid_distributor{ic2Amount:0,ic2Priority:[I;1]}'
            ' if items block 7 169 2 container.3 ic2:water_cell unless items block 7 169 2 container.2 *'
            ' if block 10 169 2 ic2:fluid_regulator{ic2Amount:1000,ic2Energy:10}'
            ' if block 11 169 2 ic2:fluid_regulator{ic2Amount:0} run say IC2_AUTOMATION_FACES')
    require(game, "IC2_AUTOMATION_CONCENTRATE", *(f"data get block {x} 169 7" for x in (2, 3, 4, 6, 7, 10, 11)),
            'execute if block 2 169 7 ic2:fluid_regulator{ic2Amount:0,ic2Energy:0}'
            ' if block 3 169 7 ic2:fluid_distributor[lit=true]{ic2Amount:950}'
            ' if block 4 169 7 ic2:steel_tank{ic2Amount:128000}'
            ' if block 6 169 7 ic2:fluid_regulator{ic2Amount:1000,ic2Energy:10}'
            ' if block 7 169 7 ic2:fluid_distributor{ic2Amount:0}'
            ' if block 10 169 7 ic2:fluid_regulator[lit=true]{ic2Amount:750,ic2Energy:10}'
            ' if block 11 169 7 ic2:tank{ic2Amount:250} run say IC2_AUTOMATION_CONCENTRATE')
    game.sprint(22)
    require(game, "IC2_AUTOMATION_PERIOD", "data get block 10 169 7", "data get block 11 169 7",
            'execute if block 10 169 7 ic2:fluid_regulator{ic2Amount:500,ic2Energy:0}'
            ' if block 11 169 7 ic2:tank{ic2Amount:500} run say IC2_AUTOMATION_PERIOD')
    game.batch('fill 1 168 1 14 170 8 air')
    print("PASS regulator period and EU debit, weighted intake, container filling and distributor mode", flush=True)


def verify_portables(game):
    """The 1.12.2 fluid slots keep partially filled equipment in the input until it reaches an endpoint."""
    game.batch(
        'setblock 2 169 2 ic2:fluid_regulator',
        'item replace block 2 169 2 container.0 with ic2:jetpack[minecraft:custom_data={ic2Tank:30000,serial:11}]',
        'setblock 5 169 2 ic2:fluid_distributor{ic2FluidId:"ic2:construction_foam",ic2Amount:183}',
        'item replace block 5 169 2 container.2 with ic2:foam_sprayer[minecraft:custom_data={serial:22}]',
        'setblock 8 169 2 ic2:weighted_fluid_distributor{ic2FluidId:"ic2:construction_foam",ic2Amount:1000}',
        'item replace block 8 169 2 container.2 with ic2:cf_pack[minecraft:custom_data={ic2Tank:79800,serial:33}]',
        'item replace block 8 169 2 container.3 with dirt 11',
        'setblock 11 169 2 ic2:fluid_regulator{ic2FluidId:"minecraft:water",ic2Amount:50}',
        'item replace block 11 169 2 container.0 with ic2:cf_pack[minecraft:custom_data={ic2Tank:499}]',
        'setblock 2 169 6 ic2:fluid_regulator',
        'item replace block 2 169 6 container.0 with ic2:foam_sprayer'
        '[minecraft:custom_data={ic2Foam:43,ic2FoamRemainder:14,serial:44}]',
        'setblock 5 169 6 ic2:fluid_distributor{ic2FluidId:"ic2:biogas",ic2Amount:500}',
        'item replace block 5 169 6 container.2 with ic2:jetpack[minecraft:custom_data={ic2Tank:30100}]',
        'setblock 8 169 6 ic2:tank',
        'item replace block 8 169 6 container.0 with ic2:water_cell[minecraft:custom_data={serial:55}]')
    game.sprint(3)
    require(game, "IC2_PORTABLE_PARTIAL", *(f"data get block {x} 169 2" for x in (2,5,8,11)),
            'execute if block 2 169 2 ic2:fluid_regulator{ic2FluidId:"ic2:biogas",ic2Amount:10000}'
            ' if items block 2 169 2 container.0 ic2:jetpack[minecraft:custom_data~{ic2Tank:20000,serial:11}]'
            ' unless items block 2 169 2 container.1 *'
            ' if block 5 169 2 ic2:fluid_distributor{ic2Amount:0}'
            ' if items block 5 169 2 container.2 ic2:foam_sprayer'
            '[minecraft:custom_data~{ic2Foam:1,ic2FoamRemainder:83,serial:22}]'
            ' if block 8 169 2 ic2:weighted_fluid_distributor{ic2Amount:1000}'
            ' if items block 8 169 2 container.2 ic2:cf_pack[minecraft:custom_data~{ic2Tank:79800,serial:33}]'
            ' if items block 8 169 2 container.3 dirt[count=11]'
            ' if block 11 169 2 ic2:fluid_regulator{ic2FluidId:"minecraft:water",ic2Amount:50}'
            ' if items block 11 169 2 container.0 ic2:cf_pack[minecraft:custom_data~{ic2Tank:499}]'
            ' run say IC2_PORTABLE_PARTIAL')
    game.batch('item replace block 8 169 2 container.3 with air')
    game.sprint(3)
    require(game, "IC2_PORTABLE_RETURN", *(f"data get block {x} 169 6" for x in (2,5,8)),
            'execute if block 8 169 2 ic2:weighted_fluid_distributor{ic2Amount:800}'
            ' unless items block 8 169 2 container.2 *'
            ' if items block 8 169 2 container.3 ic2:cf_pack[minecraft:custom_data~{ic2Tank:80000,serial:33}]'
            ' if block 2 169 6 ic2:fluid_regulator{ic2Amount:4314,ic2FluidId:"ic2:construction_foam"}'
            ' unless items block 2 169 6 container.0 *'
            ' if items block 2 169 6 container.1 ic2:foam_sprayer'
            '[minecraft:custom_data~{ic2Foam:0,ic2FoamRemainder:0,serial:44}]'
            ' if block 5 169 6 ic2:fluid_distributor{ic2Amount:500}'
            ' if items block 5 169 6 container.2 ic2:jetpack[minecraft:custom_data~{ic2Tank:30100}]'
            ' if block 8 169 6 ic2:tank{ic2Amount:1000}'
            ' if items block 8 169 6 container.1 ic2:fluid_cell[minecraft:custom_data~{serial:55}]'
            ' run say IC2_PORTABLE_RETURN')
    game.batch('fill 1 168 1 14 170 8 air')
    print("PASS jetpack and foam pack levels, sprayer mB remainder, blocked or wrong outputs, tagged cell return", flush=True)
