"""R66 episode 1 (storyboard 21:36): DANGER / ELEVATOR street markings at Tokyo-3's three surface launch exits.

Seen from above, each exit's road hatch gets a red-and-black diagonal-striped frame with a red lamp at each corner,
"DANGER" on its far (north) side and "ELEVATOR" on the near side towards the boulevard, both read from the boulevard
(z -4..8, where the Units step out). Original block lettering (4 x 5 pixel letters), nothing from the series' artwork.

What the ground allows (survey of the formal world, batch 775+): the hatches (31 x 31 openings, barrier rim 33 x 33 at
y 80) lie in a lawn 42 blocks apart; around each rim an air gap shows the shaft top (3 rows north, 1 row south) and the
road plates slide sideways into slots that reach 20.3 blocks from the centre (blocks bx-20..bx+20, z -51..-21), so
between two exits only one column (x 9, x 51) is free. The frame therefore runs at bx +/- 21 (shared columns between
neighbours), a 3-row band north of the gap (z -58..-56) and the 1-row rim south of it (z -18). DANGER sits on a black
plate just outside the north band (z -65..-59); the south lawn is taken by kiosks, so ELEVATOR sits on a black plate
between their fronts and the boulevard (z -8..-2, across the half-slab gutter at z -5, kept a half slab).

Only the street layer y 80 changes, lawn or paving to a marking block of the same shape; never a cell with anything on
top, a block entity, a street-pass / battlefield / fixture cell, another batch's cell, a guarded lift cell, an opening,
a plate slot, or a machinery-owned cell or its neighbour (write_deep_cells.street_paint_refusal). Reads a stopped
copy of the world; writes rows for write_deep_cells.py --allow-launch-street-paint, previews and a summary.

usage: launch_marking_r66_plan.py [WORLD] [OUT_DIR]
"""
import json
import sys
from collections import Counter
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
sys.path.insert(0, str(HERE))

WORLD = 'F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025'
OUT = Path('D:/eva-r66-test/launch_marking')
Y = 80

RED, BLACK, WHITE = 'minecraft:red_concrete', 'minecraft:black_concrete', 'minecraft:white_concrete'
BLACK_SLAB = 'projectseele:road_asphalt_slab[type=bottom,waterlogged=false]'
WHITE_SLAB = 'projectseele:road_marking_slab[type=bottom,waterlogged=false]'
LAMP = 'projectseele:nerv_warning_beacon[lit=true]'

SIDE = 21                    # frame columns at bx +/- 21: the first columns clear of the plate slots
NORTH_BAND = (-58, -56)      # 3 rows north of the shaft-top gap (z -55..-53)
SOUTH_ROW = -18              # the rim between the south gap (z -19) and the kiosk groove (z -17)
DANGER_PLATE = (-65, -59, 15)    # z from, z to, half width (letters z -64..-60)
ELEVATOR_PLATE = (-8, -2, 20)    # letters z -7..-3

FONT = {
    'D': ['XXX.', 'X..X', 'X..X', 'X..X', 'XXX.'],
    'A': ['.XX.', 'X..X', 'XXXX', 'X..X', 'X..X'],
    'N': ['X..X', 'XX.X', 'X.XX', 'X..X', 'X..X'],
    'G': ['.XXX', 'X...', 'X.XX', 'X..X', '.XXX'],
    'E': ['XXXX', 'X...', 'XXX.', 'X...', 'XXXX'],
    'R': ['XXX.', 'X..X', 'XXX.', 'X.X.', 'X..X'],
    'L': ['X...', 'X...', 'X...', 'X...', 'XXXX'],
    'V': ['X..X', 'X..X', 'X..X', '.XX.', '.XX.'],
    'T': ['XXXX', '.XX.', '.XX.', '.XX.', '.XX.'],
    'O': ['.XX.', 'X..X', 'X..X', 'X..X', '.XX.'],
}


def text_cells(word, cx, z_top):
    """(x, z) of the letter pixels, the word centred on block column cx, top row at z_top (north), read from the south."""
    width = sum(len(FONT[c][0]) for c in word) + len(word) - 1
    x = cx - (width - 1) // 2
    cells = set()
    for c in word:
        glyph = FONT[c]
        for r, line in enumerate(glyph):
            for k, ch in enumerate(line):
                if ch == 'X':
                    cells.add((x + k, z_top + r))
        x += len(glyph[0]) + 1
    return cells, width


def stripe(x, z):
    return RED if (x + z) % 4 < 2 else BLACK


