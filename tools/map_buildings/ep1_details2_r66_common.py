"""Shared read-only helpers for the second R66 episode-1 detail lists (street details, coastal ruins, cage lighting,
HQ block codes). Builds on ep1_details_r66_common (Box, protected cells, the writer's guards).

Nothing here writes a world. keep_out() collects every cell or column a row may never use besides block entities:
battlefield and street-pass cells, the car train corridor (cartrain_r66_geom, any height), MTR rail columns near the
rail height, and the cells of earlier unwritten or just-written row files (first episode-1 batch, car train, pyramid
escalators), so two batches never claim the same cell.
"""
import glob
import json
import math
from pathlib import Path

import numpy as np

from ep1_details_r66_common import AIRISH, Box, chunks_in, guard_hits, guards, protected  # noqa: F401

WORLD = 'F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025'
OUT = Path('D:/eva-r66-test/ep1_details2')
OTHER_ROWS = ['D:/eva-r66-test/ep1_details/*_rows.json', 'D:/eva-r66-test/pyramid_escalator_rows.json',
              'D:/eva-r66-test/cartrain_rows*/*.json']


def street_pass(world):
    flat = json.loads((Path(world) / 'street_pass_r64.json').read_text('utf8'))['cells']
    return {(flat[i], flat[i + 1], flat[i + 2]) for i in range(0, len(flat), 3)}


def battlefield(world):
    """(x, y, z) -> state shown while the city stands (the cells are air in a save whose city rests lowered)."""
    t = json.loads((Path(world) / 'battlefield_r21.json').read_text('utf8'))
    return {(c[0], c[1], c[2]): c[3] for c in t['cells']}


def other_batch_cells():
    cells = set()
    for pattern in OTHER_ROWS:
        for f in glob.glob(pattern):
            try:
                rows = json.loads(Path(f).read_text('utf8'))
            except Exception:
                continue
            if isinstance(rows, list):
                for r in rows:
                    if isinstance(r, list) and len(r) >= 5 and all(isinstance(v, int) for v in r[:3]):
                        cells.add(tuple(r[:3]))
    return cells


def cartrain_column(x, z, margin=3.0):
    """True when the column lies in the car train route corridor (any height): envelope half width 7 + margin."""
    import cartrain_r66_build  # noqa: F401  (sets the route geometry the way the build used it)
    import cartrain_r66_geom as G
    s, b = G.sb(x, z)
    return -margin <= s <= G.S_END + margin and abs(b) < G.ENV_HALF + margin


def mtr_columns(world, band=3):
    """(x, z) -> list of rail y for every MTR rail sampled per block, widened by band."""
    from rails import path
    from stations import unpack
    cols = {}
    for f in glob.glob(str(Path(world) / 'mtr/projectseele/geofront/rails/*/*')):
        d = unpack(open(f, 'rb').read())[0]
        for x, z, y in path(d):
            for dx in range(-band, band + 1):
                for dz in range(-band, band + 1):
                    cols.setdefault((int(math.floor(x)) + dx, int(math.floor(z)) + dz), []).append(y)
    return cols


def near_rail(cols, x, y, z, below=3, above=9):
    return any(ry - below <= y <= ry + above for ry in cols.get((x, z), ()))


class KeepOut:
    """Every reason a cell may not be used, besides block entities (read per Box)."""
    def __init__(self, world=WORLD, mtr=True):
        self.world = world
        self.prot, self.shelters = protected(world)
        self.street = street_pass(world)
        self.field = battlefield(world)
        self.other = other_batch_cells()
        self.mtr = mtr_columns(world) if mtr else {}
        self.city, self.lift, self.launch = guards(world)

    def reason(self, x, y, z):
        p = (x, y, z)
        if p in self.street:
            return 'street-pass cell'
        if p in self.prot:
            return 'battlefield/protected cell'
        if p in self.other:
            return 'in another batch'
        if self.mtr and near_rail(self.mtr, x, y, z):
            return 'MTR rail'
        if cartrain_column(x, z):
            return 'car train corridor'
        return None

    def guard_refusals(self, positions):
        refused = {}
        for lab, gd in (('city lift', self.city), ('personnel lift', self.lift), ('launch space', self.launch)):
            for p in guard_hits(gd, positions):
                refused.setdefault(tuple(p), lab)
        return refused


