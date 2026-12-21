"""Experimental farm machines, one 10-tick scan at a time. Run after the mining fixture."""
from equipment_test import require


def save(game):
    """Install a legacy seed and meter two full cells during the pre-restart run."""
    game.batch(
        "setblock 13 119 12 minecraft:farmland[moisture=7]",
        'setblock 13 120 12 ic2:crop_stick{cropOwner:"ic2",cropId:"reed",currentSize:3b,'
        'statGrowth:17b,statGain:8b,statResistance:31b,scanLevel:4b,storageWeedEX:45s}',
        "setblock 12 120 12 ic2:cropmatron{water:1950,weedEx:1999}",
        "item replace block 12 120 12 container.7 with ic2:water_cell[minecraft:custom_data={batch:83}]",
        "item replace block 12 120 12 container.8 with ic2:weed_ex_cell[minecraft:custom_data={batch:84}]",
    )


def restore(game):
    """Both technical item IDs, components and exact residual amounts must survive disk I/O."""
    require(game, "IC2_FARM_RESTART", "data get block 13 120 12", "data get block 12 120 12",
            'execute if block 13 120 12 ic2:crop_stick[frame=50]{crop:"reed",size:3,growth:17,gain:8,resistance:31,scan:4}'
            " if block 12 120 12 ic2:cropmatron{water:2000,weedEx:2000}"
            " if items block 12 120 12 container.7 ic2:partial_water_cell[minecraft:custom_data~{batch:83,ic2CropMb:950}]"
            " if items block 12 120 12 container.8 ic2:partial_weed_ex_cell[minecraft:custom_data~{batch:84,ic2CropMb:999}]"
            " unless items block 12 120 12 container.9 * unless items block 12 120 12 container.10 *"
            " run say IC2_FARM_RESTART")
    game.batch("fill 12 119 12 13 120 12 air", "kill @e[type=item,x=11,y=118,z=11,dx=4,dy=4,dz=3]")
    print("PASS crop genome, scan level and labelled partial cells after a world restart", flush=True)