def design(hatches):
    """(x, z) -> (wanted full-block state, wanted slab state, part, exit index). Later parts never overwrite earlier ones."""
    plan = {}
    columns = sorted({int(np.floor(hx)) for hx, _, _ in hatches})
    xs = [bx + s * SIDE for bx in columns for s in (-1, 1)]
    x0, x1 = min(xs), max(xs)

    def put(x, z, full, slab, part, i):
        plan.setdefault((x, z), (full, slab, part, i))

    for i, bx in enumerate(columns):
        for x in (bx - SIDE, bx + SIDE):
            for z in (NORTH_BAND[0], SOUTH_ROW):
                put(x, z, LAMP, None, 'lamp', i)
    for i, bx in enumerate(columns):
        for x in range(bx - SIDE, bx + SIDE + 1):
            for z in range(NORTH_BAND[0], NORTH_BAND[1] + 1):
                put(x, z, stripe(x, z), None, 'frame', i)
            put(x, SOUTH_ROW, stripe(x, SOUTH_ROW), None, 'frame', i)
        for x in (bx - SIDE, bx + SIDE):
            for z in range(NORTH_BAND[1] + 1, SOUTH_ROW):
                put(x, z, stripe(x, z), None, 'frame', i)
    widths = {}
    for i, bx in enumerate(columns):
        for word, (za, zb, half) in (('DANGER', DANGER_PLATE), ('ELEVATOR', ELEVATOR_PLATE)):
            letters, widths[word] = text_cells(word, bx, za + 1)
            for x in range(bx - half, bx + half + 1):
                for z in range(za, zb + 1):
                    if (x, z) in letters:
                        put(x, z, WHITE, WHITE_SLAB, word.lower(), i)
                    else:
                        put(x, z, BLACK, BLACK_SLAB, word.lower() + '_plate', i)
    return plan, columns, widths, (x0, x1)


def main():
    world = sys.argv[1] if len(sys.argv) > 1 else WORLD
    out = Path(sys.argv[2]) if len(sys.argv) > 2 else OUT
    out.mkdir(parents=True, exist_ok=True)
    from write_deep_cells import STREET_PAINT_FROM, street_hatches, street_paint_refusal
    from ep1_details_r66_common import Box, AIRISH
    from ep1_details2_r66_common import KeepOut
    hatches = sorted(street_hatches(world))
    plan, columns, widths, (fx0, fx1) = design(hatches)
    xs = [p[0] for p in plan]; zs = [p[1] for p in plan]
    box = Box(world, min(xs) - 4, max(xs) + 4, Y - 2, Y + 4, min(zs) - 4, max(zs) + 4)
    ko = KeepOut(world)
    mechanical = {tuple(b[:3]) for name, b in ko.launch.boxes if name == 'mechanical-cell'}
    rows, skipped = [], []
    for (x, z), (full, slab, part, i) in sorted(plan.items()):
        before = box.state(x, Y, z)
        above = box.state(x, Y + 1, z)
        base = before.split('[')[0]
        after = slab if base.endswith('_slab') else full
        reason = None
        if base in AIRISH:
            reason = 'no street surface (air)'
        elif base not in STREET_PAINT_FROM:
            reason = f'not lawn or paving ({base})'
        elif after is None:
            reason = 'slab cell where only a full block fits (lamp)'
        elif above.split('[')[0] not in AIRISH:
            reason = f'covered ({above.split("[")[0]})'
        elif (x, Y, z) in box.entities:
            reason = 'block entity'
        elif ko.reason(x, Y, z):
            reason = ko.reason(x, Y, z)
        elif (x, Y, z) in ko.field or any((x, y, z) in ko.field or (x, y, z) in ko.street for y in range(Y + 1, Y + 4)):
            reason = 'fixture-table / street-pass column'
        if reason is None:
            refused = ko.guard_refusals([(x, Y, z)])
            if refused and refused[(x, Y, z)] != 'launch space':
                reason = refused[(x, Y, z)]
            elif refused:
                why = street_paint_refusal([(x, Y, z, before, after)], {(x, Y, z)}, mechanical, hatches)
                if why:
                    reason = why
        if reason:
            skipped.append([x, Y, z, part, i, reason])
        elif after != before:
            rows.append([x, Y, z, before, after])
    (out / 'marking_rows.json').write_text(json.dumps(rows), 'utf8')
    (out / 'marking_skipped.json').write_text(json.dumps(skipped), 'utf8')
    by_exit = Counter(); by_part = Counter()
    lookup = {(x, z): v for (x, z), v in plan.items()}
    for x, _, z, *_ in rows:
        full, slab, part, i = lookup[x, z]
        by_exit[i] += 1
        by_part[part] += 1
    inside = ko.launch.inside([tuple(r[:3]) for r in rows])
    summary = dict(
        rows=len(rows), skipped=len(skipped), skipped_by_reason=dict(Counter(s[-1] for s in skipped)),
        by_part=dict(by_part), by_block=dict(Counter(r[4] for r in rows)), from_block=dict(Counter(r[3].split('[')[0] for r in rows)),
        by_exit={('unit02', 'unit01', 'unit00')[i]: n for i, n in sorted(by_exit.items())},
        inside_launch_space=len(inside), outside_launch_space=len(rows) - len(inside),
        hatches=[dict(centre_x=h[0], centre_z=h[1], half_z=h[2]) for h in hatches],
        layout=dict(frame_x=[fx0, fx1], frame_columns=sorted({bx + s * SIDE for bx in columns for s in (-1, 1)}),
                    north_band_z=NORTH_BAND, south_row_z=SOUTH_ROW, danger_plate=DANGER_PLATE, elevator_plate=ELEVATOR_PLATE,
                    text_width=widths, letter='4 x 5, 1 column apart', y=Y),
        writer='write_deep_cells.py --allow-launch-street-paint')
    (out / 'marking_summary.json').write_text(json.dumps(summary, indent=1), 'utf8')
    previews(box, rows, columns, hatches, out)
    print(json.dumps(summary, indent=1))


