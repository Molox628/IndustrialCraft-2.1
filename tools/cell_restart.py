"""Save half-filled cells, reload with the same loader and finish the real transfers."""
import argparse
import os
from pathlib import Path
import tempfile

from equipment_test import require
import server_test


def partial(fluid, amount, serial, patch=False):
    extra = ',components:{"minecraft:custom_data":{grade:9}}' if patch else ''
    model = '' if fluid == 'ic2_cell_probe:sample' else ',auto_model:true'
    return ('ic2:universal_cell[ic2:cell_contents={fluid:"' + fluid + '",amount:' + str(amount) + model + extra +
            '},custom_data~{serial:' + str(serial) + '}]')


def assert_partial(game, tag):
    require(game,"IC2_MOD_"+tag,'data get block 2 210 11','data get block 5 210 11',
            'execute if block 2 210 11 ic2:fluid_bottler{eu:0,fluid:"ic2_cell_probe:sample",tank:377}'
            ' if items block 2 210 11 container.1 ic2:fluid_cell[custom_data={serial:8}]'
            ' unless items block 2 210 11 container.0 *'
            ' if block 5 210 11 ic2:canner{ic2InputFluid:"ic2_cell_probe:sample",ic2InputAmount:377}'
            ' if items block 5 210 11 container.2 ic2:fluid_cell[custom_data={serial:9}] run say IC2_MOD_'+tag)
    checks = [
        (2, 'ic2:iron_tank{ic2Amount:0}', 2, partial('ic2:coolant',377,1)),
        (4, 'ic2:iron_tank{ic2Amount:32000}', 0, partial('ic2:coolant',1,2)),
        (6, 'ic2:iron_tank{ic2Amount:0}', 2, partial('ic2_cell_probe:sample',377,3)),
        (8, 'ic2:iron_tank{ic2Amount:0}', 0, partial('ic2_cell_probe:sample',377,4,True)),
        (10, 'ic2:replicator{tank:16000}', 0, partial('ic2:uu_matter',376,5)),
        (12, 'ic2:matter_generator{tank:0}', 2, partial('ic2:uu_matter',377,6)),
        (14, 'ic2:pump{ic2Amount:0}', 0, partial('ic2:coolant',377,7)),
    ]
    for x, block, slot, content in checks:
        marker=f'IC2_CAPSULE_{tag}_{x}'
        pos=f'{x} 210 5'
        require(game,marker,'data get block '+pos,
                f'execute if block {pos} {block} if items block {pos} container.{slot} {content} run say {marker}')


def before(game):
    def cell(x,slot,item,serial):
        return f'item replace block {x} 210 5 container.{slot} with ic2:{item}[custom_data={{serial:{serial}}}]'
    game.batch('setblock 2 210 5 ic2:iron_tank{ic2FluidId:"ic2:coolant",ic2Amount:377}',cell(2,2,'fluid_cell',1),
               'setblock 4 210 5 ic2:iron_tank{ic2FluidId:"ic2:coolant",ic2Amount:31001}',cell(4,0,'coolant_cell',2),
               'setblock 6 210 5 ic2:iron_tank{ic2FluidId:"ic2_cell_probe:sample",ic2Amount:377}',cell(6,2,'fluid_cell',3),
               'setblock 8 210 5 ic2:iron_tank',
               'item replace block 8 210 5 container.0 with '+partial('ic2_cell_probe:sample',377,4,True).replace('~','='),
               'setblock 10 210 5 ic2:replicator{tank:15999}',
               'item replace block 10 210 5 container.0 with '+partial('ic2:uu_matter',377,5).replace('~','='),
               'setblock 12 210 5 ic2:matter_generator{eu:1,tank:377}',cell(12,2,'fluid_cell',6),
               'setblock 14 210 5 ic2:pump{ic2Fluid:"ic2:coolant",ic2Amount:377}',cell(14,0,'fluid_cell',7))
    game.batch('setblock 2 210 11 ic2:fluid_bottler{eu:2,progress:99}',
               'item replace block 2 210 11 container.0 with '+partial('ic2_cell_probe:sample',377,8).replace('~','='),
               'setblock 5 210 11 ic2:canner{ic2Mode:2,ic2InputFluid:"ic2_cell_probe:sample",ic2InputAmount:377}',
               'item replace block 5 210 11 container.2 with ic2:fluid_cell[custom_data={serial:9}]')
    game.sprint(5)
    assert_partial(game,'BEFORE')


