"""Test the server's recycler tag filter and UU price cache across a data pack reload."""
import json
import time
from equipment_test import require

TAG = "ic2_test:recycle"


def tag_file(home):
    return home / "world/datapacks/uu_check/data/ic2_test/tags/item/recycle.json"


def configure(home):
    path = tag_file(home)
    path.parent.mkdir(parents=True)
    (home / "world/datapacks/uu_check/pack.mcmeta").write_text(json.dumps({
        "pack":{"description":"Local IC2 recycler check","min_format":129,"max_format":129}}))
    path.write_text(json.dumps({"values":["minecraft:diamond"]}))
    cfg = home / "config/IC2.ini"
    cfg.parent.mkdir(exist_ok=True)
    with cfg.open("a",encoding="utf-8") as output:
        output.write(f"\n[balance]\nrecyclerWhitelist = #{TAG}\n")


def check(game, allowed_x, other_x):
    # The eligible machine waits for space for a possible scrap. The other consumes
    # an unlisted item without a roll, even though its output is blocked.
    require(game,"IC2_RECYCLER_TAG",*(f"data get block {x} 136 2" for x in (2,5)),
            f'execute if block {allowed_x} 136 2 ic2:recycler{{ic2Energy:90}}'
            f' if items block {allowed_x} 136 2 container.0 #{TAG}'
            f' unless items block {other_x} 136 2 container.0 *'
            f' if block {other_x} 136 2 ic2:recycler{{ic2Energy:89}}'
            ' if items block 2 136 2 container.1 minecraft:stone'
            ' if items block 5 136 2 container.1 minecraft:stone run say IC2_RECYCLER_TAG')


def place(game):
    game.batch("fill 1 135 1 10 138 5 air",
        'setblock 2 136 2 ic2:recycler{ic2Energy:90,ic2Progress:44}',
        'item replace block 2 136 2 container.0 with minecraft:diamond',
        'item replace block 2 136 2 container.1 with minecraft:stone',
        'setblock 5 136 2 ic2:recycler{ic2Energy:90,ic2Progress:44}',
        'item replace block 5 136 2 container.0 with minecraft:cobblestone',
        'item replace block 5 136 2 container.1 with minecraft:stone',
        'setblock 8 136 2 ic2:pattern_storage{patterns:["ic2:scrap"]}',
        'setblock 9 136 2 ic2:replicator{current:"ic2:scrap",mode:1,eu:1024,tank:1}')
    game.sprint(3)


def verify(game, home):
    place(game)
    check(game,2,5)
    require(game,"IC2_UU_DEAR","data get block 9 136 2",
        'execute if block 9 136 2 ic2:replicator{mode:1,eu:0,tank:0}'
        ' unless items block 9 136 2 container.1 * run say IC2_UU_DEAR')
    tag_file(home).write_text(json.dumps({"values":["minecraft:cobblestone"]}))
    game.send("reload")
    for _ in range(150):
        if "[Server] IC2_TAG_CHANGED" in game.batch(
                f"execute unless items block 2 136 2 container.0 #{TAG} run say IC2_TAG_CHANGED"):
            break
        time.sleep(0.1)
    else:
        raise RuntimeError("Test tag was not reloaded")
    place(game)
    check(game,5,2)
    require(game,"IC2_UU_CHEAP","data get block 9 136 2",
        'execute if block 9 136 2 ic2:replicator{mode:0,eu:0,tank:0}'
        ' if items block 9 136 2 container.1 ic2:scrap run say IC2_UU_CHEAP')
    game.batch("fill 1 135 1 10 138 5 air")
    print("PASS recycler whitelist and UU quote reloaded from diamond to cobblestone",flush=True)
