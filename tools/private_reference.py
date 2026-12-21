"""Inputs available only in a local workspace used for parity testing."""
from pathlib import Path
import sys

ROOT = Path(__file__).resolve().parents[1]
CAPTURES = ROOT / ".work/reference"
IMPORTED = ROOT / "common/build/import-fixtures"
RECIPES = IMPORTED / "data/ic2/recipe"


def have_recipes():
    if RECIPES.is_dir():
        return True
    print("SKIP recipe comparison. Build with IC2_ORIGINAL_JAR to prepare local recipes.", file=sys.stderr)
    return False


def private_path(relative):
    return CAPTURES / relative


CRAFTING = private_path("tools/legacy/crafting.tsv")


def available(*files):
    """Skip one optional comparison, leaving unrelated scenarios runnable."""
    missing = [file for file in files if not file.is_file()]
    if not missing:
        return True
    for file in missing:
        print("SKIP missing local reference", file.relative_to(ROOT) if file.is_relative_to(ROOT) else file,
              file=sys.stderr)
    return False
