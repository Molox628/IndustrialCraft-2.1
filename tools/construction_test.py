"""World checks in an isolated space after the other server tests have completed."""
from equipment_test import require

AREA = '@e[type=item,x=0,y=224,z=0,dx=15,dy=9,dz=15]'

def count(game, name, expected, marker):
    entities = AREA[:-1]+',nbt={Item:{id:"'+name+'"}}]'
    require(game,marker,
            'scoreboard players set total ic2_parts 0',
            f'execute as {entities} store result score @s ic2_parts run data get entity @s Item.count',
            f'execute as {entities} run scoreboard players operation total ic2_parts += @s ic2_parts',
            'scoreboard players get total ic2_parts',
            f'execute if score total ic2_parts matches {expected} run say {marker}')


def verify(game):
    game.batch('scoreboard objectives add ic2_parts dummy','fill 0 224 0 15 224 15 stone',
               'fill 1 225 1 14 232 14 air','kill '+AREA,
               'setblock 2 225 4 stone','setblock 2 225 9 stone',
               'setblock 2 226 4 ic2:reinforced_wood_scaffold','fill 3 226 4 8 226 4 ic2:wood_scaffold',
               'setblock 2 226 9 ic2:reinforced_iron_scaffold','fill 3 226 9 14 226 9 ic2:wood_scaffold',
               'setblock 14 226 10 ic2:iron_scaffold')
    game.sprint(4)
    require(game,'IC2_SPAN',
            'execute if block 7 226 4 ic2:wood_scaffold if block 8 226 4 air'
            ' if block 14 226 9 ic2:wood_scaffold if block 14 226 10 air run say IC2_SPAN')
    count(game,'ic2:wood_scaffold',1,'IC2_SHORT_OVERHANG')
    count(game,'ic2:iron_scaffold',1,'IC2_LONG_OVERHANG')
    game.batch('kill '+AREA,'setblock 2 225 4 air','setblock 2 225 9 air')
    game.sprint(20)
    require(game,'IC2_COLLAPSE','execute if block 2 226 4 air if block 2 226 9 air'
            ' if block 7 226 4 air if block 14 226 9 air run say IC2_COLLAPSE')
    for item,total,marker in [('ic2:wood_scaffold',18,'IC2_WOOD'),('minecraft:stick',2,'IC2_STICKS'),
                              ('ic2:iron_scaffold',1,'IC2_IRON'),('ic2:iron_fence',1,'IC2_FENCE'),
                              ('ic2:reinforced_iron_scaffold',0,'IC2_NO_STEEL_COPY'),
                              ('ic2:reinforced_wood_scaffold',0,'IC2_NO_WOOD_COPY')]:
        count(game,item,total,marker)
    game.batch('kill '+AREA,'setblock 4 226 11 ic2:wall[color=red,surface=4]',
               'setblock 4 226 11 air destroy','setblock 4 226 11 air destroy')
    count(game,'ic2:wall',1,'IC2_SINGLE_WALL')
    require(game,'IC2_COLORED_WALL', f'execute as {AREA} run data get entity @s Item',
            'execute if entity '+AREA[:-1]+',nbt={Item:{id:"ic2:wall",components:{"minecraft:block_state":{color:"red"}}}}]'
            ' unless data entity '+AREA[:-1]+',limit=1] Item.components."minecraft:block_state".surface run say IC2_COLORED_WALL')
    for y in (225,226):
        game.batch('kill '+AREA,'setblock 6 225 6 ic2:reinforced_door[half=lower]',
                   'setblock 6 226 6 ic2:reinforced_door[half=upper]',
                   f'setblock 6 {y} 6 air destroy')
        game.sprint(3)
        count(game,'ic2:reinforced_door',1,'IC2_ONE_DOOR_'+str(y))
    game.batch('kill '+AREA,'fill 0 224 0 15 224 15 air','scoreboard objectives remove ic2_parts')
    print('PASS scaffold spans 5/12, single collapse and component recovery, coloured wall drops',flush=True)
