"""Regression tests for charged components, modifiers, fluid covers, radiation and the new blocks."""
from equipment_test import require


def verify(game):
    setups = [
        # An upgraded drill must retain more than its normal 100 EU/t transfer limit.
        (["", "diamond", "", "diamond", "ic2:drill[custom_data={ic2Charge:19321}]", "diamond"],
         'ic2:diamond_drill[custom_data~{ic2Charge:19321}]'),
        (["ic2:circuit","ic2:re_battery[custom_data={ic2Charge:4000}]","ic2:circuit",
          "ic2:re_battery[custom_data={ic2Charge:8000}]","","ic2:re_battery[custom_data={ic2Charge:1500}]",
          "ic2:circuit","ic2:re_battery[custom_data={ic2Charge:200}]","ic2:circuit"],
         "ic2:charging_re_battery[custom_data~{ic2Charge:13700}]"),
        (["ic2:iridium_plate","ic2:nano_boots[custom_data={ic2Charge:250}]","ic2:iridium_plate",
          "ic2:rubber_boots","ic2:lapotron_crystal[custom_data={ic2Charge:9999900}]","ic2:rubber_boots"],
         "ic2:quantum_boots[custom_data~{ic2Charge:10000000}]"),
        (["ic2:forge_hammer[damage=79]","iron_ingot"],"ic2:iron_plate"),
    ]
    setup, checks = [], []
    for idx,(grid,product) in enumerate(setups):
        x=2+idx*4
        src,dst=f'{x} 207 2',f'{x+1} 207 2'
        setup.extend([f'setblock {dst} barrel',f'setblock {src} crafter[orientation=east_up]'])
        setup.extend(f'item replace block {src} container.{i} with {item}' for i,item in enumerate(grid) if item)
        setup.append(f'setblock {x} 206 2 redstone_block')
        checks.extend([f'data get block {dst} Items',f'execute if items block {dst} container.0 {product}'
                       f' unless items block {dst} container.1 * unless items block {src} container.* * run say IC2_ENERGY_CRAFT_{idx}'])
    game.batch(*setup)
    game.sprint(7)
    output=game.batch(*checks)
    for i in range(len(setups)):
        if f'[Server] IC2_ENERGY_CRAFT_{i}' not in output:
            raise RuntimeError(f"Charged crafting {i}\n{output}")

    game.batch(
        "setblock 2 207 5 ic2:induction_furnace{eu:5}",
        "item replace block 2 207 5 container.5 with ic2:redstone_inverter_upgrade 2",
        "setblock 5 207 5 ic2:induction_furnace{eu:5}",
        "item replace block 5 207 5 container.5 with ic2:redstone_inverter_upgrade",
        "item replace block 5 207 5 container.6 with ic2:redstone_inverter_upgrade",
        "setblock 8 207 5 ic2:induction_furnace{eu:5}",
        "item replace block 8 207 5 container.5 with ic2:redstone_inverter_upgrade",
        "setblock 8 208 5 redstone_block",
        "setblock 11 207 5 ic2:induction_furnace{eu:5}",
        "item replace block 11 207 5 container.5 with ic2:redstone_inverter_upgrade",
        "setblock 11 206 5 stone",
        "setblock 11 206 6 stone",
        "setblock 11 207 6 redstone_wire",
        "setblock 11 206 7 stone",
        "setblock 11 207 7 redstone_wire",
        "setblock 11 207 8 redstone_block",
    )
    game.sprint(7)
    require(game,"IC2_INVERTED",
            *(f"data get block {x} 207 5" for x in [2,5,8,11]),
            "execute if block 2 207 5 ic2:induction_furnace{eu:0}"
            " if block 5 207 5 ic2:induction_furnace{eu:5}"
            " if block 8 207 5 ic2:induction_furnace{eu:5}"
            " if block 11 207 6 redstone_wire[power=14] if block 11 207 5 ic2:induction_furnace{eu:0} run say IC2_INVERTED")
    game.batch(
        'setblock 2 207 9 ic2:iron_tank{ic2Amount:1000,ic2FluidId:"minecraft:water"}',
        'setblock 3 207 9 ic2:steel_pipe_large{Items:[{Slot:4b,id:"ic2:pump_lv_cover",count:1}]}',
        'setblock 6 207 9 ic2:iron_tank{ic2Amount:1000,ic2FluidId:"minecraft:water"}',
        'setblock 7 207 9 ic2:steel_pipe_large{Items:[{Slot:4b,id:"ic2:pump_mv_cover",count:1}]}')
    game.sprint(1)
    # MC 26.4 executes an additional game tick when sprint returns to the frozen state.
    require(game,"IC2_COVERS",*(f"data get block {x} 207 9" for x in [2,3,6,7]),
            "execute if block 2 207 9 ic2:iron_tank{ic2Amount:936}"
            " if block 3 207 9 ic2:steel_pipe_large{ic2Amount:64}"
            " if block 6 207 9 ic2:iron_tank{ic2Amount:744}"
            " if block 7 207 9 ic2:steel_pipe_large{ic2Amount:256} run say IC2_COVERS")
    game.batch('setblock 14 207 9 ic2:generator',
               'item replace block 14 207 9 container.0 with ic2:filled_fuel_can[custom_data={value:40}]')
    game.sprint(25)
    require(game,"IC2_FUEL_CAN", "data get block 14 207 9",
            "execute if block 14 207 9 ic2:generator{ic2Energy:200,ic2Fuel:0}"
            " if items block 14 207 9 container.0 ic2:empty_fuel_can run say IC2_FUEL_CAN")
    game.batch("setblock 2 207 12 stone","setblock 2 208 12 ic2:resin_sheet",
               "setblock 2 207 12 air","setblock 4 207 12 stone","setblock 5 207 12 ic2:rubber_sheet",
               "setblock 6 207 12 stone","setblock 9 207 12 ic2:wool_sheet",
               "setblock 11 206 12 stone","setblock 11 207 12 ic2:reinforced_door[half=lower]",
               "setblock 11 208 12 ic2:reinforced_door[half=upper]","setblock 12 207 12 redstone_block",
               "summon minecraft:cow 14 208 12 {NoGravity:1b,NoAI:1b,Tags:[\"ic2_dose\"]}",
               "effect give @e[tag=ic2_dose] ic2:radiation 5 2 true")
    game.sprint(9)
    require(game,"IC2_SHEETS","data get entity @e[tag=ic2_dose,limit=1] Health",
            "execute if block 2 208 12 air if block 5 207 12 ic2:rubber_sheet if block 9 207 12 ic2:wool_sheet"
            " if block 11 207 12 ic2:reinforced_door[open=true]"
            " if entity @e[tag=ic2_dose,nbt={Health:9.5f}] run say IC2_SHEETS")
    game.batch("kill @e[tag=ic2_dose]","fill 0 206 0 15 208 15 air")
    liquids=["creosote","hot_water","heavy_water","pahoehoe_lava","milk"]
    setup, full, empty=[],[],[]
    for i,name in enumerate(liquids):
        pos=f"{2+i*2} 209 4"
        setup.extend([f"setblock {pos} ic2:iron_tank", f"item replace block {pos} container.0 with ic2:{name}_cell"])
        full.append(f'if block {pos} ic2:iron_tank{{ic2Amount:1000,ic2FluidId:"ic2:{name}"}}'
                    f' if items block {pos} container.1 ic2:fluid_cell')
        empty.append(f'if block {pos} ic2:iron_tank{{ic2Amount:0}} if items block {pos} container.3 ic2:{name}_cell')
    game.batch(*setup)
    game.sprint(3)
    require(game,"IC2_CELL_DRAIN","execute "+" ".join(full)+" run say IC2_CELL_DRAIN")
    game.batch(*(f"item replace block {2+i*2} 209 4 container.2 with ic2:fluid_cell" for i in range(len(liquids))))
    game.sprint(3)
    require(game,"IC2_CELL_FILL","execute "+" ".join(empty)+" run say IC2_CELL_FILL")
    game.batch('setblock 2 209 4 air','setblock 2 209 4 ic2:iron_tank',
               'item replace block 2 209 4 container.0 with minecraft:milk_bucket',
               'item replace block 2 209 4 container.2 with ic2:fluid_cell')
    game.sprint(3)
    require(game,"IC2_MILK","execute if items block 2 209 4 container.1 minecraft:bucket"
            " if items block 2 209 4 container.3 ic2:milk_cell run say IC2_MILK")
    game.batch("fill 0 209 0 15 209 15 air")
    print("PASS 5 fluid cell round trips and milk bucket conversion",flush=True)
    print("PASS retained EU, charge cap, tool breakage, inverter slots, pump covers, fuel cans, sheets, reinforced door and radiation",flush=True)
