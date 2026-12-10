"""Column maps for planting: road features and their buffer, the lookout keep-out, what batches 800-802 touched,
the ground, and the reference forest ring. Writes zones.npz and zones.png."""
import json

import numpy as np
from PIL import Image
from scipy import ndimage as nd

from lib823 import (AIRS, B800, DOUBLE_PLANTS, GROUND, HERE, PLANTS, Box, base, is_leaf, is_log, is_natural)

BUFFER = 4               # no tree cell within this many columns (chessboard) of a road feature column
LOOKOUT_PAD = 8
FEATURE_DEPTH = 8        # built blocks down to this far under the column's ground count as features (shallow tunnel lining)

now = Box(HERE / 'now.npz')
G = now.grid
H, NZ, NX = G.shape
X0, Y0, Z0 = now.x0, now.y0, now.z0
names = now.names


def lut(pred):
    return np.array([bool(pred(n)) for n in names] + [False])


air = lut(lambda n: base(n) in AIRS)[G]
soft = lut(lambda n: base(n) in AIRS or base(n) in PLANTS or is_leaf(n) or is_log(n)
           or base(n) in ('minecraft:bamboo', 'minecraft:bamboo_sapling', 'minecraft:vine'))[G]
built = lut(lambda n: not is_natural(n))[G]
# ground: highest solid (non-soft) cell of each column
solid = ~soft
ytop = np.where(solid.any(0), H - 1 - np.argmax(solid[::-1], 0), -1)
surface = ytop + Y0
gstate = G[np.clip(ytop, 0, None), np.arange(NZ)[:, None], np.arange(NX)[None, :]]
yy = np.arange(H)[:, None, None]
feature = (built & (yy >= (ytop - FEATURE_DEPTH)[None])).any(0)

# batch rows
changed = np.zeros(G.shape, bool)
removed_tree = np.zeros((NZ, NX), bool)
terrain = np.zeros((NZ, NX), bool)
placed_gravel = np.zeros((NZ, NX), bool)
built_by_batch = np.zeros((NZ, NX), bool)
lookout_cells = []
for b in (800, 801, 802):
    for x, y, z, before, after, *_ in json.load(open(B800 / f'batch{b}' / 'rows.json', encoding='utf8')):
        i, j, k = y - Y0, z - Z0, x - X0
        if not (0 <= i < H and 0 <= j < NZ and 0 <= k < NX):
            continue
        changed[i, j, k] = True
        if (is_log(before) or is_leaf(before)) and base(after) in AIRS:
            removed_tree[j, k] = True
        elif not (is_log(before) or is_leaf(before) or base(before) in PLANTS or base(before) == 'minecraft:bamboo'):
            terrain[j, k] = True
        if base(after) == 'minecraft:gravel':
            placed_gravel[j, k] = True
        if not is_natural(after):
            built_by_batch[j, k] = True
            if y >= 185 and -345 <= x <= -280 and -345 <= z <= -295 and base(after) not in ('trafficcraft:asphalt',):
                lookout_cells.append((x, y, z))
changed2d = changed.any(0)
feature |= placed_gravel
# ground of the pre-road save: terrain counts as changed only where the ground height or ground block moved
pre = Box(HERE / 'preroad.npz')
psoft = np.array([base(n) in AIRS or base(n) in PLANTS or is_leaf(n) or is_log(n)
                  or base(n) in ('minecraft:bamboo', 'minecraft:bamboo_sapling', 'minecraft:vine') for n in pre.names] + [True])[pre.grid]
pytop = np.where((~psoft).any(0), H - 1 - np.argmax((~psoft)[::-1], 0), -1)
pg = pre.grid[np.clip(pytop, 0, None), np.arange(NZ)[:, None], np.arange(NX)[None, :]]
pgname = np.array([base(n) for n in pre.names] + ['?'])[pg]
terrain_deep = terrain.copy()

# lookout complex: deck, landing, stair, car park, lamps, sign (summary of batch 800) and its podium and kerb wall
rects = [(-304, -290, -324, -311), (-292, -290, -328, -325), (-307, -293, -327, -325), (-326, -308, -323, -310),
         (-307, -307, -309, -309), (-327, -327, -324, -324), (-309, -309, -324, -324), (-328, -313, -312, -305)]
podium = [c for c in lookout_cells if -312 <= c[0] <= -284 and -332 <= c[2] <= -303]
px = [c[0] for c in podium]; pz = [c[2] for c in podium]
rects.append((min(px), max(px), min(pz), max(pz)))
lx0 = min(r[0] for r in rects) - LOOKOUT_PAD; lx1 = max(r[1] for r in rects) + LOOKOUT_PAD
lz0 = min(r[2] for r in rects) - LOOKOUT_PAD; lz1 = max(r[3] for r in rects) + LOOKOUT_PAD
lookout = np.zeros((NZ, NX), bool)
lookout[lz0 - Z0:lz1 - Z0 + 1, lx0 - X0:lx1 - X0 + 1] = True

