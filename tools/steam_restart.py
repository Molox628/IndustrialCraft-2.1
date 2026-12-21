"""Restart a temporary 26.4 server with an operating 220-bar steam line."""
import argparse
import os
from pathlib import Path
import tempfile

from equipment_test import require
import server_test
import turbine_test


def inspect(*positions):
    return [f'data get block {x} 224 {z}' for x, z in positions]


def before(game):
    # Warm start. Connect BOTH electric endpoints before steam reaches the turbine.
    # turbine_test below separately covers a new generator and storage under load.
    game.batch('setblock 3 224 6 ic2:mfsu[facing=up]',
               'setblock 3 224 7 ic2:kinetic_generator[facing=south]')
    game.sprint(3)
    # Keep the MFSU's output away from the lower-tier condenser during this test.
    game.batch('setblock 1 224 2 ic2:fluid_heat_generator[facing=east]{in:"ic2:biogas",amount:11}',
               'setblock 2 224 2 ic2:stirling_generator[facing=west]',
               'setblock 4 224 2 ic2:manual_kinetic_generator{ic2KU:3}',
               'setblock 5 224 2 ic2:kinetic_generator[facing=west]',
               'setblock 8 224 2 ic2:fluid_heat_generator[facing=east]{heat:100}',
               'setblock 9 224 2 ic2:steam_generator{in:"minecraft:water",amount:2,temperature:100.0f,scale:99999,flow:1}',
               'setblock 10 224 2 ic2:tank',
               'setblock 2 224 5 ic2:steam_kinetic_generator{in:"ic2:steam",amount:1000,out:"ic2:distilled_water",stored:1000,timer:19}',
               'item replace block 2 224 5 container.4 with ic2:steam_turbine',
               'setblock 3 224 5 ic2:condenser',
               'setblock 5 224 5 ic2:steam_kinetic_generator[facing=east]{in:"ic2:superheated_steam",amount:2000}',
               'item replace block 5 224 5 container.4 with ic2:steam_turbine',
               'setblock 6 224 5 ic2:kinetic_generator[facing=west]',
               'setblock 4 224 5 ic2:condenser',
               # A full 5 mB fuel charge produces 20 pulses. Each 3 mB of distilled water
               # becomes 300 mB of hot steam, yielding 1200 KU and 300 EU on the first stage.
               'setblock 1 224 8 ic2:fluid_heat_generator[facing=east]{in:"c:fuel",amount:5}',
               'setblock 2 224 8 ic2:steam_generator{in:"ic2:distilled_water",amount:60,temperature:374.0f,pressure:220,flow:3}',
               'setblock 3 224 8 ic2:steam_kinetic_generator[facing=north]',
               'item replace block 3 224 8 container.4 with ic2:steam_turbine',
               'setblock 4 224 8 ic2:steam_kinetic_generator[facing=north]',
               'item replace block 4 224 8 container.4 with ic2:steam_turbine',
               'setblock 5 224 8 ic2:condenser')
    game.sprint(5)
    require(game, 'IC2_STOP_STEAM', *inspect((1,2), (2,2), (2,5), (2,8), (3,6), (3,8), (4,8)),
            'execute if block 1 224 2 ic2:fluid_heat_generator{amount:11} unless block 1 224 2 ic2:fluid_heat_generator{timer:0}'
            ' if block 5 224 2 ic2:kinetic_generator{ic2Energy:0,ic2Fraction:0.75d}'
            ' if block 2 224 5 ic2:steam_kinetic_generator{waterBlocked:1b,progress:100,timer:20}'
            ' if block 6 224 5 ic2:kinetic_generator{ic2Energy:0}'
            ' unless block 2 224 8 ic2:steam_generator{amount:0} unless block 2 224 8 ic2:steam_generator{amount:60}'
            ' unless block 3 224 6 ic2:mfsu{ic2Energy:0} run say IC2_STOP_STEAM')
    turbine_test.start(game)
    turbine_test.run(game, 1, 2)
    game.batch('data merge block 2 224 5 {in:"ic2:steam",amount:100}')


def after(game):
    require(game, 'IC2_RELOAD_STEAM', *inspect((2,5), (6,5)),
            'execute if block 5 224 2 ic2:kinetic_generator{ic2Energy:0,ic2Fraction:0.75d}'
            ' if block 2 224 5 ic2:steam_kinetic_generator{waterBlocked:1b,progress:100,timer:20,amount:100}'
            ' if block 6 224 5 ic2:kinetic_generator{ic2Energy:0}'
            ' if block 9 224 2 ic2:steam_generator{scale:100000,amount:1,flow:1}'
            ' if block 10 224 2 ic2:tank{ic2Amount:100} run say IC2_RELOAD_STEAM')
    game.batch('data merge block 2 224 5 {stored:0}','data merge block 4 224 2 {ic2KU:1}')
    turbine_test.run(game, 3, 27)
    game.sprint(70)
    require(game, 'IC2_RESTART_STEAM',
            *inspect((1,2), (2,2), (5,2), (2,5), (3,5), (1,8), (2,8), (3,6), (3,8), (4,8), (5,8)),
            'execute if block 1 224 2 ic2:fluid_heat_generator{amount:0,heat:0,timer:0}'
            ' if block 2 224 2 ic2:stirling_generator{ic2Energy:352}'
            ' if block 5 224 2 ic2:kinetic_generator{ic2Energy:1,ic2Fraction:0.0d}'
            ' if block 2 224 5 ic2:steam_kinetic_generator{progress:10,waterBlocked:0b,stored:1,amount:0}'
            ' if items block 2 224 5 container.4 ic2:steam_turbine[minecraft:damage=2]'
            ' if block 3 224 5 ic2:condenser{progress:990,amount:0}'
            ' if block 1 224 8 ic2:fluid_heat_generator{timer:0,heat:0,amount:0}'
            ' if block 2 224 8 ic2:steam_generator{pressure:220,flow:3,amount:0,scale:0}'
            ' if block 3 224 6 ic2:mfsu{ic2Energy:6000}'
            ' if block 4 224 8 ic2:steam_kinetic_generator{stored:6,amount:0,progress:0}'
            ' if block 5 224 8 ic2:condenser{amount:0,progress:5400} run say IC2_RESTART_STEAM')


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument('target', nargs='?', choices=['fabric', 'neoforge', 'both'], default='both')
    parser.add_argument('--accept-eula', action='store_true', required=True,
                        help='Accept https://aka.ms/MinecraftEULA for these temporary test servers')
    options = parser.parse_args()
    if not os.environ.get('JAVA_HOME'):
        parser.error('Set JAVA_HOME to JDK 25')
    java = Path(os.environ['JAVA_HOME']).resolve() / 'bin/java'
    reports = server_test.PROJECT / 'build/reports'
    reports.mkdir(parents=True, exist_ok=True)
    logs = Path(tempfile.mkdtemp(prefix='steam-restart-', dir=reports))
    for target in (('fabric', 'neoforge') if options.target == 'both' else [options.target]):
        with tempfile.TemporaryDirectory(dir=logs) as temp:
            home = Path(temp)
            command = server_test.prepare(home, target, java)
            for phase in (before, after):
                with server_test.server(home, command, logs / f'{target}-{phase.__name__}.log') as game:
                    phase(game)
            print(f'PASS {target} restart, gas, fractions, full turbine, pressure and 6000 EU', flush=True)


if __name__ == '__main__':
    main()
