"""Exercise a 5x5x5 reactor split across the real edge of a loaded area."""
import time


def verify(game):
    anchor = "1536 1536"
    game.batch("forceload add " + anchor)
    try:
        for _ in range(120):
            if "[Server] PORT_ANCHOR" in game.batch("execute if loaded 1536 272 1536 run say PORT_ANCHOR"):
                break
            time.sleep(0.1)
        else:
            raise RuntimeError("Remote reactor fixture chunk unavailable")
        for phase, ticks in enumerate((50, 64, 32, 64, 64, 300, 100, 3, 3, 3, 3)):
            if phase <= 6:
                game.sprint(ticks)
            else:
                game.advance(ticks)
            for _ in range(20):
                output = game.batch(f"ic2_port_range_{phase}")
                if f"IC2_PORT_RANGE_WAIT_{phase}" not in output:
                    break
                game.sprint(32)
            if f"IC2_PORT_RANGE_PASS_{phase}" not in output:
                raise RuntimeError(f"Reactor access check failed at phase {phase}\n{output}")
    finally:
        game.batch("forceload remove " + anchor)
    print("PASS vanilla hoppers, port upgrades, shared inventories, open vessel, core unload and stale access",flush=True)
    print("PASS reactor chamber owners, replacement and shared 60 EU across 12 ticks after a mid-cycle load",flush=True)


def legacy(game):
    from equipment_test import require
    game.batch("fill 6 171 6 10 175 10 ic2:reactor_vessel outline",
               "setblock 8 173 8 ic2:nuclear_reactor{ic2Coolant:701,ic2HotCoolant:113}",
               *(f"setblock {p} ic2:reactor_chamber" for p in
                 ("7 173 8", "9 173 8", "8 172 8", "8 174 8", "8 173 7", "8 173 9")),
               "setblock 8 175 8 ic2:reactor_access_hatch",
               "setblock 6 173 8 ic2:reactor_fluid_port",
               "setblock 5 173 8 ic2:iron_tank",
               "setblock 2 173 3 ic2:nuclear_reactor",
               "setblock 2 174 3 ic2:reactor_chamber",
               "item replace block 8 173 8 container.9 with ic2:heat_vent")
    game.sprint(23)
    require(game, "PORT_LEGACY_SAVE", "data get block 8 173 8",
            "execute if block 8 173 8 ic2:nuclear_reactor{ic2Fluid:1b,ic2Coolant:701,ic2HotCoolant:113}"
            " if items block 8 173 8 container.9 ic2:heat_vent"
            " unless data block 6 173 8 Items run say PORT_LEGACY_SAVE")


def migrate(game):
    from equipment_test import require
    require(game, "PORT_LEGACY_EMPTY", "data get block 6 173 8",
            "execute if block 8 173 8 ic2:nuclear_reactor{ic2Fluid:1b,ic2Coolant:701,ic2HotCoolant:113}"
            " unless items block 6 173 8 container.0 * run say PORT_LEGACY_EMPTY")
    game.batch("setblock 8 176 8 hopper[facing=down]",
               "setblock 2 175 3 hopper[facing=down]",
               "item replace block 8 176 8 container.0 with ic2:heat_vent",
               "item replace block 2 175 3 container.0 with ic2:heat_vent",
               "item replace block 6 173 8 container.0 with ic2:fluid_ejector_upgrade[minecraft:custom_data={dir:5}]")
    game.sprint(10)
    settled(game)


def settled(game):
    from equipment_test import require
    require(game, "PORT_STABLE", "data get block 8 173 8", "data get block 2 173 3",
            "data get block 6 173 8", "data get block 5 173 8",
            'execute if block 8 173 8 ic2:nuclear_reactor{ic2Fluid:1b,ic2Coolant:701,ic2HotCoolant:0}'
            ' if items block 8 173 8 container.9 ic2:heat_vent if items block 8 173 8 container.0 ic2:heat_vent'
            ' if items block 2 173 3 container.0 ic2:heat_vent'
            ' unless items block 8 176 8 container.0 * unless items block 2 175 3 container.0 *'
            ' if items block 6 173 8 container.0 ic2:fluid_ejector_upgrade[minecraft:custom_data~{dir:5}]'
            ' if block 5 173 8 ic2:iron_tank{ic2FluidId:"ic2:hot_coolant",ic2Amount:113} run say PORT_STABLE')


def main():
    import argparse
    import os
    from pathlib import Path
    import shutil
    import tempfile
    import server_test

    parser = argparse.ArgumentParser(description="Upgrade an isolated 26.4.9 reactor world and read it twice")
    parser.add_argument("target", choices=("fabric", "neoforge", "both"), nargs="?", default="both")
    parser.add_argument("--baseline", type=Path, required=True, help="Directory containing 26.4.9 ic2-26.4-<target>.jar")
    parser.add_argument("--accept-eula", action="store_true")
    args = parser.parse_args()
    if not args.accept_eula:
        parser.error("Read https://aka.ms/MinecraftEULA and pass --accept-eula only if you agree.")
    java = Path(os.environ["JAVA_HOME"]).resolve() / "bin/java"
    reports = server_test.PROJECT / "build/reports"
    reports.mkdir(parents=True, exist_ok=True)
    logs = Path(tempfile.mkdtemp(prefix="reactor-ports-", dir=reports))
    for target in (("fabric", "neoforge") if args.target == "both" else [args.target]):
        filename = f"ic2-26.4-{target}.jar"
        old = args.baseline.resolve() / filename
        new = server_test.PROJECT / "build/libs" / filename
        if not old.is_file() or old.read_bytes() == new.read_bytes():
            parser.error(f"Expected a different 26.4.9 baseline at {old}")
        with tempfile.TemporaryDirectory(dir=logs) as temp:
            home = Path(temp)
            command = server_test.prepare(home, target, java)
            for version, phase in ((old, legacy), (new, migrate), (new, settled)):
                shutil.copyfile(version, home / "mods/ic2.jar")
                with server_test.server(home, command, logs / f"{target}-{phase.__name__}.log") as game:
                    phase(game)
        print(f"PASS {target} legacy reactor port, hatch, chamber, two reloads and 113 mB conserved",flush=True)


if __name__ == "__main__":
    main()