# batch 822 (deck lowered by 4, in progress): its bbox joins the keep-out, padded the same
b822 = json.load(open('D:/eva-r66-test/formal_writes/b822_lookout_lower/rows.json', encoding='utf8'))
if b822:
    xs = [r[0] for r in b822]; zs = [r[2] for r in b822]
    lx0 = min(lx0, min(xs) - LOOKOUT_PAD); lx1 = max(lx1, max(xs) + LOOKOUT_PAD)
    lz0 = min(lz0, min(zs) - LOOKOUT_PAD); lz1 = max(lz1, max(zs) + LOOKOUT_PAD)
    lookout[lz0 - Z0:lz1 - Z0 + 1, lx0 - X0:lx1 - X0 + 1] = True
cheb = nd.distance_transform_cdt(~feature, metric='chessboard')
keep_out = (cheb <= BUFFER) | lookout
# a column whose ground block batch 800-802 placed or bared may only carry a trunk on grass
gname = np.array([base(n) for n in names] + ['?'])[gstate]
ground_changed = changed[np.clip(ytop, 0, None), np.arange(NZ)[:, None], np.arange(NX)[None, :]]
above = np.clip(ytop + 1, 0, H - 1)
bared = changed[above, np.arange(NZ)[:, None], np.arange(NX)[None, :]]     # the cell over the ground was cut or cleared
growable = np.isin(gname, ['minecraft:grass_block', 'minecraft:podzol']) | \
    (np.isin(gname, list(GROUND)) & ~ground_changed & ~bared)
terrain = terrain_deep & ((surface != pytop + Y0) | (gname != pgname))
cleared = nd.binary_dilation(removed_tree | terrain, iterations=4)
# view from the lowered deck (b822: floor 202, eye 204.6) to the city, as batch 800 cleared it: bearings 116-185 from
# five points of the deck's south rail; a tree cell's top must stay a block under the sight line to y 80 at z 0
EYE_Y = 202 + 1 + 1.6
DX0, DX1, DZ0, DZ1 = -304, -290, -324, -311
eyes = [(DX0 + .5, DZ1 + .5), (DX1 + .5, DZ1 + .5), ((DX0 + DX1) / 2 + .5, DZ1 + .5), (DX1 + .5, (DZ0 + DZ1) / 2 + .5),
        (DX0 + .5, (DZ0 + DZ1) / 2 + .5)]
gx = np.arange(NX)[None, :] + X0 + .5
gz = np.arange(NZ)[:, None] + Z0 + .5
view_top = np.full((NZ, NX), 10 ** 6, float)       # highest allowed top face (y + 1) of a tree cell
for ex, ez in eyes:
    dx, dz = gx - ex, gz - ez
    r = np.hypot(dx, dz)
    bear = np.degrees(np.arctan2(dx, -dz)) % 360
    inw = (bear >= 116) & (bear <= 185) & (dz > 0)
    cosb = -np.cos(np.radians(bear))
    D = np.where(cosb > 0.05, (0 - ez) / np.maximum(cosb, 0.05), 1e9)
    ray = EYE_Y - (EYE_Y - 80.0) * r / D
    view_top = np.where(inw, np.minimum(view_top, ray - 1.0), view_top)
plant_zone = cleared & ~keep_out
np.savez_compressed(HERE / 'zones.npz', feature=feature, cheb=cheb, keep_out=keep_out, lookout=lookout, surface=surface,
                    gname_grass=np.isin(gname, ['minecraft:grass_block']), growable=growable, changed2d=changed2d,
                    removed_tree=removed_tree, terrain=terrain, view_top=view_top, plant_zone=plant_zone, built_by_batch=built_by_batch,
                    origin=np.array([X0, Z0]), lookout_box=np.array([lx0, lx1, lz0, lz1]))
print('lookout keep-out box x', lx0, lx1, 'z', lz0, lz1, 'podium bbox', min(px), max(px), min(pz), max(pz))
print('feature columns', int(feature.sum()), 'keep-out', int(keep_out.sum()), 'cleared', int(cleared.sum()),
      'plant zone', int(plant_zone.sum()), 'growable in zone', int((plant_zone & growable).sum()))
img = np.zeros((NZ, NX, 3), np.uint8)
img[...] = (60, 60, 60)
img[growable] = (90, 140, 70)
img[plant_zone & growable] = (150, 220, 110)
img[keep_out & ~feature] = (200, 160, 60)
img[feature] = (20, 20, 20)
img[lookout & ~feature] = (200, 80, 200)
img[(view_top < surface + 14) & ~keep_out] //= 2
Image.fromarray(img).resize((NX * 3, NZ * 3), Image.NEAREST).save(HERE / 'zones.png')
