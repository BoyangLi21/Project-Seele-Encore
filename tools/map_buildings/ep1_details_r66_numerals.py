"""R66 episode-1 detail 3: giant level numerals at the NERV HQ stair-escalator tower landings (rows only).

The HQ's floors inside the buried pyramid lie 14 apart: B1 -555, 1F -542, 2F -528, 3F -514, 4F -500, 5F -486,
6F -472, 7F -458 (floor block y; names from the HQ signs and tools/sign_rules.py FLOORS). Floor-to-floor circulation
is the switchback stair-escalator tower at x 62..74, z 349..369 (andesite steps between escalator balustrades): the
south-bound flight (x 68-70) arrives at each floor landing facing the tower's south wall (z 369). Each landing gets a
white_concrete panel (9 x 8) flush in that wall above the corridor ceiling soffit (rows y+6..y+13) and a red_concrete
digit (5 x 7) set in relief in the air cells right in front of the panel. The walls are one block thick, and the space
behind them can be seen into (through the corridor glass), so a flush digit would read mirrored from behind; in relief
the back only shows a plain white panel. The relief sits 4+ blocks above the landing floor, clear of every walker.

Every panel cell must be a plain wall block with air in front (visible from the tower) and no block entity; protected
cells and the writer's guards are checked. A landing whose window fails is reported, not forced.

usage: ep1_details_r66_numerals.py WORLD OUT_DIR
"""
import argparse
import json
from collections import Counter
from pathlib import Path

import numpy as np

from ep1_details_r66_common import AIRISH, Box, guard_hits, guards, protected

WHITE, RED = 'minecraft:white_concrete', 'minecraft:red_concrete'
FONT = {
    '1': ['..#..', '.##..', '..#..', '..#..', '..#..', '..#..', '.###.'],
    '2': ['.###.', '#...#', '....#', '...#.', '..#..', '.#...', '#####'],
    '3': ['####.', '....#', '....#', '.###.', '....#', '....#', '####.'],
    '4': ['...#.', '..##.', '.#.#.', '#..#.', '#####', '...#.', '...#.'],
    '5': ['#####', '#....', '####.', '....#', '....#', '#...#', '.###.'],
    '6': ['.###.', '#....', '#....', '####.', '#...#', '#...#', '.###.'],
    '7': ['#####', '....#', '...#.', '..#..', '.#...', '.#...', '.#...'],
    '8': ['.###.', '#...#', '#...#', '.###.', '#...#', '#...#', '.###.'],
    '9': ['.###.', '#...#', '#...#', '.####', '....#', '....#', '.###.'],
    '0': ['.###.', '#...#', '#..##', '#.#.#', '##..#', '#...#', '.###.'],
}
FLOORS = [('1', -542), ('2', -528), ('3', -514), ('4', -500), ('5', -486), ('6', -472), ('7', -458)]
WALL_Z, FRONT_Z, BACK_Z = 369, 368, 370          # south wall of the tower, its tower side, its plenum side
PANEL_X = (72, 64)                               # left edge seen from inside (east, larger x) to right edge
PLAIN = {'projectseele:nerv_wall_panel', 'projectseele:nerv_structural_panel', 'minecraft:gray_concrete',
         'minecraft:light_gray_concrete', 'minecraft:white_concrete', 'minecraft:smooth_stone',
         'projectseele:nerv_wall_datum', 'minecraft:stone', 'minecraft:polished_deepslate'}
OPAQUE_HINTS = ('concrete', '_panel', 'stone', 'deepslate', 'quartz', 'terracotta', 'planks', 'bricks', 'dirt',
                'wall_datum', 'froglight', 'sea_lantern', 'wool', 'grass_block', 'gravel', 'andesite', 'diorite',
                'granite', 'tuff', 'basalt', 'blackstone', 'lodestone', 'iron_block', 'strip_light', 'machine_edge')


def opaque(name):
    base = name.split('[')[0].split(':')[-1]
    if any(k in base for k in ('stairs', 'slab', 'wall_sign', 'button', 'trapdoor', 'door', 'fence', 'bars'))             or base.endswith('_wall') or base.endswith('pane'):
        return False
    return any(k in base for k in OPAQUE_HINTS)


def reachable(b, seeds):
    """Open cells (air or anything see-through) connected to the seed cells: what a player can stand in or see."""
    from scipy import ndimage
    see = np.array([not opaque(p) for p in b.pal])[b.ids]
    lab, _ = ndimage.label(see)
    keep = {int(lab[y - b.y0, z - b.z0, x - b.x0]) for x, y, z in seeds} - {0}
    return np.isin(lab, list(keep))


