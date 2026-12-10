"""R66 episode-1 detail (second list) 1: street details of surface Tokyo-3 (rows and fixture-table additions only).

What is there: the city grid's street furniture lives in the world's fixture table (battlefield_r21.json; shown while
the city stands, air while it rests lowered; this save rests lowered, Hidden=1) and in the street-pass list: 1,394
StreetFurnitureR65 utility poles (shaft y 81..87, lamp or transformer top at 88 facing the road) on every lot side,
10-15 apart, with projectseele:power_line spans at y 88 (the model already draws three conductors and a telecom
cable), signals and 14 blue-green junction signs. Streets without poles: the southern residential district
(x -112..172, z 556..680) and some curved outer roads (curves are left alone: power_line has only x/z axes).

What this adds, in the same style:
  poles   along every straight street edge with no pole within 14 blocks: on the verge cell beyond the sidewalk, one
          in from each end of the edge run and evenly spaced between (at most 14 apart), shaft from the ground to
          y 87, top at 88 (lamp, every sixth a transformer), facing the road; power_line spans at y 88 between two
          poles that both stand, only through air.
  phones and vending machines near street corners (the first verge cells of an edge run, 2-6 from its end), never
          on a pole cell or next to one: projectseele:period_fixture kind=public_phone (+ part offsets 1, 2) or
          kind=vending_machine (+ part offset 1, a level-10 light block above for the lit machine), facing the road.
Sidewalks and roads are never used (verge cells only), doors keep two cells clear, cells of the fixture table (hidden
furniture), street-pass, protected, other-batch and guarded cells are refused, and so are their neighbours for
fixtures. Phones/vending machines are block-entity blocks: their rows carry the entity as a sixth item.

Outputs: street_rows.json (rows for the world), street_table_additions.json (the same cells as fixture-table cells
[x, y, z, shown, 'minecraft:air'] plus the street-pass cells and blocks to add), preview.

usage: ep1_details2_r66_street.py [WORLD]
"""
import json
import sys
import zlib
from collections import Counter, defaultdict

import numpy as np
from scipy import ndimage

from ep1_details2_r66_common import WORLD, Box, KeepOut, write_outputs, OUT

BOX = (-360, 340, 76, 100, -40, 720)
Y = 80
SIDEWALK = {'trafficcraft:concrete', 'trafficcraft:concrete_slope'}
KERB = {'minecraft:yellow_terracotta'}
GROUND = {'minecraft:grass_block', 'minecraft:dirt', 'minecraft:coarse_dirt', 'minecraft:podzol', 'minecraft:smooth_stone',
          'minecraft:andesite', 'minecraft:polished_andesite', 'minecraft:stone', 'minecraft:light_gray_concrete',
          'minecraft:gray_concrete', 'minecraft:stone_bricks', 'minecraft:gravel', 'minecraft:moss_block'}
POLE = 'projectseele:utility_pole'
LINE = 'projectseele:power_line'
FIX = 'projectseele:period_fixture'
PART = 'projectseele:period_fixture_part'
DIRS = {'north': (0, -1), 'south': (0, 1), 'west': (-1, 0), 'east': (1, 0)}
TOP = 88
SPACING = 14