def verify(game):
    game.batch(
        # Incrementing position 119 visits the adjacent block to the west. All three actions cost 31 EU.
        "setblock 3 119 8 minecraft:farmland[moisture=7]",
        'setblock 3 120 8 ic2:crop_stick{crop:"wheat",size:1}',
        "setblock 4 120 8 ic2:cropmatron{position:119,eu:31}",
        "setblock 5 120 8 minecraft:chest",
        "item replace block 5 120 8 container.0 with ic2:fertilizer 3",
        "item replace block 4 120 8 container.7 with minecraft:water_bucket",
        "item replace block 4 120 8 container.8 with ic2:weed_ex_cell",
        "item replace block 4 120 8 container.12 with ic2:pulling_upgrade",
        # No room in the harvester, even though its upgrades and battery slots are empty.
        "setblock 7 119 8 minecraft:farmland[moisture=7]",
        'setblock 7 120 8 ic2:crop_stick{crop:"wheat",size:7}',
        "setblock 8 120 8 ic2:crop_harvester{position:119,eu:21}",
        *[f"item replace block 8 120 8 container.{i} with minecraft:wheat 64" for i in range(15)],
        # Pull into the water tank while a full return slot blocks the other tank.
        'setblock 13 120 8 ic2:iron_tank{ic2FluidId:"minecraft:water",ic2Amount:750}',
        "setblock 12 120 8 ic2:cropmatron",
        "item replace block 12 120 8 container.12 with ic2:fluid_pulling_upgrade 2",
        "item replace block 12 120 8 container.8 with ic2:weed_ex_bucket",
        "item replace block 12 120 8 container.10 with minecraft:bucket 16",
        # Only 50 mB of water and 1 mB of pesticide fit. Neither partial cell belongs in the output yet.
        "setblock 2 120 12 ic2:cropmatron{water:1950,weedEx:1999}",
        "item replace block 2 120 12 container.7 with ic2:partial_water_cell[minecraft:custom_data={ic2CropMb:999}]",
        "item replace block 2 120 12 container.8 with ic2:weed_ex_cell",
        # These two 2.8.222 tiles accept energy modules but never apply their modifiers.
        "setblock 4 120 12 ic2:cropmatron",
        "item replace block 4 120 12 container.11 with ic2:energium_dust",
        "item replace block 4 120 12 container.12 with ic2:transformer_upgrade",
        "item replace block 4 120 12 container.13 with ic2:energy_storage_upgrade",
        "setblock 8 120 12 ic2:crop_harvester",
        "setblock 9 120 12 minecraft:chest",
        "item replace block 8 120 12 container.0 with minecraft:carrot 8",
        "item replace block 8 120 12 container.16 with ic2:ejector_upgrade",
        # A single packet from the EU grid. A scan may spend 1 EU depending on the initial tick.
        "setblock 11 120 12 ic2:batbox[facing=east]{ic2Energy:32}",
        "setblock 12 120 12 ic2:crop_harvester",
    )
    game.advance(10)
    require(game, "IC2_FARM_PARTIAL", "data get block 2 120 12",
            "execute if block 2 120 12 ic2:cropmatron{water:2000,weedEx:2000}"
            " if items block 2 120 12 container.7 ic2:partial_water_cell[minecraft:custom_data~{ic2CropMb:949}]"
            " if items block 2 120 12 container.8 ic2:partial_weed_ex_cell[minecraft:custom_data~{ic2CropMb:999}]"
            " unless items block 2 120 12 container.9 * unless items block 2 120 12 container.10 * run say IC2_FARM_PARTIAL")
    require(game, "IC2_MATRON", "data get block 3 120 8", "data get block 4 120 8",
            "execute if block 4 120 8 ic2:cropmatron{position:120,eu:0,water:800,weedEx:850}"
            " if block 3 120 8 ic2:crop_stick{herbicide:150}"
            ' if block 4 120 8 ic2:cropmatron{Items:[{Slot:0b,id:"ic2:fertilizer",count:2}]}'
            " unless items block 5 120 8 container.0 *"
            " if items block 4 120 8 container.9 minecraft:bucket"
            " if items block 4 120 8 container.10 ic2:fluid_cell run say IC2_MATRON")
    require(game, "IC2_FARM_PACKED", "data get block 7 120 8", "data get block 8 120 8",
            "execute if block 8 120 8 ic2:crop_harvester{position:120,eu:20}"
            " if block 7 120 8 ic2:crop_stick{size:7} run say IC2_FARM_PACKED")
    require(game, "IC2_FARM_UPGRADES", "data get block 12 120 8", "data get block 4 120 12",
            "data get block 9 120 12", "data get block 12 120 12",
            "execute if block 12 120 8 ic2:cropmatron{water:750,weedEx:0}"
            " if block 13 120 8 ic2:iron_tank{ic2Amount:0}"
            " if items block 12 120 8 container.8 ic2:weed_ex_bucket"
            " if block 4 120 12 ic2:cropmatron{eu:9999,position:1}"
            ' if block 9 120 12 minecraft:chest{Items:[{Slot:0b,id:"minecraft:carrot",count:8}]}'
            " if items block 8 120 12 container.16 ic2:ejector_upgrade"
            " if block 11 120 12 ic2:batbox{ic2Energy:0}"
            " unless block 12 120 12 ic2:crop_harvester{eu:0} run say IC2_FARM_UPGRADES")

    game.batch("data merge block 8 120 8 {position:119,eu:21}",
               "data merge block 2 120 12 {water:0,weedEx:0}",
               "item replace block 8 120 8 container.14 with minecraft:wheat 63",
               "item replace block 12 120 8 container.10 with minecraft:air")
    game.advance(10)
    require(game, "IC2_FARM_REMAINDER", "data get block 2 120 12",
            "execute if block 2 120 12 ic2:cropmatron{water:949,weedEx:999}"
            " unless items block 2 120 12 container.7 * unless items block 2 120 12 container.8 *"
            " if items block 2 120 12 container.9 ic2:fluid_cell if items block 2 120 12 container.10 ic2:fluid_cell"
            " run say IC2_FARM_REMAINDER")
    # Harvest amount follows the crop card's random gain. Regrowth is deterministic.
    require(game, "IC2_FARM_REGROW", "data get block 7 120 8", "data get block 8 120 8", "data get block 12 120 8",
            "execute if block 8 120 8 ic2:crop_harvester{position:120}"
            " if block 7 120 8 ic2:crop_stick{size:2}"
            " if block 12 120 8 ic2:cropmatron{water:750,weedEx:1000}"
            " unless items block 12 120 8 container.8 *"
            " if items block 12 120 8 container.10 minecraft:bucket run say IC2_FARM_REGROW")
    game.batch("fill 1 118 7 14 120 13 air", "kill @e[type=item,x=0,y=117,z=6,dx=15,dy=5,dz=8]")
    print("PASS 31 EU crop care, full and partial harvest slots, batteries, grid, upgrades and blocked containers",
          flush=True)
    check_growth(game)


