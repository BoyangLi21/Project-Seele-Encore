"""Batch 823: replant the bare slopes between the Ep2 switchback hairpins with whole trees copied from the untouched
forest next to them. Reads boxes and zones (load_boxes.py, zones.py, templates.py), writes rows.json, signs.json,
entities.json and plan.json. Never touches a world.

- trunk sites: plant zone (cleared or regraded by batches 800-802, out of the road buffer and the lookout keep-out),
  on grass or podzol (natural dirt too where batch 800-802 did not lay or bare it), random order, at least MIN_GAP
  from every trunk standing or planted, until the trunk density in a 17x17 window reaches the untouched forest's
- species per site: drawn from the trees that stood within 14 (else 28) columns of it before the road
- tree: a template of that species pair from the 15 nearest untouched trees, rotated by a random quarter turn; every
  cell must lie outside the keep-out columns and under the deck's sight line; logs only into air or plants, leaves
  into air or plants (a leaf meeting rock or earth is left out, one meeting another crown yields to it); leaves the
  tree's own leaf walk (face-touching, from its logs) no longer reaches within 6 are left out; at most 20 % of the
  leaves may go.
"""
import json
import random
from collections import Counter

import numpy as np
from scipy import ndimage as nd

from lib823 import AIRS, DOUBLE_PLANTS, GROUND, HERE, PLANTS, Box, base, is_leaf, is_log

SEED = 823
MIN_GAP = 3.0            # columns between trunk axes
WINDOW = 8               # half size of the density window
KEEP_LEAVES = 0.8
COMBOS = [('oak', 'oak'), ('spruce', 'spruce'), ('spruce', 'dark_oak'), ('birch', 'birch'), ('dark_oak', 'dark_oak')]
TRUNK_MARGIN = 1         # trunk at least this much further in than the leaf keep-out
# Each new trunk checks only its own window, so later neighbours push earlier windows over the target; this factor
# brings the finished zone back to the ring's trunks per column (measured: 1.0 gave 3.08 per 100 against 2.62).
WINDOW_FACTOR = 0.86

rng = random.Random(SEED)
now = Box(HERE / 'now.npz')
Z = np.load(HERE / 'zones.npz')
X0, Z0 = (int(v) for v in Z['origin'])
NZ, NX = Z['keep_out'].shape
keep_out = Z['keep_out']
growable = Z['growable']
plant_zone = Z['plant_zone']
surface = Z['surface']
view_top = Z['view_top']
cheb = Z['cheb']
changed2d = Z['changed2d']
dch = nd.distance_transform_edt(~changed2d)


def soft_free(state):
    """Air or a plant a tree may take."""
    b = base(state)
    return b in AIRS or b in PLANTS


def solid(state):
    b = base(state)
    return not (b in AIRS or b in PLANTS or is_leaf(state) or is_log(state) or b in ('minecraft:bamboo', 'minecraft:vine'))


now_trees = json.loads((HERE / 'now_whole.json').read_text('utf8'))['trees']
pre_trees = json.loads((HERE / 'preroad_whole.json').read_text('utf8'))['trees']

# reference density: trunks per growable, open column of the untouched ring 10..50 columns from batch 800-802 work
ring = (dch >= 10) & (dch <= 50) & ~keep_out & growable


def col(x, z):
    return z - Z0, x - X0


ring_trunks = [t for t in now_trees if ring[col(t['x'], t['z'])]]
DENSITY = len(ring_trunks) / ring.sum()
ring_mix = Counter((t['log_species'], t['leaf_species']) for t in ring_trunks if (t['log_species'], t['leaf_species']) in COMBOS)

# templates
med = {c: float(np.median([t['leaves'] for t in now_trees if (t['log_species'], t['leaf_species']) == c])) for c in COMBOS}


def untouched(t):
    for x, y, z, s in t['cells']:
        j, k = col(x, z)
        if not (0 <= j < NZ and 0 <= k < NX) or dch[j, k] < 6 or cheb[j, k] < 3 or Z['lookout'][j, k]:
            return False
    return True