def main():
    world = sys.argv[1] if len(sys.argv) > 1 else WORLD
    b = Box(world, *BOX[:2], *BOX[2:4], *BOX[4:])
    ko = KeepOut(world)
    field = ko.field
    names = b.names
    lay = lambda y: b.ids[y - b.y0]
    n80 = names[lay(Y)]
    road = np.char.startswith(n80.astype(str), 'trafficcraft:asphalt') | np.isin(n80, list(KERB))
    side = np.isin(n80, list(SIDEWALK))
    ground = np.isin(n80, list(GROUND))
    air = b.air()
    Z, X = road.shape
    # existing poles: fixture table (shown state) and world
    pole_xz = np.zeros((Z, X), bool)
    occupied = set()
    for (x, y, z), s in field.items():
        if 0 <= x - b.x0 < X and 0 <= z - b.z0 < Z:
            if s.startswith(POLE) or s.startswith('projectseele:signal_pole'):
                pole_xz[z - b.z0, x - b.x0] = True
        occupied.add((x, z))
    pole_xz |= (names == POLE)[b.ids].any(axis=0)
    pole_dist = ndimage.distance_transform_edt(~pole_xz)
    doorish = np.array(['door' in p.split('[')[0] for p in b.pal])[b.ids]
    door_xz = ndimage.binary_dilation(doorish[81 - b.y0:83 - b.y0].any(axis=0), iterations=2)
    # verge cells: from each street edge cell walk outwards over the sidewalk to the first ground cell
    verge = {}                                            # (x, z) -> (facing towards the road, edge axis)
    for face, (dx, dz) in DIRS.items():
        out = (-dx, -dz)                                  # walk away from the road
        for zi, xi in np.argwhere(road):
            nz_, nx_ = zi + out[1], xi + out[0]
            if not (0 <= nz_ < Z and 0 <= nx_ < X) or road[nz_, nx_]:
                continue
            k = 1
            while k <= 3 and 0 <= zi + out[1] * k < Z and 0 <= xi + out[0] * k < X and side[zi + out[1] * k, xi + out[0] * k]:
                k += 1
            vz, vx = zi + out[1] * k, xi + out[0] * k
            if k == 1 or not (0 <= vz < Z and 0 <= vx < X):
                continue                                  # no sidewalk here: not a street edge we dress
            if ground[vz, vx]:
                verge[(int(vx) + b.x0, int(vz) + b.z0)] = (face, 'x' if dz else 'z')
    # runs of verge cells along each edge line
    lines = defaultdict(list)
    for (x, z), (face, axis) in verge.items():
        key = (face, z if axis == 'x' else x)
        lines[key].append(x if axis == 'x' else z)
    runs = []
    for (face, fixed), us in lines.items():
        us.sort()
        start = prev = us[0]
        for u in us[1:] + [None]:
            if u is not None and u == prev + 1:
                prev = u
                continue
            if prev - start + 1 >= 5:
                runs.append((face, fixed, start, prev))
            if u is not None:
                start = prev = u
    xz = lambda face, fixed, u: (u, fixed) if DIRS[face][1] else (fixed, u)

    def gtop(x, z):
        for y in range(84, 77, -1):
            if not b.inside(x, y, z):
                continue
            n = names[b.ids[y - b.y0, z - b.z0, x - b.x0]]
            if n not in ('minecraft:air', 'minecraft:cave_air', 'minecraft:light'):
                return y
        return None

    def free(cells):
        for (x, y, z) in cells:
            if not b.inside(x, y, z) or not air[y - b.y0, z - b.z0, x - b.x0] or (x, y, z) in b.entities:
                return 'not air'
            if (x, z) in occupied:
                return 'fixture-table column'
            why = ko.reason(x, y, z)
            if why:
                return why
        return None

    rows, skipped, table, report = [], [], [], Counter()
    taken_xz = set()
    new_poles = set()
    # 1) poles and lines on bare straight edges
    for face, fixed, u0, u1 in runs:
        n = u1 - u0 + 1
        mid = xz(face, fixed, (u0 + u1) // 2)
        if pole_dist[mid[1] - b.z0, mid[0] - b.x0] <= 14 or n < 12:
            continue
        a, c = u0 + 1, u1 - 1
        k = max(1, -(-(c - a) // SPACING))
        us = sorted({round(a + (c - a) * i / k) for i in range(k + 1)})
        stood = []
        for u in us:
            x, z = xz(face, fixed, u)
            g = gtop(x, z)
            if g is None or g > 82 or g < 79 or door_xz[z - b.z0, x - b.x0]:
                skipped.append([x, Y + 1, z, b.state(x, Y + 1, z), 'pole: no clear ground or next to a door'])
                continue
            col = {(x, y, z): f'{POLE}[facing={face},part=shaft]' for y in range(g + 1, TOP)}
            part = 'transformer' if zlib.crc32(f'{x},{z}'.encode()) % 6 == 0 else 'lamp'
            col[(x, TOP, z)] = f'{POLE}[facing={face},part={part}]'
            why = free(col)
            if why:
                skipped.append([x, g + 1, z, b.state(x, g + 1, z), 'pole: ' + why])
                continue
            for p, s in col.items():
                rows.append([*p, b.state(*p), s])
            stood.append(u)
            new_poles.add((x, z))
            taken_xz.add((x, z))
            report['poles'] += 1
        axis = 'x' if DIRS[face][1] else 'z'
        for ua, ub in zip(stood, stood[1:]):
            span = {}
            for u in range(ua + 1, ub):
                x, z = xz(face, fixed, u)
                span[(x, TOP, z)] = f'{LINE}[axis={axis}]'
            why = free(span)
            if why:
                report['line spans skipped'] += 1
                skipped.append([*next(iter(span)), 'minecraft:air', 'line span: ' + why])
                continue
            for p, s in span.items():
                rows.append([*p, b.state(*p), s])
            report['line spans'] += 1
            report['line cells'] += len(span)
    # 2) phones and vending machines near the ends of every edge run (new and old streets)
    near_pole = {(x + dx, z + dz) for x, z in new_poles for dx in (-1, 0, 1) for dz in (-1, 0, 1)}
    for (x, y, z), s in field.items():
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                near_pole.add((x + dx, z + dz))
    placed = []
    for face, fixed, u0, u1 in sorted(runs):
        for end, step in ((u0, 1), (u1, -1)):
            h = zlib.crc32(f'{face},{fixed},{end}'.encode()) % 10
            kind = 'vending_machine' if h < 3 else 'public_phone' if h < 5 else None
            if kind is None:
                continue
            for off in (2, 3, 4, 5, 6):
                u = end + step * off
                if not (u0 <= u <= u1):
                    break
                x, z = xz(face, fixed, u)
                if (x, z) in near_pole or (x, z) in taken_xz or door_xz[z - b.z0, x - b.x0]:
                    continue
                if any(abs(x - px) + abs(z - pz) < 12 for px, pz in placed):
                    break
                g = gtop(x, z)
                if g is None or g != Y:
                    continue
                cells = {(x, Y + 1, z): f'{FIX}[facing={face},kind={kind}]', (x, Y + 2, z): f'{PART}[offset=1]'}
                if kind == 'public_phone':
                    cells[(x, Y + 3, z)] = f'{PART}[offset=2]'
                else:
                    cells[(x, Y + 3, z)] = 'minecraft:light[level=10,waterlogged=false]'
                # the cell in front (sidewalk side) must stay open to stand in
                fx, fz = x + DIRS[face][0], z + DIRS[face][1]
                if not (air[Y + 1 - b.y0, fz - b.z0, fx - b.x0] or names[b.ids[Y + 1 - b.y0, fz - b.z0, fx - b.x0]].startswith('trafficcraft:concrete_slope')):
                    continue
                why = free(cells)
                if why:
                    skipped.append([x, Y + 1, z, b.state(x, Y + 1, z), kind + ': ' + why])
                    continue
                for p, s in cells.items():
                    row = [*p, b.state(*p), s]
                    if s.split('[')[0] == FIX:
                        row.append({'id': FIX, 'snbt': '{}'})
                    rows.append(row)
                placed.append((x, z))
                taken_xz.add((x, z))
                report[kind] += 1
                break
    refused = ko.guard_refusals([tuple(r[:3]) for r in rows])
    if refused:
        skipped += [[*r[:4], 'guard: ' + refused[tuple(r[:3])]] for r in rows if tuple(r[:3]) in refused]
        rows = [r for r in rows if tuple(r[:3]) not in refused]
    # fixture-table form of the same cells (the city rests lowered in this save: shown on the next raise)
    table = [[r[0], r[1], r[2], r[4], 'minecraft:air'] for r in rows]
    sp_cells = [[r[0], r[1], r[2]] for r in rows if not r[4].startswith('minecraft:light')]
    add = dict(note='append to battlefield_r21.json cells and street_pass_r64.json cells; the city rests lowered '
                    '(Hidden=1), so these appear on the next raise like the other street furniture',
               battlefield_cells=table, street_pass_cells=sp_cells,
               street_pass_blocks_add=sorted({FIX, PART} - set()), counts=dict(report))
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / 'street_table_additions.json').write_text(json.dumps(add), 'utf8')
    xs = [r[0] for r in rows if r[4].startswith(POLE)]
    zs = [r[2] for r in rows if r[4].startswith(POLE)]
    img = preview(b, rows, placed)
    summary = dict(elements=dict(report), edge_runs=len(runs), pole_area=[min(xs), min(zs), max(xs), max(zs)] if xs else None,
                   entity_rows=sum(len(r) > 5 for r in rows))
    s = write_outputs('street', rows, skipped, summary, img)
    print(json.dumps(s))


def preview(b, rows, placed):
    """Plan of the dressed area (new poles red, lines yellow, phones cyan, vending magenta over the dimmed map) and
    two street views after the rows in the southern district."""
    from PIL import Image, ImageDraw
    from ep1_details2_r66_common import render, stack
    import ep1_details_r66_render as R
    R.COLOURS.update({'utility_pole': (150, 150, 140), 'power_line': (30, 30, 30), 'period_fixture': (60, 160, 200),
                      'period_fixture_part': (60, 160, 200), 'asphalt': (60, 60, 64), 'concrete': (170, 170, 165)})
    pole = [r for r in rows if r[4].startswith(POLE)]
    xs = [r[0] for r in rows]
    zs = [r[2] for r in rows]
    X0, X1, Z0, Z1 = min(xs) - 6, max(xs) + 6, min(zs) - 6, max(zs) + 6
    sub = Box.__new__(Box)
    sub.x0, sub.y0, sub.z0 = X0, b.y0, Z0
    sub.ids = b.ids[:, Z0 - b.z0:Z1 - b.z0 + 1, X0 - b.x0:X1 - b.x0 + 1]
    sub.pal, sub.names, sub.entities = b.pal, b.names, b.entities
    top, _ = render(sub, [], 'y', -1, scale=2)
    dr = ImageDraw.Draw(top)
    for x, y, z, _, s, *rest in rows:
        c = (255, 60, 60) if s.startswith(POLE) else (255, 230, 0) if s.startswith(LINE) else \
            (0, 230, 255) if 'public_phone' in s else (255, 0, 255) if 'vending' in s else None
        if c:
            u, v = (x - X0) * 2, (z - Z0) * 2
            dr.rectangle([u, v, u + 1, v + 1], fill=c)
    dr.text((4, 4), f'plan x {X0}..{X1}, z {Z0}..{Z1}: new poles red, lines yellow, phones cyan, vending magenta',
            fill=(255, 255, 255))
    imgs = [top]
    # street views in the southern district: look north along x 20..60 from z 640, and look east
    sx0, sx1, sz0, sz1 = -115, 175, 590, 650
    if b.inside(sx0, 80, sz0) and b.inside(sx1, 80, sz1):
        s2 = Box.__new__(Box)
        s2.x0, s2.y0, s2.z0 = sx0, 79, 592
        s2.ids = b.ids[79 - b.y0:96 - b.y0, 592 - b.z0:608 - b.z0, sx0 - b.x0:sx1 - b.x0 + 1]
        s2.pal, s2.names, s2.entities = b.pal, b.names, b.entities
        v1, _ = render(s2, rows, 'z', -1, scale=4, title='southern district: street z 598-602 and its verges, seen from z 607 looking north')
        imgs.append(v1)
    return stack(imgs)


if __name__ == '__main__':
    main()
