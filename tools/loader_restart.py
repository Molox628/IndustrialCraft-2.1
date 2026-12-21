"""Two IC2 loaders, one nonadjacent working chunk, no players or vanilla forced tickets during restart."""
import argparse
import os
import re
import tempfile
from pathlib import Path

import server_test
from equipment_test import require

HOME = '1032 215 -120'
OTHER = '1034 215 -120'
REMOTE = '1096 215 -120'  # The far east cell in a 9x9 loader map.
MASK = '[I;0,4352,0]'     # Center plus (4,0).


def await_chunks(game, positions, loaded):
    for _ in range(25):
        tag = 'IC2_CHUNKS_READY'
        command = 'execute' + ''.join(' %s loaded %s' % ('if' if loaded else 'unless', pos)
                                      for pos in positions) + ' run say ' + tag
        if '[Server] ' + tag in game.batch(command):
            return
        game.advance(10)
    raise AssertionError(f'Expected {positions} loaded={loaded}')


def charge(game, pos):
    response = game.batch(f'data get block {pos}')
    result = re.search(r'ic2Energy: (\d+)', response)
    if not result:
        raise AssertionError(response)
    return int(result.group(1))


def check_ticks(game, ticks, positions):
    initial = [charge(game, pos) for pos in positions]
    game.advance(ticks)
    for pos, before in zip(positions, initial):
        delta = before - charge(game, pos)
        # A loader pays for itself and the selected chunk. The probe in the
        # target chunk requests no ticket; normal generator output is 10 EU/t.
        expected = (-10 if pos == REMOTE else 2) * ticks
        if delta != expected:
            raise AssertionError(f'{pos} spent {delta} EU in {ticks} ticks, expected {expected}')


def before(game):
    game.batch('forceload add 1032 -120')
    await_chunks(game, [HOME], True)
    for pos in (HOME, OTHER):
        game.batch(f'setblock {pos} ic2:chunk_loader{{ic2Energy:2500,ic2Chunks:{MASK}}}')
    game.advance(8)
    await_chunks(game, [REMOTE], True)
    game.batch('forceload remove 1032 -120')
    game.advance(65)
    await_chunks(game, [HOME, REMOTE], True)
    game.batch(f'setblock {REMOTE} ic2:generator',
               f'item replace block {REMOTE} container.0 with minecraft:coal')
    game.advance(5)
    check_ticks(game, 30, (HOME, OTHER, REMOTE))
    print('PASS two powered chunk loaders keep a remote generator ticking after removal of the vanilla ticket', flush=True)


def after(game):
    await_chunks(game, [HOME, REMOTE], True)
    require(game, 'IC2_LOADERS_BACK',
            f'execute if block {HOME} ic2:chunk_loader[lit=true]{{ic2Chunks:{MASK}}}'
            f' if block {OTHER} ic2:chunk_loader[lit=true]{{ic2Chunks:{MASK}}}'
            f' if block {REMOTE} ic2:generator run say IC2_LOADERS_BACK')
    game.advance(5)
    check_ticks(game, 15, (HOME, OTHER, REMOTE))
    game.batch(f'setblock {HOME} minecraft:air')
    check_ticks(game, 85, (OTHER, REMOTE))
    # Disabling the last owner's remote cell must not leave the other owner's ticket.
    game.batch(f'data merge block {OTHER} {{ic2Chunks:[I;0,256,0]}}')
    game.advance(80)
    await_chunks(game, [REMOTE], False)
    await_chunks(game, [OTHER], True)
    previous = charge(game, OTHER)
    game.advance(7)
    assert previous - charge(game, OTHER) == 7
    game.batch(f'data merge block {OTHER} {{ic2Energy:3}}')
    game.advance(90)
    await_chunks(game, [HOME, REMOTE], False)
    print('PASS restart without players, overlapping tickets, one owner removed, unselected and depleted chunks released', flush=True)


def empty(game):
    game.advance(90)
    await_chunks(game, [HOME, REMOTE], False)
    game.batch('forceload add 1032 -120')
    await_chunks(game, [HOME], True)
    require(game, 'IC2_TICKETS_EMPTY',
            f'execute if block {HOME} air if block {OTHER} ic2:chunk_loader[lit=false]'
            f'{{ic2Energy:0,ic2Chunks:[I;0,256,0]}} unless loaded {REMOTE} run say IC2_TICKETS_EMPTY')
    game.batch('forceload remove 1032 -120')
    print('PASS no stale tickets after second restart, depleted loader saved with one selected cell', flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument('target', nargs='?', choices=['fabric','neoforge','both'], default='both')
    parser.add_argument('--accept-eula', action='store_true', required=True,
                        help='Accept https://www.minecraft.net/eula for the disposable worlds')
    args = parser.parse_args()
    if not os.environ.get('JAVA_HOME'):
        parser.error('Set JAVA_HOME to JDK 25')
    java = Path(os.environ['JAVA_HOME']).resolve() / 'bin/java'
    reports = server_test.PROJECT / 'build/reports'
    reports.mkdir(parents=True, exist_ok=True)
    logs = Path(tempfile.mkdtemp(prefix='loader-restart-',dir=reports))
    for target in (('fabric','neoforge') if args.target=='both' else [args.target]):
        with tempfile.TemporaryDirectory(dir=logs) as temp:
            home = Path(temp)
            command = server_test.prepare(home,target,java)
            for phase in (before, after, empty):
                with server_test.server(home,command,logs / f'{target}-{phase.__name__}.log') as game:
                    phase(game)
            print(f'PASS {target} chunk loader lifecycle',flush=True)


if __name__=='__main__':
    main()
