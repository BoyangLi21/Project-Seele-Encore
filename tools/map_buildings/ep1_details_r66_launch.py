"""R66 episode-1 detail 2: yellow/black hazard belts and lamp rows in the upper EVA launch shafts (rows only).

Covers the vertical upper stretch of the three exit2 legs (unit0 x 72, unit1 x 30, unit2 x -12; shaft 33 x 33 around
z -36, from the incline's top at y about -350 up to the Tokyo-3 street hatch at y 80). Each belt is six wall rows of
2-wide diagonal bands (yellow_concrete / black_concrete, slanting the same way seen from inside on all four walls),
framed above and below by a row of lit nerv_strip_light on every other wall cell. Belts sit just below every hatch
layer (the shaft mouth seen from below), just above every retained hatch, and once midway between hatches.

Only solid cells on the shaft's own wall faces change (the 4-neighbours of the shaft air in each level), and only
plain wall blocks (black_concrete, nerv_shaft_panel, bare stone): never strip lights, machine edges, basalt guide posts,
ladders or the cell a ladder hangs on, guide rail anchors, mechanical cells (hatch/door layers), anything within 3
blocks of a hatch seal, the hatch housings, block entities or protected cells. No air is filled and nothing is cut.

usage: ep1_details_r66_launch.py WORLD OUT_DIR [--legs unit0/exit2/upright_continuous ...]
"""
import argparse
import json
from collections import Counter, deque
from pathlib import Path

import numpy as np

from ep1_details_r66_common import Box, guard_hits, guards, protected
from ep1_details_r66_render import sheet, view

YELLOW, BLACK = 'minecraft:yellow_concrete', 'minecraft:black_concrete'
LAMP = 'projectseele:nerv_strip_light[lit=true]'
PLAIN = {'minecraft:black_concrete', 'projectseele:nerv_shaft_panel', 'minecraft:stone', 'minecraft:deepslate',
         'minecraft:andesite', 'minecraft:tuff', 'minecraft:cobbled_deepslate', 'minecraft:dirt', 'minecraft:gravel'}
AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air', 'minecraft:light'}
HALF = 17                     # the shaft is 33 x 33 (centre +-16); its wall faces sit at +-17
BELT, GUARD = 6, 3


def vertical_stretch(curve):
    """(centre x, centre z, y from, y to) of the top vertical stretch of a leg."""
    from plan_launch_tunnel_skin import centre_samples
    s, pos, d, u, v, vertical = centre_samples(curve)
    end = len(s) - 1
    while end > 0 and not vertical[end]:
        end -= 1
    start = end
    while start > 0 and vertical[start - 1] and abs(pos[start - 1][2] - pos[end][2]) < 0.6:
        start -= 1
    return pos[end][0], pos[end][2], int(round(pos[start][1])), int(round(pos[end][1]))


def shaft_cells(b, cx, cz, y):
    """Air of the shaft in level y (flood fill from the centre inside the 35 x 35 frame), as a set of (x, z)."""
    x0, z0 = int(np.floor(cx)), int(np.floor(cz))
    start = None
    for dx in range(0, 6):
        if b.state(x0 + dx, y, z0) in AIR:
            start = (x0 + dx, z0)
            break
    if start is None:
        return set()
    seen, q = set(), deque([start])
    while q:
        x, z = q.popleft()
        if (x, z) in seen or abs(x - cx) > HALF or abs(z - cz) > HALF:
            continue
        if b.state(x, y, z).split('[')[0] not in AIR:
            continue
        seen.add((x, z))
        q.extend(((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)))
    return seen


def planes(cx, cz):
    """The four wall planes as (side, cells in the order seen from inside, left to right): W, N, E, S."""
    wx, ex = int(np.floor(cx)) - HALF, int(np.floor(cx)) + HALF
    nz, sz = int(np.floor(cz - HALF)), int(np.floor(cz + HALF))
    zs = range(nz + 1, sz)
    xs = range(wx + 1, ex)
    return [('W', [(wx, z) for z in reversed(zs)]), ('N', [(x, nz) for x in xs]),
            ('E', [(ex, z) for z in zs]), ('S', [(x, sz) for x in reversed(xs)])]


def enclosed(b, cx, cz, y, share=0.7):
    for side, cells in planes(cx, cz):
        solid = sum(b.state(x, y, z).split('[')[0] not in AIR for x, z in cells)
        if solid < share * len(cells):
            return False
    return True


