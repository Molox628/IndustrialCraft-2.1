"""Check fluid containers, visible item slots and thermal generators in a real ticking world."""
from equipment_test import require
import steam_test


def verify(game):
    game.batch(
        'setblock 2 224 2 ic2:geo_generator{ic2Energy:2400}',
        'item replace block 2 224 2 container.0 with ic2:lava_cell 3',
        'setblock 5 224 2 ic2:geo_generator{ic2Energy:2400}',
        'item replace block 5 224 2 container.0 with ic2:lava_cell',
        'item replace block 5 224 2 container.1 with minecraft:bucket 16',
        'setblock 8 224 2 ic2:water_generator{ic2Energy:4}',
        'item replace block 8 224 2 container.0 with minecraft:water_bucket',
        'setblock 11 224 2 ic2:water_generator{ic2Energy:4}',
        'item replace block 11 224 2 container.0 with ic2:water_cell',
        'setblock 2 224 5 ic2:stirling_kinetic_generator{ic2Output:2000,ic2StirlingWater:1b}',
        'item replace block 2 224 5 container.0 with ic2:water_cell 3',
        'item replace block 2 224 5 container.2 with ic2:fluid_cell 3',
        'setblock 5 224 5 ic2:condenser{out:"ic2:distilled_water",stored:1000}',
        'item replace block 5 224 5 container.2 with minecraft:bucket',
        'setblock 8 224 5 ic2:fermenter{out:"ic2:biogas",stored:2000}',
        'item replace block 8 224 5 container.0 with ic2:biomass_cell 3',
        'item replace block 8 224 5 container.2 with ic2:fluid_cell 3',
        'setblock 11 224 5 ic2:semifluid_generator{energy:32000}',
        'item replace block 11 224 5 container.0 with ic2:biogas_cell 4',
        'setblock 2 224 8 ic2:steam_generator{pressure:900,flow:1100}',
        'item replace block 2 224 8 container.0 with ic2:water_cell',
        'setblock 5 224 8 ic2:condenser{out:"ic2:distilled_water",stored:1000}',
        'item replace block 5 224 8 container.2 with minecraft:diamond',
        'setblock 8 224 8 ic2:solid_heat_generator',
        'item replace block 8 224 8 container.0 with minecraft:coal 2',
        'setblock 11 224 8 ic2:steam_kinetic_generator{out:"ic2:distilled_water",stored:1000}',
        'item replace block 11 224 8 container.2 with ic2:fluid_cell')
    game.sprint(8)
    for z, conditions in [
        (2, 'if block 2 224 2 ic2:geo_generator{ic2Fluid:3000,Items:[{Slot:1b,id:"ic2:fluid_cell",count:3}]} '
            'unless items block 2 224 2 container.0 * '
            'if block 5 224 2 ic2:geo_generator{ic2Fluid:0} if items block 5 224 2 container.0 ic2:lava_cell '
            'if block 8 224 2 ic2:water_generator{ic2Fuel:500,ic2Rate:1} if items block 8 224 2 container.0 minecraft:bucket '
            'if block 11 224 2 ic2:water_generator{ic2Fuel:500,ic2Rate:1} if items block 11 224 2 container.0 ic2:fluid_cell '),
        (5, 'if block 2 224 5 ic2:stirling_kinetic_generator{ic2Fluid:2000,ic2Output:0,Items:['
            '{Slot:0b,count:1},{Slot:1b,id:"ic2:fluid_cell",count:2},{Slot:2b,count:1},{Slot:3b,id:"ic2:hot_water_cell",count:2}]} '
            'if block 5 224 5 ic2:condenser{stored:0} if items block 5 224 5 container.3 ic2:distilled_water_bucket '
            'if block 8 224 5 ic2:fermenter{amount:3000,stored:0,Items:[{Slot:1b,count:3},{Slot:2b,count:1},{Slot:3b,id:"ic2:biogas_cell",count:2}]} '
            'if block 11 224 5 ic2:semifluid_generator{amount:4000,energy:32000,Items:[{Slot:1b,id:"ic2:fluid_cell",count:4}]} '),
        (8, 'if block 2 224 8 ic2:steam_generator{pressure:300,flow:1000,amount:0} '
            'if items block 2 224 8 container.0 ic2:water_cell '
            'if block 5 224 8 ic2:condenser{stored:1000} if items block 5 224 8 container.2 minecraft:diamond '
            'if block 8 224 8 ic2:solid_heat_generator{ic2Fuel:391,ic2FullFuel:400,ic2Heat:20,ic2HeatReserve:160,Items:[{Slot:0b,count:1}]} '
            'if block 11 224 8 ic2:steam_kinetic_generator{stored:1000} if items block 11 224 8 container.2 ic2:fluid_cell ')
    ]:
        name=f'IC2_GEN_CONTAINERS_{z}'
        require(game,name,*(f'data get block {x} 224 {z}' for x in (2,5,8,11)),f'execute {conditions}run say {name}')
    print("PASS lava, water, coolant, biogas and distillate containers, full outputs, legacy hidden items and boiler bounds", flush=True)
    # One hot face per source, including floor and ceiling heaters. The receivers both face the source.
    sources=(
        ('rt_heat_generator','Items:[{Slot:0b,id:"ic2:rtg_pellet",count:1}]'),
        ('solid_heat_generator','ic2Fuel:40,ic2FullFuel:40'),
        ('fluid_heat_generator','in:"ic2:biogas",amount:1000'),
        ('electric_heat_generator','ic2Energy:1000,Items:[{Slot:0b,id:"ic2:coil",count:1}]'))
    for z,(source,data) in zip((2,5,8,11),sources):
        game.batch(f'setblock 6 230 {z} ic2:{source}[facing=east]{{{data}}}',
                   f'setblock 5 230 {z} ic2:stirling_generator[facing=east]',
                   f'setblock 7 230 {z} ic2:stirling_generator[facing=west]',
                   f'setblock 10 230 {z} ic2:{source}[facing=up]{{{data}}}',
                   f'setblock 10 229 {z} ic2:stirling_generator[facing=up]',
                   f'setblock 10 231 {z} ic2:stirling_generator[facing=down]')
    game.sprint(18)
    for z,(source,_) in zip((2,5,8,11),sources):
        token='IC2_HU_'+source.upper()
        require(game,token,*(f'data get block {x} {y} {z}' for x,y in ((5,230),(6,230),(7,230),(10,229),(10,230),(10,231))),
                f'execute if block 5 230 {z} ic2:stirling_generator{{ic2Energy:0}} '
                f'unless block 7 230 {z} ic2:stirling_generator{{ic2Energy:0}} '
                f'if block 10 229 {z} ic2:stirling_generator{{ic2Energy:0}} '
                f'unless block 10 231 {z} ic2:stirling_generator{{ic2Energy:0}} run say {token}')
    print('PASS four directional heat sources with paired horizontal and vertical receivers', flush=True)

    game.batch(
        'setblock 2 226 12 ic2:stirling_kinetic_generator[facing=east]{ic2Output:1000}',
        'item replace block 2 226 12 container.2 with ic2:fluid_cell',
        'setblock 5 226 12 ic2:stirling_kinetic_generator[facing=east]',
        'item replace block 5 226 12 container.0 with ic2:coolant_cell',
        'setblock 8 226 12 ic2:stirling_kinetic_generator[facing=east]',
        'item replace block 8 226 12 container.0 with ic2:water_cell',
        'setblock 7 226 12 ic2:solid_heat_generator[facing=east]{ic2Fuel:100}',
        'setblock 11 226 12 ic2:stirling_kinetic_generator[facing=east]',
        'item replace block 11 226 12 container.0 with minecraft:water_bucket',
        'setblock 12 226 12 ic2:solid_heat_generator[facing=west]{ic2Fuel:100}')
    game.sprint(10)
    require(game,'IC2_STIRLING_WATER',*(f'data get block {x} 226 12' for x in (2,5,8,11)),
            'execute if block 2 226 12 ic2:stirling_kinetic_generator{ic2StirlingWater:1b,ic2Output:0} '
            'if items block 2 226 12 container.3 ic2:hot_coolant_cell '
            'if items block 5 226 12 container.0 ic2:coolant_cell '
            'if block 5 226 12 ic2:stirling_kinetic_generator{ic2Fluid:0} '
            'if block 8 226 12 ic2:stirling_kinetic_generator{ic2Fluid:955,ic2Output:45,ic2KU:540} '
            'if block 11 226 12 ic2:stirling_kinetic_generator{ic2Fluid:1000,ic2Output:0,ic2KU:0} '
            'if items block 11 226 12 container.1 minecraft:bucket run say IC2_STIRLING_WATER')
    print("PASS Stirling water conversion, output-face isolation, old hot coolant recovery", flush=True)
    steam_test.verify(game)
