"""RETIRED 2026-12-01: the owner had the ring road removed (batch 783). Batch 765 is gone from the formal world; do not run this again.

R66 Tokyo-3 option C, part (d): the elevated ring road around the city.

An 11-wide deck (asphalt lanes, white lane dashes, a yellow centre line, light grey parapets, a girder course
below) follows a closed polyline around the cross-shaped city: north of the launch exits, inside the MTR arc,
west of Bayside station, over the full-width street at z 480 (the southern district stays outside) and up the
perimeter road at x -313. The deck stands 14 above
the street (y 94) and rises onto higher ground where it must; every change is held to 1 in 8 so cars can drive
it. It comes down to the ground at two junctions (north of the launch exits and on the west perimeter road), where
cars get on and off; over the streets it stays above the lamps and wires.
Piers stand every 20 blocks under elevated deck. Only natural ground and foliage in the deck's envelope is cut;
a built block there is reported and its column left out. All deck, parapet and pier cells go to the
street-pass list so Units and Angels walk through. Rows only; the world is never written here.

usage: tokyo3_ring_r66.py WORLD OUT_DIR
"""
import argparse, json, math, sys
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from tokyo3_plates_r66 import World, base, protected_cells  # noqa: E402

RING = [(-115, -85), (131, -85), (131, 197), (290, 197), (290, 480), (-313, 480), (-313, 197), (-115, 197), (-115, -85)]
JUNCTIONS = [(60, -85), (-313, 330)]     # at-grade points for getting on and off
DECK_Y, CLEAR, HALF, PIER_EVERY, GRADE = 94, 4, 5, 20, 0.125
ASPHALT = 'trafficcraft:asphalt'
DASH, CENTRE = 'minecraft:white_concrete', 'minecraft:yellow_concrete'
PARAPET, GIRDER, PIER = 'minecraft:light_gray_concrete', 'minecraft:smooth_stone', 'minecraft:polished_andesite'
NATURAL = ('grass_block', 'dirt', 'coarse_dirt', 'podzol', 'stone', 'andesite', 'diorite', 'granite', 'gravel', 'sand',
           'leaves', 'log', 'grass', 'fern', 'flower', 'dandelion', 'poppy', 'bush', 'vine', 'snow', 'moss', 'tuff', 'water',
           'deepslate', 'cobblestone', 'clay', 'mud', 'rooted_dirt', 'sapling', 'azalea', 'dripstone', 'calcite', 'bamboo')
SOFT = ('leaves', 'log', 'grass', 'fern', 'flower', 'snow', 'vine', 'bush', 'sapling', 'dandelion', 'poppy', 'azalea', 'bamboo')
AIR = ('minecraft:air', 'minecraft:cave_air')


def natural(name): return any(k in name for k in NATURAL)
PLANTS = ('minecraft:grass', 'minecraft:short_grass', 'minecraft:tall_grass')
def soft(n): return n in PLANTS or any(k in n for k in SOFT if k != 'grass')   # grass_block is ground, not foliage


def centre_line(poly):
    """Unit-spaced samples (x, z, perpendicular x, perpendicular z) along the closed polyline."""
    out = []
    for (ax, az), (bx, bz) in zip(poly, poly[1:]):
        L = math.hypot(bx - ax, bz - az); dx, dz = (bx - ax) / L, (bz - az) / L
        for i in range(int(L)):
            out.append((ax + dx * i, az + dz * i, -dz, dx))
    return out


def ground_at(w, x, z):
    """(natural ground top, top of anything solid that is not foliage) for a column."""
    top = None
    for y in range(200, 40, -1):
        s = base(w.state(x, y, z))
        if s in AIR or soft(s): continue
        if top is None: top = y
        if natural(s): return y, top
    return 40, top or 40


