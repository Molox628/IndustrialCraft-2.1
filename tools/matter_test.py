"""Dedicated-server coverage for the Experimental UU machines and pending scan rules."""
from equipment_test import require


def verify(game):
    # TileEntityScanner.record is a separate GUI action. Storage and disks must stay unchanged.
    # The replicator uses its own index, an existing pattern, and a fluid pulling upgrade.
    game.batch(
        'setblock 3 132 3 ic2:scanner_machine{eu:512,scan:3299,current:"minecraft:diamond"}',
        'item replace block 3 132 3 container.0 with minecraft:diamond',
        'setblock 4 132 3 ic2:pattern_storage{patterns:["minecraft:cobblestone","minecraft:stone"],selection:1}',
        'item replace block 4 132 3 container.2 with ic2:crystal_memory',
        'setblock 5 132 3 ic2:replicator{eu:1024,mode:1,current:"minecraft:cobblestone",selection:0}',
        'item replace block 5 132 3 container.5 with ic2:fluid_pulling_upgrade[minecraft:custom_data={dir:6b}]',
        'setblock 6 132 3 ic2:matter_generator{eu:999995,previous:999990,scrap:10}',
        'setblock 8 132 3 ic2:scanner_machine{eu:256,scan:3299,current:"minecraft:diamond"}',
        'item replace block 8 132 3 container.0 with minecraft:diamond',
        'item replace block 8 132 3 container.2 with ic2:crystal_memory',
        'setblock 3 132 7 ic2:matter_generator{eu:1}',
        'item replace block 3 132 7 container.0 with ic2:scrap_box',
        'setblock 6 132 7 ic2:matter_generator{eu:999995,previous:999990,scrap:10}',
        'setblock 6 133 7 minecraft:redstone_block',
        'setblock 9 132 7 ic2:matter_generator{tank:1000,eu:1}',
        'item replace block 9 132 7 container.2 with ic2:fluid_cell',
        'setblock 12 132 3 ic2:scanner_machine{eu:256}',
        'item replace block 12 132 3 container.0 with minecraft:cobblestone',
        'item replace block 12 132 3 container.2 with ic2:crystal_memory[minecraft:custom_data={ic2Pattern:"minecraft:cobblestone"}]',
        'setblock 12 132 7 ic2:pattern_storage',
        'item replace block 12 132 7 container.2 with ic2:crystal_memory[minecraft:custom_data={ic2Pattern:"minecraft:diamond"}]',
        'setblock 3 132 11 ic2:scanner_machine{eu:256,scan:100,current:"minecraft:cobblestone"}',
        'item replace block 3 132 11 container.0 with minecraft:cobblestone',
        'setblock 6 132 11 ic2:scanner_machine{eu:255,scan:100,current:"minecraft:cobblestone"}',
        'item replace block 6 132 11 container.0 with minecraft:cobblestone',
        'item replace block 6 132 11 container.2 with ic2:crystal_memory',
        'setblock 9 132 11 ic2:replicator',
        'item replace block 9 132 11 container.0 with ic2:uu_matter_bucket',
        'setblock 12 132 11 ic2:matter_generator{tank:1000,eu:1}',
        'item replace block 12 132 11 container.2 with minecraft:bucket')
    game.sprint(5)
    require(game, 'IC2_REPLICATION_OK',
            *(f"data get block {x} 132 3" for x in (3,4,5,6)),
            'execute if block 3 132 3 ic2:scanner_machine{eu:256,scan:3300,scanState:2,current:"minecraft:diamond"}'
            ' unless items block 3 132 3 container.0 *'
            ' if block 4 132 3 ic2:pattern_storage{selection:1,patterns:["minecraft:cobblestone","minecraft:stone"]}'
            ' unless block 4 132 3 ic2:pattern_storage{patterns:["minecraft:diamond"]}'
            ' unless items block 4 132 3 container.2 ic2:crystal_memory[minecraft:custom_data]'
            ' if block 5 132 3 ic2:replicator{eu:512,mode:0,tank:0}'
            ' if items block 5 132 3 container.1 minecraft:cobblestone'
            ' if block 6 132 3 ic2:matter_generator{eu:20,scrap:5,tank:0}'
            ' run say IC2_REPLICATION_OK')
    require(game, 'IC2_MEMORY_OK', 'data get block 8 132 3',
            *(f"data get block {x} 132 7" for x in (3,6,9,12)),
            'execute if block 8 132 3 ic2:scanner_machine{eu:0,scan:3300,scanState:2,current:"minecraft:diamond"}'
            ' if items block 8 132 3 container.2 ic2:crystal_memory'
            ' unless items block 8 132 3 container.2 ic2:crystal_memory[minecraft:custom_data]'
            ' if block 3 132 7 ic2:matter_generator{scrap:45000}'
            ' if block 6 132 7 ic2:matter_generator{eu:999995,scrap:10}'
            ' if items block 9 132 7 container.1 ic2:uu_matter_cell'
            ' unless data block 12 132 7 patterns run say IC2_MEMORY_OK')
    require(game, 'IC2_UU_STATES', 'data get block 12 132 3',
            *(f"data get block {x} 132 11" for x in (3,6,9,12)),
            'execute if block 12 132 3 ic2:scanner_machine{eu:256,scan:0,scanState:7}'
            ' if items block 12 132 3 container.0 minecraft:cobblestone'
            ' if block 3 132 11 ic2:scanner_machine{eu:256,scan:0,scanState:4}'
            ' if block 6 132 11 ic2:scanner_machine{eu:255,scan:100,scanState:5}'
            ' if block 9 132 11 ic2:replicator{tank:1000} if items block 9 132 11 container.4 minecraft:bucket'
            ' if block 12 132 11 ic2:matter_generator{tank:0} if items block 12 132 11 container.1 ic2:uu_matter_bucket'
            ' run say IC2_UU_STATES')
    game.batch("fill 2 132 2 13 133 12 minecraft:air")
    game.batch('setblock 3 132 3 ic2:replicator{tank:15000,Items:[{Slot:4b,id:"minecraft:stone",count:1}]}',
               'item replace block 3 132 3 container.0 with ic2:uu_matter_cell[minecraft:custom_data={tag:11}]',
               'setblock 6 132 3 ic2:matter_generator{eu:1,tank:1000,Items:[{Slot:1b,id:"ic2:uu_matter_cell",count:1}]}',
               'item replace block 6 132 3 container.2 with ic2:fluid_cell[minecraft:custom_data={tag:12}]')
    game.sprint(3)
    require(game,"IC2_UU_BLOCKED","data get block 3 132 3","data get block 6 132 3",
            'execute if block 3 132 3 ic2:replicator{tank:15000} if items block 3 132 3 container.4 stone '
            'if items block 3 132 3 container.0 ic2:uu_matter_cell[minecraft:custom_data~{tag:11}] '
            'if block 6 132 3 ic2:matter_generator{tank:1000} if items block 6 132 3 container.1 ic2:uu_matter_cell '
            'if items block 6 132 3 container.2 ic2:fluid_cell[minecraft:custom_data~{tag:12}] run say IC2_UU_BLOCKED')
    game.batch('item replace block 3 132 3 container.4 with air','item replace block 6 132 3 container.1 with air')
    game.sprint(3)
    require(game,"IC2_UU_RETURNS","data get block 3 132 3","data get block 6 132 3",
            'execute if block 3 132 3 ic2:replicator{tank:16000} unless items block 3 132 3 container.0 * '
            'if items block 3 132 3 container.4 ic2:fluid_cell[minecraft:custom_data~{tag:11}] '
            'if block 6 132 3 ic2:matter_generator{tank:0} unless items block 6 132 3 container.2 * '
            'if items block 6 132 3 container.1 ic2:uu_matter_cell[minecraft:custom_data~{tag:12}] run say IC2_UU_RETURNS')
    game.batch("fill 2 132 2 13 133 12 minecraft:air", "kill @e[type=item,x=2,y=131,z=2,dx=11,dy=3,dz=10]")
    retained_progress(game)
    paid_save(game)
    accelerated_copies(game)
    print("PASS UU amplification, pending scans, independent patterns, disk isolation, fluid upgrades and replication", flush=True)


