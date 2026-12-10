"""R66 episode-1 detail (second list) 4: stencilled block codes on NERV HQ corridor walls (rows only).

Original design: a white caution panel flush in the corridor wall, a red stripe along its top row and the block code
below it in black 3 x 5 block letters, e.g. "B-26" (sector letter, floor digit, panel number) or "R-015" on B1.
The HQ floors are those of ep1_details_r66_numerals.py (B1 -555 ... 7F -458, floor block y).

Two forms, floor block y = f; width = code width + one white column each side; only corridors at least 8 high take
a panel (the 4-high corridors are left alone):
  flush   where every cell behind the panel is opaque: f+7 red stripe, f+2..f+6 the code, f+1 white margin, all in the
          wall plane.
  relief  where the wall is one block thick with a room behind (most HQ walls): the panel f+2..f+8 (f+8 red stripe) is
          white in the wall plane and the code's black cells stand one block proud in the corridor air at f+3..f+7,
          above head height, so the room behind sees only a plain white panel with a red top row, never a mirrored
          code (the way the first list's level numerals are built).
A panel may only replace plain wall blocks; every cell in front of it must be air over a corridor floor (seen from the
corridor, nothing standing on the face: no sign, light, door, block entity). Panels sit within 20 blocks
of a corridor junction or a door (6 preferred), up to six per floor, at least 25 apart; the floor in front is open
two cells deep and 8 high, so furniture never hides a code (HQ corridors proper are 4 high with a glass band
at f+3, too low for a 7-row panel; the panels land on the taller halls and lobbies off them). Protected, street-pass, other-batch and
guarded cells are refused.

usage: ep1_details2_r66_codes.py [WORLD]
"""
import json
import sys
from collections import Counter

import numpy as np

from ep1_details2_r66_common import WORLD, Box, KeepOut, write_outputs
from ep1_details_r66_numerals import opaque

FLOORS = [('B1', -555), ('1', -542), ('2', -528), ('3', -514), ('4', -500), ('5', -486), ('6', -472), ('7', -458)]
BOX = (-120, 180, -560, -440, 200, 460)
CENTRE = (30, 327)
WHITE, RED, BLACK = 'minecraft:white_concrete', 'minecraft:red_concrete', 'minecraft:black_concrete'
PLAIN = {'projectseele:nerv_wall_panel', 'projectseele:nerv_structural_panel', 'projectseele:nerv_wall_datum',
         'minecraft:light_gray_concrete', 'minecraft:gray_concrete', 'minecraft:white_concrete', 'minecraft:smooth_stone',
         'minecraft:stone', 'minecraft:polished_deepslate', 'minecraft:smooth_quartz', 'minecraft:quartz_block',
         'projectseele:nerv_pyramid_panel'}
FONT = {
    'A': ['.#.', '#.#', '###', '#.#', '#.#'], 'B': ['##.', '#.#', '##.', '#.#', '##.'],
    'C': ['.##', '#..', '#..', '#..', '.##'], 'E': ['###', '#..', '##.', '#..', '###'],
    'R': ['##.', '#.#', '##.', '#.#', '#.#'], '-': ['.', '.', '#', '.', '.'],
    '0': ['###', '#.#', '#.#', '#.#', '###'], '1': ['.#.', '##.', '.#.', '.#.', '###'],
    '2': ['##.', '..#', '.#.', '#..', '###'], '3': ['##.', '..#', '.#.', '..#', '##.'],
    '4': ['#.#', '#.#', '###', '..#', '..#'], '5': ['###', '#..', '##.', '..#', '##.'],
    '6': ['.##', '#..', '###', '#.#', '###'], '7': ['###', '..#', '.#.', '.#.', '.#.'],
    '8': ['###', '#.#', '###', '#.#', '###'], '9': ['###', '#.#', '###', '..#', '##.'],
}
DEPTH = (1, 2)                                  # open floor in front of a panel, cells deep
SECTOR = {'N': 'A', 'E': 'E', 'S': 'B', 'W': 'R'}