def plan(world):
    w = World(world); line = centre_line(RING); n = len(line)
    prot, _ = protected_cells(world)
    # Between tower 93 and the protected original lots at x -130 the deck narrows to nine (x -119..-111).
    narrow = [abs(x + 115) < 1 and -90 < z < 200 for x, z, px, pz in line]
    cols = [[(int(math.floor(x + px * o)), int(math.floor(z + pz * o))) if not (nar and abs(o) == HALF) else None
             for o in range(-HALF, HALF + 1)] for (x, z, px, pz), nar in zip(line, narrow)]
    cols = [[c if c is not None else row[k + (1 if k == 0 else -1)] for k, c in enumerate(row)] for row in cols]
    both = [[ground_at(w, cx, cz) for cx, cz in row] for row in cols]
    ground = [[g for g, t in row] for row in both]
    need = [max(t for g, t in row) + 4 for row in both]      # clearance over whatever stands under the deck
    upper = [10 ** 6] * n
    for jx, jz in JUNCTIONS:
        k = min(range(n), key=lambda i: math.hypot(line[i][0] - jx, line[i][1] - jz))
        for d in range(-3, 4):
            j = (k + d) % n; upper[j] = max(t for g, t in both[j]); need[j] = upper[j]     # flush with the road surface
    deck = [min(max(DECK_Y, need[i]), upper[i]) for i in range(n)]
    # 1 in 8: each sample may stand no higher than any lower one plus an eighth of the distance (both ways round).
    for _ in range(2):
        for i in range(1, 2 * n): deck[i % n] = min(deck[i % n], deck[(i - 1) % n] + GRADE)
        for i in range(2 * n - 2, -1, -1): deck[i % n] = min(deck[i % n], deck[(i + 1) % n] + GRADE)
    low = [i for i in range(n) if deck[i] < need[i] - 0.5]
    deck = [round(d) for d in deck]
    cells, conflicts, passing = {}, Counter(), set(); where = Counter(); hits = []; prot_hits = []
    for i, row in enumerate(cols):
        D = deck[i]
        for o, (cx, cz) in zip(range(-HALF, HALF + 1), row):
            if narrow[i] and abs(o) == HALF: continue                 # the narrowed deck has no outer lane cells
            if narrow[i] and abs(o) == HALF - 1: o = HALF * (1 if o > 0 else -1)   # its parapet moves in one
            g = ground[i][max(-HALF, min(HALF, o)) + HALF]; raised = D > g + 1
            top = CENTRE if o == 0 and i % 6 < 4 else DASH if abs(o) == 2 and i % 6 < 3 else ASPHALT
            stack = {D: top if abs(o) < HALF or not raised else GIRDER}
            if D - 1 > g and base(w.state(cx, D - 1, cz)) != base(top): stack[D - 1] = GIRDER   # girder course only under raised deck
            if raised and abs(o) == HALF: stack[D + 1] = PARAPET   # no parapets at grade: cross streets stay open
            for y in range(D + 1 + (raised and abs(o) == HALF), D + 1 + CLEAR): stack[y] = 'minecraft:air'
            if i % PIER_EVERY == 0 and abs(o) in (2, 3) and D - 2 > g:
                span = range(g + 1, D - 1)
                if all(base(w.state(cx, y, cz)) in AIR or natural(base(w.state(cx, y, cz))) for y in span):
                    for y in span: stack[y] = PIER      # a pier never lands on a building or a road
            for y, want_state in stack.items():
                if (cx, y, cz) in prot: conflicts['battlefield/pass cell'] += 1; prot_hits.append((cx, y, cz, D)); continue
                before = w.state(cx, y, cz)
                if base(before) == base(want_state) or (want_state == 'minecraft:air' and base(before) in AIR): continue
                if y == D and base(before).startswith('trafficcraft:asphalt'): continue      # an existing road carries the deck
                if base(before) not in AIR and not natural(base(before)):
                    conflicts['built: ' + base(before)] += 1; where[(int(line[i][0]) // 10 * 10, int(line[i][1]) // 10 * 10)] += 1; hits.append((cx, cz)); continue
                cells[(cx, y, cz)] = [cx, y, cz, before, want_state]
                if want_state != 'minecraft:air': passing.add((cx, y, cz))
    plan.hits = hits; plan.line = line; plan.deck = deck; plan.prot_hits = prot_hits
    return list(cells.values()), conflicts, passing, deck, where, [line[i][:2] for i in low[::25]]


def main():
    ap = argparse.ArgumentParser(); ap.add_argument('world'); ap.add_argument('out')
    a = ap.parse_args(); out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
    rows, conflicts, passing, deck, where, low = plan(a.world)
    (out / 'ring_rows.json').write_text(json.dumps(rows, ensure_ascii=False), 'utf8')
    (out / 'ring_pass.json').write_text(json.dumps(sorted(passing)), 'utf8')
    print(json.dumps(dict(rows=len(rows), passing=len(passing), deck_min=min(deck), deck_max=max(deck),
                          conflicts=sum(conflicts.values()), where=sorted(where.items())[:60], cut_below_need=low), ensure_ascii=False))


if __name__ == '__main__':
    main()