def retained_progress(game):
    """Load the previous mB format one work step before completion, with no whole mB left."""
    game.batch('setblock 3 132 3 ic2:pattern_storage{patterns:["ic2:iridium_ore"]}',
               'setblock 4 132 3 ic2:replicator{eu:511,mode:1,current:"ic2:iridium_ore",'
               'processed:119.89999999999746d,surplus:0.1d}')
    game.advance(1)
    require(game,"IC2_UU_SHORT","data get block 4 132 3",
            'execute if block 4 132 3 ic2:replicator{tank:0,eu:511,mode:1,surplus:0.1d}'
            ' unless items block 4 132 3 container.1 * run say IC2_UU_SHORT')
    game.batch('data merge block 4 132 3 {eu:512}')
    game.advance(1)
    require(game,"IC2_UU_RESUMED","data get block 4 132 3",
            'execute if block 4 132 3 ic2:replicator{tank:0,eu:0,mode:0,processed:0.0d,surplus:0.0d}'
            ' if items block 4 132 3 container.1 ic2:iridium_ore[count=1] run say IC2_UU_RESUMED')
    game.batch("fill 3 132 3 4 132 3 minecraft:air", "kill @e[type=item,x=2,y=131,z=2,dx=3,dy=3,dz=3]")
    print("PASS UU final step with old progress and fractional tank credit", flush=True)


