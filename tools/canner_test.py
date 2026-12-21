"""World-level accounting for Experimental canner modes, cell handling and transport."""
from equipment_test import require


def verify(game):
    partial_cells(game)
    # A version-zero machine with no fluid fields must keep its old slot indices.
    game.batch(
        'setblock 2 298 2 ic2:canner{ic2Machine:"canner",ic2Version:0,ic2Energy:800,ic2Fuel:0,ic2Progress:0,'
        'Items:[{Slot:0b,id:"minecraft:cookie",count:1},{Slot:2b,id:"ic2:tin_can",count:2}]}',
        'setblock 5 298 2 ic2:canner{ic2Mode:1,ic2Energy:800}',
        'item replace block 5 298 2 container.2 with minecraft:water_bucket',
        'setblock 8 298 2 ic2:canner{ic2Mode:2,ic2Energy:800,ic2InputFluid:"ic2:coolant",ic2InputAmount:1500}',
        'item replace block 8 298 2 container.2 with ic2:fluid_cell 2',
        'setblock 11 298 2 ic2:canner{ic2Mode:3,ic2Energy:800,ic2InputFluid:"minecraft:water",ic2InputAmount:1000}',
        'item replace block 11 298 2 container.0 with ic2:lapis_dust 8',
        'item replace block 11 298 2 container.2 with ic2:fluid_cell',
        'setblock 2 298 6 ic2:canner{ic2Mode:3,ic2Energy:4,ic2Progress:199,'
        'ic2InputFluid:"minecraft:water",ic2InputAmount:6000}',
        'item replace block 2 298 6 container.0 with minecraft:stick',
        'setblock 5 298 6 ic2:canner{ic2Mode:3,ic2Energy:800,ic2InputFluid:"minecraft:water",ic2InputAmount:1000}',
        'item replace block 5 298 6 container.0 with ic2:milk_dust',
        'item replace block 5 298 6 container.1 with minecraft:stone',
        'item replace block 5 298 6 container.2 with ic2:fluid_cell',
        'setblock 8 298 6 ic2:canner{ic2Mode:1,ic2Energy:4,ic2Progress:199,'
        'ic2OutputFluid:"ic2:hot_coolant",ic2OutputAmount:7001}',
        'item replace block 8 298 6 container.2 with ic2:hot_coolant_cell',
        'setblock 11 298 6 ic2:canner{ic2Mode:2,ic2Energy:800,ic2InputFluid:"ic2:biogas",ic2InputAmount:2001}',
        'item replace block 11 298 6 container.2 with ic2:jetpack[minecraft:custom_data={ic2Tank:27999,marker:41}]',
        'setblock 2 298 10 ic2:canner{ic2Mode:1,ic2Energy:800}',
        'item replace block 2 298 10 container.2 with ic2:water_cell',
        'item replace block 2 298 10 container.7 with ic2:fluid_ejector_upgrade[minecraft:custom_data={dir:6b}]',
        'setblock 1 298 10 ic2:iron_tank',
        'setblock 3 298 10 ic2:iron_tank',
        'setblock 5 298 10 ic2:canner{ic2Mode:2,ic2Energy:800}',
        'item replace block 5 298 10 container.2 with minecraft:bucket',
        'item replace block 5 298 10 container.7 with ic2:fluid_pulling_upgrade[minecraft:custom_data={dir:6b}]',
        'setblock 4 298 10 ic2:iron_tank{ic2FluidId:"minecraft:lava",ic2Amount:1000}',
        'setblock 6 298 10 ic2:iron_tank{ic2FluidId:"minecraft:water",ic2Amount:1000}',
        'setblock 5 297 10 hopper[facing=down]',
        'setblock 10 298 10 ic2:canner{ic2Mode:3,ic2Energy:800,ic2InputFluid:"minecraft:water",ic2InputAmount:1000}',
        'item replace block 10 298 10 container.0 with ic2:cf_powder',
        'item replace block 10 298 10 container.2 with ic2:cf_pack[minecraft:custom_data={ic2Tank:79435}]',
        'setblock 13 298 10 ic2:canner{ic2Mode:2,ic2Energy:800,ic2InputFluid:"ic2:construction_foam",ic2InputAmount:8000}',
        'item replace block 13 298 10 container.2 with ic2:foam_sprayer')
    game.sprint(240)
    require(game, "IC2_CANNER_MODES",
            *(f"data get block {x} 298 2" for x in (2, 5, 8, 11)),
            'execute if block 2 298 2 ic2:canner{ic2Version:1,ic2Mode:0,ic2Energy:0,'
            'Items:[{Slot:1b,id:"ic2:filled_tin_can",count:2}]}'
            ' unless items block 2 298 2 container.0 * unless items block 2 298 2 container.2 *'
            ' if block 5 298 2 ic2:canner{ic2Mode:1,ic2Energy:0,ic2OutputAmount:1000,ic2OutputFluid:"minecraft:water"}'
            ' if items block 5 298 2 container.1 minecraft:bucket unless items block 5 298 2 container.2 *'
            ' if block 8 298 2 ic2:canner{ic2Mode:2,ic2Energy:0,ic2InputAmount:500,'
            'Items:[{Slot:2b,id:"ic2:fluid_cell",count:1},{Slot:1b,id:"ic2:coolant_cell",count:1}]}'
            ' if block 11 298 2 ic2:canner{ic2Mode:3,ic2Energy:0,ic2InputAmount:0,ic2OutputAmount:0}'
            ' unless items block 11 298 2 container.0 * unless items block 11 298 2 container.2 *'
            ' if items block 11 298 2 container.1 ic2:coolant_cell run say IC2_CANNER_MODES')
    require(game, "IC2_CANNER_LIMITS",
            *(f"data get block {x} 298 6" for x in (2, 5, 8, 11)),
            'execute if block 2 298 6 ic2:canner{ic2Energy:0,ic2InputAmount:0,ic2OutputAmount:1000,ic2OutputFluid:"ic2:hot_water"}'
            ' if block 5 298 6 ic2:canner{ic2Energy:0,ic2InputAmount:0,ic2OutputAmount:1000,ic2OutputFluid:"ic2:milk"}'
            ' if items block 5 298 6 container.1 minecraft:stone if items block 5 298 6 container.2 ic2:fluid_cell'
            ' if block 8 298 6 ic2:canner{ic2Energy:4,ic2Progress:0,ic2OutputAmount:7001}'
            ' if items block 8 298 6 container.2 ic2:hot_coolant_cell unless items block 8 298 6 container.1 *'
            ' if block 11 298 6 ic2:canner{ic2Energy:0,ic2InputAmount:0}'
            ' if items block 11 298 6 container.1 ic2:jetpack[minecraft:custom_data~{ic2Tank:30000,marker:41}]'
            ' unless items block 11 298 6 container.2 * run say IC2_CANNER_LIMITS')
    require(game, "IC2_CANNER_PORTS",
            *(f"data get block {x} 298 10" for x in (2, 3, 5, 6, 10, 13)), 'data get block 5 297 10',
            'execute if block 2 298 10 ic2:canner{ic2Energy:0,ic2OutputAmount:0}'
            ' if items block 2 298 10 container.1 ic2:fluid_cell'
            ' if block 3 298 10 ic2:iron_tank{ic2Amount:1000,ic2FluidId:"minecraft:water"}'
            ' if block 1 298 10 ic2:iron_tank{ic2Amount:0}'
            ' if block 4 298 10 ic2:iron_tank{ic2FluidId:"minecraft:lava",ic2Amount:1000}'
            ' if block 5 298 10 ic2:canner{ic2Energy:0,ic2InputAmount:0}'
            ' if block 6 298 10 ic2:iron_tank{ic2Amount:0}'
            ' if items block 5 297 10 container.0 minecraft:water_bucket'
            ' if block 10 298 10 ic2:canner{ic2OutputAmount:435,ic2OutputFluid:"ic2:construction_foam"}'
            ' if items block 10 298 10 container.1 ic2:cf_pack[minecraft:custom_data~{ic2Tank:80000}]'
            ' if items block 13 298 10 container.1 ic2:foam_sprayer[minecraft:custom_data~{ic2Foam:80}]'
            ' run say IC2_CANNER_PORTS')
    print("PASS canner four modes, 8 B tanks, legacy inventory, cell and pack accounting, upgrades and hopper", flush=True)

    # Electric and iron furnaces credit the output exactly once. Auto-extraction cannot pay a second time.
    game.batch(
        'setblock 2 302 4 ic2:electric_furnace{ic2Energy:3,ic2Progress:99,ic2Xp:0.5d}',
        'item replace block 2 302 4 container.0 with minecraft:diamond_ore',
        'setblock 2 301 4 hopper[facing=down]',
        'setblock 6 302 4 ic2:iron_furnace{ic2Fuel:1,ic2Progress:159}',
        'item replace block 6 302 4 container.0 with ic2:lead_ore',
        'setblock 10 302 4 ic2:electric_furnace{ic2Energy:3,ic2Progress:99}',
        'item replace block 10 302 4 container.0 with minecraft:diamond_ore',
        'item replace block 10 302 4 container.1 with minecraft:diamond 64')
    game.sprint(20)
    require(game, "IC2_FURNACE_XP",
            *(f"data get block {x} 302 4" for x in (2, 6, 10)), 'data get block 2 301 4',
            'execute if block 2 302 4 ic2:electric_furnace{ic2Xp:1.5d,ic2Energy:0}'
            ' if items block 2 301 4 container.0 minecraft:diamond'
            ' if block 6 302 4 ic2:iron_furnace{ic2Xp:0.5d,ic2Fuel:0}'
            ' if items block 6 302 4 container.1 ic2:lead_ingot'
            ' if block 10 302 4 ic2:electric_furnace{ic2Xp:0.0d,ic2Energy:3}'
            ' if items block 10 302 4 container.0 minecraft:diamond_ore run say IC2_FURNACE_XP')
    print("PASS iron and electric furnace XP accrual, blocked output and automatic extraction", flush=True)


