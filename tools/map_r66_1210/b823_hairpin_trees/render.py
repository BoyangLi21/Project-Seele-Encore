"""Top-down picture of the switchback area after batch 823: ground, road, standing trees, new trees (brighter, with a
red trunk dot) and the keep-out line (road buffer, lookout). Writes top_b823.png (and top_before.png for comparison)."""
import json
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from lib823 import AIRS, HERE, PLANTS, Box, base, is_leaf, is_log

SCALE = 3
now = Box(HERE / 'now.npz')
Z = np.load(HERE / 'zones.npz')
X0, Z0 = (int(v) for v in Z['origin'])
rows = json.loads((HERE / 'rows.json').read_text('utf8'))
plan = json.loads((HERE / 'plan.json').read_text('utf8'))
G = now.grid.copy()
names = list(now.names)
idx = {n: i for i, n in enumerate(names)}
new = np.zeros(G.shape, bool)
for x, y, z, b, a in rows:
    if a not in idx:
        idx[a] = len(names); names.append(a)
    G[y - now.y0, z - now.z0, x - now.x0] = idx[a]
    if a != 'minecraft:air':
        new[y - now.y0, z - now.z0, x - now.x0] = True

COL = {'grass_block': (112, 150, 72), 'dirt': (134, 100, 68), 'coarse_dirt': (120, 92, 64), 'podzol': (110, 80, 50),
       'stone': (128, 128, 128), 'gravel': (140, 134, 128), 'moss_block': (90, 120, 50), 'oak_leaves': (66, 128, 44),
       'spruce_leaves': (44, 86, 56), 'birch_leaves': (120, 160, 70), 'dark_oak_leaves': (40, 92, 34), 'oak_log': (110, 85, 50),
       'spruce_log': (80, 60, 40), 'birch_log': (200, 200, 190), 'dark_oak_log': (70, 50, 30), 'water': (60, 90, 200),
       'bamboo': (120, 170, 60)}


def colour(n):
    b = base(n).split(':')[1]
    if b in COL:
        return COL[b]
    if base(n).startswith('trafficcraft:'):
        return (230, 200, 60) if 'pattern' in b else (48, 48, 52)
    return (175, 172, 168)


def picture(grid, newmask, path, title, plain=False):
    H, NZ, NX = grid.shape
    skip = np.array([base(n) in AIRS or base(n) in PLANTS for n in names] + [True])
    filled = ~skip[grid]
    top = np.where(filled.any(0), H - 1 - np.argmax(filled[::-1], 0), 0)
    tz, tx = np.meshgrid(np.arange(NZ), np.arange(NX), indexing='ij')
    code = grid[top, tz, tx]
    pal = np.array([colour(n) for n in names] + [(0, 0, 0)], float)
    img = pal[code]
    h = top.astype(float)
    shade = 1 + 0.06 * np.clip((np.roll(h, 1, 1) - h) + (np.roll(h, 1, 0) - h), -4, 4)
    img *= shade[..., None]
    if newmask is not None and not plain:
        nt = newmask[top, tz, tx]
        img[nt] = img[nt] * 0.55 + np.array([255, 235, 120]) * 0.45
    edge = Z['keep_out'] & ~np.roll(Z['keep_out'], 1, 0) | Z['keep_out'] & ~np.roll(Z['keep_out'], -1, 0) | \
        Z['keep_out'] & ~np.roll(Z['keep_out'], 1, 1) | Z['keep_out'] & ~np.roll(Z['keep_out'], -1, 1)
    if not plain:
        img[edge & ~Z['feature']] = (220, 60, 200)
    img = np.clip(img, 0, 255).astype(np.uint8)
    # crop to the planted area
    ys, xs = np.nonzero(Z['plant_zone'])
    j0, j1, k0, k1 = max(0, ys.min() - 12), min(NZ, ys.max() + 13), max(0, xs.min() - 12), min(NX, xs.max() + 13)
    im = Image.fromarray(img[j0:j1, k0:k1]).resize(((k1 - k0) * SCALE, (j1 - j0) * SCALE), Image.NEAREST)
    d = ImageDraw.Draw(im)
    if newmask is not None and not plain:
        for t in plan['trees']:
            cx, cz = (t['x'] - X0 - k0 + .5) * SCALE, (t['z'] - Z0 - j0 + .5) * SCALE
            d.ellipse((cx - 2, cz - 2, cx + 2, cz + 2), fill=(230, 30, 30))
    for v in range((X0 + k0 + 31) // 32 * 32, X0 + k1, 32):
        d.line(((v - X0 - k0) * SCALE, 0, (v - X0 - k0) * SCALE, im.height), fill=(255, 255, 255), width=1)
        d.text(((v - X0 - k0) * SCALE + 2, 2), f'x{v}', fill=(255, 255, 255))
    for v in range((Z0 + j0 + 31) // 32 * 32, Z0 + j1, 32):
        d.line((0, (v - Z0 - j0) * SCALE, im.width, (v - Z0 - j0) * SCALE), fill=(255, 255, 255), width=1)
        d.text((2, (v - Z0 - j0) * SCALE + 2), f'z{v}', fill=(255, 255, 255))
    d.rectangle((0, im.height - 44, 520, im.height), fill=(0, 0, 0))
    d.text((6, im.height - 40), title, fill=(255, 255, 255))
    if not plain:
        d.text((6, im.height - 24), 'yellow tint + red dot = new tree (trunk); magenta = keep-out edge (road buffer 4 / lookout +8)',
           fill=(255, 255, 255))
    im.save(path)
    print(path, im.size)


picture(G, new, HERE / 'top_b823.png', f'batch 823: {len(plan["trees"])} trees, {len(rows)} rows')
picture(G, new, HERE / 'top_b823_plain.png', f'batch 823 natural colours: {len(plan["trees"])} trees', plain=True)
if '--before' in sys.argv:
    picture(now.grid, None, HERE / 'top_before.png', 'formal world now (before batch 823)')
