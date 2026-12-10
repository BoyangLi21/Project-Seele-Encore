"""Offline checks of batch 823 against the formal save (read only). Writes verify.json.

Re-reads every row's cell from the formal region file with a second reader (map_buildings/mca.py), then checks the
road buffer, the lookout keep-out and batch 822, cells of batches 800-802, the deck sight line, trunks on soil,
each tree's own leaf walk, new floating pieces, trunk spacing and template fidelity."""
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np
from scipy import ndimage as nd

sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools/map_buildings')
from mca import World  # noqa: E402

from lib823 import AIRS, B800, DOUBLE_PLANTS, FORMAL_RDIR, GROUND, HERE, PLANTS, Box, base, is_leaf, is_log, is_natural  # noqa: E402

res = {}
rows = json.loads((HERE / 'rows.json').read_text('utf8'))
plan = json.loads((HERE / 'plan.json').read_text('utf8'))
owner = {tuple(int(v) for v in k.split(',')): n for k, n in plan['owner'].items()}
cells = {(x, y, z): (b, a) for x, y, z, b, a in rows}
res['rows'] = len(rows)
res['duplicate_cells'] = len(rows) - len(cells)
res['signs'] = len(json.loads((HERE / 'signs.json').read_text()))
res['entities'] = len(json.loads((HERE / 'entities.json').read_text()))

# 1. before states against the formal save, second reader
w = World(FORMAL_RDIR)
res['before_mismatch'] = [[x, y, z, b, w.get(x, y, z)] for (x, y, z), (b, a) in cells.items() if w.get(x, y, z) != b][:20]
res['before_mismatch_count'] = sum(1 for (x, y, z), (b, a) in cells.items() if w.get(x, y, z) != b)
res['block_entities_under_rows'] = sum(1 for (x, y, z) in cells if w.block_entity(x, y, z))

# 2. what may become what
bad = []
for (x, y, z), (b, a) in cells.items():
    if is_log(a) or is_leaf(a):
        if not (base(b) in AIRS or base(b) in PLANTS):
            bad.append([x, y, z, b, a])
    elif a == 'minecraft:air':
        if base(b) not in DOUBLE_PLANTS:
            bad.append([x, y, z, b, a])
    else:
        bad.append([x, y, z, b, a])
res['bad_transitions'] = bad[:10]
res['bad_transition_count'] = len(bad)
res['after_states'] = dict(Counter(a for b, a in cells.values()).most_common())
res['before_states'] = dict(Counter(base(b) for b, a in cells.values()).most_common())

# 3. road features, recomputed from the formal box: built blocks of any kind in the column from 8 under its ground up
now = Box(HERE / 'now.npz')
G = now.grid
H, NZ, NX = G.shape
names = now.names
soft = np.array([base(n) in AIRS or base(n) in PLANTS or is_leaf(n) or is_log(n) or base(n) in ('minecraft:bamboo', 'minecraft:bamboo_sapling', 'minecraft:vine')
                 for n in names] + [True])[G]
ytop = np.where((~soft).any(0), H - 1 - np.argmax((~soft)[::-1], 0), -1)
built = np.array([not is_natural(n) for n in names] + [False])[G]
yy = np.arange(H)[:, None, None]
tc = np.array([base(n).startswith('trafficcraft:') for n in names] + [False])[G]
road_open = (tc & (yy >= (ytop - 8)[None])).any(0)          # road surface at or near the ground (open road, portal mouth)
road_any = tc.any(0)                                          # also the R1 tunnel road deep under the hill
near_surface = (built & (yy >= (ytop - 8)[None])).any(0)
any_height = built.any(0)
cols = np.array(sorted({(z - now.z0, x - now.x0) for x, y, z in cells}))
for label, mask in (('open_road', road_open), ('built_near_ground', near_surface), ('road_any_depth', road_any), ('built_any_depth', any_height)):
    cd = nd.distance_transform_cdt(~mask, metric='chessboard')
    ed = nd.distance_transform_edt(~mask)
    res[f'min_chessboard_to_{label}'] = int(cd[cols[:, 0], cols[:, 1]].min())
    res[f'min_euclid_to_{label}'] = round(float(ed[cols[:, 0], cols[:, 1]].min()), 2)
    res[f'rows_within_3_of_{label}'] = int(sum(1 for x, y, z in cells if cd[z - now.z0, x - now.x0] <= 3))
