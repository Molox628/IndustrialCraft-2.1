"""Conservation, price matching and paid EU checks for both kinds of vending machine."""
from equipment_test import require

CLEAR = "fill 1 316 9 14 319 14 air"
DROPS = "kill @e[type=item,x=1,y=316,z=9,dx=13,dy=3,dz=5]"
OWNER = "12345678-1234-1234-1234-123456789012"


def trade(x, z, *, goods=1, payment=2, output="", owner="", infinite=False):
    fields = [f'Items:[{{Slot:0b,id:"minecraft:emerald",count:2}},'
              f'{{Slot:1b,id:"minecraft:diamond",count:{goods}}},'
              f'{{Slot:2b,id:"minecraft:emerald",count:{payment}}}{output}]']
    if owner:
        fields.append(f'ic2Owner:"{owner}"')
    if infinite:
        fields.append("ic2Infinite:1b")
    return f'setblock {x} 317 {z} ic2:trade_o_mat{{{",".join(fields)}}}'


def repeated(game):
    # A full output freezes the next sale. The first two sales must fill the existing payment stack.
    game.batch(CLEAR, DROPS,
        trade(1,9,goods=3,payment=6,output=',{Slot:3b,id:"minecraft:diamond",count:58}'),
        "data merge block 1 317 9 {ic2TradeCount:41}",
        "setblock 2 317 9 barrel",
        "item replace block 2 317 9 container.5 with diamond 9",
        "item replace block 2 317 9 container.22 with emerald 60",
        # A double chest is a single inventory even when only its empty half touches the shop.
        trade(4,9,goods=3,payment=4),
        "setblock 5 317 9 chest[facing=north,type=left] strict",
        "setblock 6 317 9 chest[facing=north,type=right] strict",
        "item replace block 6 317 9 container.3 with diamond 5",
        "item replace block 6 317 9 container.25 with emerald 7",
        # The inherited ownership must apply both to withdrawal and to the deposit.
        "setblock 8 317 9 ic2:personal_chest", trade(9,9,owner=OWNER),
        "setblock 10 317 9 barrel",
        "item replace block 8 317 9 container.51 with diamond 2",
        "item replace block 10 317 9 container.3 with diamond",
        "item replace block 10 317 9 container.9 with emerald 14",
        # Two malformed profiles must never have privileged access to one another.
        trade(12,9,owner="invalid"),
        'setblock 13 317 9 ic2:personal_chest{ic2Owner:"invalid"}',
        'item replace block 13 317 9 container.0 with diamond')
    game.batch(
        trade(1,12),f'setblock 2 317 12 ic2:personal_chest{{ic2Owner:"{OWNER}"}}',
        'item replace block 2 317 12 container.0 with diamond',
        "setblock 2 316 12 hopper[facing=down]",
        "setblock 2 318 12 hopper[facing=down]",
        "item replace block 2 318 12 container.0 with coal 3",
        # The third debit cannot fit in the EU account. Keep that payment in the customer slot.
        f'setblock 4 317 12 ic2:energy_o_mat{{ic2Owner:"{OWNER}",ic2Offer:100,ic2Credit:2147483447}}',
        "setblock 5 317 12 ic2:personal_chest",
        "item replace block 4 317 12 container.0 with emerald 2",
        "item replace block 4 317 12 container.1 with emerald 6",
        # A matching payment is insufficient for a different lot of goods.
        trade(7,12),"setblock 8 317 12 barrel",
        "item replace block 7 317 12 container.1 with diamond[minecraft:custom_data={lot:9}]",
        "item replace block 8 317 12 container.0 with diamond[minecraft:custom_data={lot:8}]",
        # Linked machines may only access the other machine's external input and output.
        trade(10,12),
        'setblock 11 317 12 ic2:trade_o_mat{Items:[{Slot:0b,id:"minecraft:emerald",count:2},'
        '{Slot:3b,id:"minecraft:diamond",count:1}]}')
    game.sprint(10)
    require(game,"IC2_TRADE_REPEAT",
        *(f"data get block {x} 317 9" for x in (1,2,4,5,6)),
        'execute if block 1 317 9 ic2:trade_o_mat{ic2TradeCount:43,Items:['
        '{Slot:2b,id:"minecraft:emerald",count:2},{Slot:3b,id:"minecraft:diamond",count:64}]} '
        'if block 2 317 9 barrel{Items:[{Slot:5b,id:"minecraft:diamond",count:3},{Slot:22b,id:"minecraft:emerald",count:64}]} '
        'unless items block 2 317 9 container.0 * '
        'if block 4 317 9 ic2:trade_o_mat{ic2TradeCount:1,Items:['
        '{Slot:2b,id:"minecraft:emerald",count:2},{Slot:3b,id:"minecraft:diamond",count:3}]} '
        'unless items block 5 317 9 container.* * '
        'if block 6 317 9 chest{Items:[{Slot:3b,id:"minecraft:diamond",count:2},{Slot:25b,id:"minecraft:emerald",count:9}]} '
        'run say IC2_TRADE_REPEAT')
    require(game,"IC2_TRADE_PRIVILEGES",
        *(f"data get block {x} 317 9" for x in (8,9,10,12,13)),
        *(f"data get block {x} 317 12" for x in (1,2,4,5)),
        'execute if block 9 317 9 ic2:trade_o_mat{ic2TradeCount:1} '
        f'if block 8 317 9 ic2:personal_chest{{ic2Owner:"{OWNER}",Items:['
        '{id:"minecraft:emerald",count:2},{Slot:51b,id:"minecraft:diamond",count:1}]} '
        'if block 10 317 9 barrel{Items:[{Slot:3b,id:"minecraft:diamond",count:1},{Slot:9b,id:"minecraft:emerald",count:14}]} '
        'if block 12 317 9 ic2:trade_o_mat{ic2TradeCount:0} if items block 13 317 9 container.0 diamond '
        'if block 1 317 12 ic2:trade_o_mat{ic2TradeCount:0} if items block 2 317 12 container.0 diamond '
        'unless items block 2 317 12 container.* coal unless items block 2 316 12 container.* * '
        'if block 2 318 12 hopper{Items:[{id:"minecraft:coal",count:3}]} '
        'if block 4 317 12 ic2:energy_o_mat{ic2Credit:2147483647,Items:[{Slot:1b,id:"minecraft:emerald",count:2}]} '
        f'if block 5 317 12 ic2:personal_chest{{ic2Owner:"{OWNER}",Items:[{{id:"minecraft:emerald",count:4}}]}} '
        'run say IC2_TRADE_PRIVILEGES')
    require(game,"IC2_TRADE_LINKED",
        *(f"data get block {x} 317 12" for x in (7,8,10,11)),
        'execute if block 7 317 12 ic2:trade_o_mat{ic2TradeCount:0} if items block 7 317 12 container.2 emerald '
        'if items block 8 317 12 container.0 diamond[minecraft:custom_data~{lot:8}] '
        'unless items block 8 317 12 container.* emerald '
        'if block 10 317 12 ic2:trade_o_mat{ic2TradeCount:1} if items block 10 317 12 container.3 diamond '
        'unless items block 10 317 12 container.2 * unless items block 11 317 12 container.3 * '
        'if block 11 317 12 ic2:trade_o_mat{ic2TradeCount:0,Items:['
        '{Slot:0b,id:"minecraft:emerald",count:2},{Slot:2b,id:"minecraft:emerald",count:2}]} run say IC2_TRADE_LINKED')
    # Clearing the output or restoring stock resumes exactly the pending transaction.
    game.batch("data remove block 1 317 9 Items[{Slot:3b}]",
               "item replace block 5 317 9 container.0 with diamond")
    game.sprint(4)
    require(game,"IC2_TRADE_RESUMED",
        *(f"data get block {x} 317 9" for x in (1,2,4,5,6)),
        'execute if block 1 317 9 ic2:trade_o_mat{ic2TradeCount:44,Items:[{Slot:3b,id:"minecraft:diamond",count:3}]} '
        'unless items block 1 317 9 container.2 * unless items block 2 317 9 container.* diamond '
        'if block 2 317 9 barrel{Items:[{Slot:0b,id:"minecraft:emerald",count:2},{Slot:22b,id:"minecraft:emerald",count:64}]} '
        'if block 4 317 9 ic2:trade_o_mat{ic2TradeCount:2,Items:[{Slot:3b,id:"minecraft:diamond",count:6}]} '
        'unless items block 4 317 9 container.2 * unless items block 5 317 9 container.* * '
        'unless items block 6 317 9 container.* diamond if block 6 317 9 chest{Items:[{Slot:25b,id:"minecraft:emerald",count:11}]} '
        'run say IC2_TRADE_RESUMED')


