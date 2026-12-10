"""R66 episode-1 detail (second list) 2: half-sunken pre-Impact buildings off the Odawara shore (rows only).

The sea nearest Tokyo-3 in the saved map is the bay south-east of the Odawara town (sea level y -82: water up to
-82, a sandy beach, the shelf drops from 1 to 8 deep within ~30 blocks and stays 8 deep, seabed -90). Sites are
looked for along the shore line (3430, 775) -> (3790, 430); with the limits below the field covers ~350 blocks of
shore, x 3464..3718, z 608..841, 10-60 blocks out from the water's edge. Kept clear: the port basin and its two ships (x 3240..3350, z 950+; centres stay at
x >= 3430, z <= 850), the town and beach (land cells are
never written), the UN base sites (the formal world's footprint x 3808..4495, z 448..1591 is open water here; nothing
is planned east of x 3795), every structure (a row only replaces water or air).

Original procedural design, no reference artwork: each ruin is a 3-8 storey concrete block (storey 4 high) sunk into
the seabed by 0-6 blocks, leaning up to ~10 degrees (each layer shifted along the lean, a blocky shear), shells with a
grid of window holes (holes are simply not written, so they stay water or air and read as dark openings), floor slabs
with collapsed bays, a ragged broken top and a breach in one wall; a few lie toppled on their side. Weathered palette,
no glass: grey and light grey concrete, andesite, stone, cobblestone and their mossy / cracked variants, mossier at
and below the water line. Rubble heaps on the seabed around each ruin, a few breaking the surface.

usage: ep1_details2_r66_coast.py [WORLD]
"""
import json
import math
import random
import sys
from collections import Counter

import numpy as np

from ep1_details2_r66_common import WORLD, Box, KeepOut, write_outputs

BOX = (3370, 3830, -96, -40, 370, 900)
WL = -82                                   # top water cell
SEED = 20261130
SHORE_A, SHORE_B = (3430.0, 775.0), (3790.0, 430.0)
X_MIN, X_MAX, Z_MAX = 3430, 3770, 850          # centres; every cell stays west of x 3795
NATURAL = {'minecraft:gravel', 'minecraft:sand', 'minecraft:stone', 'minecraft:dirt', 'minecraft:mud', 'minecraft:clay',
           'minecraft:tuff', 'minecraft:andesite', 'minecraft:coarse_dirt'}
M = lambda n: 'minecraft:' + n
DRY = [('gray_concrete', 24), ('light_gray_concrete', 24), ('andesite', 10), ('cobblestone', 7), ('stone', 7),
       ('cracked_stone_bricks', 7), ('polished_andesite', 5), ('tuff', 4), ('mossy_cobblestone', 6), ('stone_bricks', 6)]
WET = [('gray_concrete', 14), ('light_gray_concrete', 10), ('mossy_cobblestone', 22), ('mossy_stone_bricks', 18),
       ('cobblestone', 10), ('andesite', 10), ('tuff', 6), ('stone', 10)]
RUBBLE = [('cobblestone', 30), ('mossy_cobblestone', 25), ('andesite', 15), ('gravel', 15), ('gray_concrete', 8),
          ('light_gray_concrete', 7)]


def pick(rng, table):
    total = sum(w for _, w in table)
    r = rng.uniform(0, total)
    for n, w in table:
        r -= w
        if r <= 0:
            return M(n)
    return M(table[-1][0])


class Field:
    def __init__(self, b):
        self.b = b
        names = b.names
        self.water = (names == 'minecraft:water')[b.ids]
        self.air = b.air()
        wl = WL - b.y0
        surf = self.water[wl]
        solid = ~(self.water | self.air)
        below = solid[:wl + 1][::-1]
        self.depth = np.where(surf, np.argmax(below, axis=0), 0)          # water cells above the seabed
        self.sea = surf
        self.bed_top = WL - self.depth                                      # y of the seabed block
        nat = np.isin(names, list(NATURAL))[b.ids]
        zz, xx = np.indices(surf.shape)
        bt = np.clip(self.bed_top - b.y0, 0, b.ids.shape[0] - 1)
        self.bed_natural = nat[bt, zz, xx]

    def col(self, x, z):
        return 0 <= x - self.b.x0 < self.sea.shape[1] and 0 <= z - self.b.z0 < self.sea.shape[0]

    def depth_at(self, x, z):
        return int(self.depth[z - self.b.z0, x - self.b.x0]) if self.col(x, z) and self.sea[z - self.b.z0, x - self.b.x0] else 0

    def bed(self, x, z):
        return int(self.bed_top[z - self.b.z0, x - self.b.x0])

    def natural(self, x, z):
        return bool(self.bed_natural[z - self.b.z0, x - self.b.x0])


