"""Run the Creative-only machines on the same frozen chunk as the production tests."""
from equipment_test import require
from private_reference import IMPORTED, available


def verify(game):
    # A sprint may include the extra server tick returning to freeze. Bound each
    # conversion by its stored energy and test exact per-tick limits in JUnit.
    game.batch(
        "setblock 3 141 3 ic2:mass_fabricator{eu:1000000,consumedScrap:999488,scrap:512}",
        "setblock 5 141 3 ic2:mass_fabricator{eu:512}",
        "item replace block 5 141 3 container.0 with ic2:scrap_box",
        "setblock 7 141 3 ic2:mass_fabricator{eu:2048}",
        "item replace block 7 141 3 container.0 with ic2:scrap",
        "item replace block 7 141 3 container.5 with ic2:transformer_upgrade",
        "setblock 7 142 3 minecraft:redstone_block",
        "setblock 9 141 3 ic2:uu_assembly_bench{eu:80,pattern:511}",
        "item replace block 9 141 3 container.0 with ic2:matter 9",
        "setblock 11 141 3 ic2:uu_assembly_bench{eu:2,progress:39,pattern:16,stencil:1b}",
        "item replace block 11 141 3 container.10 with ic2:matter",
        "setblock 13 141 3 ic2:uu_assembly_bench{eu:80}",
        "item replace block 13 141 3 container.0 with ic2:matter",
        'setblock 7 141 5 ic2:mass_fabricator{eu:1000000,consumedScrap:999488,scrap:512,'
        'Items:[{Slot:1b,id:"ic2:matter",count:64}]}',
        "setblock 3 141 5 ic2:trading_terminal",
        "setblock 5 141 5 ic2:trading_terminal",
        "item replace block 5 141 5 container.0 with ic2:remote_interface_upgrade 2",
    )
    game.sprint(3)
    require(game, "IC2_SOLID_UU",
            *(f"data get block {x} 141 3" for x in (3, 5, 7, 9, 11, 13)),
            "data get block 5 141 5",
            "execute if block 3 141 3 ic2:mass_fabricator{eu:0,consumedScrap:0,scrap:0}"
            " if items block 3 141 3 container.1 ic2:matter"
            " if block 5 141 3 ic2:mass_fabricator{eu:512,consumedScrap:512,scrap:449488}"
            " unless items block 5 141 3 container.0 *"
            " if block 7 141 3 ic2:mass_fabricator{eu:2048,consumedScrap:0,scrap:0}"
            " if items block 7 141 3 container.0 ic2:scrap"
            " if block 9 141 3 ic2:uu_assembly_bench{pattern:511}"
            " if items block 9 141 3 container.20 ic2:matter"
            ' if data block 11 141 3 Items[{Slot:13b,id:"minecraft:stone",count:16}]'
            " if block 3 141 5 ic2:trading_terminal{range:512}"
            " if block 5 141 5 ic2:trading_terminal{range:1024} run say IC2_SOLID_UU")
    require(game, "IC2_UU_BLOCKED", "data get block 7 141 5",
            'execute if block 7 141 5 ic2:mass_fabricator{eu:1000000,consumedScrap:1000000,scrap:0,'
            'Items:[{Slot:1b,id:"ic2:matter",count:64}]} run say IC2_UU_BLOCKED')
    game.batch("setblock 7 142 3 air", "item replace block 7 141 5 container.1 with minecraft:air")
    game.sprint(3)
    require(game, "IC2_UU_TRANSFORMER", "data get block 7 141 3",
            "execute if block 7 141 3 ic2:mass_fabricator{eu:2048,consumedScrap:2048,scrap:47952}"
            ' if block 7 141 5 ic2:mass_fabricator{eu:0,consumedScrap:0,scrap:0,'
            'Items:[{Slot:1b,id:"ic2:matter",count:1}]} run say IC2_UU_TRANSFORMER')
    game.sprint(40)
    require(game, "IC2_LOCKED_UU", "data get block 9 141 3", "data get block 13 141 3",
            "execute if block 9 141 3 ic2:uu_assembly_bench{eu:0,progress:0,pattern:511}"
            " if items block 9 141 3 container.13 minecraft:diamond"
            " unless items block 9 141 3 container.0 *"
            " if block 13 141 3 ic2:uu_assembly_bench{eu:80,progress:0}"
            " if items block 13 141 3 container.0 ic2:matter run say IC2_LOCKED_UU")
    game.batch("fill 1 141 1 13 142 5 air")

    # Reach every result through the actual registry and inventory. No crafting table fallback.
    table = IMPORTED / "ic2/legacy-assembly.tsv"
    if not available(table):
        return
    grid = (0, 1, 2, 9, 10, 11, 18, 19, 20)
    setup, checks = [], []
    for i, row in enumerate(table.read_text().splitlines()):
        shape, result, count = row.split("\t")
        pos = f"{i % 10 + 2} 141 {i // 10 + 1}"
        items = ",".join(f'{{Slot:{slot}b,id:"ic2:matter",count:1}}' for slot, ch in zip(grid, shape) if ch == "U")
        mask = sum(1 << index for index, ch in enumerate(shape) if ch == "U")
        setup.append(f"setblock {pos} ic2:uu_assembly_bench{{eu:80,stencil:1b,pattern:{mask},Items:[{items}]}}")
        checks.append(f"execute if block {pos} ic2:uu_assembly_bench{{eu:0,progress:0}}"
                      f' if data block {pos} Items[{{Slot:13b,id:"{result}",count:{count}}}]'
                      f" run say IC2_UU_{i}_OK")
    if len(setup) != 41:
        raise RuntimeError("Expected 41 solid UU recipes")
    game.batch(*setup)
    game.sprint(40)
    output = game.batch(*checks)
    missing = [cmd for i, cmd in enumerate(checks) if f"[Server] IC2_UU_{i}_OK" not in output]
    if missing:
        raise RuntimeError(f"Failed UU recipes {missing}\n{output}")
    game.batch("fill 1 141 1 13 142 5 air")
    print("PASS solid UU, redstone, amplifier, transformer, terminal range and all 41 assembly patterns", flush=True)
