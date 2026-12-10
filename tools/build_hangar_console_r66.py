"""The hangar technicians' console (R66): textures, model, block state, item model and loot table.

    python tools/build_hangar_console_r66.py

It hangs on the inner side of a gallery rail, in the cell above the rail's own, so the model reaches a block down to
the floor. Authored with the rail to the north; everything here is drawn by this script.
"""
import json
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent / "src/main/resources"
ASSETS = ROOT / "assets/projectseele"
TEXTURES = ASSETS / "textures/block"
NAME = "hangar_console"


def noise(x, y, spread):
    return ((x * 73 + y * 151 + x * y * 7) % 11 - 5) * spread // 5


def body():
    image = Image.new("RGB", (16, 16))
    for x in range(16):
        for y in range(16):
            edge = -14 if y == 15 else 12 if y == 0 else 0
            shade = noise(x, y, 5) + edge
            image.putpixel((x, y), (74 + shade, 80 + shade, 84 + shade))
    for at in ((1, 2), (14, 2), (1, 13), (14, 13)):
        image.putpixel(at, (44, 48, 50))
    image.save(TEXTURES / f"{NAME}_body.png")


def keys():
    """The desk's top, two texels to the pixel: three blocks of keys and a row of lamps."""
    image = Image.new("RGB", (32, 32), (46, 50, 53))
    draw = ImageDraw.Draw(image)
    draw.rectangle((0, 0, 31, 11), outline=(62, 67, 70))
    for column in range(4):
        for row in range(3):
            colour = (196, 200, 192) if (column + row) % 4 else (214, 148, 44)
            draw.rectangle((3 + column * 3, 2 + row * 3, 4 + column * 3, 3 + row * 3), fill=colour)
    for column in range(3):
        draw.rectangle((17 + column * 5, 6, 19 + column * 5, 8), fill=((186, 44, 34), (58, 150, 78), (214, 148, 44))[column])
        draw.rectangle((18 + column * 5, 3, 18 + column * 5, 3), fill=((255, 96, 70), (120, 240, 140), (255, 206, 96))[column])
    image.save(TEXTURES / f"{NAME}_keys.png")


def screen():
    """Four frames: a level, a trace that moves along, and three bars."""
    frames = 4
    image = Image.new("RGB", (32, 32 * frames), (10, 22, 18))
    draw = ImageDraw.Draw(image)
    trace = (6, 5, 6, 8, 3, 6, 7, 5, 6, 4, 9, 6)
    for frame in range(frames):
        top = frame * 32
        draw.rectangle((0, top, 31, top + 31), fill=(9, 20, 17), outline=(30, 56, 46))
        draw.rectangle((3, top + 2, 6, top + 11), outline=(58, 128, 98))
        draw.rectangle((4, top + 5, 5, top + 10), fill=(226, 138, 44))
        for x in range(12):
            image.putpixel((9 + x, top + trace[(x + frame * 3) % 12]), (124, 236, 164))
        for bar in range(3):
            length = 1 + (bar * 3 + frame * (bar + 1)) % 6
            draw.rectangle((23, top + 3 + bar * 3, 23 + length, top + 4 + bar * 3), fill=((124, 236, 164), (238, 178, 64), (124, 236, 164))[bar])
        if frame % 2:
            draw.rectangle((9, top + 10, 13, top + 10), fill=(238, 178, 64))
    image.save(TEXTURES / f"{NAME}_screen.png")
    write(TEXTURES / f"{NAME}_screen.png.mcmeta", {"animation": {"frametime": 9}})


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")


def box(low, high, faces="north south east west up down", **more):
    size = [high[i] - low[i] for i in range(3)]
    spans = {"north": (size[0], size[1]), "south": (size[0], size[1]), "east": (size[2], size[1]), "west": (size[2], size[1]),
             "up": (size[0], size[2]), "down": (size[0], size[2])}
    return {"from": low, "to": high, **more,
            "faces": {f: {"texture": "#body", "uv": [0, 0, min(16, spans[f][0]), min(16, spans[f][1])]} for f in faces.split()}}


def model():
    tilt = {"origin": [8, 1, 4], "axis": "x", "angle": -22.5}
    desk = box([1, -1, 2.2], [15, 1, 8])
    desk["faces"]["up"] = {"texture": "#keys", "uv": [1, 0, 15, 6]}
    housing = box([1, 1, 2.6], [15, 7, 4], rotation=tilt)
    glass = {"from": [1.6, 1.5, 4], "to": [14.4, 6.6, 4.1], "rotation": tilt, "forge_data": {"block_light": 12, "sky_light": 0},
             "faces": {"south": {"texture": "#screen", "uv": [0, 0, 16, 6.4]}}}
    keys_raised = [box([x, 1, 5.6], [x + 1.4, 1.5, 7], "north south east west up") for x in (8.6, 11, 13)]
    for i, key in enumerate(keys_raised):
        u = 8.5 + i * 2.5
        for face in key["faces"].values():
            face.update(texture="#keys", uv=[u, 3, u + 1.5, 4.5])
    elements = [box([5, -16, 2.4], [11, -15.2, 7]), box([6.6, -15.2, 3], [9.4, -1, 5.6], "north south east west"), desk, housing, glass, *keys_raised]
    textures = {"particle": f"projectseele:block/{NAME}_body", "body": f"projectseele:block/{NAME}_body",
                "keys": f"projectseele:block/{NAME}_keys", "screen": f"projectseele:block/{NAME}_screen"}
    write(ASSETS / f"models/block/{NAME}.json", {"parent": "minecraft:block/block", "ambientocclusion": False,
                                                 "render_type": "minecraft:solid", "textures": textures, "elements": elements})
    write(ASSETS / f"models/item/{NAME}.json", {"parent": f"projectseele:block/{NAME}", "display": {
        "gui": {"rotation": [30, 225, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]}}})
    write(ASSETS / f"blockstates/{NAME}.json", {"variants": {
        f"facing={side}": {"model": f"projectseele:block/{NAME}", **({"y": turn} if turn else {})}
        for side, turn in (("north", 0), ("east", 90), ("south", 180), ("west", 270))}})
    write(ROOT / f"data/projectseele/loot_tables/blocks/{NAME}.json", {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [
        {"type": "minecraft:item", "name": f"projectseele:{NAME}"}], "conditions": [{"condition": "minecraft:survives_explosion"}]}]})


body()
keys()
screen()
model()
