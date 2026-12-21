"""Additional single-batch lines for the isolated 26.4 server test."""
from dataclasses import dataclass


@dataclass(frozen=True)
class Case:
    z: int
    machine: str
    ingredient: str
    amount: int
    product: str
    count: int
    eu_per_tick: int
    ticks: int


CASES = (
    Case(2, "compressor", "minecraft:clay_ball", 4, "minecraft:clay", 1, 2, 300),
    Case(7, "extractor", "ic2:resin", 1, "ic2:rubber", 3, 2, 300),
    Case(13, "electric_furnace", "ic2:crushed_copper", 1, "minecraft:copper_ingot", 1, 3, 100),
)


def setup(game):
    for case in CASES:
        z = case.z
        for x, block in enumerate(("generator", "batbox[facing=east]", case.machine), 5):
            game.send(f"setblock {x} 65 {z} ic2:{block}")
        game.send(f"item replace block 5 65 {z} container.0 with minecraft:coal 1")
        game.send(f"item replace block 7 65 {z} container.0 with {case.ingredient} {case.amount}")


def _check(game, case, phase):
    # After the burn, the processor holds two cycles of EU and the BatBox holds the remainder.
    work = case.eu_per_tick * case.ticks
    buffer = 2 * work
    stored = 4000 - work - buffer
    z = case.z
    marker = f"IC2_{case.machine}_{phase}_OK"
    command = (
        f"execute if block 5 65 {z} ic2:generator{{ic2Fuel:0,ic2Energy:0}}"
        f" unless items block 5 65 {z} container.0 *"
        f" if block 6 65 {z} ic2:batbox{{ic2Energy:{stored}}}"
        f" if block 7 65 {z} ic2:{case.machine}{{ic2Progress:0,ic2Energy:{buffer}}}"
        f" unless items block 7 65 {z} container.0 *"
        f' if data block 7 65 {z} Items[{{Slot:1b,id:"{case.product}",count:{case.count}}}]'
        f" run say {marker}"
    )
    output = game.batch(*(f"data get block {x} 65 {z}" for x in (5, 6, 7)), command)
    if f"[Server] {marker}" not in output:
        raise RuntimeError(f"{case.machine} {phase}: expected {case.count} {case.product}, "
                           f"{buffer} EU in machine and {stored} EU in BatBox\n{output}")


def verify(game):
    """Call after restart and at least 600 ticks in total, before refilling the other lines."""
    for case in CASES:
        _check(game, case, "finished")
    # Leave all three machines powered with empty inputs for a complete extra cycle.
    game.sprint(max(case.ticks for case in CASES))
    for case in CASES:
        _check(game, case, "idle")
        print(f"PASS {case.machine} output, EU balance and no duplicate batch", flush=True)