def removal(game):
    # The client suite uses the real wrenches. Here exercise the same removal side effects
    # with a command, independently of the player's tool, and count every physical item.
    game.batch(CLEAR, DROPS, "scoreboard objectives add ic2shopdrops dummy",
               'setblock 3 317 11 ic2:personal_chest[lit=true]',
               'setblock 6 317 11 ic2:trade_o_mat[lit=true]{Items:['
               '{Slot:0b,id:"minecraft:emerald",count:8},{Slot:1b,id:"minecraft:diamond",count:3},'
               '{Slot:2b,id:"minecraft:emerald",count:6},{Slot:3b,id:"minecraft:diamond",count:5}]}',
               'setblock 10 317 11 ic2:energy_o_mat{Items:['
               '{Slot:0b,id:"minecraft:emerald",count:8},{Slot:1b,id:"minecraft:emerald",count:1},'
               '{Slot:2b,id:"ic2:advanced_re_battery",count:1},{Slot:5b,id:"ic2:transformer_upgrade",count:2}]}')
    game.sprint(21)
    require(game, "IC2_TRADE_MODULE",
            'execute if block 3 317 11 ic2:personal_chest[lit=false] '
            'if block 6 317 11 ic2:trade_o_mat[lit=true] run say IC2_TRADE_MODULE')
    game.batch(*(f"setblock {x} 317 11 air destroy" for x in (3,6,10)))
    counts={"ic2:personal_chest":1, "ic2:trade_o_mat":1, "ic2:remote_interface_upgrade":1,
            "ic2:energy_o_mat":1, "ic2:advanced_re_battery":1, "ic2:transformer_upgrade":2,
            "minecraft:emerald":23, "minecraft:diamond":8}
    for index,(item,count) in enumerate(counts.items()):
        selected='@e[type=item,x=1,y=316,z=9,dx=13,dy=3,dz=5,nbt={Item:{id:"'+item+'"}}]'
        marker=f"IC2_TRADE_DROP_{index}"
        require(game,marker,
                "scoreboard players set found ic2shopdrops 0",
                f"execute as {selected} store result score @s ic2shopdrops run data get entity @s Item.count",
                f"execute as {selected} run scoreboard players operation found ic2shopdrops += @s ic2shopdrops",
                f"execute if score found ic2shopdrops matches {count} run say {marker}")
    game.batch("scoreboard objectives remove ic2shopdrops",CLEAR,DROPS)