templates = {c: [] for c in COMBOS}
for t in now_trees:
    c = (t['log_species'], t['leaf_species'])
    if c not in templates or t['base_cells'] != 1 or base(t['under']) not in GROUND or t['walk_over6'] or t['logs'] < 3:
        continue
    if t['leaves'] < max(15, .6 * med[c]) or not untouched(t):
        continue
    cells = [(x - t['x'], y - t['y'], z - t['z'], s) for x, y, z, s in t['cells']]
    if any(is_log(s) and (dx or dz) for dx, dy, dz, s in cells):
        continue                                   # single straight trunks only
    templates[c].append(dict(id=t['id'], x=t['x'], y=t['y'], z=t['z'], combo=c, cells=cells, leaves=t['leaves']))
print('density per 100 columns', round(100 * DENSITY, 2), 'templates', {f'{a}/{b}': len(v) for (a, b), v in templates.items()})

ROT = {0: lambda dx, dz: (dx, dz), 1: lambda dx, dz: (-dz, dx), 2: lambda dx, dz: (-dx, -dz), 3: lambda dx, dz: (dz, -dx)}


def rotate_state(state, r):
    if r % 2 and 'axis=' in state:
        return state.replace('axis=x', 'axis=#').replace('axis=z', 'axis=x').replace('axis=#', 'axis=z')
    return state


planned = {}          # (x, y, z) -> after state
owner = {}            # (x, y, z) -> new tree index
trunks = [(t['ax'] - .5, t['az'] - .5) for t in now_trees]      # trunk axes standing (cell coordinates)
new_trees = []


def current(x, y, z):
    return planned.get((x, y, z), now.state(x, y, z))


def section_ok(x, y, z):
    return (y >> 4) in now.sections.get((x >> 4, z >> 4), ())


def walk(logs, leaves):
    dist = {c: 99 for c in leaves}
    front = list(logs)
    for d in range(1, 7):
        nxt = []
        for x, y, z in front:
            for n in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1)):
                if dist.get(n, 0) == 99:
                    dist[n] = d
                    nxt.append(n)
        front = nxt
    return dist


def fit(bx, bz, tpl, r):
    j, k = col(bx, bz)
    yb = int(surface[j, k]) + 1
    logs, leaves, shaved, overlap = {}, {}, 0, 0
    for dx, dy, dz, state in tpl['cells']:
        rx, rz = ROT[r](dx, dz)
        x, y, z = bx + rx, yb + dy, bz + rz
        jj, kk = col(x, z)
        if not (0 <= jj < NZ and 0 <= kk < NX) or keep_out[jj, kk]:
            return None
        if y + 1 > view_top[jj, kk] or not section_ok(x, y, z) or not (now.y0 <= y <= now.y1):
            return None
        cur = current(x, y, z)
        if is_log(state):
            if (x, y, z) in planned or not soft_free(cur):
                return None
            logs[x, y, z] = rotate_state(state, r)
        else:
            if (x, y, z) in planned or is_leaf(cur) or is_log(cur):
                overlap += 1
            elif soft_free(cur):
                leaves[x, y, z] = state
            else:
                shaved += 1
    if (bx, yb, bz) not in logs:
        return None
    reach = walk(logs, leaves)
    kept = {c: s for c, s in leaves.items() if reach[c] <= 6}
    if len(kept) < KEEP_LEAVES * tpl['leaves']:
        return None
    cells = dict(logs)
    cells.update(kept)
    # the trunk column stays the tree's own from the base to its top log (a template's crown leaf may sit in it)
    top = max(y for x, y, z in logs)
    if any((bx, y, bz) not in cells for y in range(yb, top + 1)):
        return None
    # a double plant keeps both halves or neither
    extra = {}
    for (x, y, z) in cells:
        cur = now.state(x, y, z)
        if base(cur) in DOUBLE_PLANTS:
            py = y + 1 if 'half=lower' in cur else y - 1
            if (x, py, z) not in cells and (x, py, z) not in planned and base(now.state(x, py, z)) == base(cur):
                extra[x, py, z] = 'minecraft:air'
    return dict(cells=cells, extra=extra, yb=yb, shaved=shaved, overlap=overlap, dropped=len(leaves) - len(kept))