COLOURS = {'red_concrete': (160, 32, 30), 'black_concrete': (18, 18, 22), 'white_concrete': (225, 228, 230),
           'nerv_warning_beacon': (255, 70, 40), 'road_asphalt_slab': (18, 18, 22), 'road_marking_slab': (225, 228, 230),
           'grass_block': (78, 120, 52), 'smooth_stone': (150, 150, 150), 'smooth_stone_slab': (128, 128, 128),
           'nerv_structural_panel': (110, 112, 96), 'nerv_machine_panel': (95, 98, 105), 'umbilical_pylon': (230, 120, 20)}


def previews(box, rows, columns, hatches, out, scale=8):
    """Top-down view per exit after the rows: first visible block from y 84 down; the plates drawn closed over the opening,
    the plate slots outlined in cyan, unchanged blocks dimmed."""
    from PIL import Image, ImageDraw
    from ep1_details_r66_render import colour
    from write_deep_cells import STREET_PLATE_REACH
    planned = {(x, z): after for x, _, z, _, after in rows}
    for i, (bx, (hx, hz, half)) in enumerate(zip(columns, hatches)):
        x0, x1, z0, z1 = bx - 25, bx + 25, -69, 1
        w, h = x1 - x0 + 1, z1 - z0 + 1
        img = np.zeros((h, w, 3), np.float32)
        for z in range(z0, z1 + 1):
            for x in range(x0, x1 + 1):
                if (x, z) in planned:
                    name = planned[x, z].split('[')[0].split(':')[1]
                    img[z - z0, x - x0] = COLOURS.get(name, colour(planned[x, z]))
                    continue
                c = (8, 8, 12)
                for y in range(Y + 4, Y - 3, -1):
                    if not box.inside(x, y, z):
                        continue
                    s = box.state(x, y, z)
                    n = s.split('[')[0].split(':')[1]
                    if n in ('air', 'cave_air', 'barrier', 'light'):
                        continue
                    c = tuple(v * (0.55 if y == Y else 0.75 if y > Y else 0.35) for v in COLOURS.get(n, colour(s)))
                    break
                if abs(x + .5 - hx) < 15.5 and abs(z + .5 - hz) < half:
                    c = (52, 54, 58) if abs(x + .5 - hx) > .6 else (150, 30, 28)     # closed road plates, red seam
                img[z - z0, x - x0] = c
        im = Image.fromarray(img.clip(0, 255).astype(np.uint8)).resize((w * scale, h * scale), Image.NEAREST)
        d = ImageDraw.Draw(im)
        for s in (-1, 1):
            a, b = sorted((hx + s * 15.5, hx + s * STREET_PLATE_REACH))
            d.rectangle([(a - x0) * scale, (hz - half - z0) * scale, (b - x0) * scale, (hz + half - z0) * scale], outline=(0, 230, 255), width=2)
        d.rectangle([(hx - 15.5 - x0) * scale, (hz - half - z0) * scale, (hx + 15.5 - x0) * scale, (hz + half - z0) * scale], outline=(255, 255, 0), width=1)
        for x in range(x0 - x0 % 10 + 10, x1 + 1, 10):
            d.text(((x - x0) * scale + 2, 2), str(x), fill=(255, 255, 0))
        for z in range(z0 - z0 % 10 + 10, z1 + 1, 10):
            d.text((2, (z - z0) * scale + 2), str(z), fill=(255, 255, 0))
        name = ('unit02', 'unit01', 'unit00')[i]
        d.text((4, h * scale - 14), f'{name} exit x {hx} z {hz}: north up, boulevard at the bottom; cyan = plate slots, yellow = opening', fill=(255, 255, 255))
        im.save(out / f'preview_{name}.png')


if __name__ == '__main__':
    main()
