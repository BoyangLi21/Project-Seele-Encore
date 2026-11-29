"""R66: drivable roads on the GeoFront floor after the owner's GeoFront diorama (Sketchfab "evangelion-geofront"):
a north-south trunk past the pyramid and a lake loop whose two arcs cross the lake on viaducts, as in the model.

Our lake is a crescent along the west wall, so the model's layout is fitted to our ground, not copied: the trunk runs
from the HQ terraces past the pyramid's east face to the south rim; two branches leave it west of the pyramid, reach
the shore and sweep out over the water as viaducts, the north arc returning to the north shore and the road west of HQ,
the south arc coming back north of the south station to the trunk.

On land the road lies on the ground (9 wide: asphalt, white edge lines, yellow centre line), following the forest
floor at no more than 1 in 8; over water it stands 11 above the surface (11 wide with parapets, piers every 16 to the
lake bed), with 1-in-8 ramps on the shore. Trees and natural ground in the envelope are cleared; built blocks are
reported and their cells left alone. Rows only; the world is never written here.

usage: geofront_roads_r66.py WORLD OUT_DIR
"""
import argparse, json, math, sys
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from tokyo3_plates_r66 import World, base  # noqa: E402

WATER_Y, VIADUCT_Y, GRADE, PIER_EVERY = -473, -462, 0.125, 16
ROUTES = {
    # trunk: HQ terraces -> east of the pyramid -> south rim
    'trunk': [(110, 30), (110, 250), (110, 420), (110, 600), (90, 800), (60, 930)],
    # north arc: from the trunk west of the pyramid's north side, out over the lake and back to the HQ road
    'north_arc': [(110, 230), (-200, 230), (-380, 210), (-480, 120), (-500, 0), (-430, -110), (-280, -150), (-150, -150)],
    # south arc: from the trunk south of the reservoir, out over the lake and down to the south station
    'south_arc': [(110, 600), (-200, 600), (-420, 560), (-540, 640), (-560, 760), (-470, 700), (-300, 670), (-160, 655), (110, 655)],
}
ASPHALT, EDGE, CENTRE = 'trafficcraft:asphalt', 'minecraft:white_concrete', 'minecraft:yellow_concrete'
PARAPET, GIRDER, PIER = 'minecraft:light_gray_concrete', 'minecraft:smooth_stone', 'minecraft:polished_andesite'
AIR = ('minecraft:air', 'minecraft:cave_air')
NATURAL = ('grass_block', 'dirt', 'coarse_dirt', 'podzol', 'stone', 'andesite', 'diorite', 'granite', 'gravel', 'sand',
           'leaves', 'log', 'grass', 'fern', 'flower', 'dandelion', 'poppy', 'bush', 'vine', 'snow', 'moss', 'tuff', 'water',
           'deepslate', 'cobblestone', 'clay', 'mud', 'rooted_dirt', 'sapling', 'azalea', 'calcite', 'bamboo', 'seagrass', 'kelp')
SOFT = ('leaves', 'log', 'grass', 'fern', 'flower', 'snow', 'vine', 'bush', 'sapling', 'dandelion', 'poppy', 'azalea', 'bamboo')


def natural(n): return any(k in n for k in NATURAL)
PLANTS = ('minecraft:grass', 'minecraft:short_grass', 'minecraft:tall_grass')
def soft(n): return n in PLANTS or any(k in n for k in SOFT if k != 'grass')   # grass_block is ground, not foliage


def line(poly):
    out = []
    for (ax, az), (bx, bz) in zip(poly, poly[1:]):
        L = math.hypot(bx - ax, bz - az); dx, dz = (bx - ax) / L, (bz - az) / L
        for i in range(int(L)): out.append((ax + dx * i, az + dz * i, -dz, dx))
    out.append((poly[-1][0], poly[-1][1], out[-1][2], out[-1][3]))
    return out


def column(w, x, z):
    """(surface y, is water, top of anything solid not foliage) from y -380 down."""
    top = None
    for y in range(-380, -520, -1):
        s = base(w.state(x, y, z))
        if s in AIR or soft(s): continue
        if 'water' in s or 'kelp' in s or 'seagrass' in s or 'waterlogged=true' in w.state(x, y, z): return y, True, top or y
        if top is None: top = y
        if natural(s): return y, False, top
    return -520, False, top or -520


def plan(world):
    w = World(world); rows, conflicts, hits = {}, Counter(), []
    for name, poly in ROUTES.items():
        pts = line(poly); n = len(pts)
        cols = [[(int(math.floor(x + px * o)), int(math.floor(z + pz * o))) for o in range(-5, 6)] for x, z, px, pz in pts]
        info = [[column(w, cx, cz) for cx, cz in row] for row in cols]
        wet = [sum(1 for s in r if s[1]) >= 4 for r in info]
        want = [VIADUCT_Y if wet[i] else max(s[0] for s in info[i][2:9]) for i in range(n)]
        lo = [VIADUCT_Y if wet[i] else max(s[0] for s in info[i][2:9]) for i in range(n)]
        deck = list(want)
        # Ramps: the deck may only fall 1 in 8 away from a viaduct; on land it follows the ground but never dips
        # into a dip shorter than the ramp, so it smooths over small hollows.
        for _ in range(2):
            for i in range(1, n): deck[i] = max(deck[i], deck[i - 1] - GRADE)
            for i in range(n - 2, -1, -1): deck[i] = max(deck[i], deck[i + 1] - GRADE)
        deck = [round(d) for d in deck]
        for i, row in enumerate(cols):
            D = deck[i]
            for o, (cx, cz) in zip(range(-5, 6), row):
                surf, water, top = info[i][o + 5]
                raised = D > surf + 1 or water
                if abs(o) == 5 and not raised: continue                     # land road is nine wide
                mark = CENTRE if o == 0 and i % 6 < 4 else EDGE if abs(o) == 4 else ASPHALT
                stack = {D: PARAPET if abs(o) == 5 else mark}
                if raised:
                    stack[D - 1] = GIRDER
                    if abs(o) == 5: stack[D + 1] = PARAPET
                    if i % PIER_EVERY == 0 and abs(o) in (2, 3):
                        for y in range(surf + 1 if not water else surf - 30, D - 1): stack[y] = PIER
                else:
                    for y in range(surf + 1, D): stack[y] = 'minecraft:dirt'    # fill a small hollow under the road
                for y in range(D + 1 + (raised and abs(o) == 5), D + 6): stack[y] = 'minecraft:air'
                for y, want_state in stack.items():
                    before = w.state(cx, y, cz)
                    if base(before) == base(want_state) or (want_state == 'minecraft:air' and base(before) in AIR): continue
                    if base(before) not in AIR and not natural(base(before)):
                        conflicts[name + ' built: ' + base(before)] += 1; hits.append((cx, cz)); continue
                    if want_state == PIER and 'water' in base(before) and y > WATER_Y: continue
                    rows[(cx, y, cz)] = [cx, y, cz, before, want_state]
        print(name, 'samples', n, 'wet', sum(wet), 'deck', min(deck), max(deck), flush=True)
    plan.hits = hits
    return list(rows.values()), conflicts


def main():
    ap = argparse.ArgumentParser(); ap.add_argument('world'); ap.add_argument('out')
    a = ap.parse_args(); out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
    rows, conflicts = plan(a.world)
    (out / 'geofront_roads_rows.json').write_text(json.dumps(rows, ensure_ascii=False), 'utf8')
    print(json.dumps(dict(rows=len(rows), conflicts=sum(conflicts.values()), top=conflicts.most_common(10)), ensure_ascii=False))


if __name__ == '__main__':
    main()