def verify(game):
    # Split stock, blocked payment, incompatible or overfull output and component mismatch.
    game.batch(CLEAR, DROPS,
        trade(1,9,goods=3,payment=4), 'setblock 2 317 9 barrel',
        'item replace block 2 317 9 container.0 with minecraft:diamond',
        'item replace block 2 317 9 container.1 with minecraft:diamond 2',
        trade(4,9),'setblock 5 317 9 barrel',
        'item replace block 5 317 9 container.0 with minecraft:diamond',
        *(f'item replace block 5 317 9 container.{i} with minecraft:stone 64' for i in range(1,27)))
    game.batch(
        trade(7,9,output=',{Slot:3b,id:"minecraft:stone",count:1}'),'setblock 8 317 9 barrel',
        'item replace block 8 317 9 container.0 with minecraft:diamond',
        trade(10,9,goods=2,output=',{Slot:3b,id:"minecraft:diamond",count:63}'),'setblock 11 317 9 barrel',
        'item replace block 11 317 9 container.0 with minecraft:diamond 2',
        trade(13,9),'setblock 14 317 9 barrel',
        'item replace block 13 317 9 container.0 with minecraft:emerald[minecraft:custom_data={invoice:7}] 2',
        'item replace block 13 317 9 container.1 with minecraft:diamond[minecraft:custom_data={lot:3}]',
        'item replace block 14 317 9 container.0 with minecraft:diamond[minecraft:custom_data={lot:3}]')
    # Two shops compete for the last payout. Private stock may only move between devices with matching owners.
    game.batch(
        trade(1,11), 'setblock 2 317 11 barrel', trade(3,11),
        'item replace block 2 317 11 container.0 with minecraft:diamond',
        trade(5,11,owner=OWNER),f'setblock 6 317 11 ic2:personal_chest{{ic2Owner:"{OWNER}"}}',
        'item replace block 6 317 11 container.0 with minecraft:diamond',
        trade(8,11,owner=OWNER),'setblock 9 317 11 ic2:personal_chest{ic2Owner:"12345678-1234-1234-1234-123456789013"}',
        'item replace block 9 317 11 container.0 with minecraft:diamond',
        trade(11,11),'setblock 11 316 11 hopper[facing=down]',
        trade(13,11,goods=3,payment=5,infinite=True))
    # The energy account authorizes exactly two 100 EU sales. No EU enters through the output face.
    game.batch(
        'setblock 1 317 14 ic2:batbox[facing=east]{ic2Energy:320}',
        'setblock 2 317 14 ic2:energy_o_mat[facing=up]{ic2Offer:100}',
        'setblock 3 317 14 barrel','setblock 2 318 14 ic2:batbox[facing=east]',
        'item replace block 2 317 14 container.0 with minecraft:emerald 2',
        'item replace block 2 317 14 container.1 with minecraft:emerald 4',
        'setblock 5 317 14 ic2:energy_o_mat[facing=up]{ic2Credit:100}',
        'setblock 5 318 14 ic2:batbox[facing=down]{ic2Energy:160}',
        'setblock 7 317 14 ic2:energy_o_mat{ic2Energy:128}',
        'item replace block 7 317 14 container.5 with ic2:transformer_upgrade',
        'item replace block 7 317 14 container.2 with ic2:advanced_re_battery',
        'setblock 9 317 14 ic2:energy_o_mat{ic2Energy:128,Items:[{Slot:2b,id:"ic2:advanced_re_battery",count:1}]}',
        'setblock 11 317 14 ic2:energy_o_mat{ic2Credit:2147483637}',
        'setblock 12 317 14 barrel',
        'item replace block 11 317 14 container.0 with minecraft:emerald 2',
        'item replace block 11 317 14 container.1 with minecraft:emerald 2',
        'setblock 14 317 14 ic2:energy_o_mat',
        'item replace block 14 317 14 container.0 with minecraft:emerald 2',
        'item replace block 14 317 14 container.1 with minecraft:emerald 2')
    game.sprint(20)
    require(game,"IC2_TRADE_SPLIT",
        *(f"data get block {x} 317 9" for x in (1,2,4,5)),
        'execute if block 1 317 9 ic2:trade_o_mat{ic2TradeCount:1,Items:['
        '{Slot:2b,id:"minecraft:emerald",count:2},{Slot:3b,id:"minecraft:diamond",count:3}]} '
        'if block 2 317 9 barrel{Items:[{id:"minecraft:emerald",count:2}]} unless items block 2 317 9 container.* diamond '
        'if block 4 317 9 ic2:trade_o_mat{ic2TradeCount:0,Items:[{Slot:2b,id:"minecraft:emerald",count:2}]} '
        'unless items block 4 317 9 container.3 * if items block 5 317 9 container.0 diamond '
        'unless items block 5 317 9 container.* emerald run say IC2_TRADE_SPLIT')
    require(game,"IC2_TRADE_OUTPUT",
        *(f"data get block {x} 317 9" for x in (7,8,10,11,13,14)),
        'execute if block 7 317 9 ic2:trade_o_mat{ic2TradeCount:0} if items block 7 317 9 container.3 stone '
        'if items block 8 317 9 container.0 diamond unless items block 8 317 9 container.* emerald '
        'if block 10 317 9 ic2:trade_o_mat{ic2TradeCount:0,Items:[{Slot:3b,id:"minecraft:diamond",count:63}]} '
        'if block 11 317 9 barrel{Items:[{id:"minecraft:diamond",count:2}]} unless items block 11 317 9 container.* emerald '
        'if block 13 317 9 ic2:trade_o_mat{ic2TradeCount:0} if items block 13 317 9 container.2 emerald '
        'unless items block 14 317 9 container.* emerald run say IC2_TRADE_OUTPUT')
    game.batch('item replace block 13 317 9 container.2 with minecraft:emerald[minecraft:custom_data={invoice:7}] 2')
    game.sprint(2)
    require(game,"IC2_TRADE_COMPONENTS",
        "data get block 13 317 9","data get block 14 317 9",
        'execute if block 13 317 9 ic2:trade_o_mat{ic2TradeCount:1} unless items block 13 317 9 container.2 * '
        'if items block 13 317 9 container.3 diamond[minecraft:custom_data~{lot:3}] '
        'if items block 14 317 9 container.* emerald[minecraft:custom_data~{invoice:7}] '
        'unless items block 14 317 9 container.* diamond run say IC2_TRADE_COMPONENTS')
    # Both tick orders are legal. A second payout or a second debit must fail the check.
    race = game.batch(*(f"data get block {x} 317 11" for x in (1,2,3)), *(
        f'execute if block {winner} 317 11 ic2:trade_o_mat{{ic2TradeCount:1}} '
        f'if items block {winner} 317 11 container.3 diamond unless items block {winner} 317 11 container.2 * '
        f'if block {loser} 317 11 ic2:trade_o_mat{{ic2TradeCount:0,Items:[{{Slot:2b,id:"minecraft:emerald",count:2}}]}} '
        f'unless items block {loser} 317 11 container.3 * unless items block 2 317 11 container.* diamond '
        'if block 2 317 11 barrel{Items:[{id:"minecraft:emerald",count:2}]} run say IC2_TRADE_RACE'
        for winner,loser in ((1,3),(3,1))))
    if race.count("[Server] IC2_TRADE_RACE") != 1:
        raise RuntimeError(f"Expected one exchange from one shared inventory\n{race}")
    require(game,"IC2_TRADE_ACCESS",
        *(f"data get block {x} 317 11" for x in (5,6,8,9,11,13)), "data get block 11 316 11",
        'execute if block 5 317 11 ic2:trade_o_mat{ic2TradeCount:1} if items block 5 317 11 container.3 diamond '
        'if items block 6 317 11 container.* emerald unless items block 6 317 11 container.* diamond '
        'if block 8 317 11 ic2:trade_o_mat{ic2TradeCount:0} if items block 8 317 11 container.2 emerald '
        'unless items block 9 317 11 container.* emerald if items block 9 317 11 container.0 diamond '
        'unless items block 11 316 11 container.* * if items block 11 317 11 container.0 emerald '
        'if items block 11 317 11 container.1 diamond if items block 11 317 11 container.2 emerald '
        'if block 13 317 11 ic2:trade_o_mat{ic2TradeCount:2,ic2Infinite:1b,Items:['
        '{Slot:2b,id:"minecraft:emerald",count:1},{Slot:3b,id:"minecraft:diamond",count:6}]} run say IC2_TRADE_ACCESS')
    require(game,"IC2_TRADE_EU",
        *(f"data get block {x} 317 14" for x in (1,2,3,5,7,9,11,12,14)), "data get block 2 318 14","data get block 5 318 14",
        'execute if block 1 317 14 ic2:batbox{ic2Energy:120} '
        'if block 2 317 14 ic2:energy_o_mat{ic2Credit:0,ic2Energy:0,ic2Offer:100} '
        'if block 3 317 14 barrel{Items:[{id:"minecraft:emerald",count:4}]} '
        'if block 2 318 14 ic2:batbox{ic2Energy:200} unless items block 2 317 14 container.1 * '
        'if block 5 317 14 ic2:energy_o_mat{ic2Credit:100,ic2Energy:0} if block 5 318 14 ic2:batbox{ic2Energy:160} '
        'if block 7 317 14 ic2:energy_o_mat{ic2Energy:0} if items block 7 317 14 container.2 ic2:advanced_re_battery[minecraft:custom_data~{ic2Charge:128}] '
        'if block 9 317 14 ic2:energy_o_mat{ic2Energy:128} '
        'if block 11 317 14 ic2:energy_o_mat{ic2Credit:2147483637} if items block 11 317 14 container.1 emerald '
        'unless items block 12 317 14 container.* * if block 14 317 14 ic2:energy_o_mat{ic2Credit:0} '
        'if items block 14 317 14 container.1 emerald run say IC2_TRADE_EU')
    repeated(game)
    removal(game)
    print("PASS shared stock, payment, access, components, paid EU, output reservations and exact drops",flush=True)
