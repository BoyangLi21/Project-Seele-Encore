"""Top-down previews (highest non-air block, shaded by height) of the world now and after the planned rows.

usage: render.py NAME X0 Z0 X1 Z1 [--rows file ...]   writes previews/NAME.png (left: now, right: after the rows)
"""
import argparse, colorsys, hashlib, json, sys
from pathlib import Path
from PIL import Image, ImageDraw
sys.path.insert(0, str(Path(__file__).resolve().parent))
from ringlib import snapshot, base, OUT

FIXED = {
    'trafficcraft:asphalt': (52, 52, 56), 'trafficcraft:asphalt_slope': (60, 60, 64), 'minecraft:white_concrete': (235, 235, 235),
    'minecraft:yellow_concrete': (240, 200, 30), 'minecraft:light_gray_concrete': (170, 170, 170), 'minecraft:smooth_stone': (150, 150, 155),
    'minecraft:polished_andesite': (135, 140, 135), 'minecraft:grass_block': (90, 150, 60), 'minecraft:dirt': (130, 95, 60),
    'minecraft:stone': (120, 120, 120), 'minecraft:water': (50, 90, 200), 'trafficcraft:concrete': (185, 185, 180),
    'minecraft:gray_concrete': (85, 88, 92), 'minecraft:red_concrete': (160, 35, 30), 'minecraft:black_concrete': (20, 20, 22),
    'minecraft:sand': (215, 205, 150), 'minecraft:smooth_stone_slab': (160, 160, 165),
}
Y_TOP, Y_BOT = 110, 40


def colour(state):
    b = base(state)
    if b.startswith('trafficcraft:asphalt'):
        b = 'trafficcraft:asphalt' if 'pattern' in b or b == 'trafficcraft:asphalt' else b
    if b in FIXED: return FIXED[b]
    if 'leaves' in b: return (40, 100, 35)
    if 'log' in b: return (100, 75, 45)
    if any(k in b for k in ('grass', 'fern', 'flower', 'poppy', 'dandelion', 'bush')): return (80, 140, 55)
    h = int(hashlib.md5(b.encode()).hexdigest()[:6], 16)
    r, g, bb = colorsys.hsv_to_rgb((h % 360) / 360, .35, .75)
    return int(r * 255), int(g * 255), int(bb * 255)


def top(get, x, z):
    for y in range(Y_TOP, Y_BOT, -1):
        s = get(x, y, z)
        if base(s) not in ('minecraft:air', 'minecraft:cave_air', 'minecraft:light'):
            return y, s
    return Y_BOT, 'minecraft:air'


def panel(get, x0, z0, x1, z1, px):
    img = Image.new('RGB', ((x1 - x0 + 1) * px, (z1 - z0 + 1) * px))
    d = ImageDraw.Draw(img)
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            y, s = top(get, x, z)
            c = colour(s); k = max(.55, min(1.3, 1 + (y - 80) * .025))
            c = tuple(max(0, min(255, int(v * k))) for v in c)
            d.rectangle([(x - x0) * px, (z - z0) * px, (x - x0 + 1) * px - 1, (z - z0 + 1) * px - 1], fill=c)
    return img


def main():
    ap = argparse.ArgumentParser(); ap.add_argument('name'); ap.add_argument('box', type=int, nargs=4)
    ap.add_argument('--rows', nargs='*', default=[]); ap.add_argument('--px', type=int, default=4)
    a = ap.parse_args(); x0, z0, x1, z1 = a.box
    cur = snapshot('current'); plan = {}
    for f in a.rows:
        for r in json.loads(Path(f).read_text('utf8')):
            plan[r[0], r[1], r[2]] = r[4]
    after = lambda x, y, z: plan.get((x, y, z)) or cur.state(x, y, z)
    left = panel(cur.state, x0, z0, x1, z1, a.px); right = panel(after, x0, z0, x1, z1, a.px)
    gap = 12; head = 18
    img = Image.new('RGB', (left.width * 2 + gap, left.height + head), (255, 255, 255))
    img.paste(left, (0, head)); img.paste(right, (left.width + gap, head))
    d = ImageDraw.Draw(img)
    d.text((2, 3), f'NOW (with ring)  x {x0}..{x1}  z {z0}..{z1}  north up', fill=(0, 0, 0))
    d.text((left.width + gap + 2, 3), 'AFTER the rows', fill=(0, 0, 0))
    out = OUT / 'previews'; out.mkdir(exist_ok=True)
    img.save(out / f'{a.name}.png'); print(out / f'{a.name}.png')


if __name__ == '__main__':
    main()
