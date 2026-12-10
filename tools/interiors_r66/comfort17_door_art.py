"""Two handmade door finishes, with vanilla two-part hinges, cutout glass and matching jambs."""

import json
from pathlib import Path
from PIL import Image, ImageDraw

ASSETS = Path(__file__).resolve().parents[2] / "src/main/resources/assets/projectseele"


def generate():
    base = json.loads((ASSETS / "blockstates/ward_door.json").read_text())
    for name in ("c17_entry_door", "c17_glass_door"):
        glazed = name.endswith("glass_door")
        canvas = Image.new("RGBA", (64, 128), (0, 0, 0, 0) if glazed else (141, 131, 131, 255))
        d = ImageDraw.Draw(canvas)
        if glazed:
            d.rectangle((0, 0, 63, 127), outline=(69, 73, 72), width=3)
            d.rectangle((2, 2, 61, 125), outline=(121, 123, 118), width=1)
            d.polygon([(3, 5), (19, 5), (3, 25)], fill=(165, 180, 175, 180))
            d.rectangle((3, 119, 60, 126), fill=(103, 103, 97))
            d.rectangle((5, 60, 7, 79), fill=(61, 63, 59))
        else:
            d.rectangle((0, 0, 63, 127), outline=(72, 69, 68), width=2)
            d.line((3, 125, 3, 3, 60, 3), fill=(177, 165, 157), width=1)
            d.rectangle((8, 64, 11, 75), fill=(101, 89, 77))
            d.rectangle((8, 65, 18, 67), fill=(191, 171, 138))
            d.rectangle((30, 35, 32, 37), fill=(70, 66, 63))
        for half, y in (("top", 0), ("bottom", 64)):
            canvas.crop((0, y, 64, y + 64)).save(ASSETS / f"textures/block/{name}_{half}.png")
        defs = json.loads(
            json.dumps(base).replace("block/residence/ward_door", "block/comfort17/" + name)
        )
        (ASSETS / f"blockstates/{name}.json").write_text(json.dumps(defs, indent=2) + "\n")
        for variant in defs["variants"].values():
            key = variant["model"].split("/")[-1]
            desc = {
                "parent": "minecraft:block/" + key.replace(name, "door", 1),
                "render_type": "minecraft:cutout",
                "textures": {
                    part: "projectseele:block/" + name + "_" + part for part in ("top", "bottom")
                },
            }
            (ASSETS / f"models/block/comfort17/{key}.json").write_text(json.dumps(desc, indent=2) + "\n")


if __name__ == "__main__":
    generate()
