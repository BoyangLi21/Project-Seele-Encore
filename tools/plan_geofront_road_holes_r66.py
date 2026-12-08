"""R66 (owner, 2026-12-08): the GeoFront's road and viaduct decks have missing blocks.

The slanting stretches were drawn cell by cell along a turned line and rounding left single cells out, through the
surface and the smooth stone slab under it. This reads the decks from the world and plans the missing cells: the
surface its neighbours have (asphalt, line paint or parapet), the slab below it, at the neighbours' height. Only air,
plants and natural ground are replaced; anything else in a hole is left and listed. At the viaducts' bends the outer
wedge between the two straight stretches was never drawn: it is paved, and every road edge over a drop gets its
parapet, except at the roads' own ends. It writes nothing.

    python tools/plan_geofront_road_holes_r66.py --world <save> --out rows.json
"""
import argparse
import collections
import json
from pathlib import Path

import query_blocks as q

ASPHALT, SLAB, WALL = "trafficcraft:asphalt", "minecraft:smooth_stone", "minecraft:light_gray_concrete"
PAINT = ("minecraft:white_concrete", "minecraft:yellow_concrete")
GROUND = ("minecraft:dirt", "minecraft:grass_block", "minecraft:stone", "minecraft:coarse_dirt", "minecraft:gravel", "minecraft:podzol")
PLANTS = ("minecraft:grass", "minecraft:fern", "minecraft:tall_grass", "minecraft:large_fern", "minecraft:oak_leaves", "minecraft:spruce_leaves", "minecraft:vine")
LOW, HIGH = -484, -444
BENDS = ((-503, -4), (-422, 557), (-433, -113), (-382, 213), (-483, 122), (-541, 636), (-283, -154))
ENDS = ((100, 118, 24, 34), (128, 142, 915, 932))
DISC = [(a, b) for a in range(-6, 7) for b in range(-6, 7) if a * a + b * b <= 38]
NEAR = [(a, b) for a in (-1, 0, 1) for b in (-1, 0, 1) if a or b]


def read(world):
    cells = {}
    for cx, cz, chunk in q.iter_chunks(q.dimension_dir(world, "projectseele:geofront"), (-36, 10, -11, 61)):
        for section in chunk.get("sections", []):
            base = int(section.get("Y", 0)) * 16
            if base > HIGH or base + 15 < LOW:
                continue
            palette, indices = q.decode_modern_section(section)
            names = [q.palette_state(e) for e in palette or []]
            if names:
                for o, i in enumerate(indices):
                    if names[i] not in q.AIR:
                        cells[cx * 16 + (o & 15), base + (o >> 8), cz * 16 + (o >> 4 & 15)] = names[i]
    return cells