res['rows_over_open_road_columns'] = int(sum(1 for x, y, z in cells if road_open[z - now.z0, x - now.x0]))
# rows over or beside the deep tunnel road: how far above it
cdt = nd.distance_transform_cdt(~road_any, metric='chessboard')
deep = [(x, y, z) for x, y, z in cells if cdt[z - now.z0, x - now.x0] <= 3]
if deep:
    gaps = []
    for x, y, z in deep:
        j, k = z - now.z0, x - now.x0
        sub = tc[:, max(0, j - 3):j + 4, max(0, k - 3):k + 4].any((1, 2))
        gaps.append(y - (int(np.nonzero(sub)[0].max()) + now.y0))
    res['tunnel_rows_within_3_columns'] = len(deep)
    res['tunnel_min_height_of_tree_cell_over_tunnel_road'] = int(min(gaps))
    res['tunnel_trees_over'] = len({plan['owner'][f'{x},{y},{z}'] for x, y, z in deep})
# the R1 portal (chainage 157, summary of batch 800)
px, pz = -358.3, -133.8
res['min_distance_to_R1_portal_centre'] = round(min(((x + .5 - px) ** 2 + (z + .5 - pz) ** 2) ** .5 for x, y, z in cells), 1)

# 4. lookout complex and batch 822
Z = np.load(HERE / 'zones.npz')
lx0, lx1, lz0, lz1 = (int(v) for v in Z['lookout_box'])
res['lookout_keepout_box'] = dict(x=[lx0, lx1], z=[lz0, lz1])
res['rows_in_lookout_box'] = sum(1 for x, y, z in cells if lx0 <= x <= lx1 and lz0 <= z <= lz1)
b822 = json.loads(Path('D:/eva-r66-test/formal_writes/b822_lookout_lower/rows.json').read_text('utf8'))
c822 = {(r[0], r[1], r[2]) for r in b822}
res['b822_rows_now'] = len(b822)
res['rows_shared_with_b822'] = len(set(cells) & c822)
if c822:
    a = np.array(sorted({(x, z) for x, y, z in c822}))
    m = np.array(sorted({(x, z) for x, y, z in cells}))
    dmin = min(int(np.abs(m - p).max(1).min()) for p in a)
    res['min_chessboard_to_b822_column'] = dmin

# 5. cells batches 800-802 changed
changed = {}
for bn in (800, 801, 802):
    for x, y, z, b, a, *_ in json.load(open(B800 / f'batch{bn}' / 'rows.json', encoding='utf8')):
        changed[x, y, z] = a
on_changed = [(p, changed[p], cells[p][0]) for p in cells if p in changed]
res['rows_on_cells_of_800_802'] = len(on_changed)
res['rows_on_cells_of_800_802_by_state_now'] = dict(Counter(base(b) for p, a, b in on_changed))
res['rows_on_cells_of_800_802_not_air'] = sum(1 for p, a, b in on_changed if base(b) not in AIRS and base(b) not in PLANTS)

# 6. deck sight line (view_top from zones.py, lowered deck eye 204.6)
vt = Z['view_top']
res['cells_over_sight_line'] = sum(1 for (x, y, z), (b, a) in cells.items() if a != 'minecraft:air' and y + 1 > vt[z - now.z0, x - now.x0])

# 7. trees: trunks on soil, own leaf walk, spacing, template fidelity
trees = defaultdict(lambda: dict(logs=[], leaves=[]))
for p, n in owner.items():
    a = cells[p][1]
    if is_log(a):
        trees[n]['logs'].append(p)
    elif is_leaf(a):
        trees[n]['leaves'].append(p)
problems = Counter()
walk_max = 0
for n, t in trees.items():
    logs = t['logs']
    bx, by, bz = min(logs, key=lambda c: c[1])
    under = w.get(bx, by - 1, bz)
    if base(under) not in GROUND:
        problems['trunk_not_on_soil'] += 1
    if any((c[0], c[2]) != (bx, bz) for c in logs):
        problems['log_off_axis'] += 1
    dist = {c: 99 for c in t['leaves']}
    front = list(logs)
    for d in range(1, 8):
        nxt = []
        for x, y, z in front:
            for q in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1)):
                if dist.get(q, 0) == 99:
                    dist[q] = d
                    nxt.append(q)
        front = nxt
    over = sum(v > 6 for v in dist.values())
    if over:
        problems['trees_with_leaves_beyond_6'] += 1
        problems['leaves_beyond_6'] += over
    walk_max = max(walk_max, max(dist.values()) if dist else 0)
    # the trunk column is continuous through its own cells from the base to the top log
    top = max(c[1] for c in logs)
    for y in range(by, top + 1):
        if (bx, y, bz) not in owner or owner[bx, y, bz] != n:
            problems['trunk_gap_not_own_leaf'] += 1
            break
