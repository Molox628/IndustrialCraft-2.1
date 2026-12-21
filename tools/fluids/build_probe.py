"""Compile the temporary server probe against the loader and the installed IC2 game API."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED


SOURCE = Path(__file__).resolve().parent
PROJECT = SOURCE.parents[1]
DEPS = PROJECT / ".work/deps"


def install(home, target, java):
    if target not in ("fabric", "neoforge"):
        raise ValueError(target)
    javac = Path(java).with_name("javac")
    with tempfile.TemporaryDirectory(dir=home) as scratch:
        work = Path(scratch)
        cp = [home / "mods/ic2.jar", DEPS / "minecraft-merged.jar", DEPS / f"architectury-{target}-23.2.3.jar", DEPS / "vanilla/*"]
        if target == "fabric":
            with ZipFile(DEPS / "fabric-api-0.169.4+26.4.jar") as api:
                for name in api.namelist():
                    if name.startswith(("META-INF/jars/fabric-transfer-api-v1-", "META-INF/jars/fabric-api-base-",
                                        "META-INF/jars/fabric-api-lookup-api-v1-")):
                        with api.open(name) as src, (work / Path(name).name).open("wb") as out:
                            shutil.copyfileobj(src, out)
            cp += [DEPS / "loader/*", work / "*"]
            platform = "Fabric"
        else:
            libraries = Path(os.environ.get("NEOFORGE_SERVER_HOME", PROJECT / ".work/neoforge")) / "libraries"
            cp += [p for p in libraries.rglob("*.jar") if "net/minecraft/server/" not in str(p)
                   and not p.name.endswith(("-fatjar.jar", "-server.jar", "-client.jar"))]
            platform = "Neo"
        classes = work / "classes"
        subprocess.run([javac, "-proc:none", "-cp", os.pathsep.join(map(str, cp)), "-d", classes,
                        SOURCE / "Probe.java", SOURCE / "CargoIntegrityProbe.java", SOURCE / "AnalyzerIntegrity.java", SOURCE / "CargoStorage.java", SOURCE / "CurrentProbe.java", SOURCE / "EffectsProbe.java", SOURCE / "RecipePolicyProbe.java", SOURCE / "ProductionProbe.java", SOURCE / "ReactorTrace.java", SOURCE / "ExplosionProbe.java", SOURCE / "EnergyProbe.java", SOURCE / "BlastFixtures.java", SOURCE / "HandheldProbe.java", SOURCE / "MiningProbe.java", SOURCE / "ConstructionProbe.java", SOURCE / "CropProbe.java", SOURCE / "GeneratorProbe.java",
                        SOURCE / "EquipmentCombatProbe.java", SOURCE / "CellSlotProbe.java", SOURCE / "AdvancedProbe.java", SOURCE / "PartProbe.java", SOURCE / "LaserProbe.java", SOURCE / "VehiclesProbe.java", SOURCE / "AutomationProbe.java", SOURCE / "WiringProbe.java", SOURCE / "TankProbe.java", SOURCE / "ReactorLinkProbe.java", SOURCE / "DrillProbe.java", SOURCE / "TerrainProbe.java", SOURCE / "CellUseProbe.java",
                        SOURCE / f"{platform}Probe.java", SOURCE / f"{platform}ItemsProbe.java", SOURCE / f"{platform}WaterProbe.java", SOURCE / f"{platform}TanksProbe.java"], check=True)
        with ZipFile(home / "mods/ic2-cell-probe.jar", "w", compression=ZIP_DEFLATED) as jar:
            for name in ("currents-input.tsv", "currents.tsv", "currents.contacts.tsv"):
                jar.write(SOURCE.parent / "legacy" / name, "ic2test/cells/" + name)
            jar.write(SOURCE.parent / "legacy/armor.tsv", "ic2test/cells/armor.tsv")
            jar.write(SOURCE.parent / "legacy/wearables.tsv", "ic2test/cells/wearables.tsv")
            jar.write(SOURCE.parent / "legacy/life-support.tsv", "ic2test/cells/life-support.tsv")
            for sheet in ("terrain", "drinks"):
                jar.write(SOURCE.parent / f"legacy/{sheet}.tsv",f"ic2test/cells/{sheet}.tsv")
            jar.write(SOURCE.parent / "legacy/upgrades.tsv","ic2test/cells/upgrades.tsv")
            jar.write(SOURCE.parent / "legacy/cells.tsv","ic2test/cells/cells.tsv")
            screens = PROJECT / ".work/reference/tools/legacy/screens.tsv"
            if screens.is_file():
                jar.write(screens, "ic2test/cells/screens.tsv")
            else:
                print("SKIP private generator, miner and automation menu surveys (missing screens.tsv)", flush=True)
            jar.write(SOURCE.parent / "legacy/blasts-strengths.tsv","ic2test/cells/blasts-strengths.tsv")
            jar.write(SOURCE.parent / "legacy/blasts.tsv", "ic2test/cells/blasts.tsv")
            for path in sorted(classes.rglob("*.class")):
                jar.write(path, path.relative_to(classes).as_posix())
            if target == "fabric":
                jar.writestr("fabric.mod.json", json.dumps({
                    "schemaVersion": 1, "id": "ic2_cell_probe", "version": "1.0.0", "environment": "server",
                    "entrypoints": {"main": ["ic2test.cells.FabricProbe"]}, "depends": {"ic2": "*", "architectury": "*"}
                }))
            else:
                jar.writestr("META-INF/neoforge.mods.toml", """modLoader="javafml"
