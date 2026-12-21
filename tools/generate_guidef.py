"""Reconstruct and validate the private menu table from a verified local JAR."""
import argparse
import os
from hashlib import sha256
from asset_index import archive, layouts
from xml.etree import ElementTree

EXPECTED_SHA256 = "0885bea9e3674d52e79c6e3a35aae88cfe79af9828a61258b5bd6d10a0636e1f"


def entries(parent):
    for node in parent:
        tag = node.tag.lower()
        if tag in ("only", "tooltip") or tag == "environment" and node.get("name") == "game":
            yield from entries(node)
        else:
            yield tag, node


def panel(panel_id, data):
    root = ElementTree.fromstring(data)
    inventory = None
    rows = []
    for tag, node in entries(root):
        x, y = int(node.get("x", 0)), int(node.get("y", 0))
        name, style = node.get("name", ""), node.get("style", "")
        if tag == "playerinventory":
            inventory = (x + 1, y + 1, node.get("title", "true"))
        elif tag in ("slot", "slotgrid"):
            margin = {"large": 5, "plain": 0}.get(style, 1)
            offset = node.get("index" if tag == "slot" else "offset", 0)
            row = (tag, name, style, x + margin, y + margin, offset)
            if tag == "slotgrid":
                step = 16 + 2 * margin + int(node.get("spacing", 0))
                row += (node.get("rows", 0), node.get("cols", 0), step, node.get("vertical", "false"))
            rows.append(row)
        elif tag in ("gauge", "energygauge", "fluidtank", "fluidslot", "button"):
            rows.append((tag, name, style, node.get("event", ""), x, y, node.get("width", 0), node.get("height", 0)))
    if inventory is None:
        raise ValueError(f"Missing player inventory in {panel_id}")
    yield ("panel", panel_id, root.get("width", 176), root.get("height", 166), *inventory)
    yield from rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="verify against the reference SHA-256 (default, no files written)")
    parser.add_argument("--original", default=os.getenv("IC2_ORIGINAL_JAR"))
    args = parser.parse_args()
    if not args.original:
        parser.error("set IC2_ORIGINAL_JAR or pass --original")
    with archive(args.original) as jar:
        sources = layouts(jar)
    if len(sources) != 31:
        raise SystemExit(f"Expected 31 reference layouts, found {len(sources)}")
    lines = [
        "# panel id width height inventoryX inventoryY title",
        "# slot group style x y index",
        "# slotgrid group style x y offset rows columns step vertical",
        "# widget-type name style event x y width height",
    ]
    lines.extend("\t".join(map(str, row)) for key, data in sources.items() for row in panel(key, data))
    contents = ("\n".join(lines) + "\n").encode("utf-8")
    digest = sha256(contents).hexdigest()
    if digest != EXPECTED_SHA256:
        raise SystemExit(f"Unexpected reference menu table SHA-256 {digest}")
    print(f"{len(sources)} menu layouts, {len(contents)} bytes, SHA-256 {digest}")


if __name__ == "__main__":
    main()
