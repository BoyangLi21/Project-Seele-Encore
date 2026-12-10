"""R66 Tokyo-3 option C, part (c): the hexagonal park on the pyramid axis.

The three empty lots of the central strip (x 15..46, z 205..315) and the two cross-street stubs between
them (z 236..244, 276..284, x 13..48) become one elongated hexagonal park between the x 10 and x 50
avenues, aimed at the pyramid (axis x 30, z 327) and framed at its south end by the twin towers 29/39:

* a paved north plaza (z 205..246) where the first battle's spawns stand, flat and open;
* three rectangular ponds along the axis (x 22..38), flush water y79-80 on the old ground;
* hexagon edges with a two-block kerb, lawn between kerb and paths, a light paving spine;
* the cross-street stubs inside the strip become plaza paving (their road paint goes with them).

Nothing stands up more than one block, so Angels and Units walk across. Battlefield and street-pass
cells are left alone. Rows only; the world is never written here.

usage: tokyo3_park_r66.py WORLD OUT_DIR
"""
import argparse, json, sys
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from tokyo3_plates_r66 import World, base, protected_cells  # noqa: E402

WATER = 'minecraft:water[level=0]'
KERB = 'minecraft:light_gray_concrete'
PAVE = 'minecraft:smooth_stone'
SPINE = 'minecraft:white_concrete'
LINE = 'minecraft:gray_concrete'
LAWN = 'minecraft:grass_block[snowy=false]'
CHANGEABLE = {'minecraft:grass_block', 'minecraft:dirt', 'minecraft:coarse_dirt', 'minecraft:podzol', 'minecraft:asphalt',
              'trafficcraft:asphalt', 'minecraft:yellow_terracotta', 'minecraft:polished_andesite', 'trafficcraft:concrete'}
X0, X1, Z0, Z1 = 15, 45, 205, 315
HEX = [(30, 205), (45, 220), (45, 300), (30, 315), (15, 300), (15, 220)]
PONDS = [(22, 38, 252, 263), (22, 38, 270, 281), (22, 38, 288, 299)]


def inside(poly, x, z):
    """Point in polygon (cell centres)."""
    c = False; n = len(poly)
    for i in range(n):
        (ax, az), (bx, bz) = poly[i], poly[(i + 1) % n]
        if (az > z) != (bz > z) and x < (bx - ax) * (z - az) / (bz - az) + ax: c = not c
    return c


def edge_distance(poly, x, z):
    best = 1e9
    for i in range(len(poly)):
        (ax, az), (bx, bz) = poly[i], poly[(i + 1) % len(poly)]
        dx, dz = bx - ax, bz - az; t = max(0, min(1, ((x - ax) * dx + (z - az) * dz) / (dx * dx + dz * dz)))
        best = min(best, ((x - ax - t * dx) ** 2 + (z - az - t * dz) ** 2) ** .5)
    return best


def design(x, z):
    """Target ground block at y80 for a cell of the park, or None to leave it."""
    if not inside(HEX, x + .5, z + .5): return None
    for a, b, c, d in PONDS:
        if a <= x <= b and c <= z <= d: return WATER
        if a - 1 <= x <= b + 1 and c - 1 <= z <= d + 1: return KERB         # pond rim
    if edge_distance(HEX, x + .5, z + .5) < 2: return KERB                  # hexagon kerb
    if z <= 246: return LINE if (x - 30) % 6 == 0 or (z - 205) % 6 == 0 else PAVE   # north plaza, 6-block grid
    if abs(x - 30) <= 1: return SPINE                                       # paving spine on the axis
    if abs(x - 30) == 2: return LINE
    return LAWN


def plan(world_root):
    w = World(world_root); prot, _ = protected_cells(world_root); rows = []; skipped = Counter()
    prot_cols = {(x, z) for x, y, z in prot if 78 <= y <= 83}
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            want = design(x, z)
            if want is None: continue
            if (x, z) in prot_cols: skipped['battlefield/pass'] += 1; continue
            ground, above, under = w.state(x, 80, z), w.state(x, 81, z), w.state(x, 79, z)
            if base(ground) not in CHANGEABLE and not base(ground).startswith('trafficcraft:asphalt'): skipped['other ground ' + base(ground)] += 1; continue
            if base(above) not in ('minecraft:air', 'minecraft:short_grass', 'minecraft:grass', 'trafficcraft:concrete_slope'):
                skipped['column taken'] += 1; continue
            if want == WATER:
                if base(under) in ('minecraft:air', 'minecraft:cave_air'): skipped['no floor'] += 1; continue
                rows.append([x, 79, z, under, WATER])
            if ground != want: rows.append([x, 80, z, ground, want])
            if base(above) != 'minecraft:air': rows.append([x, 81, z, above, 'minecraft:air'])
    return rows, skipped


def preview(rows, out):
    from PIL import Image
    colours = {WATER: (40, 110, 230), KERB: (200, 200, 200), PAVE: (170, 170, 165), SPINE: (240, 240, 240),
               LINE: (110, 110, 115), LAWN: (98, 150, 70)}
    img = Image.new('RGB', (X1 - X0 + 9, Z1 - Z0 + 9), (40, 40, 40)); px = img.load()
    for x, y, z, before, after in rows:
        if y == 80: px[x - X0 + 4, z - Z0 + 4] = colours.get(after, (255, 0, 255))
    img.resize((img.width * 6, img.height * 6), Image.NEAREST).save(out)


def main():
    ap = argparse.ArgumentParser(); ap.add_argument('world'); ap.add_argument('out')
    a = ap.parse_args(); out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
    rows, skipped = plan(a.world)
    (out / 'park_rows.json').write_text(json.dumps(rows, ensure_ascii=False), 'utf8')
    preview(rows, out / 'park_preview.png')
    print(json.dumps(dict(rows=len(rows), skipped=dict(skipped), by_block=Counter(r[4] for r in rows)), ensure_ascii=False))


if __name__ == '__main__':
    main()
