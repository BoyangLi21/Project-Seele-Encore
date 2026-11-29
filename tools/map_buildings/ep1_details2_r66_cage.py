"""R66 episode-1 detail (second list) 3: dark red-purple light in the EVA cage hall (rows only, light fixtures only).

The three bays (Unit-00 x 72.5, Unit-01 x 30.5, Unit-02 x -11.5; feet y -1062, z 328.5, ROOT_RUNTIME_DIRECTORY 'nodes')
share one hall. Its light comes from sea lanterns in the walls, NERV ceiling fixtures, NERV strip lights and a few
invisible light blocks. Only fixtures that face the hall air are touched, and only by fixture swaps:

  sea lantern            -> crying obsidian (purple, light 10), every third one pearlescent froglight (pink-purple, 15)
  ceiling fixture lit    -> every third one the red NERV alert fixture (same shape, lit), the rest switched off
  strip light lit        -> three in four switched off (lit=false); the fourth stays as a dim white work light
  light block level 15   -> level 7

Never touched: any cell the logistics machinery owns or checks (every position in ROOT_MECHANICAL_OWNER.json and its
bridge-state and LCL tables, plus the cells next to them), the LCL itself, coolant levels, walls, the alert beacons
(TvMissionAlertR30 flashes only the five command-room alert fixtures listed in mission_alert_r30.json, so the new red
fixtures stay steady), block entities, protected cells. Inside a launch space the writer allows only the repaint rule
(wall block -> wall block of the paintable set, strip lights included), so there only the strip-light switch-off can
pass; every other swap there is reported, not forced.

usage: ep1_details2_r66_cage.py [WORLD]
"""
import gzip
import zlib
import json
import sys
from collections import Counter
from pathlib import Path

import numpy as np
from scipy import ndimage

from ep1_details2_r66_common import WORLD, Box, KeepOut, write_outputs
from ep1_details_r66_numerals import opaque

BOX = (-70, 130, -1075, -955, 260, 410)
HALL = (-45, 105, -1062, -972, 290, 356)          # flood limit: the hall and its galleries, not the rooms behind
SEEDS = [(72, -1040, 328), (30, -1040, 328), (-12, -1040, 328)]
LIGHTS = {'minecraft:sea_lantern', 'projectseele:nerv_ceiling_light', 'projectseele:nerv_strip_light', 'minecraft:light'}
PAINTABLE = None


def owner_cells(world):
    """Every block position the mechanical owner names, directly or through its tables."""
    root = Path(world)
    cells = set()

    def walk(v):
        if isinstance(v, dict):
            p = v.get('position')
            if isinstance(p, list) and len(p) == 3 and all(isinstance(a, int) for a in p):
                cells.add(tuple(p))
            for k, w in v.items():
                if k == 'cells_file' and isinstance(w, str):
                    f = root / w
                    if f.exists():
                        walk(json.loads(gzip.decompress(f.read_bytes()) if f.suffix == '.gz' else f.read_bytes()))
                else:
                    walk(w)
        elif isinstance(v, list):
            for w in v:
                walk(w)
    walk(json.loads((root / 'ROOT_MECHANICAL_OWNER.json').read_text('utf8')))
    return cells