res['tree_count'] = len(trees)
res['tree_problems'] = dict(problems)
res['leaf_walk_max'] = walk_max
# new logs next to logs of another tree (standing or new)
logsall = np.array([is_log(n) for n in names] + [False])[G]
touch = 0
for n, t in trees.items():
    for x, y, z in t['logs']:
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    q = (x + dx, y + dy, z + dz)
                    if q in owner and owner[q] != n and is_log(cells[q][1]):
                        touch += 1
                    elif q not in owner and 0 <= q[1] - now.y0 < H and logsall[q[1] - now.y0, q[2] - now.z0, q[0] - now.x0]:
                        touch += 1
res['new_logs_touching_other_trunks'] = touch
T = json.loads((HERE / 'now_whole.json').read_text('utf8'))['trees']
axes = np.array([[t['ax'] - .5, t['az'] - .5] for t in T] + [[t['x'], t['z']] for t in plan['trees']])
newax = np.array([[t['x'], t['z']] for t in plan['trees']])
dd = np.sqrt(((newax[:, None, :] - axes[None, :, :]) ** 2).sum(2))
dd[np.arange(len(newax)), len(T) + np.arange(len(newax))] = np.inf
res['min_trunk_gap'] = round(float(dd.min()), 2)
# fidelity: every written tree cell is a template cell turned by the recorded quarter turns, same state
tpl = {t['id']: t for t in T}
ROT = {0: lambda dx, dz: (dx, dz), 90: lambda dx, dz: (-dz, dx), 180: lambda dx, dz: (-dx, -dz), 270: lambda dx, dz: (dz, -dx)}
mism = 0
kept = total = 0
for t in plan['trees']:
    src = tpl[t['template']]
    want = {}
    for x, y, z, s in src['cells']:
        rx, rz = ROT[t['rotation']](x - src['x'], z - src['z'])
        want[t['x'] + rx, t['y'] + (y - src['y']), t['z'] + rz] = s
    got = {p: cells[p][1] for p, n in owner.items() if n == t['n'] and cells[p][1] != 'minecraft:air'}
    total += len(want)
    kept += len(got)
    mism += sum(1 for p, s in got.items() if want.get(p) != s)
res['template_cells_total'] = total
res['template_cells_written'] = kept
res['cells_not_matching_template'] = mism

# 8. floating pieces: 6-connected non-air pieces of the box not touching its floor or sides, before and after
idx = {n: i for i, n in enumerate(names)}
G2 = G.copy()
for (x, y, z), (b, a) in cells.items():
    if a not in idx:
        idx[a] = len(names); names.append(a)
    G2[y - now.y0, z - now.z0, x - now.x0] = idx[a]
airc = np.array([base(n) in AIRS for n in names] + [True])


def floating(grid):
    s = ~airc[grid]
    lab, k = nd.label(s, structure=nd.generate_binary_structure(3, 1))
    edge = set(np.unique(lab[0])) | set(np.unique(lab[:, 0])) | set(np.unique(lab[:, -1])) | set(np.unique(lab[:, :, 0])) | set(np.unique(lab[:, :, -1]))
    return lab, edge - {0}


lab1, e1 = floating(G2)
lab0, e0 = floating(G)
newcell = np.zeros(G.shape, bool)
for (x, y, z), (b, a) in cells.items():
    newcell[y - now.y0, z - now.z0, x - now.x0] = True
fl1 = (lab1 > 0) & ~np.isin(lab1, list(e1))
fl0 = (lab0 > 0) & ~np.isin(lab0, list(e0))
new_ids = np.unique(lab1[fl1 & (newcell | ~fl0)])
res['new_floating_pieces'] = int(len(new_ids))
res['floating_pieces_before'] = int(len(np.unique(lab0[fl0])))
res['floating_pieces_after'] = int(len(np.unique(lab1[fl1])))

xs = [p[0] for p in cells]; ys = [p[1] for p in cells]; zs = [p[2] for p in cells]
res['bbox'] = dict(x=[min(xs), max(xs)], y=[min(ys), max(ys)], z=[min(zs), max(zs)])
res['ok'] = (res['before_mismatch_count'] == 0 and res['bad_transition_count'] == 0 and res['duplicate_cells'] == 0
             and res['rows_within_3_of_open_road'] == 0 and res['rows_within_3_of_built_near_ground'] == 0
             and res['rows_over_open_road_columns'] == 0 and res['rows_in_lookout_box'] == 0 and res['rows_shared_with_b822'] == 0
             and res['rows_on_cells_of_800_802_not_air'] == 0 and res['cells_over_sight_line'] == 0 and not problems
             and res['new_floating_pieces'] == 0 and res['cells_not_matching_template'] == 0 and res['new_logs_touching_other_trunks'] == 0
             and res['block_entities_under_rows'] == 0)
(HERE / 'verify.json').write_text(json.dumps(res, indent=1, ensure_ascii=False), 'utf8')
print(json.dumps({k: v for k, v in res.items() if k not in ('after_states',)}, ensure_ascii=False, indent=1))