def accelerated_copies(game):
    """Match both one-overclocker runs in tools/legacy/replicator.tsv after loading NBT."""
    game.batch('setblock 3 132 3 ic2:pattern_storage{patterns:["ic2:iridium_ore"]}',
               'setblock 4 132 3 ic2:replicator{tank:120,eu:1400000,mode:1,current:"ic2:iridium_ore"}',
               'item replace block 4 132 3 container.5 with ic2:overclocker_upgrade')
    game.advance(841)
    # The tank runs dry before the final two paid ticks. NBT merge must retain progress.
    require(game, "IC2_UU_CREDIT_SHORT", "data get block 4 132 3",
            'execute if block 4 132 3 ic2:replicator{tank:0,eu:712859,mode:1} '
            'unless items block 4 132 3 container.1 * run say IC2_UU_CREDIT_SHORT')
    game.batch('data merge block 4 132 3 {tank:121}')
    game.advance(2)
    require(game, "IC2_UU_CREDIT_FIRST", "data get block 4 132 3",
            'execute if block 4 132 3 ic2:replicator{tank:120,eu:711221,mode:0,extraUuStored:9.999999999990303E-4d} '
            'if items block 4 132 3 container.1 ic2:iridium_ore[count=1] run say IC2_UU_CREDIT_FIRST')
    game.batch('data merge block 4 132 3 {mode:1}')
    game.advance(841)
    require(game, "IC2_UU_CREDIT_SECOND", "data get block 4 132 3",
            'execute if block 4 132 3 ic2:replicator{tank:0,eu:22442,mode:0,extraUuStored:9.999999999980606E-4d} '
            'if items block 4 132 3 container.1 ic2:iridium_ore[count=2] run say IC2_UU_CREDIT_SECOND')
    game.batch("fill 3 132 3 4 132 3 minecraft:air", "kill @e[type=item,x=2,y=131,z=2,dx=3,dy=3,dz=3]")
    print("PASS UU overclocked copies, stalled progress and fractional credit after NBT reload", flush=True)


def paid_save(game, create=True):
    """26.4.11 with a fresh 120 mB tank can stall directly after the 1,200th paid tick."""
    if create:
        for z in (3,6,9):
            remaining_eu = 0 if z==6 else 1024
            done = "119.9999999999974" if z==9 else "119.99999999999746"
            game.batch(f'setblock 3 132 {z} ic2:pattern_storage{{patterns:["ic2:iridium_ore"]}}',
                       f'setblock 4 132 {z} ic2:replicator{{eu:{remaining_eu},mode:1,current:"ic2:iridium_ore",'
                       f'processed:{done}d,surplus:2.656208586415687E-14d}}')
        game.batch("item replace block 4 132 6 container.1 with minecraft:stone 64")
    game.advance(2)
    require(game, "IC2_UU_PAID_ONCE", "data get block 4 132 3", "data get block 4 132 6", "data get block 4 132 9",
            'execute if block 4 132 3 ic2:replicator{tank:0,eu:1024,mode:0,processed:0.0d,surplus:0.0d} '
            'if items block 4 132 3 container.1 ic2:iridium_ore[count=1] '
            'if block 4 132 6 ic2:replicator{tank:0,eu:0,mode:1,processed:119.99999999999746d} '
            'if items block 4 132 6 container.1 minecraft:stone[count=64] '
            'if block 4 132 9 ic2:replicator{tank:0,eu:1024,mode:1,processed:119.9999999999974d} '
            'unless items block 4 132 9 container.1 * run say IC2_UU_PAID_ONCE')
    game.batch('data merge block 4 132 3 {mode:1}', 'item replace block 4 132 6 container.1 with air')
    game.advance(2)
    require(game, "IC2_UU_PAID_RELEASE", "data get block 4 132 6", "data get block 4 132 3",
            'execute if block 4 132 6 ic2:replicator{tank:0,eu:0,mode:0,processed:0.0d,surplus:0.0d} '
            'if items block 4 132 6 container.1 ic2:iridium_ore[count=1] '
            'if block 4 132 3 ic2:replicator{tank:0,eu:1024,mode:1} '
            'if items block 4 132 3 container.1 ic2:iridium_ore[count=1] run say IC2_UU_PAID_RELEASE')
    game.batch("fill 3 132 3 4 132 9 minecraft:air", "kill @e[type=item,x=2,y=131,z=2,dx=3,dy=3,dz=9]")
    print("PASS UU paid 26.4.11 save, short payment, blocked output and no repeat", flush=True)