def partial_cells(game):
    partial = 'ic2:universal_cell[ic2:cell_contents={fluid:"ic2:coolant",amount:377,auto_model:true},custom_data={lot:17}]'
    empty = 'ic2:fluid_cell[custom_data={lot:17}]'
    full = 'ic2:coolant_cell[custom_data={lot:17}]'
    def put(x, z, slot, item):
        return f'item replace block {x} 304 {z} container.{slot} with {item}'
    game.batch('setblock 2 304 3 ic2:canner{ic2Mode:2,ic2Progress:199,ic2Energy:4,ic2InputAmount:377,ic2InputFluid:"ic2:coolant"}',
               put(2,3,2,empty),
               'setblock 5 304 3 ic2:canner{ic2Mode:1,ic2Progress:199,ic2Energy:4}',put(5,3,2,partial),
               'setblock 8 304 3 ic2:canner{ic2Mode:3,ic2Progress:199,ic2Energy:4,ic2InputAmount:1000,ic2InputFluid:"minecraft:water"}',
               put(8,3,0,'ic2:lapis_dust 8'), put(8,3,2,partial),
               'setblock 11 304 3 ic2:canner{ic2Mode:1,ic2Progress:199,ic2Energy:4,ic2OutputAmount:7624,ic2OutputFluid:"ic2:coolant"}',
               put(11,3,2,partial),
               'setblock 14 304 3 ic2:canner{ic2Mode:2,ic2Progress:199,ic2Energy:4,ic2InputAmount:623,ic2InputFluid:"ic2:coolant"}',
               put(14,3,2,partial),put(14,3,1,'ic2:coolant_cell[custom_data={lot:18}]'),
               'setblock 2 304 7 ic2:fluid_bottler{eu:2,progress:99,tank:377,fluid:"ic2:coolant"}',
               put(2,7,2,empty),
               'setblock 5 304 7 ic2:fluid_bottler{eu:2,progress:99}',put(5,7,0,partial),
               'setblock 8 304 7 ic2:fluid_bottler{eu:2,progress:99,tank:623,fluid:"ic2:coolant"}',
               put(8,7,2,partial),
               'setblock 11 304 7 ic2:fluid_bottler{eu:2,progress:99,tank:7624,fluid:"ic2:coolant"}',
               put(11,7,0,partial),
               'setblock 14 304 7 ic2:fluid_bottler{eu:2,progress:99,tank:377,fluid:"ic2:coolant"}',
               put(14,7,2,empty+' 2'))
    game.sprint(4)
    tests=[
        (2,3,'canner{ic2Energy:0,ic2InputAmount:0}',2,partial,1),
        (5,3,'canner{ic2Energy:0,ic2OutputAmount:377,ic2OutputFluid:"ic2:coolant"}',1,empty,2),
        (8,3,'canner{ic2Energy:0,ic2InputAmount:0,ic2OutputAmount:377,ic2OutputFluid:"ic2:coolant"}',1,full,2),
        (11,3,'canner{ic2Energy:4,ic2OutputAmount:7624,ic2Progress:0}',2,partial,1),
        (14,3,'canner{ic2Energy:4,ic2InputAmount:623,ic2Progress:0,Items:[{Slot:1b,count:1}]}',2,partial,None),
        (2,7,'fluid_bottler{eu:0,tank:0}',2,partial,1),
        (5,7,'fluid_bottler{eu:0,tank:377,fluid:"ic2:coolant"}',1,empty,0),
        (8,7,'fluid_bottler{eu:0,tank:0}',1,full,2),
        (11,7,'fluid_bottler{eu:2,tank:7624,progress:0}',0,partial,1),
        (14,7,'fluid_bottler{eu:2,tank:377,progress:0,Items:[{Slot:2b,count:2}]}',2,empty,1),
    ]
    for x,z,state,slot,item,absent in tests:
        marker=f'IC2_HALF_{x}_{z}'
        pos=f'{x} 304 {z}'
        guard=(f'unless items block {pos} container.{absent} *' if absent is not None else
               f'if items block {pos} container.1 ic2:coolant_cell[custom_data={{lot:18}}]')
        require(game,marker,'data get block '+pos,
                f'execute if block {pos} ic2:{state} if items block {pos} container.{slot} {item} {guard} run say {marker}')
    game.batch('fill 1 304 2 15 304 8 air')
    print('PASS 10 partial canner and bottler cases, top-off, 377 mB enrichment remainder, labels and occupied returns',flush=True)