def combo_for(x, z):
    for radius in (14, 28):
        near = [(t['log_species'], t['leaf_species']) for t in pre_trees
                if (t['x'] - x) ** 2 + (t['z'] - z) ** 2 <= radius * radius and (t['log_species'], t['leaf_species']) in COMBOS]
        if len(near) >= 3:
            return rng.choice(near)
    pool = list(ring_mix.elements())
    return rng.choice(pool)


# density window over open ground
open_ground = (growable & ~keep_out).astype(np.int32)
S = np.pad(open_ground, ((1, 0), (1, 0))).cumsum(0).cumsum(1)


def window_area(j, k):
    j0, j1, k0, k1 = max(0, j - WINDOW), min(NZ, j + WINDOW + 1), max(0, k - WINDOW), min(NX, k + WINDOW + 1)
    return S[j1, k1] - S[j0, k1] - S[j1, k0] + S[j0, k0]


def slope_ok(j, k):
    h = surface[j, k]
    for a, b in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        if not (0 <= j + a < NZ and 0 <= k + b < NX) or abs(int(surface[j + a, k + b]) - int(h)) > 2:
            return False
    return True


inner = nd.distance_transform_cdt(~keep_out, metric='chessboard') > TRUNK_MARGIN
cand = np.argwhere(plant_zone & growable & inner)
order = list(range(len(cand)))
rng.shuffle(order)
tries = Counter()
for pass_no in range(2):
    for q in order:
        j, k = (int(v) for v in cand[q])
        bx, bz = int(k + X0), int(j + Z0)
        if not slope_ok(j, k):
            tries['slope'] += 1
            continue
        tr = np.array(trunks) if trunks else np.zeros((0, 2))
        d2 = (tr[:, 0] - bx) ** 2 + (tr[:, 1] - bz) ** 2
        if d2.size and d2.min() < MIN_GAP ** 2:
            tries['gap'] += 1
            continue
        inwin = int(((np.abs(tr[:, 0] - bx) <= WINDOW) & (np.abs(tr[:, 1] - bz) <= WINDOW)).sum())
        if (inwin + 1) > WINDOW_FACTOR * DENSITY * window_area(j, k):
            tries['dense'] += 1
            continue
        result = None
        for attempt in range(3):
            c = combo_for(bx, bz)
            pool = sorted(templates[c], key=lambda t: (t['x'] - bx) ** 2 + (t['z'] - bz) ** 2)[:15]
            rng.shuffle(pool)
            for tpl in pool[:8]:
                r = rng.randrange(4)
                result = fit(bx, bz, tpl, r)
                if result:
                    break
            if result:
                break
        if not result:
            tries['no fit'] += 1
            continue
        n = len(new_trees)
        for p, s in result['cells'].items():
            planned[p] = s
            owner[p] = n
        for p, s in result['extra'].items():
            planned[p] = s
            owner[p] = n
        trunks.append((bx, bz))
        new_trees.append(dict(n=n, x=bx, y=result['yb'], z=bz, combo='/'.join(c), template=tpl['id'],
                              template_base=[tpl['x'], tpl['y'], tpl['z']], rotation=90 * r,
                              logs=sum(is_log(s) for s in result['cells'].values()),
                              leaves=sum(is_leaf(s) for s in result['cells'].values()), template_leaves=tpl['leaves'],
                              shaved=result['shaved'], overlap=result['overlap'], dropped=result['dropped'],
                              plants_cleared=len(result['extra'])))
        tries['planted'] += 1
    print('pass', pass_no, dict(tries), 'trees', len(new_trees))

rows = [[x, y, z, now.state(x, y, z), s] for (x, y, z), s in sorted(planned.items())]
(HERE / 'rows.json').write_text(json.dumps(rows), 'utf8')
(HERE / 'signs.json').write_text('[]', 'utf8')
(HERE / 'entities.json').write_text('[]', 'utf8')
(HERE / 'plan.json').write_text(json.dumps(dict(seed=SEED, min_gap=MIN_GAP, window=WINDOW, density_target=DENSITY,
                                                trees=new_trees, owner={f'{x},{y},{z}': n for (x, y, z), n in owner.items()})), 'utf8')
print('trees', len(new_trees), 'rows', len(rows), Counter(t['combo'] for t in new_trees))
