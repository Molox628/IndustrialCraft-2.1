"""Verify persistent workbench storage, hopper filters and the single-use tool kit marker."""
from equipment_test import require


def verify(game):
    full = ','.join(f'{{Slot:{i}b,id:"minecraft:stone",count:64}}' for i in range(18))
    game.batch(
        'setblock 2 308 13 ic2:industrial_workbench{Items:['
        '{Slot:0b,id:"minecraft:iron_ingot",count:2},{Slot:17b,id:"minecraft:diamond",count:1},'
        '{Slot:18b,id:"minecraft:oak_log",count:1},{Slot:26b,id:"minecraft:redstone",count:1},'
        '{Slot:27b,id:"ic2:forge_hammer",count:1,components:{"minecraft:damage":7}},'
        '{Slot:28b,id:"minecraft:iron_ingot",count:1},'
        '{Slot:29b,id:"ic2:cutter",count:1,components:{"minecraft:damage":9}},'
        '{Slot:30b,id:"ic2:copper_plate",count:1}]}',
        'setblock 2 307 13 hopper[facing=down]',
        'setblock 2 309 13 hopper[facing=down]{Items:[{Slot:0b,id:"minecraft:iron_ingot",count:1}]}',
        'setblock 6 308 13 ic2:industrial_workbench{Items:[' + full + ',{Slot:27b,id:"ic2:forge_hammer",count:1}]}',
        'setblock 6 309 13 hopper[facing=down]{Items:[{Slot:0b,id:"minecraft:iron_ingot",count:1}]}',
        'setblock 9 308 13 ic2:industrial_workbench{Items:[' + full + ']}',
        'setblock 9 309 13 hopper[facing=down]{Items:[{Slot:0b,id:"minecraft:iron_ingot",count:1}]}',
        'setblock 12 308 13 ic2:industrial_workbench')
    game.sprint(20)
    require(game, "IC2_WORKBENCH_FILTERS",
            *(f'data get block {x} 308 13' for x in (2,6,9)),
            'execute if block 2 308 13 ic2:industrial_workbench{Items:['
            '{Slot:0b,id:"minecraft:iron_ingot",count:3},{Slot:17b,id:"minecraft:diamond",count:1},'
            '{Slot:18b,id:"minecraft:oak_log",count:1},{Slot:26b,id:"minecraft:redstone",count:1}]}'
            ' if items block 2 308 13 container.27 ic2:forge_hammer[minecraft:damage=7]'
            ' if items block 2 308 13 container.28 minecraft:iron_ingot'
            ' if items block 2 308 13 container.29 ic2:cutter[minecraft:damage=9]'
            ' if items block 2 308 13 container.30 ic2:copper_plate'
            ' unless items block 2 307 13 container.* * unless items block 2 309 13 container.* *'
            ' if items block 6 308 13 container.28 minecraft:iron_ingot unless items block 6 309 13 container.* *'
            ' if items block 9 309 13 container.0 minecraft:iron_ingot unless items block 9 308 13 container.18 *'
            ' run say IC2_WORKBENCH_FILTERS')
    require(game, 'IC2_WORKBENCH_DROP',
            'setblock 12 308 13 air destroy',
            'execute positioned 12.5 308.5 13.5 if entity @e[type=item,distance=..2,'
            'nbt={Item:{id:"ic2:industrial_workbench",components:{"minecraft:custom_data":{PLACED:1b}}}}]'
            ' run say IC2_WORKBENCH_DROP')
    game.batch('fill 1 307 12 13 309 14 air',
               'kill @e[type=item,x=1,y=306,z=12,dx=13,dy=3,dz=2]')
    check_repairs(game, full)
    print("PASS workbench storage, private grid, tool filters, wear, repair rules and first-placement marker", flush=True)


def check_repairs(game, full):
    # Recipe matching is global, including vanilla crafters. Preserve the vanilla iron pickaxe recipe.
    tools = ((2, "ic2:forge_hammer"), (6, "ic2:cutter"), (10, "minecraft:iron_pickaxe"))
    for x, item in tools:
        game.batch(f'setblock {x+1} 308 13 barrel',
                   f'setblock {x} 308 13 crafter[orientation=east_up]',
                   f'item replace block {x} 308 13 container.0 with {item}[damage=23]',
                   f'item replace block {x} 308 13 container.1 with {item}[damage=19]',
                   f'setblock {x} 307 13 redstone_block')
    game.batch(
        'setblock 13 308 13 ic2:industrial_workbench{Items:[' + full +
        ',{Slot:27b,id:"ic2:forge_hammer",count:1},{Slot:29b,id:"ic2:cutter",count:1}]}',
        'setblock 13 309 13 hopper[facing=down]',
        'item replace block 13 309 13 container.0 with ic2:forge_hammer[damage=5]',
        'item replace block 13 309 13 container.1 with ic2:cutter[damage=8]')
    game.sprint(12)
    require(game, 'IC2_WORKBENCH_REPAIRS',
        *(f'data get block {x} 308 13' for x in (2,3,6,7,10,11,13)), 'data get block 13 309 13',
        'execute unless items block 3 308 13 container.* * unless items block 7 308 13 container.* *'
        ' if items block 2 308 13 container.0 ic2:forge_hammer[damage=23]'
        ' if items block 2 308 13 container.1 ic2:forge_hammer[damage=19]'
        ' if items block 6 308 13 container.0 ic2:cutter[damage=23]'
        ' if items block 6 308 13 container.1 ic2:cutter[damage=19]'
        ' unless items block 10 308 13 container.* * if items block 11 308 13 container.0 iron_pickaxe[damage=0]'
        ' unless items block 13 308 13 container.28 * unless items block 13 308 13 container.30 *'
        ' if items block 13 309 13 container.0 ic2:forge_hammer[damage=5]'
        ' if items block 13 309 13 container.1 ic2:cutter[damage=8] run say IC2_WORKBENCH_REPAIRS')
    game.batch('fill 1 307 12 13 309 14 air',
               'kill @e[type=item,x=1,y=306,z=12,dx=13,dy=3,dz=2]')