def name(cells, at):
    return cells.get(at, "minecraft:air").split("[")[0]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--world", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    a = parser.parse_args()
    cells = read(a.world)
    # The deck: asphalt, and the paint and parapets joined to it, all on the slab.
    deck = {(x, z): (y, ASPHALT) for (x, y, z), s in cells.items() if s.split("[")[0] == ASPHALT}
    for kinds in (PAINT, PAINT, (WALL,), (WALL,)):
        found = {}
        for (x, z), (y, _) in deck.items():
            for dx, dz in NEAR:
                at = (x + dx, z + dz)
                if at in deck or at in found:
                    continue
                for dy in (0, 1, -1):
                    n = name(cells, (at[0], y + dy, at[1]))
                    if n in kinds and name(cells, (at[0], y + dy - 1, at[1])) == SLAB:
                        found[at] = (y + dy, n)
                        break
        deck.update(found)
    known, planned, skipped = len(deck), {}, {}
    for _ in range(4):
        new = {}
        for at in {(x + dx, z + dz) for x, z in deck for dx, dz in NEAR} - set(deck) - set(skipped):
            x, z = at
            round_ = [deck[x + dx, z + dz] for dx, dz in NEAR if (x + dx, z + dz) in deck]
            across = ((x - 1, z) in deck and (x + 1, z) in deck) + ((x, z - 1) in deck and (x, z + 1) in deck)
            if len(round_) < 5 or across == 0 or len(round_) < 6 and across < 2:
                continue
            y = collections.Counter(n[0] for n in round_).most_common(1)[0][0]
            kinds = collections.Counter(n[1] for n in round_)
            # Between road and parapet the cell is the painted edge; inside the road it is road.
            kind = WALL if kinds[WALL] > 4 else "minecraft:white_concrete" if kinds[WALL] and kinds[PAINT[0]] >= 2 else ASPHALT
            there = [name(cells, (x, y + dy, z)) for dy in (1, 0, -1)]
            if any(n not in q.AIR and n not in GROUND + PLANTS + (SLAB,) for n in there):
                skipped[at] = (y, there)
                continue
            new[at] = (y, kind)
        if not new:
            break
        deck.update(new)
        planned.update(new)
    holes = len(planned)
    # The bends: what a disc rolled along the outside of the road cannot reach belongs to the road
    # (from its surface outward, never across a parapet that stands).
    for bx, bz in BENDS:
        near = {at for at in deck if abs(at[0] - bx) < 24 and abs(at[1] - bz) < 24}
        wide = {(x + dx, z + dz) for x, z in near for dx, dz in DISC}
        wedge = {at for at in wide - near if abs(at[0] - bx) < 12 and abs(at[1] - bz) < 12
                 and all((at[0] + dx, at[1] + dz) in wide for dx, dz in DISC)}
        left = set(wedge)
        while left:
            ready = {(x, z) for x, z in left if any(deck.get(n, (0, WALL))[1] != WALL for n in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)))}
            if not ready:
                break
            for x, z in ready:
                y = collections.Counter(deck[x + dx, z + dz][0] - (deck[x + dx, z + dz][1] == WALL and (x + dx, z + dz) not in planned
                                        and name(cells, (x + dx, deck[x + dx, z + dz][0] - 1, z + dz)) == WALL)
                                        for dx, dz in NEAR if (x + dx, z + dz) in deck).most_common(1)[0][0]
                if all(name(cells, (x, y + dy, z)) in tuple(q.AIR) + PLANTS for dy in (1, 0, -1)):
                    planned[x, z] = (y, ASPHALT)
            deck.update({at: planned[at] for at in ready if at in planned})
            left -= ready
    wedges = len(planned) - holes
    # A parapet wherever the road still ends over a drop.
    walls = {}
    for (x, z), (y, kind) in deck.items():
        if kind == WALL or any(a <= x <= b and c <= z <= d for a, b, c, d in ENDS):
            continue
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            at = (x + dx, z + dz)
            if at not in deck and all((at[0], y + dy, at[1]) not in cells for dy in (1, 0, -1, -2)):
                walls[at] = (y, WALL)
    planned.update(walls)
    deck.update(walls)
    rows = []

    def put(x, y, z, state):
        before = cells.get((x, y, z), "minecraft:air")
        if before != state:
            rows.append([x, y, z, before, state])

    for (x, z), (y, kind) in sorted(planned.items()):
        put(x, y, z, kind)
        put(x, y - 1, z, SLAB)
        if kind == WALL:
            put(x, y + 1, z, WALL)
        elif (x, y + 1, z) in cells:
            put(x, y + 1, z, "minecraft:air")
    json.dump(rows, open(a.out, "w"))
    print("deck cells", known, "holes filled", holes, "bend cells", wedges, "parapet cells", len(walls), collections.Counter(k for _, k in planned.values()), "rows", len(rows))
    print("replaced", collections.Counter(r[3].split("[")[0] for r in rows).most_common())
    print("left alone", len(skipped), collections.Counter(tuple(v[1]) for v in skipped.values()).most_common(8))
    mark = {ASPHALT: "A", PAINT[0]: "w", PAINT[1]: "y", WALL: "L"}
    for x0, z0 in [(x - 14, z - 12) for x, z in BENDS]:
      print("bend", x0 + 14, z0 + 12)
      for z in range(z0, z0 + 25):
        print("".join((mark[deck[x, z][1]].lower().replace("a", "#") if (x, z) in planned else mark[deck[x, z][1]]) if (x, z) in deck else "_" for x in range(x0, x0 + 30)))


if __name__ == "__main__":
    main()
