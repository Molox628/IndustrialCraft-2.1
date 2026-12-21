"""Build the test-only client mod outside of the published artifacts."""
import argparse
from pathlib import Path
import subprocess
import tempfile
import zipfile

sources = Path(__file__).resolve().parent
parser = argparse.ArgumentParser()
parser.add_argument("loader", choices=("fabric", "neoforge"))
parser.add_argument("--classpath", required=True)
parser.add_argument("--out", type=Path, required=True)
opts = parser.parse_args()
fabric = opts.loader == "fabric"
with tempfile.TemporaryDirectory() as d:
    subprocess.run(["javac","-proc:none","-cp",opts.classpath,"-d",d,str(sources / "UXProbe.java"),str(sources / "AssetSetupProbe.java"),str(sources / "RecipeViewerProbe.java"),str(sources / "InteractionProbe.java"),str(sources / "CreativeProbe.java"),str(sources / "SurvivalSurvey.java"),str(sources / "CropSurvey.java"),str(sources / "ConstructionSurvey.java"),str(sources / "TerrainSurvey.java"),str(sources / "EffectsSurvey.java"),str(sources / "EquipmentProbe.java"),str(sources / "CellSurvey.java"),str(sources / "AdvancedSurvey.java"),str(sources / "ChargeSurvey.java"),str(sources / "MiningSurvey.java"),str(sources / "VehiclesProbe.java"),str(sources / "IconSurvey.java"),str(sources / "HandPoses.java"),str(sources / "HandsProbe.java"),str(sources / "GuiSurvey.java"),str(sources / "SlotProbe.java"),str(sources / "Multiplayer.java"),
                    str(sources / ("FabricProbe.java" if fabric else "NeoProbe.java"))],check=True)
    with zipfile.ZipFile(opts.out, "w") as jar:
        if fabric:
            jar.writestr("fabric.mod.json", '{"schemaVersion":1,"id":"ic2probe","version":"1.0.0","environment":"client","entrypoints":{"main":["ic2probe.FabricProbe"],"client":["ic2probe.FabricProbe"]},"depends":{"ic2":"*"}}')
        else:
            jar.writestr("META-INF/neoforge.mods.toml",'''modLoader="javafml"
loaderVersion="[1,)"
license="All Rights Reserved"
[[mods]]
modId="ic2probe"
version="1.0.0"
displayName="IC2 UX Test"
[[dependencies.ic2probe]]
modId="ic2"
type="required"
versionRange="[0,)"
ordering="AFTER"
side="CLIENT"
''')
        jar.writestr("assets/ic2probe/lang/en_us.json", '{"block.ic2probe.sample_panel":"Sample panel"}')
        jar.writestr("assets/ic2probe/lang/ru_ru.json", '{"block.ic2probe.sample_panel":"Пробная панель"}')
        jar.writestr("assets/ic2probe/blockstates/sample_panel.json",
                     '{"variants":{"":{"model":"ic2probe:block/sample_panel"}}}')
        jar.writestr("assets/ic2probe/models/block/sample_panel.json",
                     '{"parent":"minecraft:block/leaves","textures":{"all":"minecraft:block/white_concrete"}}')
        for p in Path(d).rglob("*.class"):
            jar.write(p,p.relative_to(d))
