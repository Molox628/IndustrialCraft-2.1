"""Exercise transport slot migration, bank routing and tank drops after advanced_test."""
import re

from equipment_test import require


def game_time(game):
    text = game.batch("time query gametime")
    match = re.search(r"the game time is (\d+)", text, re.I)
    if not match:
        raise RuntimeError(f"Cannot read frozen game time\n{text}")
    return int(match[1])


def verify(game):
    # Legacy unmarked layouts: 24+1+2 hidden, 48+2+4 hidden. The extra stock is recoverable only.
    game.batch(
        'setblock 2 312 2 ic2:item_buffer_2{Items:['
        '{Slot:0b,id:"minecraft:quartz",count:1},'
        '{Slot:9b,id:"minecraft:diamond",count:3,components:{"minecraft:custom_data":{batch:81}}},'
        '{Slot:47b,id:"minecraft:gold_ingot",count:12},'
        '{Slot:48b,id:"ic2:ejector_upgrade",count:1,components:{"minecraft:custom_data":{dir:6b}}},'
        '{Slot:49b,id:"ic2:pulling_upgrade",count:1,components:{"minecraft:custom_data":{dir:5b}}},'
        '{Slot:53b,id:"minecraft:emerald",count:7}]}',
        'setblock 3 312 2 minecraft:chest',
        'setblock 2 311 2 minecraft:hopper[facing=down]',
        'setblock 7 312 2 ic2:item_buffer{Items:[{Slot:0b,id:"minecraft:iron_ingot",count:3},'
        '{Slot:24b,id:"ic2:ejector_upgrade",count:2,components:{"minecraft:custom_data":{dir:6b}}}]}',
        'setblock 8 312 2 minecraft:chest',
        'setblock 12 312 2 ic2:iridium_storage_box{Items:[{Slot:125b,id:"minecraft:amethyst_shard",count:17}]}')
    require(game, 'IC2_TRANSPORT_MIGRATE', 'data get block 2 312 2', 'data get block 7 312 2',
            'execute if block 2 312 2 ic2:item_buffer_2{ic2BufferVersion:1,Items:['
            '{Slot:0b,id:"minecraft:quartz",count:1},'
            '{Slot:9b,id:"ic2:ejector_upgrade",count:1},{Slot:10b,id:"ic2:pulling_upgrade",count:1},'
            '{Slot:13b,id:"minecraft:diamond",count:3,components:{"minecraft:custom_data":{batch:81}}},'
            '{Slot:51b,id:"minecraft:gold_ingot",count:12},{Slot:57b,id:"minecraft:emerald",count:7}]}'
            ' if block 7 312 2 ic2:item_buffer{ic2BufferVersion:1,Items:[{Slot:48b,id:"ic2:ejector_upgrade",count:2}]}'
            ' unless items block 7 312 2 container.24 *'
            ' if data block 12 312 2 Items[{Slot:125b,id:"minecraft:amethyst_shard",count:17}]'
            ' run say IC2_TRANSPORT_MIGRATE')
    game.batch(
        'data merge block 2 312 2 {ic2Cooldown:1}',
        'data merge block 7 312 2 {ic2Cooldown:1}',
        'setblock 3 312 7 ic2:item_buffer',
        'setblock 3 313 7 minecraft:hopper[facing=down]',
        'item replace block 3 313 7 container.0 with minecraft:apple 2',
        'setblock 2 312 7 minecraft:hopper[facing=east]',
        'item replace block 2 312 7 container.0 with minecraft:carrot 2',
        'setblock 8 312 7 ic2:item_buffer',
        'setblock 9 312 7 minecraft:chest',
        'setblock 8 313 7 minecraft:chest',
        'item replace block 8 312 7 container.0 with minecraft:redstone 12',
        'item replace block 8 312 7 container.24 with minecraft:lapis_lazuli 12',
        'item replace block 8 312 7 container.48 with ic2:ejector_upgrade[minecraft:custom_data={dir:6b}]',
        'item replace block 8 312 7 container.49 with ic2:ejector_upgrade[minecraft:custom_data={dir:2b}]')
    game.batch(
        'setblock 2 312 12 ic2:bronze_tank{ic2FluidId:"minecraft:water",ic2Amount:5000}',
        'setblock 3 312 12 ic2:tank',
        'setblock 4 312 12 ic2:steel_tank',
        'item replace block 3 312 12 container.4 with ic2:fluid_pulling_upgrade[minecraft:custom_data={dir:5b}] 2',
        'item replace block 3 312 12 container.7 with ic2:fluid_ejector_upgrade[minecraft:custom_data={dir:6b}]',
        'setblock 9 312 12 ic2:iron_tank{ic2FluidId:"ic2:coolant",ic2Amount:12345}',
        'setblock 12 312 12 ic2:tank{ic2FluidId:"minecraft:water",ic2Amount:1777}')
    # Some 26.4 servers apply an additional world tick at the end of a sprint.
    # Measure elapsed game time independently of either transfer under test.
    start = game_time(game)
    game.sprint(20)
    elapsed = game_time(game) - start
    if not 20 <= elapsed <= 21:
        raise RuntimeError(f"Unexpected sprint duration: {elapsed} ticks")
    east, up = (elapsed + 1) // 2, elapsed // 2
    require(game, 'IC2_TRANSPORT_RELOAD', *(f'data get block {x} 312 2' for x in (2, 3, 7, 8)),
            'execute if block 2 312 2 ic2:item_buffer_2{Items:[{Slot:13b,id:"minecraft:diamond",count:3},'
            '{Slot:51b,id:"minecraft:gold_ingot",count:12},{Slot:57b,id:"minecraft:emerald",count:7}]}'
            ' if items block 2 312 2 container.9 ic2:ejector_upgrade'
            ' if items block 2 312 2 container.10 ic2:pulling_upgrade'
            ' unless items block 2 312 2 container.0 * unless items block 2 311 2 container.* *'
            ' if data block 3 312 2 Items[{Slot:0b,id:"minecraft:quartz",count:1}]'
            ' unless items block 3 312 2 container.1 *'
            ' if data block 8 312 2 Items[{Slot:0b,id:"minecraft:iron_ingot",count:3}]'
            ' unless items block 8 312 2 container.1 * run say IC2_TRANSPORT_RELOAD')
    require(game, 'IC2_TRANSPORT_SIDES', 'data get block 3 312 7', 'data get block 8 312 7',
            'data get block 9 312 7', 'data get block 8 313 7',
            'execute if block 3 312 7 ic2:item_buffer{Items:[{Slot:0b,id:"minecraft:carrot",count:2},'
            '{Slot:24b,id:"minecraft:apple",count:2}]}'
            ' if block 8 312 7 ic2:item_buffer{Items:[{Slot:0b,id:"minecraft:redstone",count:%d},'
            '{Slot:24b,id:"minecraft:lapis_lazuli",count:%d}]}'
            ' if data block 9 312 7 Items[{Slot:0b,id:"minecraft:redstone",count:%d}]'
            ' if data block 8 313 7 Items[{Slot:0b,id:"minecraft:lapis_lazuli",count:%d}]'
            ' run say IC2_TRANSPORT_SIDES' % (12-east, 12-up, east, up))
    require(game, 'IC2_TRANSPORT_LIQUID', *(f'data get block {x} 312 12' for x in (2, 3, 4)),
            'execute if block 2 312 12 ic2:bronze_tank{ic2Amount:%d}'
            ' if block 3 312 12 ic2:tank{ic2Amount:%d,ic2FluidId:"minecraft:water"}'
            ' if block 4 312 12 ic2:steel_tank{ic2Amount:%d,ic2FluidId:"minecraft:water"}'
            ' run say IC2_TRANSPORT_LIQUID' % (5000-200*elapsed,150*elapsed,50*elapsed))
    # Last items in the other bank are accessible only after the preferred bank empties.
    game.batch('item replace block 8 312 7 container.49 with minecraft:air',
               'setblock 9 312 12 air destroy', 'setblock 12 312 12 air destroy')
    require(game, 'IC2_TRANSPORT_DROPS',
            'execute as @e[type=item,x=8,y=311,z=11,dx=6,dy=3,dz=3] run data get entity @s Item',
            'execute if entity @e[type=item,x=8,y=311,z=11,dx=2,dy=3,dz=3,nbt={Item:{id:"ic2:iron_tank",'
            'components:{"minecraft:custom_data":{ic2Amount:12345,ic2FluidId:"ic2:coolant"}}}}]'
            ' if entity @e[type=item,x=11,y=311,z=11,dx=2,dy=3,dz=3,nbt={Item:{id:"ic2:tank"}}]'
            ' unless entity @e[type=item,x=11,y=311,z=11,dx=2,dy=3,dz=3,nbt={Item:{id:"ic2:tank",'
            'components:{"minecraft:custom_data":{ic2Amount:1777}}}}] run say IC2_TRANSPORT_DROPS')
    game.sprint(4)
    require(game, 'IC2_TRANSPORT_FALLBACK', 'data get block 9 312 7',
            'execute if data block 9 312 7 Items[{Slot:0b,id:"minecraft:redstone",count:12}]'
            ' if data block 9 312 7 Items[{Slot:1b,id:"minecraft:lapis_lazuli",count:2}]'
            ' unless items block 8 312 7 container.0 * unless items block 8 312 7 container.24 *'
            ' run say IC2_TRANSPORT_FALLBACK')
    # A buffer can also be removed before the recovery page is emptied. Count actual drops per item.
    area = '@e[type=item,x=1,y=311,z=1,dx=2,dy=3,dz=2'
    game.batch('setblock 2 312 2 air destroy', 'scoreboard objectives add ic2_buffer dummy')
    for name, amount in [('diamond', 3), ('gold_ingot', 12), ('emerald', 7),
                         ('ic2:ejector_upgrade', 1), ('ic2:pulling_upgrade', 1)]:
        item = name if ':' in name else 'minecraft:' + name
        selector = area + ',nbt={Item:{id:"' + item + '"}}]'
        marker = 'IC2_BUFFER_DROP_' + name.split(':')[-1].upper()
        require(game, marker, 'scoreboard players set total ic2_buffer 0',
                f'execute as {selector} store result score @s ic2_buffer run data get entity @s Item.count',
                f'execute as {selector} run scoreboard players operation total ic2_buffer += @s ic2_buffer',
                'scoreboard players get total ic2_buffer',
                f'execute if score total ic2_buffer matches {amount} run say {marker}')
    game.batch('scoreboard objectives remove ic2_buffer',
               'fill 1 310 1 14 315 14 minecraft:air',
               'kill @e[type=item,x=1,y=310,z=1,dx=13,dy=5,dz=13]')
    print('PASS buffer migration, bank selection, hopper protection, tank upgrades and portable fluid drops', flush=True)