def shore_frame():
    ax, az = SHORE_A
    bx, bz = SHORE_B
    L = math.hypot(bx - ax, bz - az)
    ux, uz = (bx - ax) / L, (bz - az) / L
    nx, nz = -uz, ux                       # offshore normal
    if nx < 0 and nz < 0:
        nx, nz = -nx, -nz
    return (ax, az), (ux, uz), (nx, nz), L


def upright(rng, f, cx, cz, plan):
    """Cells of one standing ruin: dict (x, y, z) -> state; None if the site is not open sea."""
    w = rng.randint(7, 15)
    d = rng.randint(7, 13)
    storeys = rng.randint(3, 8)
    sink = rng.randint(0, 6)
    lean = rng.uniform(0.0, 0.18) if rng.random() < 0.75 else 0.0
    ang = rng.uniform(0, 2 * math.pi)
    sx, sz = math.cos(ang) * lean, math.sin(ang) * lean
    x0, z0 = cx - w // 2, cz - d // 2
    foot = [(x, z) for x in range(x0, x0 + w) for z in range(z0, z0 + d)]
    for x, z in foot:
        if f.depth_at(x, z) < 2 or not f.natural(x, z):
            return None
    beds = [f.bed(x, z) for x, z in foot]
    floor0 = min(beds) + 1 - sink                       # level 0 of the building (buried part is not written)
    H = storeys * 4
    breach_side = rng.randrange(4)
    breach_u = rng.randint(1, max(1, (w if breach_side < 2 else d) - 4))
    breach_w = rng.randint(2, 4)
    breach_y = rng.randint(H // 3, max(H // 3 + 1, H - 4))
    breach_h = rng.randint(3, 6)
    # ragged top: a slow random walk around the wall, dropping 0-7 below the roof
    perim = [(x, z0) for x in range(x0, x0 + w)] + [(x0 + w - 1, z) for z in range(z0 + 1, z0 + d)] + \
            [(x, z0 + d - 1) for x in range(x0 + w - 2, x0 - 1, -1)] + [(x0, z) for z in range(z0 + d - 2, z0, -1)]
    drop, top = 0, {}
    for p in perim:
        drop = max(0, min(7, drop + rng.choice((-2, -1, 0, 0, 1, 1, 2))))
        top[p] = H - drop
    if rng.random() < 0.5:                              # one corner stands to full height, the far side lower
        top[perim[0]] = H + 1
    cells = {}
    mat = rng.choice(('gray_concrete', 'light_gray_concrete'))
    holes = {(x, z, k) for x, z in foot for k in range(1, storeys) if rng.random() < 0.35}
    for h in range(0, H + 2):
        y = floor0 + h
        ox, oz = round(sx * h), round(sz * h)
        k, r = divmod(h, 4)                              # storey, row in the storey (0 = slab)
        for x, z in foot:
            edge_x = x in (x0, x0 + w - 1)
            edge_z = z in (z0, z0 + d - 1)
            wall = edge_x or edge_z
            if wall:
                if h > top.get((x, z), H):
                    continue
                u = (x - x0) if edge_z else (z - z0)
                corner = edge_x and edge_z
                side = (0 if z == z0 else 1) if edge_z and not edge_x else (2 if x == x0 else 3)
                if not corner and r in (2, 3) and u % 3 != 0:
                    continue                             # window hole
                if not corner and side == breach_side and breach_u <= u < breach_u + breach_w and \
                        breach_y <= h <= breach_y + breach_h:
                    continue                             # breach
            else:
                if r != 0 or k == 0 or h > H - 2 or (x, z, k) in holes:
                    continue                             # slabs only, collapsed bays open, no roof left
            p = (x + ox, y, z + oz)
            wet = y <= WL + 1
            if rng.random() < 0.55:
                st = M(mat)
            else:
                st = pick(rng, WET if wet else DRY)
            cells[p] = st
    plan['buildings'].append(dict(kind='upright', centre=[cx, cz], footprint=[w, d], storeys=storeys, sink=sink,
                                  lean_deg=round(math.degrees(math.atan(lean)), 1), floor0=floor0,
                                  top_y=floor0 + H, above_water=floor0 + H - WL))
    return cells


def toppled(rng, f, cx, cz, plan):
    """A block fallen on its side: a hollow box lying on the seabed, window grid on the faces, the top 1-3 out."""
    L = rng.randint(14, 22)
    W = rng.randint(7, 10)
    Hh = rng.randint(9, 11)
    along_x = rng.random() < 0.5
    sx, sz = (L, W) if along_x else (W, L)
    x0, z0 = cx - sx // 2, cz - sz // 2
    foot = [(x, z) for x in range(x0, x0 + sx) for z in range(z0, z0 + sz)]
    for x, z in foot:
        if f.depth_at(x, z) < 3 or not f.natural(x, z):
            return None
    base = min(f.bed(x, z) for x, z in foot) - rng.randint(0, 2)
    cells = {}
    broken_end = rng.randint(0, 3)
    for x, z in foot:
        u = (x - x0) if along_x else (z - z0)
        v = (z - z0) if along_x else (x - x0)
        if u >= L - broken_end and rng.random() < 0.6:
            continue
        for h in range(0, Hh):
            y = base + 1 + h
            shell = v in (0, W - 1) or h in (0, Hh - 1) or u in (0, L - 1)
            slab = u % 4 == 0                              # the storey slabs now stand upright
            if not (shell or slab):
                continue
            if shell and not slab and u % 4 in (2, 3) and (h % 3 != 0) and v not in (0, W - 1) and h == Hh - 1:
                continue                                   # window holes on the upturned face
            if shell and not slab and u % 4 in (2, 3) and v in (0, W - 1) and h % 3 != 0:
                continue                                   # window holes on the side faces
            cells[(x, y, z)] = M(rng.choice(('gray_concrete', 'light_gray_concrete'))) if rng.random() < 0.5 \
                else pick(rng, WET if y <= WL + 1 else DRY)
    plan['buildings'].append(dict(kind='toppled', centre=[cx, cz], size=[sx, sz, Hh], top_y=base + Hh,
                                  above_water=base + Hh - WL))
    return cells


def rubble(rng, f, cx, cz, radius, n):
    cells = {}
    for _ in range(n):
        a = rng.uniform(0, 2 * math.pi)
        r = rng.uniform(radius * 0.6, radius * 1.4)
        x, z = int(round(cx + math.cos(a) * r)), int(round(cz + math.sin(a) * r))
        size = rng.randint(1, 3)
        for dx in range(-size, size + 1):
            for dz in range(-size, size + 1):
                if dx * dx + dz * dz > size * size + 1 or f.depth_at(x + dx, z + dz) < 2 or not f.natural(x + dx, z + dz):
                    continue
                hgt = max(1, size + 1 - abs(dx) - abs(dz) + rng.randint(-1, 1))
                if rng.random() < 0.08:
                    hgt += rng.randint(3, 6)              # a slab of wall sticking up
                bed = f.bed(x + dx, z + dz)
                for y in range(bed + 1, bed + 1 + hgt):
                    cells[(x + dx, y, z + dz)] = pick(rng, RUBBLE)
    return cells


def main():
    world = sys.argv[1] if len(sys.argv) > 1 else WORLD
    rng = random.Random(SEED)
    b = Box(world, BOX[0], BOX[1], BOX[2], BOX[3], BOX[4], BOX[5])
    f = Field(b)
    (ax, az), (ux, uz), (nx, nz), L = shore_frame()
    plan = dict(buildings=[])
    want = {}
    occupied = []
    t = 8.0
    while t < L - 8:
        for row in (0, 1):
            if rng.random() < 0.25 and row == 1:
                continue
            tt = t + rng.uniform(-6, 6)
            # the real water's edge on this line: first offshore distance with 3 sea columns in a row
            edge = None
            for o in range(-60, 200):
                if all(f.depth_at(int(round(ax + ux * tt + nx * (o + k))), int(round(az + uz * tt + nz * (o + k)))) >= 1
                       for k in range(3)):
                    edge = o
                    break
            if edge is None:
                continue
            off = edge + (rng.uniform(12, 26) if row == 0 else rng.uniform(32, 58))
            cx = int(round(ax + ux * tt + nx * off))
            cz = int(round(az + uz * tt + nz * off))
            if not (X_MIN <= cx <= X_MAX) or cz > Z_MAX:
                continue
            if any(math.hypot(cx - px, cz - pz) < pr + 12 for px, pz, pr in occupied):
                continue
            maker = toppled if rng.random() < 0.15 else upright
            cells = None
            for attempt in range(4):
                cells = maker(rng, f, cx, cz, plan)
                if cells is not None:
                    break
                cx += int(round(nx * 6))
                cz += int(round(nz * 6))
            if cells is None:
                continue
            occupied.append((cx, cz, 9))
            cells.update({p: s for p, s in rubble(rng, f, cx, cz, 10, rng.randint(6, 14)).items() if p not in cells})
            for p, s in cells.items():
                want.setdefault(p, s)
        t += rng.uniform(24, 36)
    ko = KeepOut(world)
    rows, skipped = [], []
    for (x, y, z), after in sorted(want.items()):
        if not b.inside(x, y, z):
            skipped.append([x, y, z, 'outside box', 'outside the read box'])
            continue
        before = b.state(x, y, z)
        n = before.split('[')[0]
        if n not in ('minecraft:water', 'minecraft:air', 'minecraft:cave_air'):
            buried = n in NATURAL and f.col(x, z) and y <= f.bed(x, z)
            skipped.append([x, y, z, before, 'buried below the seabed (stays as it is)' if buried else 'not water or air'])
            continue
        if n == 'minecraft:water' and before != 'minecraft:water[level=0]':
            skipped.append([x, y, z, before, 'flowing water'])
            continue
        if (x, y, z) in b.entities:
            skipped.append([x, y, z, before, 'block entity'])
            continue
        why = ko.reason(x, y, z)
        if why:
            skipped.append([x, y, z, before, why])
            continue
        rows.append([x, y, z, before, after])
    refused = ko.guard_refusals([tuple(r[:3]) for r in rows])
    if refused:
        skipped += [[*r[:4], 'guard: ' + refused[tuple(r[:3])]] for r in rows if tuple(r[:3]) in refused]
        rows = [r for r in rows if tuple(r[:3]) not in refused]
    xs = [r[0] for r in rows]
    zs = [r[2] for r in rows]
    summary = dict(ruins=len(plan['buildings']), kinds=dict(Counter(p['kind'] for p in plan['buildings'])),
                   extent=[min(xs), min(zs), max(xs), max(zs)], above_water_cells=sum(r[1] > WL for r in rows),
                   tallest_above_water=max(p['above_water'] for p in plan['buildings']), buildings=plan['buildings'])
    img = preview(b, rows)
    s = write_outputs('coast', rows, skipped, summary, img)
    print(json.dumps({k: v for k, v in s.items() if k != 'buildings'}))


def preview(b, rows):
    """Top view of the field after the rows (new cells in colour, the rest dimmed), then the field seen from the sea
    looking north-west in two cuts: looking north (-z) and looking west (-x), the town behind dimmed."""
    from ep1_details2_r66_common import render, stack
    import ep1_details_r66_render as R
    R.COLOURS.update({'mossy_cobblestone': (95, 120, 85), 'mossy_stone_bricks': (100, 125, 90), 'cobblestone': (128, 128, 128),
                      'andesite': (140, 140, 134), 'cracked_stone_bricks': (118, 118, 118), 'tuff': (108, 108, 98),
                      'gravel': (130, 125, 120), 'sand': (215, 200, 150), 'gray_concrete': (88, 92, 98),
                      'light_gray_concrete': (160, 160, 152), 'stone_bricks': (125, 125, 125), 'polished_andesite': (150, 150, 145)})
    xs = [r[0] for r in rows]
    zs = [r[2] for r in rows]
    X0, X1, Z0, Z1 = max(b.x0, min(xs) - 15), min(b.x0 + b.ids.shape[2] - 1, max(xs) + 15),         max(b.z0, min(zs) - 15), min(b.z0 + b.ids.shape[1] - 1, max(zs) + 15)
    sub = Box.__new__(Box)
    sub.x0, sub.y0, sub.z0 = X0, -92, Z0
    sub.ids = b.ids[-92 - b.y0:, Z0 - b.z0:Z1 - b.z0 + 1, X0 - b.x0:X1 - b.x0 + 1]
    sub.pal, sub.names, sub.entities = b.pal, b.names, b.entities
    top2, n1 = render(sub, rows, 'y', -1, scale=2, title=f'top view x {X0}..{X1}, z {Z0}..{Z1}, north up')
    north, _ = render(sub, rows, 'z', -1, scale=2, title='from the sea looking north (-z); water drawn see-through',
                      see_through=('minecraft:water',))
    west, _ = render(sub, rows, 'x', -1, scale=2, see_through=('minecraft:water',))
    from PIL import Image, ImageDraw
    west = west.transpose(Image.FLIP_LEFT_RIGHT)
    ImageDraw.Draw(west).text((4, 4), 'from the sea looking west (-x), south on the left; water see-through', fill=(255, 255, 0))
    zoom, _ = render(sub, rows, 'z', -1, scale=5, see_through=('minecraft:water',))
    zoom = zoom.crop((zoom.width // 4, 0, zoom.width * 3 // 4, zoom.height))
    ImageDraw.Draw(zoom).text((4, 4), 'zoom: middle half of the north view', fill=(255, 255, 0))
    return stack([top2, north, west, zoom])


if __name__ == '__main__':
    main()