def main():
    world = sys.argv[1] if len(sys.argv) > 1 else WORLD
    from plan_launch_tunnel_skin import PAINTABLE as P
    paintable = P | {'projectseele:nerv_strip_light', 'projectseele:nerv_machine_edge'}
    b = Box(world, *BOX[:2], *BOX[2:4], *BOX[4:])
    names = b.names
    lit = np.isin(names, list(LIGHTS))[b.ids]
    see = np.array([not opaque(p) for p in b.pal])[b.ids] & ~lit
    lim = np.zeros_like(see)
    x0, x1, y0, y1, z0, z1 = HALL
    lim[y0 - b.y0:y1 - b.y0 + 1, z0 - b.z0:z1 - b.z0 + 1, x0 - b.x0:x1 - b.x0 + 1] = True
    lab, _ = ndimage.label(see & lim)
    keep = {int(lab[y - b.y0, z - b.z0, x - b.x0]) for x, y, z in SEEDS} - {0}
    hall = np.isin(lab, list(keep))
    adj = np.zeros_like(hall)
    for ax in range(3):
        for s in (1, -1):
            adj |= np.roll(hall, s, axis=ax)
    cand = [tuple(int(v) for v in (a[2] + b.x0, a[0] + b.y0, a[1] + b.z0)) for a in np.argwhere(adj & lit & ~hall)]
    owned = owner_cells(world)
    near_owned = {(x + dx, y + dy, z + dz) for x, y, z in owned for dx in (-1, 0, 1) for dy in (-1, 0, 1) for dz in (-1, 0, 1)}
    ko = KeepOut(world, mtr=False)
    inside = ko.launch.inside(cand)
    rows, skipped, optional = [], [], []
    count = Counter()
    for x, y, z in sorted(cand, key=lambda p: (p[1], p[2], p[0])):
        s = b.state(x, y, z)
        n = s.split('[')[0]
        why = None
        if (x, y, z) in b.entities:
            why = 'block entity'
        elif (x, y, z) in owned:
            why = 'machinery-owned cell'
        elif (x, y, z) in near_owned:
            why = 'next to a machinery-owned cell'
        else:
            why = ko.reason(x, y, z)
        if why:
            skipped.append([x, y, z, s, why])
            continue
        k = count[n]
        count[n] += 1
        pick = zlib.crc32(f'{x},{y},{z}'.encode()) % 12   # scattered but fixed; fixtures sit on a regular grid
        if n == 'minecraft:sea_lantern':
            after = 'minecraft:pearlescent_froglight[axis=y]' if pick % 3 == 0 else 'minecraft:crying_obsidian'
        elif n == 'projectseele:nerv_ceiling_light':
            hang = 'true' if 'hanging=true' in s else 'false'
            if 'lit=false' in s:
                continue
            after = (f'projectseele:nerv_alert_light[hanging={hang},lit=true]' if pick % 3 == 0
                     else f'projectseele:nerv_ceiling_light[hanging={hang},lit=false]')
        elif n == 'projectseele:nerv_strip_light':
            if 'lit=false' in s or pick % 4 == 0:
                continue
            after = 'projectseele:nerv_strip_light[lit=false]'
        else:                                           # invisible light block
            if 'level=15' not in s:
                continue
            after = s.replace('level=15', 'level=7')
        if (x, y, z) in inside and not (n in paintable and after.split('[')[0] in paintable):
            skipped.append([x, y, z, s, 'launch space: only the strip-light repaint may pass'])
            optional.append([x, y, z, s, after])
            continue
        rows.append([x, y, z, s, after])
    refused = ko.guard_refusals([tuple(r[:3]) for r in rows])
    hard = {p: lab for p, lab in refused.items() if lab != 'launch space'}
    rows2 = [r for r in rows if tuple(r[:3]) not in hard]
    skipped += [[*r[:4], 'guard: ' + hard[tuple(r[:3])]] for r in rows if tuple(r[:3]) in hard]
    rows = rows2
    img = preview(b, rows)
    summary = dict(hall_light_fixtures=len(cand), fixtures_by_block=dict(Counter(b.state(*p).split('[')[0] for p in cand)),
                   in_launch_space=len([r for r in rows if tuple(r[:3]) in inside]),
                   needs_allow_launch_repaint=any(tuple(r[:3]) in inside for r in rows),
                   by_level=dict(sorted(Counter(r[1] for r in rows).items())))
    s = write_outputs('cage', rows, skipped, summary, img)
    print(json.dumps(s))
    # The swaps a launch space refuses today, kept apart: they pass only if the writer's repaint rule is widened to
    # fixture -> fixture (sea lantern -> froglight/crying obsidian, ceiling fixture -> alert fixture or switched off).
    o = write_outputs('cage_launch_optional', optional, [], dict(note='needs a widened --allow-launch-repaint rule'),
                      preview(b, optional))
    print(json.dumps(o))


def preview(b, rows):
    """Three views of the hall: from the gallery side looking +z, a horizontal cut at the catwalk (y -1015) and one
    under the ceiling (y -982). Planned fixtures drawn in their new colour and ringed; everything else dimmed."""
    from PIL import Image, ImageDraw
    from ep1_details_r66_render import colour, view
    col = {'pearlescent_froglight': (230, 150, 220), 'crying_obsidian': (110, 30, 170), 'nerv_alert_light': (220, 30, 30),
           'nerv_ceiling_light': (60, 60, 60), 'nerv_strip_light': (70, 70, 80), 'light': (70, 70, 70)}
    import ep1_details_r66_render as R
    R.COLOURS.update(col)
    planned = {tuple(r[:3]): r[4] for r in rows}
    imgs = []
    # side view: first visible block looking +z from z 296 (inside the hall), cells planned outlined
    sub = Box.__new__(Box)
    sub.x0, sub.y0, sub.z0 = b.x0, b.y0, b.z0
    sub.ids, sub.pal, sub.names, sub.entities = b.ids, b.pal, b.names, b.entities
    for title, axis, sign, crop in (('hall looking north (+z, from the gate side)', 'z', 1, None),
                                    ('hall looking south (-z)', 'z', -1, None)):
        zlo = 296 - b.z0 if sign > 0 else 0
        zhi = b.ids.shape[1] if sign > 0 else 352 - b.z0
        cut = Box.__new__(Box)
        cut.x0, cut.y0, cut.z0 = b.x0, b.y0, b.z0 + zlo
        cut.ids = b.ids[:, zlo:zhi, :]
        cut.pal, cut.names, cut.entities = b.pal, b.names, b.entities
        im, n = view(cut, axis, sign, [r for r in rows if zlo + b.z0 <= r[2] < zhi + b.z0], scale=4)
        ImageDraw.Draw(im).text((4, 4), f'{title}: {n} planned fixtures visible (ringed)', fill=(255, 255, 255))
        imgs.append(im)
    for y in (-1015, -982):
        a = b.ids[y - b.y0]
        H, W = a.shape
        im = Image.new('RGB', (W * 4, H * 4), (0, 0, 0))
        dr = ImageDraw.Draw(im)
        for v in range(H):
            for u in range(W):
                p = (u + b.x0, y, v + b.z0)
                st = planned.get(p) or b.pal[a[v, u]]
                if st.split('[')[0] in ('minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'):
                    continue
                c = colour(st) if p in planned else tuple(int(q * 0.45) for q in colour(st))
                dr.rectangle([u * 4, v * 4, u * 4 + 3, v * 4 + 3], fill=c, outline=(255, 0, 255) if p in planned else None)
        dr.text((4, 4), f'horizontal cut y {y} (x right, z down)', fill=(255, 255, 255))
        imgs.append(im)
    w = max(i.width for i in imgs)
    sheet = Image.new('RGB', (w, sum(i.height for i in imgs) + 6 * len(imgs)), (0, 0, 0))
    yy = 0
    for i in imgs:
        sheet.paste(i, (0, yy))
        yy += i.height + 6
    return sheet


if __name__ == '__main__':
    main()
