"""Dedicated-server checks for the original machine inputs, outputs and fluid accounting."""
from equipment_test import require


def verify(game):
    liquid_slots(game)
    # Preserve the old processing block entity layout when replacing the former single-row menu.
    game.batch(
        'setblock 2 307 2 ic2:induction_furnace{eu:16,heat:9999,progress:3667,'
        'Items:[{Slot:0b,id:"minecraft:diamond_ore",count:1},{Slot:2b,id:"minecraft:raw_gold",count:1}]}',
        'setblock 5 307 2 ic2:induction_furnace{eu:16,heat:9999,progress:3667}',
        'item replace block 5 307 2 container.0 with minecraft:diamond_ore',
        'item replace block 5 307 2 container.1 with minecraft:diamond 64',
        'item replace block 5 307 2 container.2 with ic2:crushed_iron',
        'setblock 8 307 2 ic2:solid_canner{eu:400}',
        'item replace block 8 307 2 container.0 with minecraft:cookie',
        'item replace block 8 307 2 container.2 with ic2:tin_can 2',
        'setblock 11 307 2 ic2:solid_canner{eu:2,progress:199}',
        'item replace block 11 307 2 container.0 with ic2:mox_pellet',
        'item replace block 11 307 2 container.2 with ic2:fuel_rod',
        'setblock 11 306 2 hopper[facing=down]',
        'setblock 2 307 6 ic2:fluid_bottler{eu:200}',
        'item replace block 2 307 6 container.0 with minecraft:water_bucket',
        'setblock 5 307 6 ic2:fluid_bottler{eu:2,progress:99,tank:1500,fluid:"ic2:coolant"}',
        'item replace block 5 307 6 container.2 with ic2:fluid_cell 2',
        'setblock 8 307 6 ic2:fluid_bottler{eu:2,progress:99,tank:7001,fluid:"minecraft:water"}',
        'item replace block 8 307 6 container.0 with ic2:water_cell',
        'setblock 11 307 6 ic2:fluid_bottler{eu:2,progress:99,tank:4500,fluid:"ic2:biogas"}',
        'item replace block 11 307 6 container.2 with ic2:jetpack[minecraft:custom_data={ic2Tank:28500,marker:77}]',
        'setblock 2 307 10 ic2:blast_furnace{ic2Heat:50001,ic2Progress:5999,ic2Water:1}',
        'item replace block 2 307 10 container.0 with minecraft:iron_ingot',
        'setblock 5 307 10 ic2:centrifuge{ic2Heat:1500,ic2Energy:48,ic2Progress:499}',
        'item replace block 5 307 10 container.0 with ic2:crushed_iron',
        'setblock 8 307 10 ic2:block_cutter{ic2Energy:4,ic2Progress:449}',
        'item replace block 8 307 10 container.0 with minecraft:obsidian',
        'item replace block 8 307 10 container.2 with ic2:steel_block_cutting_blade',
        'setblock 11 307 10 ic2:block_cutter{ic2Energy:4,ic2Progress:449}',
        'item replace block 11 307 10 container.0 with minecraft:obsidian',
        'item replace block 11 307 10 container.2 with ic2:diamond_block_cutting_blade',
        'setblock 2 317 2 ic2:ore_washing_plant{ic2Energy:16,ic2Progress:499,ic2Water:1000}',
        'item replace block 2 317 2 container.0 with ic2:crushed_iron',
        'item replace block 2 317 2 container.2 with minecraft:water_bucket',
        'setblock 5 317 2 ic2:ore_washing_plant',
        'item replace block 5 317 2 container.7 with ic2:fluid_pulling_upgrade[minecraft:custom_data={dir:6b}]',
        'setblock 4 317 2 ic2:iron_tank{ic2FluidId:"minecraft:water",ic2Amount:1000}',
        'setblock 6 317 2 ic2:iron_tank{ic2FluidId:"minecraft:water",ic2Amount:1000}',
        'setblock 8 317 2 ic2:blast_furnace',
        'item replace block 8 317 2 container.2 with ic2:air_cell',
        'setblock 11 317 2 ic2:solid_canner{eu:2,progress:199}',
        'item replace block 11 317 2 container.0 with minecraft:cookie',
        'item replace block 11 317 2 container.2 with ic2:tin_can',
        'setblock 2 317 6 ic2:compressor{ic2Energy:2,ic2Progress:299,'
        'Items:[{Slot:6b,id:"minecraft:bucket",count:2}]}',
        'item replace block 2 317 6 container.0 with ic2:water_cell',
        'setblock 5 317 6 ic2:compressor{ic2Energy:2,ic2Progress:299}',
        'setblock 4 317 6 ic2:pump{ic2Fluid:"minecraft:water",ic2Amount:450}',
        'setblock 6 317 6 ic2:pump{ic2Fluid:"minecraft:water",ic2Amount:550}',
        'setblock 9 317 6 ic2:compressor{ic2Energy:2,ic2Progress:299}',
        'setblock 8 317 6 ic2:pump{ic2Fluid:"minecraft:water",ic2Amount:999}',
        'setblock 10 317 6 ic2:iron_tank{ic2FluidId:"minecraft:water",ic2Amount:1000}')
    game.sprint(210)
    require(game, "IC2_PROCESSING_ITEMS",
            *(f"data get block {x} 307 2" for x in (2, 5, 8, 11)), 'data get block 11 306 2',
            'execute if block 2 307 2 ic2:induction_furnace{eu:0,progress:0}'
            ' unless items block 2 307 2 container.0 * unless items block 2 307 2 container.2 *'
            ' if items block 2 307 2 container.1 minecraft:diamond if items block 2 307 2 container.3 minecraft:gold_ingot'
            ' if block 5 307 2 ic2:induction_furnace{eu:0,progress:0,Items:[{Slot:1b,id:"minecraft:diamond",count:64}]}'
            ' if items block 5 307 2 container.0 minecraft:diamond_ore if items block 5 307 2 container.3 minecraft:iron_ingot'
            ' if block 8 307 2 ic2:solid_canner{eu:0,Items:[{Slot:1b,id:"ic2:filled_tin_can",count:2}]}'
            ' unless items block 8 307 2 container.0 * unless items block 8 307 2 container.2 *'
            ' if block 11 307 2 ic2:solid_canner{eu:0} if items block 11 306 2 container.0 ic2:mox_fuel_rod'
            ' unless items block 11 307 2 container.1 * run say IC2_PROCESSING_ITEMS')
    require(game, "IC2_PROCESSING_FLUIDS",
            *(f"data get block {x} 307 6" for x in (2, 5, 8, 11)),
            'execute if block 2 307 6 ic2:fluid_bottler{eu:0,tank:1000,fluid:"minecraft:water"}'
            ' unless items block 2 307 6 container.0 * if items block 2 307 6 container.1 minecraft:bucket'
            ' if block 5 307 6 ic2:fluid_bottler{eu:0,tank:500,fluid:"ic2:coolant",'
            'Items:[{Slot:1b,id:"ic2:coolant_cell",count:1},{Slot:2b,id:"ic2:fluid_cell",count:1}]}'
            ' if block 8 307 6 ic2:fluid_bottler{eu:2,progress:0,tank:7001,fluid:"minecraft:water"}'
            ' if items block 8 307 6 container.0 ic2:water_cell unless items block 8 307 6 container.1 *'
            ' if block 11 307 6 ic2:fluid_bottler{eu:0,tank:3000,fluid:"ic2:biogas"}'
            ' if items block 11 307 6 container.1 ic2:jetpack[minecraft:custom_data~{ic2Tank:30000,marker:77}]'
            ' unless items block 11 307 6 container.2 * run say IC2_PROCESSING_FLUIDS')
    require(game, "IC2_PROCESSING_TOOLS",
            *(f"data get block {x} 307 10" for x in (2, 5, 8, 11)),
            'execute if block 2 307 10 ic2:blast_furnace{ic2Water:0,ic2Progress:0}'
            ' if items block 2 307 10 container.1 ic2:steel_ingot if items block 2 307 10 container.4 ic2:slag'
            ' if block 5 307 10 ic2:centrifuge{ic2Energy:0,ic2Progress:0}'
            ' if items block 5 307 10 container.1 ic2:small_gold_dust if items block 5 307 10 container.4 ic2:iron_dust'
            ' if items block 5 307 10 container.5 ic2:stone_dust'
            ' if block 8 307 10 ic2:block_cutter{ic2Energy:4,ic2Progress:0}'
            ' if items block 8 307 10 container.0 minecraft:obsidian unless items block 8 307 10 container.1 *'
            ' if block 11 307 10 ic2:block_cutter{ic2Energy:0,Items:[{Slot:1b,id:"ic2:obsidian_plate",count:4}]}'
            ' if items block 11 307 10 container.2 ic2:diamond_block_cutting_blade run say IC2_PROCESSING_TOOLS')
    require(game, "IC2_PROCESSING_TANKS",
            *(f"data get block {x} 317 2" for x in (2, 4, 5, 6, 8, 11)),
            'execute if block 2 317 2 ic2:ore_washing_plant{ic2Energy:0,ic2Water:1000,'
            'Items:[{Slot:4b,id:"ic2:small_iron_dust",count:2}]}'
            ' if items block 2 317 2 container.1 ic2:purified_iron if items block 2 317 2 container.5 ic2:stone_dust'
            ' if items block 2 317 2 container.6 minecraft:bucket unless items block 2 317 2 container.2 *'
            ' if block 5 317 2 ic2:ore_washing_plant{ic2Water:1000}'
            ' if block 4 317 2 ic2:iron_tank{ic2Amount:1000} if block 6 317 2 ic2:iron_tank{ic2Amount:0}'
            ' if block 8 317 2 ic2:blast_furnace{ic2Water:1000} if items block 8 317 2 container.6 ic2:fluid_cell'
            ' if block 11 317 2 ic2:solid_canner{eu:2,progress:0} if items block 11 317 2 container.0 minecraft:cookie'
            ' if items block 11 317 2 container.2 ic2:tin_can run say IC2_PROCESSING_TANKS')
    require(game, "IC2_PROCESSING_COMPRESSOR",
            *(f"data get block {x} 317 6" for x in (2, 4, 5, 6, 8, 9, 10)),
            'execute if block 2 317 6 ic2:compressor{ic2Energy:0,Items:[{Slot:6b,id:"minecraft:bucket",count:2}]}'
            ' if items block 2 317 6 container.0 ic2:fluid_cell if items block 2 317 6 container.1 minecraft:snow_block'
            ' if block 5 317 6 ic2:compressor{ic2Energy:0} if items block 5 317 6 container.1 minecraft:snowball'
            ' if block 4 317 6 ic2:pump{ic2Amount:0} if block 6 317 6 ic2:pump{ic2Amount:0}'
            ' if block 9 317 6 ic2:compressor{ic2Energy:2,ic2Progress:0} unless items block 9 317 6 container.1 *'
            ' if block 8 317 6 ic2:pump{ic2Amount:999} if block 10 317 6 ic2:iron_tank{ic2Amount:1000}'
            ' run say IC2_PROCESSING_COMPRESSOR')
    print("PASS induction lanes, solid canner, fluid bottler, blast heat, centrifuge, blade hardness, ore washer and compressor pumps", flush=True)


