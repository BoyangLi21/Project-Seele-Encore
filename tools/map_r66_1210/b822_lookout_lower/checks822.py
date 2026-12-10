"""Offline checks on the planned after-state (box.npz 'after' = formal box + rows):
floating pieces near the work, a 2-high clear walk from the car park to the deck, ground near the deck above the
new walking surface, and the cells the rows touch (bbox, distance from the complex)."""
import json
from collections import deque
import numpy as np
from scipy.ndimage import label, generate_binary_structure

d = np.load('box.npz'); N = json.load(open('box_names.json', encoding='utf8'))
X0, Y0, Z0 = [int(v) for v in d['origin']]
rows = json.load(open('rows.json', encoding='utf8'))
base = lambda s: s.split('[')[0]
AIRN = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}
air_c = np.array([base(s) in AIRN for s in N])
PASS = AIRN | {'minecraft:lantern', 'minecraft:grass', 'minecraft:tall_grass', 'minecraft:fern', 'minecraft:large_fern'}
out = {}

def at(a, x, y, z):
    return N[a[y - Y0, z - Z0, x - X0]]

# 1. floating pieces in the work box +-10 (components of non-air not reaching the box's bottom or sides)
xs, ys, zs = zip(*[(r[0], r[1], r[2]) for r in rows])
bx0, bx1, bz0, bz1 = min(xs) - 10, max(xs) + 10, min(zs) - 10, max(zs) + 10
by0, by1 = 180, max(ys) + 10
st = generate_binary_structure(3, 1)
def floating(key):
    sub = d[key][by0 - Y0:by1 - Y0 + 1, bz0 - Z0:bz1 - Z0 + 1, bx0 - X0:bx1 - X0 + 1]
    solid = ~air_c[sub]
    lb, n = label(solid, structure=st)
    edge = set(np.unique(lb[0])) | set(np.unique(lb[:, 0])) | set(np.unique(lb[:, -1])) | set(np.unique(lb[:, :, 0])) | set(np.unique(lb[:, :, -1]))
    res = []
    for k in set(range(1, n + 1)) - edge:
        idx = np.argwhere(lb == k)
        names = sorted({base(N[sub[tuple(p)]]) for p in idx})
        y, z, x = idx[0]
        res.append(dict(at=[int(x + bx0), int(y + by0), int(z + bz0)], cells=int(len(idx)), blocks=names))
    return res
fb, fa = floating('now'), floating('after')
key = lambda r: (tuple(r['at']), r['cells'])
out['floating_before'] = fb
out['floating_after'] = fa
out['new_floating'] = [r for r in fa if key(r) not in {key(q) for q in fb}]

# 2. walk: from the car park's north-east corner (-309, 192, -326) on the apron to the deck centre, feet cells need
#    two passable cells (feet and head) and a solid or stair/slab below; steps of at most 1 up or down.
a = d['after']
def standable(x, y, z):          # feet at block y
    below = at(a, x, y - 1, z)
    if base(below) in AIRN or 'wall' in base(below) or base(below) in ('minecraft:lantern',):
        return False
    return base(at(a, x, y, z)) in PASS and base(at(a, x, y + 1, z)) in PASS
def feet_from(x, y, z):
    """feet y for a column near y: on a stair/slope block the feet are one above it"""
    for yy in (y + 1, y, y - 1):
        if standable(x, yy, z):
            return yy
    return None
start = (-309, 193, -326)
assert standable(*start), [at(a, -309, yy, -326) for yy in range(190, 196)]
goal = (-297, 203, -318)
seen = {start: None}; q = deque([start])
while q:
    c = q.popleft()
    if c == goal:
        break
    x, y, z = c
    for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        nx, nz = x + dx, z + dz
        if not (-330 <= nx <= -285 and -332 <= nz <= -308):
            continue
        for ny in (y + 1, y, y - 1):
            if standable(nx, ny, nz) and (ny <= y or base(at(a, x, y + 2, z)) in PASS):   # head room for a step up
                n = (nx, ny, nz)
                if n not in seen:
                    seen[n] = c; q.append(n)
                break
path = []
if goal in seen:
    c = goal
    while c:
        path.append(c); c = seen[c]
    path.reverse()
out['walk_found'] = goal in seen
out['walk_steps'] = len(path)
out['walk_path_through_stair'] = [list(p) for p in path if -308 <= p[0] <= -289 and -328 <= p[2] <= -323]
deck_feet = {p[1] for p in path if -304 <= p[0] <= -290 and -324 <= p[2] <= -311}
out['deck_feet_y'] = sorted(deck_feet)

# 3. ground within 6 of the complex whose top is above the new floor (202)
CX0, CX1, CZ0, CZ1 = -307, -290, -328, -311
high = []
for x in range(CX0 - 6, CX1 + 7):
    for z in range(CZ0 - 6, CZ1 + 7):
        if CX0 <= x <= CX1 and CZ0 <= z <= CZ1:
            continue
        col = a[:, z - Z0, x - X0]
        for y in range(col.shape[0] - 1, -1, -1):
            s = base(N[col[y]])
            if s not in AIRN and 'leaves' not in s and 'log' not in s and s not in PASS:
                if y + Y0 > 202:
                    high.append([x, int(y + Y0), z, s])
                break
out['ground_above_new_floor_within_6'] = high

# 4. touched cells: bbox and max distance outside the deck/landing/stair footprint
def in_complex(x, z):
    return (-304 <= x <= -290 and -324 <= z <= -311) or (-292 <= x <= -290 and -328 <= z <= -325) or (-307 <= x <= -293 and -328 <= z <= -324)
out['rows'] = len(rows)
out['bbox'] = [[min(xs), min(ys), min(zs)], [max(xs), max(ys), max(zs)]]
out['rows_outside_complex'] = sum(not in_complex(r[0], r[2]) for r in rows)
from collections import Counter
out['before'] = dict(Counter(base(r[3]) for r in rows).most_common())
out['after'] = dict(Counter(base(r[4]) for r in rows).most_common())
json.dump(out, open('checks.json', 'w', encoding='utf8'), indent=1, ensure_ascii=False)
print(json.dumps({k: v for k, v in out.items() if k not in ('walk_path_through_stair',)}, indent=1, ensure_ascii=False))
print('stair path', out['walk_path_through_stair'])