def window(b, label, yf, base=6, left=72, wall_z=WALL_Z):
    """Rows for one landing: white panel 9 wide x 8 tall flush in the wall plane z = wall_z (seen from z < wall_z),
    digit rows yf+base..yf+base+6 in panel columns 2..6 placed as red blocks in the air one block in front, top row is
    a white margin where visible. Returns (rows, problems)."""
    glyph = FONT[label]
    y_lo = yf + base
    front_z = wall_z - 1
    xs = list(range(left, left - 9, -1))                    # left to right as seen from inside (looking south)
    rows, problems = [], []
    for col, x in enumerate(xs):
        for y in range(y_lo, y_lo + 8):
            s = b.state(x, y, wall_z)
            front = b.state(x, y, front_z)
            margin = y == y_lo + 7
            bad = None
            if s.split('[')[0] not in PLAIN:
                bad = 'not plain wall'
            elif (x, y, wall_z) in b.entities:
                bad = 'block entity ' + b.entities[(x, y, wall_z)]
            elif front.split('[')[0] not in AIRISH:
                bad = 'hidden behind ' + front.split('[')[0]
            elif (x, y, front_z) in b.entities:
                bad = 'block entity in front'
            if bad:
                if not margin:
                    problems.append([x, y, wall_z, s, bad])
                continue
            if s != WHITE:
                rows.append([x, y, wall_z, s, WHITE])
            gr, gc = (y_lo + 6) - y, col - 2
            if 0 <= gr < 7 and 0 <= gc < 5 and glyph[gr][gc] == '#':
                rows.append([x, y, front_z, front, RED])
    return rows, problems


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('world')
    ap.add_argument('out')
    a = ap.parse_args()
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    b = Box(a.world, 40, 110, -560, -430, 330, 400)
    prot, _ = protected(a.world)
    # seeds: the tower landing of every floor and the travelator corridor south of the tower
    seeds = [(66, yf + 1, 366) for _, yf in FLOORS] + [(60, yf + 2, 372) for _, yf in FLOORS[1:]]
    seeds = [s for s in seeds if b.state(*s).split('[')[0] in AIRISH]
    seen = reachable(b, seeds)
    rows, skipped, per_floor = [], [], {}
    for label, yf in FLOORS:
        tried = []
        for wall_z in (369, 368, 367, 366, 365):
            for base in (6, 5, 4, 3):
                for left in (72, 71, 70):
                    r, problems = window(b, label, yf, base, left, wall_z)
                    tried.append((len(problems), wall_z, base, left, r, problems))
                    if not problems:
                        break
                if not problems:
                    break
            if not problems:
                break
        _, wall_z, base, left, r, problems = min(tried, key=lambda t: t[0])
        if problems:
            per_floor[label + 'F'] = dict(floor_y=yf, status='no clean window', problems=len(problems),
                                         sample=problems[:3])
            skipped += [p for p in problems if not p[4].startswith('hidden') and not p[4].startswith('not plain')]
            continue
        hit = [p for p in r if tuple(p[:3]) in prot]
        if hit:
            per_floor[label + 'F'] = dict(floor_y=yf, status='protected cells', cells=len(hit))
            skipped += [[*p[:4], 'protected'] for p in hit]
            continue
        back_seen = sum(1 for x, y, z, *_ in r if z == wall_z and seen[y - b.y0, wall_z + 1 - b.z0, x - b.x0])
        rows += r
        per_floor[label + 'F'] = dict(floor_y=yf, status='ok', rows=len(r), wall_z=wall_z,
                                     panel=[left - 8, yf + base, wall_z, left, yf + base + 7, wall_z],
                                     relief_red=sum(q[4] == RED for q in r), back_open_cells=back_seen)
    city, lift, launch = guards(a.world)
    pos = [tuple(r[:3]) for r in rows]
    refused = {}
    for lab, gd in (('city lift', city), ('personnel lift', lift), ('launch', launch)):
        for p in guard_hits(gd, pos):
            refused[p] = lab
    rows = [r for r in rows if tuple(r[:3]) not in refused]
    skipped += [[*p, b.state(*p), 'guard: ' + lab] for p, lab in refused.items()]
    (out / 'numerals_rows.json').write_text(json.dumps(rows), 'utf8')
    (out / 'numerals_skipped.json').write_text(json.dumps(skipped), 'utf8')
    preview(b, rows, out / 'numerals_preview.png')
    summary = dict(rows=len(rows), by_block=dict(Counter(r[4] for r in rows)), from_block=dict(Counter(r[3].split('[')[0] for r in rows)),
                   floors=per_floor, skipped=len(skipped), refused=len(refused))
    (out / 'numerals_summary.json').write_text(json.dumps(summary, indent=1), 'utf8')
    print(json.dumps(summary))


def preview(b, rows, path, scale=8):
    """The tower's south end seen from inside (looking south from z 364, first block met) and from behind (looking
    north from z 371, mirrored as a viewer there sees it); new cells drawn in their colour and outlined."""
    from PIL import Image, ImageDraw
    from ep1_details_r66_render import colour
    planned = {(r[0], r[1], r[2]): r[4] for r in rows}
    xs = list(range(76, 59, -1))
    ys = list(range(-440, -546, -1))
    img = Image.new('RGB', (len(xs) * scale * 2 + 20, len(ys) * scale + 16), (0, 0, 0))
    dr = ImageDraw.Draw(img)
    for panel, (zs, cols, title) in enumerate(((range(364, 373), xs, 'from inside the tower, looking south'),
                                               (range(371, 363, -1), list(reversed(xs)), 'from behind (plenum), looking north'))):
        ox = panel * (len(xs) * scale + 20)
        for i, x in enumerate(cols):
            for j, y in enumerate(ys):
                c, mark = (0, 0, 0), False
                for z in zs:
                    st = planned.get((x, y, z)) or b.state(x, y, z)
                    if st.split('[')[0] in AIRISH:
                        continue
                    mark = (x, y, z) in planned
                    c = colour(st) if mark else tuple(int(q * 0.5) for q in colour(st))
                    break
                box = [ox + i * scale, 16 + j * scale, ox + i * scale + scale - 1, 16 + j * scale + scale - 1]
                dr.rectangle(box, fill=c)
        # one magenta frame around each landing's new cells
        for _, yf in FLOORS:
            cells = [(x, y) for (x, y, z) in planned if yf < y < yf + 14]
            if not cells:
                continue
            ix = [cols.index(x) for x, _ in cells]
            jy = [ys.index(y) for _, y in cells]
            dr.rectangle([ox + min(ix) * scale - 2, 16 + min(jy) * scale - 2, ox + (max(ix) + 1) * scale + 1,
                          16 + (max(jy) + 1) * scale + 1], outline=(255, 0, 255))
        dr.text((ox + 2, 2), title, fill=(255, 255, 255))
    img.save(path)


if __name__ == '__main__':
    main()