def liquid_slots(game):
    # Direct 1.12.2 observations of TileEntityLiquidHeatExchanger, tools/legacy/cells.py.
    readings=[(0,1000,0),(999,1999,0),(1000,2000,0),(1500,2000,500),(1999,2000,999),(2000,2000,1000)]
    for x,(initial,_,_) in enumerate(readings,2):
        game.batch(f'setblock {x} 309 3 ic2:liquid_heat_exchanger{{ic2HotCoolant:{initial}}}',
                   f'item replace block {x} 309 3 container.10 with ic2:hot_coolant_cell[custom_data={{mark:{x}}}]')
    game.batch('setblock 2 309 7 ic2:ore_washing_plant{ic2Water:7999}',
               'item replace block 2 309 7 container.2 with ic2:water_cell[custom_data={mark:12}]',
               'setblock 4 309 7 ic2:blast_furnace{ic2Water:7623}',
               'item replace block 4 309 7 container.2 with ic2:air_cell[custom_data={mark:13}]',
               'setblock 6 309 7 ic2:ore_washing_plant{ic2Water:7999}',
               'item replace block 6 309 7 container.2 with minecraft:water_bucket',
               'setblock 8 309 7 ic2:ore_washing_plant{ic2Water:7999}',
               'item replace block 8 309 7 container.2 with ic2:water_cell 2')
    game.sprint(5)
    for x,(_,amount,left) in enumerate(readings,2):
        pos=f'{x} 309 3'
        condition=(f'if items block {pos} container.11 ic2:fluid_cell[custom_data={{mark:{x}}}]'
                   f' unless items block {pos} container.10 *')
        if left:
            target=(f'ic2:hot_coolant_cell[custom_data={{mark:{x}}}]' if left==1000 else
                    'ic2:universal_cell[ic2:cell_contents={fluid:"ic2:hot_coolant",amount:'+str(left)+
                    ',auto_model:true},custom_data={mark:'+str(x)+'}]')
            condition=f'if items block {pos} container.10 {target} unless items block {pos} container.11 *'
        marker=f'IC2_TRANSFER_{x}'
        require(game,marker,'data get block '+pos,
                f'execute if block {pos} ic2:liquid_heat_exchanger{{ic2HotCoolant:{amount}}} {condition} run say {marker}')
    require(game,'IC2_INPUT_REM',*(f'data get block {x} 309 7' for x in (2,4,6,8)),
            'execute if block 2 309 7 ic2:ore_washing_plant{ic2Water:8000}'
            ' if items block 2 309 7 container.2 ic2:partial_water_cell[custom_data={mark:12,ic2CropMb:999}]'
            ' if block 4 309 7 ic2:blast_furnace{ic2Water:8000}'
            ' if items block 4 309 7 container.2 ic2:universal_cell[custom_data={mark:13},'
            'ic2:cell_contents={fluid:"ic2:air",amount:623,auto_model:true}]'
            ' if block 6 309 7 ic2:ore_washing_plant{ic2Water:7999} if items block 6 309 7 container.2 minecraft:water_bucket'
            ' if block 8 309 7 ic2:ore_washing_plant{ic2Water:7999,Items:[{Slot:2b,count:2}]} run say IC2_INPUT_REM')
    game.batch('data merge block 2 309 7 {ic2Water:7001}','data merge block 4 309 7 {ic2Water:7377}')
    game.sprint(3)
    require(game,'IC2_INPUT_RETURN','data get block 2 309 7','data get block 4 309 7',
            'execute if block 2 309 7 ic2:ore_washing_plant{ic2Water:8000}'
            ' unless items block 2 309 7 container.2 * if items block 2 309 7 container.6 ic2:fluid_cell[custom_data={mark:12}]'
            ' if block 4 309 7 ic2:blast_furnace{ic2Water:8000} unless items block 4 309 7 container.2 *'
            ' if items block 4 309 7 container.6 ic2:fluid_cell[custom_data={mark:13}] run say IC2_INPUT_RETURN')
    game.batch('fill 1 309 2 9 309 8 air')
    print('PASS six real heat-exchanger references, air and water partial cells, blocked buckets and stacks',flush=True)