def unrolled(b, cx, cz, rows, ylo, yhi, title, scale=2):
    """The four wall planes side by side as seen from inside, new blocks drawn bright and outlined, the rest dimmed."""
    from PIL import Image, ImageDraw
    from ep1_details_r66_render import colour
    planned = {(r[0], r[1], r[2]): r[4] for r in rows}
    ps = planes(cx, cz)
    width = sum(len(c) for _, c in ps) + 3 * (len(ps) - 1)
    img = Image.new('RGB', (width * scale, (yhi - ylo + 1) * scale + 14), (0, 0, 0))
    dr = ImageDraw.Draw(img)
    u0 = 0
    for side, cells in ps:
        for u, (x, z) in enumerate(cells):
            for y in range(ylo, yhi + 1):
                v = (yhi - y) * scale + 14
                if (x, y, z) in planned:
                    c = colour(planned[(x, y, z)])
                else:
                    st = b.state(x, y, z)
                    c = (0, 0, 0) if st.split('[')[0] in AIR else tuple(int(q * 0.5) for q in colour(st))
                dr.rectangle([(u0 + u) * scale, v, (u0 + u) * scale + scale - 1, v + scale - 1], fill=c)
        dr.text((u0 * scale + 2, 1), side, fill=(255, 255, 255))
        u0 += len(cells) + 3
    dr.text((30, 1), title, fill=(255, 255, 255))
    return img


