"""R66 episode-1 detail 1: thin lit lines along the four slanted edges of the NERV HQ pyramid (rows only).

The pyramid (centre x 30, z 327) is a stepped square pyramid of nerv_pyramid_panel: half width h(y) shrinks by two
blocks every three levels, from the GeoFront ground (y -467, h 56) to the apex sea lantern at (30, -387, 327); it
continues below ground to y -559 (h 120) around the HQ's buried floors. Each edge line is the ring corner cell of every
visible level, turned into sea_lantern. Kept as they are: the corners that are already sea lantern (the existing
horizontal light bands at y -457, -439, -407, -405), the one-way glass window band (y -422..-408, block entities),
anything carrying a block entity, protected cells and cells refused by the writer's guards.

usage: ep1_details_r66_pyramid.py WORLD OUT_DIR [--wide]   (--wide: corner plus its two face neighbours per level)
"""
import argparse
import json
from collections import Counter
from pathlib import Path

from ep1_details_r66_common import AIRISH, Box, guard_hits, guards, protected
from ep1_details_r66_render import sheet, view

CX, CZ, APEX = 30, 327, -387
LIGHT = 'minecraft:sea_lantern'
SHELL = {'projectseele:nerv_pyramid_panel', 'projectseele:one_way_glass', 'minecraft:sea_lantern'}


def half_widths(b):
    """h(y) per level and corner: the first pyramid shell cell met walking in along the corner's diagonal. The axis
    rows are no use near the top, where the painted logo plate notches one face."""
    hs = {}
    for y in range(-480, APEX):
        reach = int((APEX - y) * 2 / 3) + 3          # the slope: never pick up the ground light ring at distance 59
        for sx in (-1, 1):
            for sz in (-1, 1):
                for d in range(reach, -1, -1):
                    if b.state(CX + sx * d, y, CZ + sz * d).split('[')[0] in SHELL:
                        hs[y, sx, sz] = d
                        break
    return hs


def ground(b, sx, sz):
    """Top solid of the open ground on the corner's diagonal, 62 blocks out (grass, paving or pond surface)."""
    x, z = CX + sx * 62, CZ + sz * 62
    for y in range(-440, -490, -1):
        if b.state(x, y, z).split('[')[0] not in AIRISH:
            return y
    return -467


def plan(world, wide=False):
    b = Box(world, CX - 75, CX + 75, -480, -380, CZ - 75, CZ + 75)
    prot, _ = protected(world)
    hs = half_widths(b)
    rows, skipped, lines = [], [], {}
    why = Counter()
    for sx in (-1, 1):
        for sz in (-1, 1):
            g = ground(b, sx, sz)
            name = ('N' if sz < 0 else 'S') + ('W' if sx < 0 else 'E')
            n0 = len(rows)
            levels = []
            for y in range(g, APEX):
                if (y, sx, sz) not in hs:
                    continue
                h = hs[y, sx, sz]
                cells = [(CX + sx * h, y, CZ + sz * h)]
                if wide and h > 1:
                    cells += [(CX + sx * (h - 1), y, CZ + sz * h), (CX + sx * h, y, CZ + sz * (h - 1))]
                for x, yy, z in cells:
                    s = b.state(x, yy, z)
                    out = [b.state(x + sx, yy, z), b.state(x, yy, z + sz), b.state(x, yy + 1, z)]
                    if not any(o.split('[')[0] in AIRISH for o in out):
                        why['not exposed'] += 1
                        skipped.append([x, yy, z, s, 'not exposed'])
                        continue
                    if (x, yy, z) in b.entities:
                        why['block entity'] += 1
                        skipped.append([x, yy, z, s, 'block entity ' + b.entities[(x, yy, z)]])
                        continue
                    if (x, yy, z) in prot:
                        why['protected'] += 1
                        skipped.append([x, yy, z, s, 'protected'])
                        continue
                    if s == LIGHT:
                        why['already sea lantern'] += 1
                        continue
                    if s.split('[')[0] != 'projectseele:nerv_pyramid_panel':
                        why['not pyramid panel'] += 1
                        skipped.append([x, yy, z, s, 'not pyramid panel'])
                        continue
                    rows.append([x, yy, z, s, LIGHT])
                    levels.append(yy)
            lines[name] = dict(ground=g, rows=len(rows) - n0, lowest=min(levels) if levels else None,
                               highest=max(levels) if levels else None,
                               base_corner=[CX + sx * hs[g, sx, sz], g, CZ + sz * hs[g, sx, sz]] if (g, sx, sz) in hs else None)
    city, lift, launch = guards(world)
    pos = [tuple(r[:3]) for r in rows]
    refused = set()
    for label, gd in (('city lift', city), ('personnel lift', lift), ('launch', launch)):
        hit = guard_hits(gd, pos)
        for p in hit:
            skipped.append([*p, b.state(*p), 'guard: ' + label])
        refused |= hit
    rows = [r for r in rows if tuple(r[:3]) not in refused]
    return b, rows, skipped, lines, why, hs


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('world')
    ap.add_argument('out')
    ap.add_argument('--wide', action='store_true')
    a = ap.parse_args()
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    tag = 'pyramid_wide' if a.wide else 'pyramid'
    b, rows, skipped, lines, why, hs = plan(a.world, a.wide)
    (out / f'{tag}_rows.json').write_text(json.dumps(rows), 'utf8')
    (out / f'{tag}_skipped.json').write_text(json.dumps(skipped, indent=0), 'utf8')
    imgs = []
    for axis, sign, label in (('y', -1, 'plan (north up)'), ('z', -1, 'south elevation'), ('x', 1, 'west elevation')):
        img, n = view(b, axis, sign, rows, scale=4, title=f'{tag}: {label}')
        imgs.append(img)
    sheet(imgs, out / f'{tag}_preview.png')
    summary = dict(rows=len(rows), lines=lines, skipped=len(skipped), why=dict(why),
                   skipped_reasons=dict(Counter(s[4].split(' ')[0] if not s[4].startswith('guard') else s[4] for s in skipped)),
                   h_ground=hs.get((-467, -1, -1)), apex=[CX, APEX, CZ])
    (out / f'{tag}_summary.json').write_text(json.dumps(summary, indent=1), 'utf8')
    print(json.dumps(summary))


if __name__ == '__main__':
    main()
