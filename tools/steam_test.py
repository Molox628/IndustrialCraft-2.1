"""Steam and liquid-fuel checks inside generation_test's frozen disposable test chunk."""
from equipment_test import require


def verify(game):
    def check(name, z, xs, command):
        marker = "IC2_" + name
        require(game, marker, *(f"data get block {x} 224 {z}" for x in xs),
                f"execute {command} run say {marker}")

    game.batch(
        'fill 1 224 1 14 224 14 minecraft:air',
        'setblock 2 224 2 ic2:geo_generator',
        'item replace block 2 224 2 container.0 with minecraft:water_bucket',
        'setblock 5 224 2 ic2:geo_generator',
        'item replace block 5 224 2 container.0 with ic2:jetpack[minecraft:custom_data={ic2Tank:1377}]',
        'setblock 8 224 2 ic2:geo_generator{ic2Energy:2399,ic2Fluid:1000}',
        'item replace block 8 224 2 container.0 with ic2:water_cell',
        'setblock 11 224 2 ic2:water_generator{ic2Energy:4}',
        'item replace block 11 224 2 container.0 with ic2:water_cell 2',
        'setblock 2 224 5 ic2:semifluid_generator{energy:32000}',
        'item replace block 2 224 5 container.0 with ic2:jetpack[minecraft:custom_data={ic2Tank:30000,serial:7}]',
        'setblock 5 224 5 ic2:semifluid_generator',
        'item replace block 5 224 5 container.0 with ic2:jetpack[minecraft:custom_data={ic2Tank:10,serial:8}]',
        'setblock 8 224 5 ic2:semifluid_generator',
        'item replace block 8 224 5 container.0 with ic2:jetpack[minecraft:custom_data={ic2Tank:147,serial:9}]',
        'item replace block 8 224 5 container.1 with minecraft:diamond',
        'setblock 11 224 5 ic2:semifluid_generator{in:"ic2:biomass",amount:6}',
        'item replace block 11 224 5 container.0 with ic2:biomass_cell')
    game.batch(
        'setblock 2 224 8 ic2:fluid_heat_generator',
        'item replace block 2 224 8 container.0 with ic2:biomass_cell',
        'setblock 5 224 8 ic2:fluid_heat_generator[facing=east]',
        'item replace block 5 224 8 container.0 with ic2:jetpack[minecraft:custom_data={ic2Tank:10,serial:10}]',
        'setblock 6 224 8 ic2:stirling_generator[facing=west]',
        'setblock 8 224 8 ic2:fermenter{out:"ic2:biogas",stored:1000}',
        'item replace block 8 224 8 container.2 with ic2:jetpack[minecraft:custom_data={ic2Tank:29000,serial:11}]',
        'setblock 11 224 8 ic2:condenser{out:"ic2:distilled_water",stored:1000}',
        'item replace block 11 224 8 container.2 with ic2:jetpack[minecraft:custom_data={ic2Tank:26}]',
        'setblock 1 224 11 ic2:solid_heat_generator[facing=east]{ic2Fuel:200}',
        'setblock 2 224 11 ic2:fermenter[facing=west]{heat:3900}',
        'item replace block 2 224 11 container.0 with ic2:biomass_cell[minecraft:custom_data={serial:12}]',
        'item replace block 2 224 11 container.2 with ic2:jetpack[minecraft:custom_data={ic2Tank:1,serial:13}]',
        'setblock 5 224 11 ic2:semifluid_generator',
        'item replace block 5 224 11 container.0 with ic2:jetpack[minecraft:custom_data={ic2Tank:30001}]',
        'setblock 7 224 11 ic2:batbox[facing=east]{ic2Energy:160}')
    for x in (8, 11):
        game.batch(f'setblock {x} 224 11 ic2:condenser{{in:"ic2:steam",amount:10000}}',
                   *(f'item replace block {x} 224 11 container.{slot} with ic2:heat_vent' for slot in range(4, 8)))
    # Two stages. 2000 mB superheated steam pass through the high-pressure turbine,
    # then 1800 mB reach the condenser. Both drive a generator on the output face.
    game.batch(
        'setblock 2 224 14 ic2:steam_kinetic_generator[facing=north]{in:"ic2:superheated_steam",amount:2000}',
        'setblock 3 224 14 ic2:steam_kinetic_generator[facing=north]',
        'setblock 4 224 14 ic2:condenser',
        'item replace block 2 224 14 container.4 with ic2:steam_turbine',
        'item replace block 3 224 14 container.4 with ic2:steam_turbine',
        'setblock 2 224 13 ic2:kinetic_generator[facing=south]',
        'setblock 3 224 13 ic2:kinetic_generator[facing=south]',
        'setblock 9 224 14 ic2:fluid_heat_generator[facing=east]{in:"c:fuel",amount:5}',
        'setblock 10 224 14 ic2:steam_generator{pressure:220,flow:1,temperature:374.0f,in:"ic2:distilled_water",amount:4}',
        'setblock 11 224 14 ic2:steam_kinetic_generator',
        'item replace block 11 224 14 container.4 with ic2:steam_turbine',
        'setblock 12 224 14 ic2:condenser')
    game.sprint(25)
    check("GEOTHERMAL_SAFETY", 2, (2, 5, 8, 11),
          'if block 2 224 2 ic2:geo_generator{ic2Fluid:0,ic2Energy:0}'
          ' if items block 2 224 2 container.0 minecraft:water_bucket'
          ' if block 5 224 2 ic2:geo_generator{ic2Fluid:0,ic2Energy:0}'
          ' if items block 5 224 2 container.0 ic2:jetpack[minecraft:custom_data~{ic2Tank:1377}]'
          ' if block 8 224 2 ic2:geo_generator{ic2Fluid:1000,ic2Energy:2399}'
          ' if items block 8 224 2 container.0 ic2:water_cell'
          ' if block 11 224 2 ic2:water_generator{ic2Fuel:0,Items:[{Slot:0b,count:2}]}')
    check("GAS_PACK", 5, (2, 5, 8, 11),
          'if block 2 224 5 ic2:semifluid_generator{energy:32000,amount:10000,in:"ic2:biogas"}'
          ' if items block 2 224 5 container.0 ic2:jetpack[minecraft:custom_data~{ic2Tank:20000,serial:7}]'
          ' unless items block 2 224 5 container.1 *'
          ' if block 5 224 5 ic2:semifluid_generator{energy:320,amount:0,fuel:0}'
          ' unless items block 5 224 5 container.0 *'
          ' if items block 5 224 5 container.1 ic2:jetpack[minecraft:custom_data~{ic2Tank:0,serial:8}]'
          ' if block 8 224 5 ic2:semifluid_generator{energy:0,amount:0}'
          ' if items block 8 224 5 container.0 ic2:jetpack[minecraft:custom_data~{ic2Tank:147,serial:9}]'
          ' if items block 8 224 5 container.1 minecraft:diamond'
          ' if block 11 224 5 ic2:semifluid_generator{energy:48,amount:0}'
          ' if items block 11 224 5 container.0 ic2:biomass_cell')
    check("GAS_HEAT", 8, (2, 5, 6, 8, 11),
          'if block 2 224 8 ic2:fluid_heat_generator{amount:0,heat:0}'
          ' if items block 2 224 8 container.0 ic2:biomass_cell'
          ' if block 5 224 8 ic2:fluid_heat_generator{amount:0,heat:0}'
          ' if items block 5 224 8 container.1 ic2:jetpack[minecraft:custom_data~{ic2Tank:0,serial:10}]'
          ' if block 6 224 8 ic2:stirling_generator{ic2Energy:320}'
          ' if block 8 224 8 ic2:fermenter{stored:0}'
          ' unless items block 8 224 8 container.2 *'
          ' if items block 8 224 8 container.3 ic2:jetpack[minecraft:custom_data~{ic2Tank:30000,serial:11}]'
          ' if block 11 224 8 ic2:condenser{stored:1000}'
          ' if items block 11 224 8 container.2 ic2:jetpack[minecraft:custom_data~{ic2Tank:26}]')
    check("FERMENT_AND_CONDENSE", 11, (1, 2, 5, 7, 8, 11),
          'if block 2 224 11 ic2:fermenter{amount:980,stored:0,progress:20}'
          ' if items block 2 224 11 container.1 ic2:fluid_cell[minecraft:custom_data~{serial:12}]'
          ' if items block 2 224 11 container.2 ic2:jetpack[minecraft:custom_data~{ic2Tank:401,serial:13}]'
          ' if block 5 224 11 ic2:semifluid_generator{amount:0,energy:0}'
          ' if items block 5 224 11 container.0 ic2:jetpack[minecraft:custom_data~{ic2Tank:30001}]'
          ' if block 7 224 11 ic2:batbox{ic2Energy:0}'
          ' if block 8 224 11 ic2:condenser{energy:0,amount:0,stored:100,progress:0,out:"ic2:distilled_water"}'
          ' if block 11 224 11 ic2:condenser{energy:0,amount:10000,stored:0,progress:0}')
    check("STEAM_STAGES", 14, (2, 3, 4, 9, 10, 11, 12),
          'if block 2 224 14 ic2:steam_kinetic_generator{amount:0,stored:0,progress:0}'
          ' if block 3 224 14 ic2:steam_kinetic_generator{amount:0,stored:1,progress:100}'
          ' if block 4 224 14 ic2:condenser{amount:0,progress:1800}'
          ' if block 2 224 13 ic2:kinetic_generator{ic2Energy:0}'
          ' if block 3 224 13 ic2:kinetic_generator{ic2Energy:0}'
          ' if block 10 224 14 ic2:steam_generator{scale:0,amount:0}'
          ' if block 11 224 14 ic2:steam_kinetic_generator{amount:0,stored:0,progress:0}'
          ' if block 12 224 14 ic2:condenser{amount:0,progress:400}')
    # Pre-26.4.10 saves may already contain converted EU. Preserve these once, including
    # the original oversized packet marker, without granting a buffer to new steam pulses.
    game.batch('data merge block 2 224 13 {ic2Energy:2000,ic2Packet:2000}',
               'data merge block 3 224 13 {ic2Energy:1000,ic2Packet:1000}',
               'clone 2 224 13 3 224 13 5 224 13 replace move')
    check("STEAM_PACKET_RELOAD", 13, (5, 6),
          'if block 5 224 13 ic2:kinetic_generator{ic2Energy:2000}'
          ' if block 6 224 13 ic2:kinetic_generator{ic2Energy:1000}')
    game.batch(
        'fill 1 224 1 14 224 14 minecraft:air',
        'setblock 2 224 2 ic2:steam_kinetic_generator{in:"ic2:superheated_steam",amount:500}',
        'item replace block 2 224 2 container.4 with ic2:steam_turbine',
        'setblock 2 224 1 ic2:condenser',
        'setblock 3 224 2 ic2:steam_kinetic_generator',
        'setblock 2 224 5 ic2:solid_heat_generator',
        'item replace block 2 224 5 container.0 with ic2:filled_fuel_can[minecraft:custom_data={value:40}]',
        'setblock 5 224 5 ic2:solid_heat_generator',
        'item replace block 5 224 5 container.0 with ic2:filled_fuel_can[minecraft:custom_data={value:8001}]',
        'setblock 8 224 5 ic2:solid_heat_generator',
        'item replace block 8 224 5 container.0 with ic2:scrap',
        'item replace block 8 224 5 container.1 with ic2:ashes 64',
        'setblock 11 224 5 ic2:solid_heat_generator',
        'item replace block 11 224 5 container.0 with minecraft:lava_bucket',
        'setblock 2 224 8 ic2:steam_repressurizer{in:"ic2:steam",amount:30,heat:10}',
        'setblock 5 224 8 ic2:steam_repressurizer{out:"c:steam",stored:160}',
        'setblock 8 224 8 ic2:solid_heat_generator[facing=east]{ic2HeatReserve:120}',
        'setblock 9 224 8 ic2:stirling_generator[facing=west]')
    game.sprint(25)
    check("STEAM_FACE_ORDER", 2, (2, 3),
          'if block 2 224 2 ic2:steam_kinetic_generator{amount:0}'
          ' if block 2 224 1 ic2:condenser{amount:0,progress:500}'
          ' if block 3 224 2 ic2:steam_kinetic_generator{amount:0}')
    check("SOLID_FUEL_CAN", 5, (2, 5, 8, 11),
          'if block 2 224 5 ic2:solid_heat_generator{ic2FullFuel:20,ic2Fuel:0,ic2Heat:20,ic2HeatReserve:380}'
          ' if items block 2 224 5 container.0 ic2:empty_fuel_can'
          ' if block 5 224 5 ic2:solid_heat_generator{ic2FullFuel:0,ic2Heat:0}'
          ' if items block 5 224 5 container.0 ic2:filled_fuel_can[minecraft:custom_data~{value:8001}]'
          ' if block 8 224 5 ic2:solid_heat_generator{ic2FullFuel:0,ic2Heat:0}'
          ' if items block 8 224 5 container.0 ic2:scrap'
          ' if block 11 224 5 ic2:solid_heat_generator{ic2FullFuel:0,ic2Heat:0}'
          ' if items block 11 224 5 container.0 minecraft:lava_bucket')
    check("STEAM_PROVIDER", 8, (2, 5, 8, 9),
          'if block 2 224 8 ic2:steam_repressurizer{in:"ic2:steam",amount:30,heat:10,stored:0}'
          ' if block 5 224 8 ic2:steam_repressurizer{out:"c:steam",stored:160}'
          ' if block 8 224 8 ic2:solid_heat_generator{ic2HeatReserve:0,ic2Heat:0}'
          ' if block 9 224 8 ic2:stirling_generator{ic2Energy:60}')
    game.batch('fill 1 224 1 14 224 14 minecraft:air')
    # Move the machines through the vanilla block-entity save/load path partway through a cycle.
    # The short tail of a fuel batch cannot buy a full extra second of heat.
    for x, amount, timer in ((1, 11, 0), (4, 1, 0), (7, 1, 19)):
        game.batch(f'setblock {x} 224 2 ic2:fluid_heat_generator[facing=east]'
                   f'{{in:"ic2:biogas",amount:{amount},timer:{timer}}}',
                   f'setblock {x+1} 224 2 ic2:stirling_generator[facing=west]')
    game.batch(
        'setblock 10 224 2 ic2:manual_kinetic_generator{ic2KU:3}',
        'setblock 11 224 2 ic2:kinetic_generator[facing=west]',
        'setblock 1 224 5 ic2:fluid_heat_generator[facing=east]{heat:100}',
        'setblock 2 224 5 ic2:steam_generator{flow:1,temperature:100.0f,scale:99999,in:"minecraft:water",amount:2}',
        'setblock 3 224 5 ic2:tank',
        'setblock 5 224 5 ic2:fluid_heat_generator[facing=east]{heat:1200}',
        'setblock 6 224 5 ic2:steam_generator{pressure:220,flow:6,temperature:374.0f,in:"ic2:distilled_water",amount:7}',
        'setblock 7 224 5 ic2:tank',
        'setblock 9 224 5 ic2:fluid_heat_generator[facing=east]{heat:100}',
        'setblock 10 224 5 ic2:steam_generator{flow:2,in:"minecraft:water",amount:5}',
        'setblock 11 224 5 ic2:tank',
        'setblock 2 224 8 ic2:steam_kinetic_generator{in:"ic2:steam",amount:1000,out:"ic2:distilled_water",stored:1000,timer:19}',
        'item replace block 2 224 8 container.4 with ic2:steam_turbine',
        'setblock 3 224 8 ic2:condenser')
    game.sprint(5)
    check("STEAM_PARTIAL", 2, (1, 2, 4, 5, 7, 8, 10, 11),
          'if block 1 224 2 ic2:fluid_heat_generator{amount:11}'
          ' unless block 1 224 2 ic2:fluid_heat_generator{timer:0}'
          ' unless block 2 224 2 ic2:stirling_generator{ic2Energy:0}'
          ' if block 4 224 2 ic2:fluid_heat_generator{timer:0,amount:0}'
          ' if block 5 224 2 ic2:stirling_generator{ic2Energy:32}'
          ' if block 8 224 2 ic2:stirling_generator{ic2Energy:0}'
          ' if block 11 224 2 ic2:kinetic_generator{ic2Energy:0,ic2Fraction:0.75d}')
    check("STEAM_THRESHOLDS", 5, (2, 3, 6, 7, 10, 11),
          'if block 2 224 5 ic2:steam_generator{scale:100000,amount:1}'
          ' if block 3 224 5 ic2:tank{ic2FluidId:"ic2:steam",ic2Amount:100}'
          ' if block 6 224 5 ic2:steam_generator{scale:0,amount:1,pressure:220,flow:6}'
          ' if block 7 224 5 ic2:tank{ic2FluidId:"ic2:superheated_steam",ic2Amount:600}'
          ' if block 10 224 5 ic2:steam_generator{scale:0,amount:3}'
          ' if block 11 224 5 ic2:tank{ic2FluidId:"minecraft:water",ic2Amount:2}')
    check("STEAM_FULL_TURBINE", 8, (2, 3),
          'if block 2 224 8 ic2:steam_kinetic_generator{waterBlocked:1b,throttled:1b,stored:1000,progress:100,amount:0}'
          ' unless block 3 224 8 ic2:condenser{amount:0}')
    game.batch(
        'clone 1 224 2 2 224 2 1 224 3 replace move',
        'clone 11 224 2 11 224 2 12 224 2 replace move',
        'setblock 11 224 2 ic2:manual_kinetic_generator{ic2KU:1}',
        'data merge block 1 224 5 {heat:500}',
        'data merge block 2 224 8 {in:"ic2:steam",amount:100}')
    game.sprint(2)
    check("STEAM_SHUTOFF", 5, (1, 2),
          'if block 1 224 5 ic2:fluid_heat_generator{heat:500}'
          ' if block 2 224 5 ic2:steam_generator{scale:100000,amount:1}')
    check("STEAM_HELD", 8, (2,),
          'if block 2 224 8 ic2:steam_kinetic_generator{waterBlocked:1b,amount:100,progress:100}')
    game.batch('data merge block 2 224 8 {stored:0}')
    game.sprint(18)
    check("STEAM_RESUME", 3, (1, 2),
          'if block 1 224 3 ic2:fluid_heat_generator{timer:0,amount:0,heat:0}'
          ' if block 2 224 3 ic2:stirling_generator{ic2Energy:352}'
          ' if block 12 224 2 ic2:kinetic_generator{ic2Energy:1,ic2Fraction:0.0d}')
    check("STEAM_UNBLOCKED", 8, (2, 3),
          'if block 2 224 8 ic2:steam_kinetic_generator{waterBlocked:0b,amount:0,progress:10,stored:1}'
          ' if items block 2 224 8 container.4 ic2:steam_turbine[minecraft:damage=2]'
          ' if block 3 224 8 ic2:condenser{amount:0,progress:990}')
    game.batch('fill 1 224 1 14 224 14 minecraft:air')
    # Overheat only in this disposable world. IC2 heat blasts are strongly absorbed by stone.
    game.batch(
        'fill 6 223 10 8 225 12 minecraft:stone',
        'setblock 6 224 11 ic2:fluid_heat_generator[facing=east]{heat:1}',
        'setblock 7 224 11 ic2:steam_generator{temperature:500.0f}',
        'setblock 11 224 11 ic2:steam_kinetic_generator{in:"ic2:steam",amount:311,timer:0}',
        'item replace block 11 224 11 container.4 with ic2:steam_turbine',
        'setblock 2 224 11 ic2:steam_kinetic_generator[facing=north]{in:"ic2:superheated_steam",amount:2000}',
        'item replace block 2 224 11 container.4 with ic2:steam_turbine',
        'setblock 2 224 10 ic2:kinetic_generator[facing=south]',
        'setblock 2 224 9 ic2:mfsu[facing=north]',
        'setblock 3 224 11 ic2:condenser')
    game.sprint(6)
    check("STEAM_BURST", 11, (6, 7, 8, 11),
          'if block 7 224 11 minecraft:air'
          ' if block 6 224 11 ic2:fluid_heat_generator{heat:0}'
          ' if block 8 224 11 minecraft:stone'
          ' if block 7 223 11 minecraft:stone if block 7 225 11 minecraft:stone'
          ' if block 11 224 11 ic2:steam_kinetic_generator{venting:1b,amount:0,progress:31}')
    require(game, "IC2_TURBINE_COLD", 'data get block 2 224 10', 'data get block 2 224 9',
            'execute if block 2 224 10 ic2:kinetic_generator{ic2Energy:0}'
            ' if block 2 224 9 ic2:mfsu{ic2Energy:0} run say IC2_TURBINE_COLD')
    game.batch('data merge block 2 224 11 {in:"ic2:superheated_steam",amount:2000}')
    game.sprint(4)
    require(game, "IC2_TURBINE_PACKET", 'data get block 2 224 10', 'data get block 2 224 9',
            'execute if block 2 224 10 ic2:kinetic_generator{ic2Energy:0}'
            ' if block 2 224 9 ic2:mfsu{ic2Energy:2000} run say IC2_TURBINE_PACKET')
    game.batch('fill 6 223 10 8 225 12 minecraft:air', 'fill 1 224 1 14 224 14 minecraft:air')
    print("PASS boiler rupture, thermal shielding, steam vent and 2000 EU turbine packet to MFSU", flush=True)
    print("PASS scale cutoff, warmup, 220 bar, turbine flooding and restart, short fuel batches, peak and fractional EU reload", flush=True)
    print("PASS solid fuel cans, saved heat reserve, full ash slot and missing external steam provider", flush=True)
    print("PASS jetpack gas, partial/blocked containers, legacy biomass, geothermal guards and watermill stacks", flush=True)
    print("PASS powered vents, fermentation, pressure boiler, two-stage steam, KU transfer and condensate balance", flush=True)