loaderVersion="[1,)"
license="All Rights Reserved"
[[mods]]
modId="ic2_cell_probe"
version="1.0.0"
displayName="IC2 native cell test"
[[dependencies.ic2_cell_probe]]
modId="ic2"
type="required"
versionRange="[0,)"
ordering="AFTER"
side="SERVER"
""")


def building(game):
    result=game.batch("ic2_check_building")
    if "IC2_BUILDING_PASS" not in result:
        raise RuntimeError("Construction probe failed\n"+result)
    print("PASS lamp, sprayer, orientations, single growth, resin and protected tapping",flush=True)


def verify(game):
    result = game.batch("ic2_supplement_cargo")
    if "IC2_CARGO_PASS" not in result:
        raise RuntimeError("Supplemental cargo test failed\n" + result)
    print("PASS 44 container scenarios including 8 legacy recoveries, two analyzer handoffs", flush=True)
    import fluids_test
    import handheld_test
    import mining_test
    result = game.batch("ic2_check_native_cells")
    if "IC2_NATIVE_CELLS_PASS" not in result:
        raise RuntimeError("Native fluid transaction probe failed\n" + result)
    if "IC2_MENU_SURVEY_PASS" in result:
        print("PASS 21 generator menus, 5 mining/farm menus, 18 transport/automation menus, 2 reactor injector menus, 11 power menus, boiler and priority controls, shift-clicks and protected samples", flush=True)
    print("PASS 20 fluid types, player cells, nested rollback, partial transfers, wrong fluids and blocked slots", flush=True)
    print("PASS 376 original IC2 fluid currents and six block levels per step, 1296 lava contacts in both placement orders, 18 item impulses, torch and storage conservation", flush=True)
    print("PASS 8 laser modes, flight, 3x3, scatter, smelting, damage, armour packs, IC2 fluids, cancellation and TNT", flush=True)
    print("PASS reactor bars and warnings, protected reactor parts, rotors and crafting tools in crafting, anvil and grindstone with vanilla control", flush=True)
    print("PASS 672 legacy liquid slot transfers, blocked returns and third-party fluid component isolation", flush=True)
    print("PASS 15 original transfer fixtures, upgrade editing, both hands, double chests, sided native item storage and rollback on replacement", flush=True)
    print("PASS 40 IC2 fluid devices, shared reactor ports, pump covers, whole mB, nested rollback, stale views", flush=True)
    print("PASS player cells at sided native tanks, 20 fluids and add-on sample, component patches, partial fills and drains, serialization, rollback, locks, reach, duplicate clicks and full inventory", flush=True)
    print("PASS luminator geometry, light levels, manual battery, wrench, mob ignition, sprayer, scaffold, cable coating, log axes, sapling growth and treetaps", flush=True)
    print("PASS cable insulation, separate casing colour and collision, obscurator, pump covers, crowbar, one-way valves and drops", flush=True)
    print("PASS 30 machine effect packets, reactor chambers, induction standby, teleporter cooldown, Tesla dust and light levels", flush=True)
    handheld_test.verify(game)
    fluids_test.check_dispensers(game, native=True)
    mining_test.check_native_pump(game)
    mining_test.check_native_drill(game)
    import energy_test
    energy_test.native(game)
    import port_test
    port_test.verify(game)

    import time
    for step in range(5):
        if step % 2 == 0:
            game.batch("forceload add 3204 3204")
            for _ in range(150):
                if "[Server] IC2_ARCHIVE_READY" in game.batch("execute if loaded 3204 160 3204 run say IC2_ARCHIVE_READY"):
                    break
                time.sleep(.1)
            else:
                raise RuntimeError("Cargo archive never loaded")
            game.advance(40)
        else:
            game.batch("save-all flush", "forceload remove 3204 3204")
            game.advance(350)
        output = game.batch(f"ic2_supplement_archive_{step}")
        if f"IC2_CARGO_STORAGE_PASS_{step}" not in output:
            raise RuntimeError(f"Cargo archive failed at stage {step}\n{output}")
    game.batch("forceload remove 3204 3204")
    print("PASS physical cargo after two chunk unloads and partial withdrawal", flush=True)
