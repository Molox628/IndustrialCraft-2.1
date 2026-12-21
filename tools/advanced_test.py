"""Advanced upgrade tests for a frozen 26.4 server. No player or external container is touched."""
from equipment_test import require


def module(direction, sample, *settings, pull=False):
    op = 'pulling' if pull else 'ejector'
    values = [f'dir:{direction}b', *settings]
    if sample:
        values.append('Items:[{Slot:0b,count:1,' + sample + '}]')
    return f'ic2:advanced_{op}_upgrade[minecraft:custom_data={{' + ','.join(values) + '}]'


def verify(game):
    direct = 'metaSettings:{active:1b,type:1b}'
    tin = module(6, 'id:"ic2:tin_plate"', direct)
    exact = module(4, 'id:"minecraft:diamond",components:{"minecraft:custom_data":{batch:8}}',
                   'nbtSettings:{active:1b,type:2b}')
    fuzzy = module(5, 'id:"ic2:re_battery",components:{"minecraft:custom_data":{ic2Charge:50,batch:7}}',
                   'nbtSettings:{active:1b,type:1b}',
                   'energySettings:{active:1b,type:3b,normal:"2000",normalComp:0b,extra:"3000",extraComp:1b}',
                   pull=True)
    invalid = module(6, 'id:"minecraft:gold_ingot"', 'metaSettings:{active:1b,type:90b}')
    nothing = module(5, '', pull=True)
    resin = module(5, 'id:"ic2:resin"', direct, pull=True)
    rubber = module(6, 'id:"ic2:rubber"', direct)
    game.batch(
        'setblock 2 311 2 ic2:item_buffer_2',
        'setblock 1 311 2 minecraft:chest',
        'setblock 3 311 2 minecraft:chest',
        'item replace block 3 311 2 container.0 with ic2:tin_plate 63',
        'item replace block 2 311 2 container.0 with ic2:copper_plate 5',
        'item replace block 2 311 2 container.1 with ic2:tin_plate 6',
        'item replace block 2 311 2 container.9 with ' + tin + ' 2',
        'setblock 7 311 2 ic2:item_buffer_2',
        'setblock 6 311 2 minecraft:chest',
        'setblock 8 311 2 minecraft:chest',
        'item replace block 7 311 2 container.9 with ' + fuzzy,
        *(f'item replace block 6 311 2 container.{slot} with ic2:re_battery'
          f'[minecraft:custom_data={{ic2Charge:{charge},batch:{batch}}}]'
          for slot, (charge, batch) in enumerate(((1999,7),(2000,7),(2999,7),(3000,7),(2500,8)))),
        'item replace block 8 311 2 container.0 with ic2:re_battery[minecraft:custom_data={ic2Charge:2100,batch:7}]',
        'setblock 12 311 2 ic2:item_buffer_2',
        'setblock 12 311 3 minecraft:chest',
        'item replace block 12 311 2 container.0 with diamond[minecraft:custom_data={batch:7}]',
        'item replace block 12 311 2 container.1 with diamond[minecraft:custom_data={batch:8}]',
        'item replace block 12 311 2 container.9 with ' + exact)
    game.batch(
        'setblock 2 311 8 ic2:item_buffer_2',
        'setblock 3 311 8 minecraft:chest',
        'item replace block 2 311 8 container.0 with gold_ingot 12',
        'item replace block 2 311 8 container.9 with ' + invalid,
        'setblock 7 311 8 ic2:item_buffer_2',
        'setblock 6 311 8 minecraft:chest',
        'item replace block 6 311 8 container.0 with iron_ingot 11',
        'item replace block 7 311 8 container.9 with ' + nothing,
        'setblock 11 311 8 minecraft:chest',
        'setblock 12 311 8 ic2:extractor{ic2Energy:600}',
        'setblock 13 311 8 minecraft:chest',
        'item replace block 11 311 8 container.0 with ic2:resin',
        'item replace block 12 311 8 container.7 with ' + resin,
        'item replace block 12 311 8 container.8 with ' + rubber,
        'setblock 5 314 12 ic2:item_buffer_2',
        'setblock 5 313 12 minecraft:chest',
        'setblock 5 315 12 minecraft:chest',
        'item replace block 5 314 12 container.0 with quartz 8',
        'item replace block 5 314 12 container.9 with ic2:ejector_upgrade[minecraft:custom_data={dir:2b}]')
    # A pulling-only neighbour must be able to remove the finished product laterally.
    # A separate owner ejects upwards into the underside of a macerator.
    game.batch(
        'setblock 11 314 10 ic2:extractor{ic2Energy:600}',
        'item replace block 11 314 10 container.0 with ic2:resin',
        'item replace block 11 314 10 container.7 with ic2:energy_storage_upgrade',
        'setblock 12 314 10 ic2:item_buffer_2',
        'item replace block 12 314 10 container.9 with ' + module(5, 'id:"ic2:rubber"', direct, pull=True),
        'setblock 13 313 12 ic2:item_buffer_2',
        'item replace block 13 313 12 container.0 with minecraft:raw_copper',
        'item replace block 13 313 12 container.9 with ' + module(2, 'id:"minecraft:raw_copper"', direct),
        'setblock 13 314 12 ic2:macerator{ic2Energy:600}')
    game.sprint(25)
    require(game, "IC2_UPGRADE_META", *(f"data get block {x} 311 2" for x in (1, 2, 3)),
            'execute unless items block 1 311 2 container.* * '
            'if data block 2 311 2 Items[{Slot:0b,id:"ic2:copper_plate",count:5}] '
            'unless items block 2 311 2 container.1 * '
            'if data block 2 311 2 Items[{Slot:9b,id:"ic2:advanced_ejector_upgrade",count:2}] '
            'if data block 3 311 2 Items[{Slot:0b,id:"ic2:tin_plate",count:64}] '
            'if data block 3 311 2 Items[{Slot:1b,id:"ic2:tin_plate",count:5}] run say IC2_UPGRADE_META')
    require(game, "IC2_UPGRADE_RANGE", *(f"data get block {x} 311 2" for x in (6, 7, 8)),
            'execute if items block 6 311 2 container.0 ic2:re_battery unless items block 6 311 2 container.1 * '
            'unless items block 6 311 2 container.2 * if items block 6 311 2 container.3 ic2:re_battery '
            'if items block 6 311 2 container.4 ic2:re_battery if items block 8 311 2 container.0 ic2:re_battery '
            'if items block 7 311 2 container.0 ic2:re_battery[minecraft:custom_data~{ic2Charge:2000,batch:7}] '
            'if items block 7 311 2 container.1 ic2:re_battery[minecraft:custom_data~{ic2Charge:2999,batch:7}] '
            'unless items block 7 311 2 container.2 * run say IC2_UPGRADE_RANGE')
    require(game, "IC2_UPGRADE_EXACT", "data get block 12 311 2", "data get block 12 311 3",
            'execute if items block 12 311 2 container.0 diamond[minecraft:custom_data~{batch:7}] '
            'unless items block 12 311 2 container.1 * '
            'if items block 12 311 3 container.0 diamond[minecraft:custom_data~{batch:8}] '
            'unless items block 12 311 3 container.1 * run say IC2_UPGRADE_EXACT')
    require(game, "IC2_UPGRADE_SAFE", "data get block 2 311 8", "data get block 7 311 8",
            'execute unless items block 3 311 8 container.* * unless items block 7 311 8 container.0 * '
            'if data block 2 311 8 Items[{id:"minecraft:gold_ingot",count:12}] '
            'if data block 6 311 8 Items[{id:"minecraft:iron_ingot",count:11}] '
            'unless items block 5 313 12 container.* * unless items block 5 314 12 container.0 * '
            'if data block 5 315 12 Items[{id:"minecraft:quartz",count:8}] run say IC2_UPGRADE_SAFE')
    game.sprint(310)
    require(game, "IC2_UPGRADE_LINE", *(f"data get block {x} 311 8" for x in (11,12,13)),
            'execute unless items block 11 311 8 container.* * unless items block 12 311 8 container.0 * '
            'unless items block 12 311 8 container.1 * if block 12 311 8 ic2:extractor{ic2Energy:0} '
            'if data block 13 311 8 Items[{Slot:0b,id:"ic2:rubber",count:3}] '
            'unless items block 13 311 8 container.1 * run say IC2_UPGRADE_LINE')
    require(game, "IC2_MACHINE_FACES", "data get block 11 314 10", "data get block 12 314 10",
            "data get block 13 313 12", "data get block 13 314 12",
            'execute unless items block 11 314 10 container.1 * '
            'if items block 11 314 10 container.7 ic2:energy_storage_upgrade '
            'if data block 12 314 10 Items[{Slot:0b,id:"ic2:rubber",count:3}] '
            'unless items block 13 313 12 container.0 * '
            'if data block 13 314 12 Items[{Slot:1b,id:"ic2:crushed_copper",count:2}] '
            'run say IC2_MACHINE_FACES')
    game.batch('fill 1 310 1 14 315 14 minecraft:air')
    print("PASS directional upgrades, metadata, EU range, fuzzy and exact NBT, invalid filters, side extraction and bottom insertion", flush=True)