def after(game):
    assert_partial(game,'RELOAD')
    game.batch('data merge block 2 210 5 {ic2FluidId:"ic2:coolant",ic2Amount:623}',
               'data merge block 4 210 5 {ic2Amount:31999}',
               'data merge block 6 210 5 {ic2FluidId:"ic2_cell_probe:sample",ic2Amount:623}',
               'data merge block 10 210 5 {tank:15624}',
               'data merge block 12 210 5 {tank:623}',
               'data merge block 14 210 5 {ic2Fluid:"ic2:coolant",ic2Amount:623}')
    game.batch('item replace block 2 210 11 container.2 from block 2 210 11 container.1',
               'item replace block 2 210 11 container.1 with air',
               'data merge block 2 210 11 {eu:2,progress:99}',
               'data merge block 5 210 11 {ic2Energy:4,ic2Progress:199}')
    game.sprint(6)
    require(game,'IC2_MOD_DONE','data get block 2 210 11','data get block 5 210 11',
            'execute if block 2 210 11 ic2:fluid_bottler{eu:0,tank:0} unless items block 2 210 11 container.1 *'
            ' if items block 2 210 11 container.2 '+partial('ic2_cell_probe:sample',377,8)+
            ' if block 5 210 11 ic2:canner{ic2Energy:0,ic2InputAmount:0} unless items block 5 210 11 container.1 *'
            ' if items block 5 210 11 container.2 '+partial('ic2_cell_probe:sample',377,9)+' run say IC2_MOD_DONE')
    checks = [
        (2, 'ic2:iron_tank{ic2Amount:0}', 2, 3, 'ic2:coolant_cell',1),
        (4, 'ic2:iron_tank{ic2Amount:32000}', 0, 1, 'ic2:fluid_cell',2),
        (6, 'ic2:iron_tank{ic2Amount:0}', 2, 3, partial('ic2_cell_probe:sample',1000,3),3),
        (10, 'ic2:replicator{tank:16000}', 0, 4, 'ic2:fluid_cell',5),
        (12, 'ic2:matter_generator{tank:0}', 2, 1, 'ic2:uu_matter_cell',6),
        (14, 'ic2:pump{ic2Amount:0}', 0, 1, 'ic2:coolant_cell',7),
    ]
    for x,block,start,end,item,serial in checks:
        pos=f'{x} 210 5'
        marker=f'IC2_CAPSULE_DONE_{x}'
        if '[' not in item: item+='[custom_data~{serial:'+str(serial)+'}]'
        require(game,marker,'data get block '+pos,
                f'execute if block {pos} {block} unless items block {pos} container.{start} *'
                f' if items block {pos} container.{end} {item}'
                f' if data block {pos} Items[{{Slot:{end}b,count:1}}] unless data block {pos} Items[1] run say {marker}')
    drops=game.batch("execute as @e[type=item] run data get entity @s Item")
    if 'serial:' in drops or '_cell"' in drops: raise AssertionError("Loose capsule after restart\n"+drops)
    require(game,'IC2_CAPSULE_PATCH' ,'data get block 8 210 5',
            'execute if block 8 210 5 ic2:iron_tank{ic2Amount:0} if items block 8 210 5 container.0 '+
            partial('ic2_cell_probe:sample',377,4,True)+' unless entity @e[type=item,x=0,y=205,z=0,dx=15,dy=8,dz=15] run say IC2_CAPSULE_PATCH')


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
    logs = Path(tempfile.mkdtemp(prefix='cell-restart-', dir=reports))
    for target in (('fabric', 'neoforge') if options.target == 'both' else [options.target]):
        with tempfile.TemporaryDirectory(dir=logs) as temp:
            home = Path(temp)
            command = server_test.prepare(home, target, java)
            server_test.build_probe.install(home,target,java)
            for phase in (before, after):
                with server_test.server(home, command, logs / f'{target}-{phase.__name__}.log') as game:
                    phase(game)
            print(f'PASS {target} 9 cells after restart, partial return, foreign fluid and components', flush=True)


if __name__ == '__main__':
    main()
