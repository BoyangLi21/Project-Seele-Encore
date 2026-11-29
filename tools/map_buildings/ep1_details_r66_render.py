"""Orthographic previews for the R66 episode-1 detail lists: first visible block per pixel, new blocks highlighted."""
import hashlib

import numpy as np
from PIL import Image, ImageDraw

from ep1_details_r66_common import AIRISH

COLOURS = {
    'nerv_pyramid_panel': (22, 22, 26), 'black_concrete': (20, 21, 25), 'sea_lantern': (175, 225, 240),
    'one_way_glass': (60, 90, 110), 'grass_block': (80, 125, 55), 'dirt': (120, 85, 60), 'stone': (115, 115, 115),
    'water': (45, 75, 190), 'light_gray_concrete': (125, 125, 115), 'smooth_stone': (160, 160, 160),
    'yellow_concrete': (240, 175, 20), 'white_concrete': (207, 213, 214), 'red_concrete': (142, 33, 33),
    'nerv_shaft_panel': (35, 45, 70), 'nerv_strip_light': (238, 234, 221), 'nerv_machine_edge': (90, 90, 95),
    'gray_concrete': (55, 58, 62), 'polished_deepslate': (72, 72, 74), 'deepslate': (80, 80, 82),
    'iron_bars': (150, 150, 150), 'glass': (190, 220, 230), 'light': (40, 40, 40),
}


def colour(state):
    base = state.split('[')[0].split(':')[-1]
    if base in COLOURS:
        return COLOURS[base]
    for key, c in COLOURS.items():
        if key in base:
            return c
    h = hashlib.md5(base.encode()).digest()
    return (60 + h[0] % 140, 60 + h[1] % 140, 60 + h[2] % 140)


def view(box, axis, sign, rows, scale=4, crop=None, extra_air=(), title=None):
    """axis 'x'|'y'|'z'; sign +1 looks towards +axis (viewer on the low side). Returns a PIL image.
    rows: [x, y, z, before, after]; their cells are drawn with the after state, everything else dimmed."""
    ids = box.ids
    air = np.isin(box.names, list(AIRISH | set(extra_air)))[ids]
    planned = {}
    for x, y, z, _, after in rows:
        planned[(x, y, z)] = after
    # move the view axis to position 0 of a (depth, v, u) array
    if axis == 'y':
        solid = ~air[::-1] if sign < 0 else ~air            # looking down: sign -1 means from the top
        depth = np.argmax(solid, axis=0)                     # (z, x)
        hit = solid.any(axis=0)
        H, W = depth.shape
        def cell(v, u):
            d = depth[v, u]
            yi = (ids.shape[0] - 1 - d) if sign < 0 else d
            return u + box.x0, yi + box.y0, v + box.z0
        flipv = False
    elif axis == 'z':
        a = ~air.transpose(1, 0, 2)                          # (z, y, x)
        a = a[::-1] if sign < 0 else a
        depth = np.argmax(a, axis=0)
        hit = a.any(axis=0)
        H, W = depth.shape
        def cell(v, u):
            d = depth[v, u]
            zi = (ids.shape[1] - 1 - d) if sign < 0 else d
            return u + box.x0, v + box.y0, zi + box.z0
        flipv = True
    else:
        a = ~air.transpose(2, 0, 1)                          # (x, y, z)
        a = a[::-1] if sign < 0 else a
        depth = np.argmax(a, axis=0)
        hit = a.any(axis=0)
        H, W = depth.shape
        def cell(v, u):
            d = depth[v, u]
            xi = (ids.shape[2] - 1 - d) if sign < 0 else d
            return xi + box.x0, v + box.y0, u + box.z0
        flipv = True
    img = Image.new('RGB', (W * scale, H * scale), (8, 8, 12))
    dr = ImageDraw.Draw(img)
    marks = []
    for v in range(H):
        for u in range(W):
            if not hit[v, u]:
                continue
            p = cell(v, u)
            pv = (H - 1 - v) if flipv else v
            if p in planned:
                c = colour(planned[p])
                marks.append((u, pv))
            else:
                c = tuple(int(q * 0.55) for q in colour(box.state(*p)))
            dr.rectangle([u * scale, pv * scale, u * scale + scale - 1, pv * scale + scale - 1], fill=c)
    for u, pv in marks:
        dr.rectangle([u * scale, pv * scale, u * scale + scale - 1, pv * scale + scale - 1], outline=(255, 0, 255))
    if crop:
        img = img.crop(crop)
    if title:
        dr = ImageDraw.Draw(img)
        dr.text((4, 4), title, fill=(255, 255, 255))
    return img, len(marks)


def sheet(images, out):
    w = max(i.width for i in images)
    h = sum(i.height for i in images) + 6 * (len(images) - 1)
    s = Image.new('RGB', (w, h), (0, 0, 0))
    y = 0
    for i in images:
        s.paste(i, (0, y))
        y += i.height + 6
    s.save(out)