def glyph_columns(code):
    """Columns of the code, left to right, each a list of 5 booleans from the top row down; one blank between glyphs."""
    cols = []
    for i, ch in enumerate(code):
        g = FONT[ch]
        if i:
            cols.append([False] * 5)
        for c in range(len(g[0])):
            cols.append([g[r][c] == '#' for r in range(5)])
    return cols


def code_for(floor, x, z, n):
    dx, dz = x - CENTRE[0], z - CENTRE[1]
    sec = ('E' if dx > 0 else 'W') if abs(dx) >= abs(dz) else ('S' if dz > 0 else 'N')
    if floor == 'B1':
        return f'{SECTOR[sec]}-01{n}'
    return f'{SECTOR[sec]}-{floor}{n}'


def runs(mask, axis):
    m = np.moveaxis(mask, axis, -1)
    out = np.zeros(m.shape, int)
    for idx in np.ndindex(m.shape[:-1]):
        row = m[idx]
        n, i = len(row), 0
        while i < n:
            if row[i]:
                j = i
                while j < n and row[j]:
                    j += 1
                out[idx][i:j] = j - i
                i = j
            else:
                i += 1
    return np.moveaxis(out, -1, axis)


def main():
    world = sys.argv[1] if len(sys.argv) > 1 else WORLD
    b = Box(world, *BOX[:2], *BOX[2:4], *BOX[4:])
    air = b.air()
    opq = np.array([opaque(p) for p in b.pal])[b.ids]
    plain = np.isin(b.names, list(PLAIN))[b.ids]
    doorish = np.array([('door' in p.split('[')[0]) or ('lift_door' in p) for p in b.pal])[b.ids]
    ents = set(b.entities)
    ko = KeepOut(world)
    rows, skipped, panels = [], [], []
    for floor, yf in FLOORS:
        Y = lambda y: y - b.y0
        walk = air[Y(yf + 1)] & air[Y(yf + 2)] & ~air[Y(yf)]
        rx, rz = runs(walk, 1), runs(walk, 0)
        corr_x = walk & (rz >= 2) & (rz <= 6) & (rx >= 10)          # corridor running along x
        corr_z = walk & (rx >= 2) & (rx <= 6) & (rz >= 10)
        corr = corr_x | corr_z
        tall = np.all(air[Y(yf + 1):Y(yf + 9)], axis=0)           # 8 clear rows above the floor
        from scipy import ndimage
        jx = ndimage.binary_dilation(corr_x, iterations=3)
        jz = ndimage.binary_dilation(corr_z, iterations=3)
        # hubs: where an x corridor meets a z corridor, and the floor in front of any door
        hubs = (jx & jz & corr) | (ndimage.binary_dilation(doorish[Y(yf + 1)], iterations=1) & walk)
        hub_pts = np.argwhere(hubs)
        cands = []
        H, Wd = walk.shape
        for nx, nz in ((1, 0), (-1, 0), (0, 1), (0, -1)):         # normal from the wall into the corridor
            # wall cell w with front cell f = w + normal on a tall corridor floor
            for zi in range(1, H - 1):
                for xi in range(1, Wd - 1):
                    fz, fx = zi + nz, xi + nx
                    bz, bx = zi - nz, xi - nx
                    if not (0 <= fz < H and 0 <= fx < Wd and 0 <= bz < H and 0 <= bx < Wd):
                        continue
                    # corridor, hall or lobby floor, DEPTH cells deep and 8 high in front, so nothing hides the code
                    if not all(0 <= zi + nz * k < H and 0 <= xi + nx * k < Wd and walk[zi + nz * k, xi + nx * k]
                               and tall[zi + nz * k, xi + nx * k] for k in DEPTH):
                        continue
                    if all(plain[Y(y), zi, xi] for y in range(yf + 2, yf + 9)):
                        flush = all(plain[Y(yf + 1), zi, xi] and opq[Y(y), bz, bx] for y in range(yf + 1, yf + 8))
                        cands.append((nx, nz, xi, zi, flush))
        flushes = {(nx, nz, xi, zi) for nx, nz, xi, zi, f in cands if f}
        cset = {(nx, nz, xi, zi) for nx, nz, xi, zi, f in cands}
        # windows: runs of good wall columns along the wall line (direction t perpendicular to the normal)
        for nx, nz, xi, zi in cset:
            tx, tz = (0, 1) if nx else (1, 0)
            if (nx, nz, xi - tx, zi - tz) in cset:
                continue                                          # not the start of a run
            run = []
            k = 0
            while (nx, nz, xi + tx * k, zi + tz * k) in cset:
                run.append((xi + tx * k, zi + tz * k, (nx, nz, xi + tx * k, zi + tz * k) in flushes))
                k += 1
            panels.append((floor, yf, nx, nz, run, hub_pts))
    # choose panels
    chosen = []
    for floor, yf in FLOORS:
        options = []
        for fl, y0f, nx, nz, run, hub_pts in [p for p in panels if p[0] == floor]:
            for start in range(len(run)):
                # the code width depends on its letter, which depends on the place: try each start, width 20 max
                for width in (19, 15):
                    if start + width > len(run):
                        continue
                    seg = run[start:start + width]
                    cx, cz, _ = seg[width // 2]
                    if len(hub_pts):
                        d = float(np.min(np.hypot(hub_pts[:, 1] - cx, hub_pts[:, 0] - cz)))
                    else:
                        d = 99.0
                    if d > 20:
                        continue
                    options.append((d, fl, y0f, nx, nz, seg))
                    break
        options.sort(key=lambda o: (o[0] > 6, not all(c[2] for c in o[5]), o[0]))   # near a hub, then flush first
        picked = []
        for d, fl, y0f, nx, nz, seg in options:
            cx, cz, _ = seg[len(seg) // 2]
            if any(np.hypot(cx - px, cz - pz) < 25 for px, pz, *_ in picked):
                continue
            picked.append((cx, cz, d, fl, y0f, nx, nz, seg))
            if len(picked) >= 6:
                break
        chosen += picked
    per_floor = Counter()
    placed = []
    for cx, cz, d, floor, yf, nx, nz, seg in chosen:
        per_floor[floor] += 1
        code = code_for(floor, cx + b.x0, cz + b.z0, per_floor[floor])
        cols = glyph_columns(code)
        width = len(cols) + 2
        # seen from the corridor (facing -normal), left to right: right-hand rule on the viewer's facing
        cells = [(x + b.x0, z + b.z0, f) for x, z, f in seg]
        fx, fz = -nx, -nz                                         # the viewer's facing (towards the wall)
        rx_, rz_ = -fz, fx                                        # the viewer's right
        cells.sort(key=lambda c: c[0] * rx_ + c[1] * rz_)
        mid = len(cells) // 2
        lo = mid - width // 2
        if lo < 0 or lo + width > len(cells):
            per_floor[floor] -= 1
            continue
        span = cells[lo:lo + width]
        flush = all(f for _, _, f in span)
        base = yf + 1 if flush else yf + 2                        # bottom row of the panel
        panel_rows, bad = [], None
        for i, (x, z, _) in enumerate(span):
            for y in range(base, base + 7):
                s = b.state(x, y, z)
                if (x, y, z) in ents or (x + nx, y, z + nz) in ents:
                    bad = 'block entity'
                    break
                why = ko.reason(x, y, z) or (None if flush else ko.reason(x + nx, y, z + nz))
                if why:
                    bad = why
                    break
                ink = 0 < i < width - 1 and base + 1 <= y <= base + 5 and cols[i - 1][(base + 5) - y]
                if y == base + 6:
                    after = RED
                elif ink and flush:
                    after = BLACK
                else:
                    after = WHITE
                if s != after:
                    panel_rows.append([x, y, z, s, after])
                if ink and not flush:
                    front = b.state(x + nx, y, z + nz)
                    panel_rows.append([x + nx, y, z + nz, front, BLACK])
            if bad:
                break
        if bad:
            skipped.append([span[0][0], yf + 1, span[0][1], b.state(span[0][0], yf + 1, span[0][1]), bad])
            per_floor[floor] -= 1
            continue
        rows += panel_rows
        placed.append(dict(floor=floor, code=code, floor_y=yf, form='flush' if flush else 'relief',
                           wall=[span[0][0], base, span[0][1], span[-1][0], base + 6, span[-1][1]],
                           faces={(1, 0): '+x', (-1, 0): '-x', (0, 1): '+z', (0, -1): '-z'}[(nx, nz)],
                           to_junction_or_door=round(d, 1), rows=len(panel_rows)))
    refused = ko.guard_refusals([tuple(r[:3]) for r in rows])
    if refused:
        skipped += [[*r[:4], 'guard: ' + refused[tuple(r[:3])]] for r in rows if tuple(r[:3]) in refused]
        rows = [r for r in rows if tuple(r[:3]) not in refused]
    img = preview(b, rows, placed)
    summary = dict(panels=len(placed), per_floor=dict(Counter(p['floor'] for p in placed)), placed=placed)
    s = write_outputs('codes', rows, skipped, summary, img)
    print(json.dumps({k: v for k, v in s.items() if k != 'placed'}))


def preview(b, rows, placed, scale=6):
    """Each panel as seen from the corridor (one tile per panel, 3 blocks of wall either side), plus a plan per floor
    with the panels marked."""
    from PIL import Image, ImageDraw
    from ep1_details_r66_render import colour
    planned = {tuple(r[:3]): r[4] for r in rows}
    tiles = []
    for p in placed:
        x0, y0, z0, x1, y1, z1 = p['wall']
        fx = {'+x': -1, '-x': 1}.get(p['faces'], 0)
        fz = {'+z': -1, '-z': 1}.get(p['faces'], 0)
        nx, nz = -fx, -fz
        along = [(x, z) for x in range(min(x0, x1) - 3 * (x0 != x1), max(x0, x1) + 1 + 3 * (x0 != x1))
                 for z in range(min(z0, z1) - 3 * (z0 != z1), max(z0, z1) + 1 + 3 * (z0 != z1))]
        rx, rz = -fz, fx
        along.sort(key=lambda c: c[0] * rx + c[1] * rz)
        ys = list(range(y1 + 2, y0 - 2, -1))
        im = Image.new('RGB', (len(along) * scale, len(ys) * scale + 14), (0, 0, 0))
        dr = ImageDraw.Draw(im)
        for i, (x, z) in enumerate(along):
            for j, y in enumerate(ys):
                c = (0, 0, 0)
                for k in range(0, 4):                      # first block from the corridor side towards the wall
                    q = (x + nx * (3 - k), y, z + nz * (3 - k))
                    st = planned.get(q) or (b.state(*q) if b.inside(*q) else 'minecraft:air')
                    if st.split('[')[0] in ('minecraft:air', 'minecraft:cave_air', 'minecraft:void_air', 'minecraft:light'):
                        continue
                    c = colour(st) if q in planned else tuple(int(v * 0.5) for v in colour(st))
                    break
                dr.rectangle([i * scale, 14 + j * scale, i * scale + scale - 1, 14 + j * scale + scale - 1], fill=c)
        dr.text((2, 1), f"{p['floor']}F {p['code']} {p['form']} faces {p['faces']} at {x0},{z0}", fill=(255, 255, 255))
        tiles.append(im)
    w = 4 * max(t.width for t in tiles) + 30 if tiles else 200
    rows_n = (len(tiles) + 3) // 4
    th = max((t.height for t in tiles), default=40)
    sheet = Image.new('RGB', (w, rows_n * (th + 6) + 4), (20, 20, 20))
    tw = max((t.width for t in tiles), default=40)
    for k, t in enumerate(tiles):
        sheet.paste(t, ((k % 4) * (tw + 8), (k // 4) * (th + 6)))
    return sheet


if __name__ == '__main__':
    main()