def write_outputs(name, rows, skipped, summary, preview_img=None):
    from collections import Counter
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / f'{name}_rows.json').write_text(json.dumps(rows), 'utf8')
    (OUT / f'{name}_skipped.json').write_text(json.dumps(skipped), 'utf8')
    summary = dict(rows=len(rows), by_block=dict(Counter(r[4] for r in rows).most_common()),
                   from_block=dict(Counter(r[3].split('[')[0] for r in rows).most_common()),
                   skipped=len(skipped), skipped_by_reason=dict(Counter(s[-1] for s in skipped).most_common()), **summary)
    (OUT / f'{name}_summary.json').write_text(json.dumps(summary, indent=1, ensure_ascii=False), 'utf8')
    if preview_img is not None:
        preview_img.save(OUT / f'{name}_preview.png')
    return summary


def with_rows(box, rows):
    """A copy of the box with the rows applied (new states added to the palette), so additions into air show up."""
    nb = Box.__new__(Box)
    nb.x0, nb.y0, nb.z0 = box.x0, box.y0, box.z0
    nb.ids = box.ids.copy()
    nb.pal = list(box.pal)
    nb.entities = box.entities
    index = {p: i for i, p in enumerate(nb.pal)}
    for x, y, z, _, after, *rest in rows:
        if not box.inside(x, y, z):
            continue
        if after not in index:
            index[after] = len(nb.pal)
            nb.pal.append(after)
        nb.ids[y - box.y0, z - box.z0, x - box.x0] = index[after]
    nb.names = np.array([p.split('[')[0] for p in nb.pal])
    return nb


def render(box, rows, axis, sign, scale=3, title=None, see_through=()):
    """Orthographic view of the box after the rows: first visible block per pixel; cells the rows set are drawn in
    their own colour, everything else dimmed to 45 %. axis/sign as ep1_details_r66_render.view. Returns a PIL image."""
    from PIL import Image, ImageDraw
    from ep1_details_r66_render import colour
    nb = with_rows(box, rows)
    planned = np.zeros(nb.ids.shape, bool)
    for x, y, z, *_ in rows:
        if box.inside(x, y, z):
            planned[y - box.y0, z - box.z0, x - box.x0] = True
    clear = np.isin(nb.names, list(AIRISH | set(see_through)))[nb.ids]
    a_ids, a_pl, a_cl = nb.ids, planned, clear
    if axis == 'y':
        t = (lambda a: a[::-1]) if sign < 0 else (lambda a: a)
        ids_, pl_, cl_ = t(a_ids), t(a_pl), t(a_cl)          # (depth, z, x)
        flipv = False
    elif axis == 'z':
        t = (lambda a: a.transpose(1, 0, 2)[::-1] if sign < 0 else a.transpose(1, 0, 2))
        ids_, pl_, cl_ = t(a_ids), t(a_pl), t(a_cl)          # (depth z, y, x)
        flipv = True
    else:
        t = (lambda a: a.transpose(2, 0, 1)[::-1] if sign < 0 else a.transpose(2, 0, 1))
        ids_, pl_, cl_ = t(a_ids), t(a_pl), t(a_cl)          # (depth x, y, z)
        flipv = True
    solid = ~cl_
    d = np.argmax(solid, axis=0)
    hit = solid.any(axis=0)
    vv, uu = np.indices(d.shape)
    pid = ids_[d, vv, uu]
    pp = pl_[d, vv, uu]
    cols = np.array([colour(p) for p in nb.pal], np.float32)
    img = cols[pid]
    img[~pp] *= 0.45
    img[~hit] = (8, 8, 12)
    img = img.clip(0, 255).astype(np.uint8)
    if flipv:
        img = img[::-1]
    im = Image.fromarray(img).resize((img.shape[1] * scale, img.shape[0] * scale), Image.NEAREST)
    if title:
        ImageDraw.Draw(im).text((4, 4), title, fill=(255, 255, 0))
    return im, int(pp[hit].sum())


def stack(images, gap=6):
    from PIL import Image
    w = max(i.width for i in images)
    sheet = Image.new('RGB', (w, sum(i.height for i in images) + gap * len(images)), (0, 0, 0))
    y = 0
    for i in images:
        sheet.paste(i, (0, y))
        y += i.height + gap
    return sheet