def check_growth(game):
    # Six metal crops at their last growth threshold and two controls with invalid roots.
    roots = [
        ("ferru", "minecraft:deepslate_iron_ore", 3),
        ("aurelia", "minecraft:gold_block", 4),
        ("cyprium", "minecraft:copper_ore", 3),
        ("stagnium", "ic2:tin_ore", 3),
        ("plumbiscus", "ic2:lead_block", 3),
        ("shining", "ic2:silver_block", 4),
    ]
    commands, checks = [], []
    for index, (card, block, stage) in enumerate(roots + [("ferru", "minecraft:copper_block", 3),
                                                         ("aurelia", "minecraft:air", 4)]):
        x, z = 2 + index % 6 * 2, 8 + index // 6 * 4
        expected = stage + int(index < len(roots))
        commands.extend([
            f"setblock {x} 118 {z} {block}",
            f"setblock {x} 119 {z} minecraft:farmland[moisture=7]",
            f'setblock {x} 120 {z} ic2:crop_stick{{crop:"{card}",size:{stage},points:2200,water:200,fertilizer:100}}',
        ])
        checks.append(f' if block {x} 120 {z} ic2:crop_stick{{crop:"{card}",size:{expected},water:199,fertilizer:99}}')
    game.batch(*commands,
               "fill 6 119 12 12 119 12 minecraft:farmland",
               "setblock 7 120 12 minecraft:sea_lantern",
               # Same fields and numeric widths as TileEntityCrop.writeToNBT.
               'setblock 6 120 12 ic2:crop_stick{cropOwner:"ic2",cropId:"wheat",currentSize:1b,growthPoints:999s,'
               'statGrowth:3b,statGain:2b,statResistance:5b,scanLevel:4b,storageWater:200s,storageNutrients:100s,storageWeedEX:24s}',
               'setblock 8 120 12 ic2:crop_stick{crop:"eatingplant",size:2}',
               'summon minecraft:pig 8.5 120 12.5 {Tags:["ic2_crop_target"],NoAI:1b,Silent:1b,PersistenceRequired:1b}',
               'setblock 12 120 12 ic2:crop_stick{crop:"redwheat",size:7}',
               "setblock 13 120 12 minecraft:redstone_lamp")
    # NBT loading must refresh the render frame and redstone output on the first tick.
    game.advance(1)
    require(game, "IC2_FARM_FRAME", "data get block 12 120 12",
            'execute if block 13 120 12 minecraft:redstone_lamp[lit=true] run say IC2_FARM_FRAME')
    game.advance(255)
    require(game, "IC2_FARM_ROOTS", *[f"data get block {x} 120 8" for x in range(2, 14, 2)],
            "data get block 2 120 12", "data get block 4 120 12",
            "execute" + "".join(checks) + " run say IC2_FARM_ROOTS")
    require(game, "IC2_FARM_SPECIAL", "data get block 6 120 12", "data get block 8 120 12",
            "data get entity @e[tag=ic2_crop_target,limit=1] Health", "data get block 12 120 12",
            'execute if block 6 120 12 ic2:crop_stick{crop:"wheat",size:2,growth:3,gain:2,resistance:5,scan:4,'
            'water:199,fertilizer:99,herbicide:24,terrainNutrients:5}'
            ' if data block 6 120 12 terrainHumidity if data block 6 120 12 terrainAirQuality'
            ' if block 8 120 12 ic2:crop_stick{eaten:1b} if entity @e[tag=ic2_crop_target,nbt={Health:6.0f}]'
            ' if block 13 120 12 minecraft:redstone_lamp[lit=true] run say IC2_FARM_SPECIAL')
    game.batch("kill @e[tag=ic2_crop_target]", "fill 1 118 7 14 120 13 air",
               "kill @e[type=item,x=0,y=117,z=6,dx=15,dy=5,dz=8]")
    print("PASS partial cell conservation and all six metal crops with valid and invalid roots in 256 ticks", flush=True)
    print("PASS legacy crop fields, terrain samples, eating plant damage and redwheat signal", flush=True)
