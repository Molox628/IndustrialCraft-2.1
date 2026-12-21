"""Scanner normalization, forbidden payloads, UU prices and independence of fractional credit."""
from equipment_test import require

CLEAR = "fill 1 135 1 14 138 14 air"


def verify(game):
    game.batch(CLEAR,
        'setblock 2 136 2 ic2:scanner_machine{eu:256,scan:3299,current:"ic2:energy_crystal"}',
        'item replace block 2 136 2 container.0 with ic2:energy_crystal[minecraft:custom_data={ic2Charge:1000000}]',
        'item replace block 2 136 2 container.2 with ic2:crystal_memory',
        'setblock 5 136 2 ic2:scanner_machine{eu:256,scan:3299,current:"ic2:basalt"}',
        'item replace block 5 136 2 container.0 with ic2:basalt',
        'item replace block 5 136 2 container.2 with ic2:crystal_memory',
        'setblock 8 136 2 ic2:scanner_machine{eu:256,scan:3299,current:"ic2:basalt"}',
        'item replace block 8 136 2 container.0 with ic2:basalt',
        'setblock 9 136 2 ic2:pattern_storage{patterns:["minecraft:copper_ore"]}',
        'setblock 12 136 2 ic2:scanner_machine{eu:256,scan:3299,current:"ic2:energy_crystal",Items:['
        '{Slot:0b,id:"ic2:energy_crystal",count:1,components:{"minecraft:custom_data":{extra:42}}}]}',
        'item replace block 12 136 2 container.2 with ic2:crystal_memory',
        'setblock 2 136 6 ic2:pattern_storage{patterns:["minecraft:diamond"]}',
        'setblock 3 136 6 ic2:replicator{current:"minecraft:diamond",mode:2,eu:247808,tank:48}',
        'setblock 5 136 6 ic2:pattern_storage{patterns:["minecraft:diamond"]}',
        'setblock 6 136 6 ic2:replicator{current:"minecraft:diamond",mode:2,eu:247808,tank:49,'
        'Items:[{Slot:1b,id:"minecraft:stone",count:1}]}',
        'setblock 8 136 6 ic2:pattern_storage{patterns:["ic2:energy_crystal"]}',
        'setblock 9 136 6 ic2:replicator{current:"ic2:energy_crystal",mode:1,eu:518144,tank:102}',
        'setblock 11 136 6 ic2:pattern_storage{patterns:["ic2:generator"]}',
        'setblock 12 136 6 ic2:replicator{current:"ic2:generator",mode:1,eu:500000,tank:1024}',
        'setblock 2 136 10 ic2:macerator{ic2Energy:600,ic2Progress:299}',
        'item replace block 2 136 10 container.0 with ic2:industrial_diamond',
        'setblock 5 136 10 ic2:macerator{ic2Energy:600,ic2Progress:299}',
        'item replace block 5 136 10 container.0 with ic2:energy_crystal[minecraft:custom_data={ic2Charge:1000000}]',
        'setblock 8 136 10 ic2:recycler{ic2Energy:90,ic2Progress:44,Items:[{Slot:0b,id:"ic2:ejector_upgrade",count:1}]}',
        'setblock 11 136 10 ic2:recycler{ic2Energy:90,ic2Progress:44}',
        'item replace block 11 136 10 container.0 with ic2:wall[minecraft:block_state={color:"red"}] 2')
    game.sprint(3)
    require(game,"IC2_SCAN_NORMALIZED",*(f"data get block {x} 136 2" for x in (2,5,8,12)),
        'execute if block 2 136 2 ic2:scanner_machine{scan:3300,eu:0,current:"ic2:energy_crystal"}'
        ' unless items block 2 136 2 container.0 *'
        ' if block 5 136 2 ic2:scanner_machine{scan:3300,eu:0,current:"minecraft:copper_ore"}'
        ' unless items block 5 136 2 container.0 *'
        ' if block 8 136 2 ic2:scanner_machine{eu:256,scan:0,scanState:7}'
        ' if items block 8 136 2 container.0 ic2:basalt'
        ' if block 12 136 2 ic2:scanner_machine{eu:256}'
        ' if items block 12 136 2 container.0 ic2:energy_crystal[minecraft:custom_data~{extra:42}]'
        ' run say IC2_SCAN_NORMALIZED')
    require(game,"IC2_VARIANT_MACHINES",*(f"data get block {x} 136 10" for x in (2,5,8,11)),
        'execute if items block 2 136 10 container.1 ic2:diamond_dust'
        ' unless items block 2 136 10 container.0 *'
        ' if block 5 136 10 ic2:macerator{Items:[{Slot:1b,id:"ic2:energium_dust",count:9}]}'
        ' unless items block 5 136 10 container.0 *'
        ' if block 8 136 10 ic2:recycler{ic2Energy:90} if items block 8 136 10 container.0 ic2:ejector_upgrade'
        ' if block 11 136 10 ic2:recycler{Items:[{Slot:0b,id:"ic2:wall",count:1}]}'
        ' if items block 11 136 10 container.0 ic2:wall[minecraft:block_state={color:"red"}]'
        ' run say IC2_VARIANT_MACHINES')
    game.sprint(1050)
    # 24.10159310182532 mB per diamond, 242 x 512 EU. The second one waits on the 49th mB.
    require(game,"IC2_UU_EXACT",*(f"data get block {x} 136 6" for x in (3,6,9,12)),
        'execute if block 3 136 6 ic2:replicator{tank:0,Items:[{Slot:1b,id:"minecraft:diamond",count:1}]}'
        ' if block 6 136 6 ic2:replicator{tank:49,eu:247808,Items:[{Slot:1b,id:"minecraft:stone",count:1}]}'
        ' if block 9 136 6 ic2:replicator{tank:0,eu:0,mode:0,Items:[{Slot:1b,id:"ic2:energy_crystal",count:1}]}'
        ' unless items block 9 136 6 container.1 ic2:energy_crystal[minecraft:custom_data]'
        ' if block 12 136 6 ic2:replicator{tank:1024,eu:500000} unless items block 12 136 6 container.1 *'
        ' run say IC2_UU_EXACT')
    game.batch('data merge block 3 136 6 {tank:1}', 'item replace block 6 136 6 container.1 with air')
    game.sprint(510)
    require(game,"IC2_UU_RESUME",*(f"data get block {x} 136 6" for x in (3,6)),
        'execute if block 3 136 6 ic2:replicator{tank:0,eu:0,Items:[{Slot:1b,id:"minecraft:diamond",count:2}]}'
        ' if block 6 136 6 ic2:replicator{tank:0,eu:0,Items:[{Slot:1b,id:"minecraft:diamond",count:2}]}'
        ' run say IC2_UU_RESUME')
    game.batch(CLEAR, "kill @e[type=item,x=1,y=135,z=1,dx=13,dy=3,dz=13]")
    print("PASS scanner variants and protected inputs, normalized patterns, 49 mB and 247808 EU for two diamonds, crystal without charge", flush=True)
