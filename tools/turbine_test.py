"""Replay the real 1.12.2 turbine measurements, with or without a server restart after tick two."""
from pathlib import Path
import csv


def samples():
    result = {}
    with (Path(__file__).resolve().parent / 'legacy/turbines.tsv').open() as rows:
        for row in csv.DictReader(rows, delimiter='\t'):
            result.setdefault(int(row['tick']), []).append(row)
    if sorted(result) != list(range(1, 28)) or any(len(batch) != 32 for batch in result.values()):
        raise ValueError('Incomplete turbine reference')
    return result


def start(game):
    blocks = []
    for i, row in enumerate(samples()[1]):
        y = 110 + i * 3
        motor = f'setblock 6 {y} 8 ic2:kinetic_generator[facing=west]'
        rotor = f'setblock 5 {y} 8 ic2:steam_kinetic_generator[facing=east]'
        blocks.extend((motor, rotor) if row['reverse'] == 'true' else (rotor, motor))
        blocks.extend([f'item replace block 5 {y} 8 container.4 with ic2:steam_turbine',
                       f'setblock 4 {y} 8 ic2:condenser'])
        if row['connected'] == 'true':
            blocks.append(f'setblock 7 {y} 8 ic2:mfsu[facing=east]')
    game.batch(*blocks)


def run(game, begin, end):
    for tick, rows in samples().items():
        if tick < begin or tick > end:
            continue
        feed, checks = [], []
        for i, row in enumerate(rows):
            y = 110 + i * 3
            dose = int(row['offered'])
            if dose:
                feed.append(f'data merge block 5 {y} 8 {{in:"ic2:{row["fluid"]}",amount:{dose}}}')
            charge = float(row['mfsu'])
            eu = int(charge)
            fraction = charge - eu
            check = (f'execute if block 5 {y} 8 ic2:steam_kinetic_generator'
                     f'{{amount:{row["steam"]},stored:{row["water"]}}}'
                     f' if block 6 {y} 8 ic2:kinetic_generator{{ic2Energy:0,ic2Fraction:{fraction}d}}')
            if row['connected'] == 'true':
                check += f' if block 7 {y} 8 ic2:mfsu{{ic2Energy:{eu}}}'
            if tick >= 3:
                check += f' unless data block 6 {y} 8 ic2NextPulse'
            checks.append(check + f' run say IC2_KU_{tick}_{i}_OK')
        if feed:
            game.batch(*feed)
        game.advance(1)
        response = game.batch(*checks)
        missing = [i for i in range(32) if f'[Server] IC2_KU_{tick}_{i}_OK' not in response]
        if missing:
            y = 110 + missing[0] * 3
            state = game.batch(*(f'data get block {x} {y} 8' for x in range(4, 8)))
            raise AssertionError(f'Turbines {missing} at tick {tick}. Expected {rows[missing[0]]}\n{state}')
    print(f'PASS turbine ticks {begin}..{end}, {32 * (end - begin + 1)} readings, both placement orders', flush=True)