def plan_lane(world, name, curve, anchors, mech, prot):
    cx, cz, ylo, yhi = vertical_stretch(curve)
    b = Box(world, int(cx) - HALF - 3, int(cx) + HALF + 3, ylo - 2, yhi + 2, int(cz) - HALF - 3, int(cz) + HALF + 3)
    ids = b.ids
    barrier_ids = [i for i, n in enumerate(b.names) if n == 'minecraft:barrier']
    frame = np.s_[:, int(cz) - HALF - b.z0:int(cz) + HALF + 1 - b.z0, int(cx) - HALF - b.x0:int(cx) + HALF + 1 - b.x0]
    per_level = np.isin(ids[frame], barrier_ids).sum(axis=(1, 2))
    hatches = [int(y + b.y0) for y in np.nonzero(per_level > 300)[0]]
    from scipy import ndimage
    near_seal = ndimage.binary_dilation(np.isin(ids, barrier_ids), iterations=GUARD)
    # the shaft walls end where the incline chamber opens below; take the lowest level still enclosed
    levels = {}
    for y in range(yhi, ylo - 1, -1):
        cells = shaft_cells(b, cx, cz, y)
        if not cells or not enclosed(b, cx, cz, y):
            if y < min(hatches) - 6:
                break                               # open to the chamber below the lowest hatch and its housing
            continue
        levels[y] = cells
    bottom = min(levels)
    # belt windows: below every hatch (housing is 5..3 under the seal, slot up to 6 above it), above retained hatches,
    # and one midway in every stretch between hatches
    windows = []
    hs = sorted(hatches)
    for h in hs:
        windows.append(('below hatch %d' % h, h - 13))
        if h != hs[-1]:
            windows.append(('above hatch %d' % h, h + 9))
    for lo, hi in zip(hs, hs[1:]):
        a, c = lo + 9 + BELT + 1, hi - 13 - 1
        windows.append(('mid %d..%d' % (lo, hi), (a + c - BELT) // 2))
    windows = [(label, y0) for label, y0 in windows if y0 >= bottom and y0 + BELT <= yhi]
    rows, skipped, why = {}, [], Counter()
    ps = dict(planes(cx, cz))
    wall_x, wall_z = {ps['W'][0][0], ps['E'][0][0]}, {ps['N'][0][1], ps['S'][0][1]}
    for label, y0 in windows:
        for y in range(y0 - 1, y0 + BELT + 1):
            cells = levels.get(y)
            if not cells:
                why['level not enclosed'] += 1
                continue
            lamp_row = y in (y0 - 1, y0 + BELT)
            for x, z in cells:
                for nx, nz, side in ((x - 1, z, 'W'), (x + 1, z, 'E'), (x, z - 1, 'N'), (x, z + 1, 'S')):
                    if (nx, nz) in cells:
                        continue
                    # only the four wall planes: the face of the frame, not posts or lights standing in the shaft
                    if side in 'WE' and nx not in wall_x:
                        continue
                    if side in 'NS' and nz not in wall_z:
                        continue
                    p = (nx, y, nz)
                    if p in rows:
                        continue
                    s = b.state(*p)
                    base = s.split('[')[0]
                    reason = None
                    if p in b.entities:
                        reason = 'block entity ' + b.entities[p]
                    elif p in prot:
                        reason = 'protected'
                    elif p in anchors:
                        reason = 'rail anchor'
                    elif p in mech:
                        reason = 'mechanical cell'
                    elif near_seal[y - b.y0, nz - b.z0, nx - b.x0]:
                        reason = 'within 3 of hatch seal'
                    elif base not in PLAIN:
                        reason = 'not plain wall (' + base.split(':')[1] + ')'
                    elif any(b.state(nx + a, y, nz + c).startswith('minecraft:ladder') for a, c in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                        reason = 'ladder support'
                    if reason:
                        why[reason.split(' (')[0]] += 1
                        if not reason.startswith('not plain'):
                            skipped.append([*p, s, reason])
                        continue
                    # position along the wall, increasing to the viewer's right when seen from inside the shaft
                    u = {'N': nx, 'S': -nx, 'W': -nz, 'E': nz}[side]
                    if lamp_row:
                        if u % 2:
                            continue
                        new = LAMP
                    else:
                        new = YELLOW if ((u + y) // 2) % 2 == 0 else BLACK
                    if new == s:
                        continue
                    rows[p] = [*p, s, new]
    info = dict(centre=[round(cx, 1), round(cz, 1)], walls_from=bottom, top=yhi, hatches=hs,
                belts=[[label, y0, y0 + BELT - 1] for label, y0 in windows], rows=len(rows))
    return b, list(rows.values()), skipped, why, info


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('world')
    ap.add_argument('out')
    ap.add_argument('--legs', nargs='+', default=['unit0/exit2/upright_continuous', 'unit1/exit2/upright_continuous',
                                                   'unit2/exit2/upright_continuous'])
    a = ap.parse_args()
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    directory = json.loads((Path(a.world) / 'ROOT_RUNTIME_DIRECTORY.json').read_text('utf8'))
    legs = {lg['id']: lg for lg in directory['legs']}
    from plan_launch_tunnel_skin import anchors as rail_anchors
    anchors = rail_anchors(a.world)
    city, lift, launch = guards(a.world)
    mech = {tuple(bx[:3]) for nm, bx in launch.boxes if nm == 'mechanical-cell'}
    prot, _ = protected(a.world)
    rows, skipped, why, infos, imgs = [], [], Counter(), {}, []
    for name in a.legs:
        b, r, sk, w, info = plan_lane(a.world, name, legs[name]['centre_curve'], anchors, mech, prot)
        rows += r
        skipped += sk
        why += w
        infos[name] = info
        cx, cz = info['centre']
        imgs.append(unrolled(b, cx, cz, r, info['walls_from'], info['top'], name.split('/')[0] + ' exit2 walls W N E S'))
        print(name, json.dumps(info), flush=True)
    pos = [tuple(r[:3]) for r in rows]
    refused = {}
    for label, gd in (('city lift', city), ('personnel lift', lift)):
        for p in guard_hits(gd, pos):
            refused[p] = label
    rows = [r for r in rows if tuple(r[:3]) not in refused]
    skipped += [[*p, '', 'guard: ' + lab] for p, lab in refused.items()]
    inside = launch.inside([tuple(r[:3]) for r in rows])
    seen = Counter(tuple(r[:3]) for r in rows)
    (out / 'launch_rows.json').write_text(json.dumps(rows), 'utf8')
    (out / 'launch_skipped.json').write_text(json.dumps(skipped), 'utf8')
    from PIL import Image
    w = sum(i.width for i in imgs) + 8 * (len(imgs) - 1)
    full = Image.new('RGB', (w, max(i.height for i in imgs)), (0, 0, 0))
    x = 0
    for i in imgs:
        full.paste(i, (x, 0))
        x += i.width + 8
    full.save(out / 'launch_preview.png')
    summary = dict(rows=len(rows), by_block=dict(Counter(r[4] for r in rows)), from_block=dict(Counter(r[3] for r in rows)),
                   inside_launch_space=len(inside), need_yellow_allowed=sum(r[4] == YELLOW for r in rows),
                   duplicates=sum(1 for v in seen.values() if v > 1), skipped=len(skipped), why=dict(why),
                   skipped_reasons=dict(Counter(s[4] for s in skipped)), legs=infos)
    (out / 'launch_summary.json').write_text(json.dumps(summary, indent=1), 'utf8')
    print(json.dumps({k: v for k, v in summary.items() if k != 'legs'}))


if __name__ == '__main__':
    main()
