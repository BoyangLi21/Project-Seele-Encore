"""R66 car train survey: candidate routes for the inclined car train of episode 1 (a flat platform that carries road
cars from a surface station in Tokyo-3 down a straight, steep tunnel, out high into the GeoFront cavern and down an
inclined track in the open cavern to a floor station).

Read-only. It reads a stopped copy of the world and writes a cache, PNGs and survey.json; it never writes the world.

  scan    decode every chunk of the survey area once: 4x4x4 bins with counts of open / built / fluid / soft cells,
          plus per-column surface, cavern ceiling underside and floor (cache/*.npy)
  search  trace straight lines from road-side surface stations at many bearings and slopes, score them on the bins
  refine  finer entrances, bearings and slopes around the best distinct lines
  exact   re-check the best six corridors block by block (every cell of the envelopes), MTR rails, protected cells,
          polish each, keep three; top-down PNG, one side profile per candidate, survey.json

The surveyed cavern is a wide shallow dome (ceiling about y 25 under the city, floor about y -470), so every line
breaks out of the ceiling after roughly 100 blocks of rock and runs the rest of the way in the open.

usage: cartrain_survey_r66.py WORLD OUT_DIR [scan|search|refine|exact|all]
"""
import argparse, io, json, math, struct, sys, time, zlib
from collections import Counter, defaultdict
from pathlib import Path

import nbtlib
import numpy as np

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

REGION = 'dimensions/projectseele/geofront/region'
X0, Z0, NX, NZ = -1024, -512, 2048, 2048          # survey area (regions x -2..1, z -1..2)
Y0, NY, B = -608, 928, 4                          # y -608..319, bins of 4
CAV_LO, CAV_HI = -530, 60                         # window in which the cavern's open run is looked for
AIR, NATURAL, FLUID, SOFT, BUILT, LIGHT = 0, 1, 2, 3, 4, 5
NAT_NAMES = {'stone', 'granite', 'diorite', 'andesite', 'deepslate', 'tuff', 'calcite', 'dirt', 'coarse_dirt', 'rooted_dirt',
             'grass_block', 'podzol', 'mycelium', 'mud', 'clay', 'gravel', 'sand', 'red_sand', 'sandstone', 'red_sandstone',
             'bedrock', 'dripstone_block', 'smooth_basalt', 'basalt', 'blackstone', 'moss_block', 'amethyst_block',
             'budding_amethyst', 'snow_block', 'packed_ice', 'ice', 'blue_ice', 'obsidian', 'magma_block', 'terracotta',
             'dirt_path', 'farmland', 'packed_mud', 'suspicious_gravel', 'suspicious_sand', 'raw_iron_block',
             'raw_copper_block', 'infested_stone', 'infested_deepslate', 'netherrack', 'soul_sand', 'soul_soil'}
FLUID_NAMES = {'water', 'lava', 'bubble_column'}
SOFT_KEYS = ('leaves', '_log', '_wood', 'grass', 'fern', 'flower', 'sapling', 'vine', 'seagrass', 'kelp', 'lichen', 'moss_carpet',
             'dandelion', 'poppy', 'tulip', 'orchid', 'allium', 'bluet', 'daisy', 'lily', 'rose', 'bush', 'snow', 'sugar_cane',
             'bamboo', 'azalea', 'mushroom', 'roots', 'spore_blossom', 'dripleaf', 'pointed_dripstone', 'cornflower',
             'peony', 'lilac', 'sunflower', 'berry', 'pickle', 'coral', 'cobweb', 'propagule')
AIR_NAMES = {'air', 'cave_air', 'void_air'}


def category(name):
    b = name.split('[', 1)[0]
    ns, _, short = b.partition(':')
    if ns == 'minecraft':
        if short in AIR_NAMES: return AIR
        if short == 'light': return LIGHT
        if short in FLUID_NAMES: return FLUID
        if short in NAT_NAMES or short.endswith('_ore'): return NATURAL
        if 'waterlogged=true' in name and any(k in short for k in ('seagrass', 'kelp')): return FLUID
        if any(k in short for k in SOFT_KEYS) and 'stripped' not in short and 'planks' not in short: return SOFT
    return BUILT


def state_name(e):
    name = str(e['Name']); props = e.get('Properties')
    if props: name += '[' + ','.join(f'{k}={props[k]}' for k in sorted(props)) + ']'
    return name


def decode(bs, names, index):
    pal = [state_name(p) for p in bs['palette']]
    gid = np.array([index.setdefault(n, len(index)) for n in pal], np.int32)
    for n in pal:
        if index[n] >= len(names): names.append(n)
    data = bs.get('data')
    if data is None or len(pal) == 1: return np.full(4096, gid[0], np.int32)
    bits = max(4, math.ceil(math.log2(len(pal)))); per = 64 // bits
    words = np.array(data, dtype=np.int64).astype(np.uint64); at = np.arange(4096)
    v = ((words[at // per] >> ((at % per) * bits).astype(np.uint64)) & np.uint64((1 << bits) - 1)).astype(np.int64)
    return gid[v]


def chunk_ids(buf, i, names, index):
    """(NY, 16, 16) global ids for chunk slot i of a region buffer, or None when not generated."""
    loc = int.from_bytes(buf[4 * i:4 * i + 3], 'big')
    if not loc: return None
    ln = int.from_bytes(buf[loc * 4096:loc * 4096 + 4], 'big'); comp = buf[loc * 4096 + 4]
    raw = buf[loc * 4096 + 5:loc * 4096 + 4 + ln]
    root = nbtlib.File.parse(io.BytesIO(zlib.decompress(raw) if comp == 2 else raw))
    air = index.setdefault('minecraft:air', len(index))
    if air >= len(names): names.append('minecraft:air')
    out = np.full((NY, 16, 16), air, np.int32)
    for s in root.get('sections', []):
        sy = int(s['Y']) * 16 - Y0
        if 'block_states' not in s or sy < 0 or sy >= NY: continue
        out[sy:sy + 16] = decode(s['block_states'], names, index).reshape(16, 16, 16)
    return out


def best_runs(open_mask):
    """Per column (axis 1) of a (L, C) bool array: start and end (exclusive) of the longest True run."""
    L, C = open_mask.shape
    a = np.zeros((L + 2, C), np.int8); a[1:-1] = open_mask
    d = np.diff(a, axis=0).T                      # (C, L+1)
    sc, si = np.nonzero(d == 1); ec, ei = np.nonzero(d == -1)
    start = np.full(C, -1, np.int32); end = np.full(C, -1, np.int32)
    if len(sc):
        length = ei - si
        order = np.lexsort((length, sc))
        sc, si, ei = sc[order], si[order], ei[order]
        last = np.r_[sc[1:] != sc[:-1], True]
        start[sc[last]] = si[last]; end[sc[last]] = ei[last]
    return start, end


def scan_region(args):
    world, rx, rz = args
    p = Path(world) / REGION / f'r.{rx}.{rz}.mca'
    names, index, cats = [], {}, []
    n = 512 // B; nyb = NY // B
    bins = np.zeros((4, nyb, n, n), np.uint8)       # open, built, fluid, soft
    cols = {k: np.full((512, 512), -9999, np.int16) for k in ('surf', 'ceil', 'floor', 'floor_solid', 'ceil_nat')}
    ids2d = {k: np.zeros((512, 512), np.int32) for k in ('surf_id', 'floor_id', 'ceil_id')}
    gen = np.zeros((512, 512), bool)
    if not p.exists(): return rx, rz, names, bins, cols, ids2d, gen
    buf = p.read_bytes()
    if len(buf) < 8192: return rx, rz, names, bins, cols, ids2d, gen
    lo, hi = CAV_LO - Y0, CAV_HI - Y0
    for i in range(1024):
        lx, lz = i & 31, i >> 5
        ids = chunk_ids(buf, i, names, index)
        if ids is None: continue
        while len(cats) < len(names): cats.append(category(names[len(cats)]))
        C = np.array(cats, np.uint8)[ids]             # (NY, 16, 16)
        bx, bz = lx * 16 // B, lz * 16 // B
        r = C.reshape(nyb, B, 16 // B, B, 16 // B, B)
        for k, cs in enumerate(((AIR, LIGHT), (BUILT,), (FLUID,), (SOFT,))):
            m = np.isin(r, cs).sum(axis=(1, 3, 5))
            bins[k, :, bz:bz + 16 // B, bx:bx + 16 // B] = m
        flat = C.reshape(NY, 256); fid = ids.reshape(NY, 256)
        solid = (flat == NATURAL) | (flat == BUILT) | (flat == FLUID)
        top = NY - 1 - np.argmax(solid[::-1], axis=0); has = solid.any(axis=0)
        sl = (slice(lz * 16, lz * 16 + 16), slice(lx * 16, lx * 16 + 16))
        cols['surf'][sl] = np.where(has, top + Y0, -9999).reshape(16, 16)
        ids2d['surf_id'][sl] = fid[top, np.arange(256)].reshape(16, 16)
        op = (flat[lo:hi] == AIR) | (flat[lo:hi] == LIGHT)
        st, en = best_runs(op)
        ok = (en - st) >= 20
        ar = np.arange(256)
        under = np.clip(st + lo - 1, 0, NY - 1); over = np.clip(en + lo, 0, NY - 1)
        cols['floor'][sl] = np.where(ok, under + Y0, -9999).reshape(16, 16)      # first non-air below (treetops count)
        cols['ceil'][sl] = np.where(ok, over + Y0, -9999).reshape(16, 16)        # first non-air above (hanging city counts)
        ids2d['floor_id'][sl] = fid[under, ar].reshape(16, 16)
        ids2d['ceil_id'][sl] = fid[over, ar].reshape(16, 16)
        # floor below foliage, and natural rock above the run
        yy = np.arange(NY)[:, None]
        last_hard = np.maximum.accumulate(np.where(solid, yy, -1), axis=0)
        next_nat = np.minimum.accumulate(np.where(flat == NATURAL, yy, 99999)[::-1], axis=0)[::-1]
        fs = np.where(ok & (last_hard[under, ar] >= 0), last_hard[under, ar] + Y0, -9999)
        cn = np.where(ok & (next_nat[over, ar] < NY), next_nat[over, ar] + Y0, -9999)
        cols['floor_solid'][sl] = fs.reshape(16, 16); cols['ceil_nat'][sl] = cn.reshape(16, 16)
        gen[sl] = True
    return rx, rz, names, bins, cols, ids2d, gen


def scan(world, cache):
    cache.mkdir(parents=True, exist_ok=True)
    jobs = [(str(world), rx, rz) for rx in range(X0 // 512, (X0 + NX) // 512) for rz in range(Z0 // 512, (Z0 + NZ) // 512)]
    names, index = [], {}
    nyb = NY // B
    bins = np.zeros((4, nyb, NZ // B, NX // B), np.uint8)
    cols = {k: np.full((NZ, NX), -9999, np.int16) for k in ('surf', 'ceil', 'floor', 'floor_solid', 'ceil_nat')}
    ids2d = {k: np.zeros((NZ, NX), np.int32) for k in ('surf_id', 'floor_id', 'ceil_id')}
    gen = np.zeros((NZ, NX), bool)
    t = time.time()
    # One process: the frpy venv launcher cannot spawn worker processes (about 15 s per region).
    if True:
        for rx, rz, nm, b, c, i2, g in map(scan_region, jobs):
            remap = np.array([index.setdefault(n, len(index)) for n in nm] or [0], np.int32)
            for n in nm:
                if index[n] >= len(names): names.append(n)
            ox, oz = rx * 512 - X0, rz * 512 - Z0
            bins[:, :, oz // B:(oz + 512) // B, ox // B:(ox + 512) // B] = b
            for k in cols: cols[k][oz:oz + 512, ox:ox + 512] = c[k]
            for k in ids2d: ids2d[k][oz:oz + 512, ox:ox + 512] = remap[i2[k]] if len(nm) else 0
            gen[oz:oz + 512, ox:ox + 512] = g
            print(f'region {rx},{rz} done {time.time() - t:.0f}s', flush=True)
    np.save(cache / 'bins.npy', bins)
    for k, v in {**cols, **ids2d}.items(): np.save(cache / f'{k}.npy', v)
    np.save(cache / 'gen.npy', gen)
    (cache / 'names.json').write_text(json.dumps(names), 'utf8')


def npjson(o):
    if isinstance(o, np.integer): return int(o)
    if isinstance(o, np.floating): return float(o)
    if isinstance(o, np.ndarray): return o.tolist()
    if isinstance(o, np.bool_): return bool(o)
    raise TypeError(type(o))


def load(cache):
    d = {k: np.load(cache / f'{k}.npy') for k in ('bins', 'surf', 'ceil', 'floor', 'floor_solid', 'ceil_nat', 'surf_id',
                                                     'floor_id', 'ceil_id', 'gen')}
    d['names'] = json.loads((cache / 'names.json').read_text('utf8'))
    return d


# ---------------------------------------------------------------- search

STATION_LEN, STATION_W, STATION_H = 60, 20, 12
TUNNEL_HALF, TUNNEL_H = 6, 10
FLOOR_TARGET = -466
CY0, CY1 = (CAV_LO - Y0) // B, (CAV_HI - Y0) // B + 1      # bin rows kept for the cavern mask


def cavern_mask(bins):
    """Bins of the one big GeoFront void: fully open bins, eroded 8 blocks to cut shafts and tunnels off, largest
    connected piece, grown back."""
    from scipy import ndimage
    op = bins[0, CY0:CY1] == B ** 3
    core = ndimage.binary_erosion(op, structure=np.ones((3, 3, 3), bool), iterations=2)
    lab, n = ndimage.label(core)
    sizes = np.bincount(lab.ravel()); sizes[0] = 0
    main = lab == sizes.argmax()
    cav = ndimage.binary_dilation(main, structure=np.ones((3, 3, 3), bool), iterations=2) & op
    full = np.zeros(bins.shape[1:], bool); full[CY0:CY1] = cav
    return full


def floor_roads(d, cats, names):
    """Columns of GeoFront floor road (asphalt on the cavern floor) plus the planned road polylines."""
    from geofront_roads_r66 import ROUTES, line
    asph = np.array(['asphalt' in n for n in names])
    fid = d['floor_id']
    m = asph[fid] & (d['floor'] < -380) & (d['floor'] > -520)
    for poly in ROUTES.values():
        for x, z, px, pz in line(poly):
            for o in range(-4, 5):
                cx, cz = int(math.floor(x + px * o)) - X0, int(math.floor(z + pz * o)) - Z0
                if 0 <= cx < NX and 0 <= cz < NZ: m[cz, cx] = True
    return m


def surface_roads(d, names):
    asph = np.array([('asphalt' in n) for n in names])
    return asph[d['surf_id']] & (d['surf'] > 40)


class Ctx:
    def __init__(self, world, cache):
        from scipy import ndimage
        self.world = Path(world)
        d = load(cache); self.d = d; names = d['names']; self.names = names
        self.cats = np.array([category(n) for n in names], np.uint8)
        bins = d['bins']
        self.open = bins[0]; self.built = bins[1]; self.fluid = bins[2]; self.soft = bins[3]
        t = time.time(); self.cav = cavern_mask(bins); print(f'cavern mask {time.time() - t:.0f}s, {self.cav.sum()} bins', flush=True)
        self.surf = d['surf'].astype(np.int32); self.fs = d['floor_solid'].astype(np.int32)
        self.ceil = d['ceil'].astype(np.int32); self.gen = d['gen']
        self.scat = self.cats[d['surf_id']]; self.fcat = self.cats[d['floor_id']]
        self.sroad = surface_roads(d, names)
        self.froad = floor_roads(d, self.cats, names)
        self.froad_dist = ndimage.distance_transform_edt(~self.froad)
        self.cav_cols = (self.ceil - d['floor'] > 100) & (d['floor'] < -380)
        prot, shelters = protected_cells_safe(self.world)
        pm = np.zeros((NZ, NX), bool)
        for x, y, z in prot:
            if 0 <= x - X0 < NX and 0 <= z - Z0 < NZ and 60 <= y <= 130: pm[z - Z0, x - X0] = True
        self.prot2d = pm; self.prot = prot

    # vectorised look-ups; out of area counts as solid rock
    def bin_index(self, x, y, z):
        bx = (np.floor(x).astype(np.int64) - X0) // B; bz = (np.floor(z).astype(np.int64) - Z0) // B
        by = (np.floor(y).astype(np.int64) - Y0) // B
        ok = (bx >= 0) & (bx < NX // B) & (bz >= 0) & (bz < NZ // B) & (by >= 0) & (by < NY // B)
        return np.clip(by, 0, NY // B - 1), np.clip(bz, 0, NZ // B - 1), np.clip(bx, 0, NX // B - 1), ok

    def col(self, arr, x, z, fill=-9999):
        cx = np.floor(x).astype(np.int64) - X0; cz = np.floor(z).astype(np.int64) - Z0
        ok = (cx >= 0) & (cx < NX) & (cz >= 0) & (cz < NZ)
        v = arr[np.clip(cz, 0, NZ - 1), np.clip(cx, 0, NX - 1)]
        return np.where(ok, v, fill)


def protected_cells_safe(world):
    from tokyo3_plates_r66 import protected_cells
    try:
        return protected_cells(world)
    except Exception as e:                       # noqa: BLE001
        print('protected cells unreadable:', e); return set(), []


STEP = 2.0
GRID = 16                                   # entrance sampling (blocks)
ENT_BOX = (-560, -360, 560, 900)            # x0, z0, x1, z1 of surface entrances considered
THETA_O_MIN = 15.0
LAT = np.array([-6, -3, 0, 3, 6], float)
VERT = np.array([0, 3, 6, 9], float)


def trace_lines(c, px, pz, ys, phis, theta_t):
    """Tunnel part of many lines from one surface station entrance. Returns per line: portal sample index (or -1),
    built score in the tunnel, void score (open bins outside the cavern), station conflicts."""
    n_s = int((STATION_LEN + (ys - FLOOR_TARGET) / math.tan(math.radians(theta_t))) / STEP) + 2
    s = np.arange(n_s) * STEP                                         # horizontal distance from the entrance
    ux, uz = np.cos(phis)[:, None], np.sin(phis)[:, None]
    cx = px + 0.5 + ux * s; cz = pz + 0.5 + uz * s                    # (L, S)
    rail = np.where(s <= STATION_LEN, ys, ys - (s - STATION_LEN) * math.tan(math.radians(theta_t)))[None, :].repeat(len(phis), 0)
    # cavern test at the centre, mid height
    by, bz, bx, ok = c.bin_index(cx, rail + 5, cz)
    incav = c.cav[by, bz, bx] & ok
    incav[:, :int(STATION_LEN / STEP)] = False
    first = np.where(incav.any(1), incav.argmax(1), -1)
    # envelope points
    X = cx[:, :, None, None] + (-uz)[:, :, None, None] * LAT[None, None, :, None]
    Z = cz[:, :, None, None] + ux[:, :, None, None] * LAT[None, None, :, None]
    Y = rail[:, :, None, None] + VERT[None, None, None, :]
    X, Z, Y = np.broadcast_arrays(X, Z, Y)
    by, bz, bx, ok = c.bin_index(X, Y, Z)
    built = np.where(ok, c.built[by, bz, bx], 0).astype(np.int32)
    opn = np.where(ok, c.open[by, bz, bx], 0).astype(np.int32)
    cav = c.cav[by, bz, bx] & ok
    tunnel = (np.arange(n_s)[None, :] < np.where(first < 0, n_s, first)[:, None]) & (s[None, :] > STATION_LEN)
    # below the ground surface only: the portal cutting at the top is open air by design
    surf = c.col(c.surf, cx, cz)
    under = Y + 0 < surf[:, :, None, None] - 1
    tb = (built * tunnel[:, :, None, None] * under).sum((2, 3)).sum(1) / 8.0       # ~8 samples per bin
    tv = (((opn > 32) & ~cav) * tunnel[:, :, None, None] * under).sum((2, 3)).sum(1) / 8.0
    return dict(s=s, cx=cx, cz=cz, rail=rail, first=first, tunnel_built=tb, tunnel_void=tv, n_s=n_s)


def station_surface(c, px, pz, ys, phi):
    """Built columns, protected columns and the highest ground inside the 20 x 60 surface station box."""
    ux, uz = math.cos(phi), math.sin(phi)
    a = np.arange(0, STATION_LEN, 2.0); b = np.arange(-STATION_W / 2, STATION_W / 2 + 0.1, 2.0)
    A, Bb = np.meshgrid(a, b)
    X = px + 0.5 + ux * A - uz * Bb; Z = pz + 0.5 + uz * A + ux * Bb
    sy = c.col(c.surf, X, Z); sc = c.col(c.scat, X, Z, 0)
    built = ((sc == BUILT) & (sy > ys) & (sy < ys + STATION_H + 30)).sum()
    prot = c.col(c.prot2d, X, Z, False).sum()
    return int(built), int(prot), int(sy.max())


def open_track(c, L, k, theta_t):
    """Steepest open slope (<= tunnel slope, >= 10 deg) whose landing gives a floor station next to a floor road."""
    s, cx, cz, rail = L['s'], L['cx'][k], L['cz'][k], L['rail'][k]
    p = L['first'][k]
    if p < 0: return None
    yp = rail[p]; sp = s[p]
    ux = (cx[1] - cx[0]) / STEP; uz = (cz[1] - cz[0]) / STEP
    far = sp + (yp - FLOOR_TARGET) / math.tan(math.radians(THETA_O_MIN)) + STATION_LEN + 20
    ss = np.arange(sp, far, STEP); X = cx[0] + ux * (ss - s[0]); Z = cz[0] + uz * (ss - s[0])
    fl = c.col(c.fs, X, Z, 10 ** 4).astype(float); fc = c.col(c.fcat, X, Z, BUILT)
    rd = c.col(c.froad_dist, X, Z, 999.0)
    best = None
    for th in np.arange(theta_t, THETA_O_MIN - 0.01, -2.5):
        y = yp - (ss - sp) * math.tan(math.radians(th))
        hit = np.nonzero(y <= fl + 1)[0]
        if not len(hit): continue
        q = hit[0]; n60 = int(STATION_LEN / STEP)
        if q + n60 >= len(ss): continue
        seg = fl[q:q + n60]; yf = y[q]
        if fc[q:q + n60].tolist().count(FLUID) > 2: continue
        if seg.max() - seg.min() > 10 or abs(np.median(seg) + 1 - yf) > 6: continue
        if rd[q + n60 - 1] > 14 and rd[q:q + n60].min() > 8: continue
        best = (th, q, yf); break
    if best is None: return None
    th, q, yf = best
    seg_s = ss[:q]; y = yp - (seg_s - sp) * math.tan(math.radians(th))
    Xc = cx[0] + ux * (seg_s - s[0]); Zc = cz[0] + uz * (seg_s - s[0])
    X = Xc[:, None, None] + (-uz) * LAT[None, :, None]; Z = Zc[:, None, None] + ux * LAT[None, :, None]
    Y = y[:, None, None] + VERT[None, None, :]
    X, Z, Y = np.broadcast_arrays(X, Z, Y)
    by, bz, bx, ok = c.bin_index(X, Y, Z)
    obstruct = np.where(ok, B ** 3 - c.open[by, bz, bx].astype(np.int32) - c.soft[by, bz, bx], 64)   # trees can go
    blt = np.where(ok, c.built[by, bz, bx], 0).astype(np.int32)
    # margin: anything built within 9 blocks sideways or 4 above / 3 below
    MX = Xc[:, None, None] + (-uz) * np.array([-10, 10.])[None, :, None]; MZ = Zc[:, None, None] + ux * np.array([-10, 10.])[None, :, None]
    MY = y[:, None, None] + np.array([-3, 5, 13.])[None, None, :]
    MX, MZ, MY = np.broadcast_arrays(MX, MZ, MY)
    by, bz, bx, ok = c.bin_index(MX, MY, MZ)
    near = np.where(ok, c.built[by, bz, bx], 0).astype(np.int32)
    # floor station box: built cells above the floor level
    qs = ss[q:q + int(STATION_LEN / STEP)]
    FX = cx[0] + ux * (qs - s[0]); FZ = cz[0] + uz * (qs - s[0])
    bb = np.arange(-10, 10.1, 3.0)
    FX = FX[:, None, None] + (-uz) * bb[None, :, None]; FZ = FZ[:, None, None] + ux * bb[None, :, None]
    FY = yf + np.array([1, 5, 9.])[None, None, :] + 0 * FX
    FX, FZ, FY = np.broadcast_arrays(FX, FZ, FY)
    by, bz, bx, ok = c.bin_index(FX, FY, FZ)
    fbuilt = np.where(ok, c.built[by, bz, bx], 0).astype(np.int32)
    return dict(theta_o=float(th), s_portal=float(sp), y_portal=float(yp), s_land=float(ss[q]), y_floor=float(yf),
                open_obstruct=float(obstruct.sum() / 8.0), open_built=float(blt.sum() / 8.0), near_built=float(near.sum() / 4.0),
                floor_built=float(fbuilt.sum() / 4.0), floor_road_dist=float(rd[q + int(STATION_LEN / STEP) - 1]))


def candidate_entrances(c, grid):
    """Surface road columns (one per grid cell), with the street level."""
    zz, xx = np.nonzero(c.sroad)
    out = {}
    for z, x in zip(zz, xx):
        key = (x // grid, z // grid)
        if key not in out: out[key] = (x + X0, z + Z0, int(c.surf[z, x]) + 1)
    return list(out.values())


def search(world, out, cache):
    c = Ctx(world, cache)
    ents = candidate_entrances(c, GRID)
    # Tokyo-3 and its edge only (the cavern runs under the whole survey area; the ceiling is 55-200 below ground)
    ents = [e for e in ents if ENT_BOX[0] <= e[0] <= ENT_BOX[2] and ENT_BOX[1] <= e[1] <= ENT_BOX[3]]
    print('entrances', len(ents), flush=True)
    results = []; t = time.time()
    for n, (px, pz, ys) in enumerate(ents):
        results += evaluate(c, px, pz, ys, np.arange(0, 360, 5.0), (25.0, 30.0, 35.0, 40.0))
        if n % 25 == 0: print(f'{n}/{len(ents)} entrances, {len(results)} lines, {time.time() - t:.0f}s', flush=True)
    (out / 'search_lines.json').write_text(json.dumps(results, default=npjson), 'utf8')
    print('lines', len(results))


# ---------------------------------------------------------------- exact check

class Blocks:
    """Whole-chunk id arrays for the exact pass (same decoder as the scan)."""
    def __init__(self, world):
        self.world = Path(world); self.names, self.index = [], {}; self.chunks = {}; self.bufs = {}

    def chunk(self, cx, cz):
        k = (cx, cz)
        if k not in self.chunks:
            rk = (cx >> 5, cz >> 5)
            if rk not in self.bufs:
                p = self.world / REGION / f'r.{rk[0]}.{rk[1]}.mca'
                self.bufs[rk] = p.read_bytes() if p.exists() else b''
            buf = self.bufs[rk]
            self.chunks[k] = chunk_ids(buf, (cx & 31) + (cz & 31) * 32, self.names, self.index) if len(buf) >= 8192 else None
        return self.chunks[k]

    def get(self, x, y, z):
        a = self.chunk(x >> 4, z >> 4)
        if a is None or not (Y0 <= y < Y0 + NY): return 'unknown'
        return self.names[a[y - Y0, z & 15, x & 15]]


def profile(r):
    """Rail top y as a function of horizontal distance s from the surface station entrance."""
    tt, to = math.tan(math.radians(r['theta_t'])), math.tan(math.radians(r['theta_o']))
    sp, yp, sl, yf, ys = r['s_portal'], r['y_portal'], r['s_land'], r['y_floor'], r['ys']
    def y(s):
        if s <= STATION_LEN: return ys
        if s <= sp: return ys - (s - STATION_LEN) * tt
        if s <= sl: return yp - (s - sp) * to
        return yf
    return y


def part_of(r, s):
    if s < STATION_LEN: return 'surface station'
    if s < r.get('s_rock', r['s_portal']): return 'tunnel'
    if s < r['s_land']: return 'open track'
    return 'floor station'


def mtr_paths(world):
    import glob
    from rails import path
    from stations import unpack as mp_unpack
    pts = []
    for f in glob.glob(str(Path(world) / 'mtr/projectseele/geofront/rails/*/*')):
        try:
            dd = mp_unpack(open(f, 'rb').read())[0]
        except Exception:                        # noqa: BLE001
            continue
        mode = dd.get('transportMode', '')
        for x, z, y in path(dd): pts.append((x, z, y, mode))
    return pts


def exact(c, r, blocks, mtr):
    """Every cell of the station boxes and the 12 x 10 envelope, block by block."""
    yfun = profile(r)
    phi = math.radians(r['bearing']); ux, uz = math.cos(phi), math.sin(phi)
    px, pz = r['px'] + 0.5, r['pz'] + 0.5
    total = r['s_land'] + STATION_LEN
    xs = [px, px + ux * total]; zs = [pz, pz + uz * total]
    x0, x1 = int(min(xs)) - 12, int(max(xs)) + 12; z0, z1 = int(min(zs)) - 12, int(max(zs)) + 12
    built = Counter(); where = defaultdict(list); voids = Counter(); prot_hits = 0; cells = 0
    natural_cells = Counter()
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            dx, dz = x + 0.5 - px, z + 0.5 - pz
            s = dx * ux + dz * uz; b = -dx * uz + dz * ux
            if s < 0 or s > total: continue
            part = part_of(r, s)
            half = STATION_W / 2 if 'station' in part else TUNNEL_HALF
            if abs(b) > half: continue
            h = STATION_H if 'station' in part else TUNNEL_H
            y0 = int(math.floor(yfun(s)))
            for y in range(y0, y0 + h):
                st = blocks.get(x, y, z); cat = category(st) if st != 'unknown' else NATURAL
                cells += 1
                if (x, y, z) in c.prot: prot_hits += 1
                if cat == BUILT or cat == LIGHT:
                    bn = st.split('[', 1)[0]; built[(part, bn)] += 1; where[(part, bn)].append((x, y, z))
                elif cat == AIR and part == 'tunnel':
                    inside = 0 <= x - X0 < NX and 0 <= z - Z0 < NZ
                    surf = c.surf[z - Z0, x - X0] if inside else 999
                    ceil = c.ceil[z - Z0, x - X0] if inside else -9999
                    if ceil <= y < surf - 1: voids[(int(s) // 20 * 20)] += 1     # air inside the rock, not cavern air
                elif cat in (NATURAL, FLUID, SOFT) and part == 'open track':
                    natural_cells[st.split('[', 1)[0]] += 1
    groups = []
    for (part, bn), n in sorted(built.items(), key=lambda kv: -kv[1]):
        pts = np.array(where[(part, bn)])
        groups.append(dict(part=part, block=bn, cells=n, x=[int(pts[:, 0].min()), int(pts[:, 0].max())],
                           y=[int(pts[:, 1].min()), int(pts[:, 1].max())], z=[int(pts[:, 2].min()), int(pts[:, 2].max())]))
    # MTR rails through the envelope (rails are not blocks between their nodes)
    rails = Counter()
    for x, z, y, mode in mtr:
        dx, dz = x - px, z - pz
        s = dx * ux + dz * uz
        if s < 0 or s > total: continue
        b = -dx * uz + dz * ux
        part = part_of(r, s); half = (STATION_W / 2 if 'station' in part else TUNNEL_HALF) + 2
        if abs(b) > half: continue
        yr = yfun(s)
        if yr - 3 <= y <= yr + (STATION_H if 'station' in part else TUNNEL_H) + 2: rails[(part, mode, int(s) // 10 * 10)] += 1
    return dict(cells=cells, built_cells=sum(built.values()), built=groups, void_cells_tunnel=sum(voids.values()),
                voids_by_s=dict(sorted(voids.items())), open_track_solid=dict(natural_cells), protected_hits=prot_hits,
                mtr_rail_samples=[dict(part=p, mode=m, s=s, n=n) for (p, m, s), n in sorted(rails.items())])


def clearance(c, r, blocks, reach=16):
    """Least gap (blocks, Chebyshev outside the 12 x 10 envelope) between the open track and anything built,
    with the nearest such block; every 2 blocks along, every cell within `reach` of the envelope."""
    yfun = profile(r); phi = math.radians(r['bearing']); ux, uz = math.cos(phi), math.sin(phi)
    px, pz = r['px'] + 0.5, r['pz'] + 0.5
    best = (reach + 1, None)
    for s in np.arange(r['s_rock'] + 20, r['s_land'] - 2, 2.0):      # the first 20 pass the cut ceiling skin
        y0 = int(math.floor(yfun(s)))
        fl = c.col(c.fs, np.array([px + ux * s]), np.array([pz + uz * s]))[0]
        if y0 - fl < 20: continue                    # final approach to the floor station: floor roads are expected
        for b in range(-TUNNEL_HALF - reach, TUNNEL_HALF + reach + 1):
            gb = max(0, abs(b) - TUNNEL_HALF)
            if gb >= best[0]: continue
            x = int(math.floor(px + ux * s - uz * b)); z = int(math.floor(pz + uz * s + ux * b))
            for dy in range(-reach, TUNNEL_H + reach):
                g = max(gb, -dy if dy < 0 else max(0, dy - TUNNEL_H + 1))
                if g >= best[0]: continue
                st = blocks.get(x, y0 + dy, z)
                if st != 'unknown' and category(st) in (BUILT, LIGHT):
                    best = (g, dict(block=st.split('[', 1)[0], x=x, y=y0 + dy, z=z, s=float(s)))
    return dict(gap=best[0] if best[1] else f'>{reach}', nearest=best[1])


def neighbours(c, r, blocks, radius=40):
    """Named built things near the line: block names within `radius` of the centre line, sampled every 4 blocks."""
    yfun = profile(r); phi = math.radians(r['bearing']); ux, uz = math.cos(phi), math.sin(phi)
    px, pz = r['px'] + 0.5, r['pz'] + 0.5; total = r['s_land'] + STATION_LEN
    seen = Counter()
    for s in np.arange(0, total, 4.0):
        yr = yfun(s)
        for b in range(-radius, radius + 1, 4):
            x = int(math.floor(px + ux * s - uz * b)); z = int(math.floor(pz + uz * s + ux * b))
            for dy in range(-8, 24, 4):
                st = blocks.get(x, int(yr) + dy, z)
                if st != 'unknown' and category(st) == BUILT: seen[(part_of(r, s), st.split('[', 1)[0])] += 1
    return [dict(part=p, block=bn, samples=n) for (p, bn), n in seen.most_common(25)]


def rock_breakout(c, r):
    """First distance at which the whole 10-tall envelope is below the cavern ceiling skin (hanging buildings do not
    count as ceiling: passing them is open-track conflict), and the skin height there."""
    yfun = profile(r); phi = math.radians(r['bearing']); ux, uz = math.cos(phi), math.sin(phi)
    for s in np.arange(STATION_LEN, r['s_land'], 1.0):
        X = np.array([r['px'] + 0.5 + ux * s]); Z = np.array([r['pz'] + 0.5 + uz * s])
        cl, cn = c.col(c.ceil, X, Z)[0], c.col(c.d['ceil_nat'].astype(np.int32), X, Z)[0]
        skin = cl if cn - cl <= 6 else cn - 3
        if cl > -9000 and yfun(s) + TUNNEL_H - 1 < skin: return float(s), float(yfun(s)), int(skin)
    return r['s_portal'], r['y_portal'], None


def crossings(c, r):
    """Where the line passes over GeoFront floor roads (incl. lake viaducts at y -462) and what lies under the open
    track: lake / built / ground, and the least height of the rail above the floor."""
    from geofront_roads_r66 import ROUTES, line as road_line
    yfun = profile(r); phi = math.radians(r['bearing']); ux, uz = math.cos(phi), math.sin(phi)
    px, pz = r['px'] + 0.5, r['pz'] + 0.5
    out = []
    for name, poly in ROUTES.items():
        best = None
        for x, z, _, _ in road_line(poly):
            dx, dz = x - px, z - pz; s = dx * ux + dz * uz; b = -dx * uz + dz * ux
            if 0 <= s <= r['s_land'] + STATION_LEN and abs(b) < 8:
                h = yfun(s) - c.col(c.fs, np.array([x]), np.array([z]))[0]
                if best is None or h < best[2]: best = (round(x), round(z), round(float(h)), part_of(r, s))
        if best: out.append(dict(road=name, x=best[0], z=best[1], rail_above_floor=best[2], part=best[3]))
    ss = np.arange(r['s_portal'], r['s_land'], 2.0)
    X = px + ux * ss; Z = pz + uz * ss
    fc = c.col(c.fcat, X, Z, 0); fl = c.col(c.fs, X, Z)
    rail = np.array([yfun(s) for s in ss])
    under = dict(lake=int((fc == FLUID).sum() * 2), built=int((fc == BUILT).sum() * 2), ground=int(np.isin(fc, (NATURAL, SOFT)).sum() * 2))
    return out, under


def along(c, r, step=2.0):
    """Centre-line profile: ground surface, cavern ceiling underside, cavern floor, rail."""
    yfun = profile(r); phi = math.radians(r['bearing']); ux, uz = math.cos(phi), math.sin(phi)
    total = r['s_land'] + STATION_LEN + 40
    ss = np.arange(-40, total, step)
    X = r['px'] + 0.5 + ux * ss; Z = r['pz'] + 0.5 + uz * ss
    return dict(s=ss.tolist(), surf=c.col(c.surf, X, Z).tolist(), ceil=c.col(c.ceil, X, Z).tolist(),
                floor=c.col(c.fs, X, Z).tolist(), cav=c.col(c.cav_cols, X, Z, False).astype(int).tolist(),
                rail=[yfun(max(0.0, min(s, r['s_land'] + STATION_LEN))) for s in ss])


# ---------------------------------------------------------------- render

COLOURS = ['#ff3b30', '#00c7ff', '#ffcc00', '#b45cff', '#34c759']


def station_corners(px, pz, phi, s0, half):
    ux, uz = math.cos(phi), math.sin(phi)
    pts = []
    for a, b in ((s0, -half), (s0 + STATION_LEN, -half), (s0 + STATION_LEN, half), (s0, half)):
        pts.append((px + ux * a - uz * b, pz + uz * a + ux * b))
    return pts


def render_top(c, cands, path, area=(-760, -360, 520, 1120), mtr=None):
    import matplotlib; matplotlib.use('Agg')
    import matplotlib.pyplot as plt
    from geofront_roads_r66 import ROUTES
    from tokyo3_ring_r66 import RING
    ax0, az0, ax1, az1 = area
    sl = (slice(az0 - Z0, az1 - Z0), slice(ax0 - X0, ax1 - X0))
    img = np.zeros((az1 - az0, ax1 - ax0, 3), float)
    cav = c.cav_cols[sl]; fl = c.fs[sl].astype(float); fcat = c.fcat[sl]
    shade = np.clip((fl + 500) / 150, 0, 1)
    img[cav] = (np.stack([0.10 + 0.18 * shade, 0.16 + 0.22 * shade, 0.12 + 0.12 * shade], -1))[cav]
    img[cav & (fcat == FLUID)] = (0.10, 0.20, 0.45)
    img[cav & (fcat == BUILT)] = (0.55, 0.50, 0.44)
    hang = cav & (c.d['ceil_nat'][sl] - c.ceil[sl] > 6)
    img[hang] = img[hang] * 0.4 + np.array([0.75, 0.25, 0.65]) * 0.6
    sc = c.scat[sl]; road = c.sroad[sl]; gen = c.gen[sl]
    ov = np.zeros_like(img); a = np.zeros(img.shape[:2])
    ov[sc == BUILT] = (0.85, 0.85, 0.85); a[sc == BUILT] = 0.12
    ov[road] = (1.0, 0.85, 0.3); a[road] = 0.2
    img = img * (1 - a[..., None]) + ov * a[..., None]
    img[~gen] = (0.03, 0.03, 0.03)
    fig, ax = plt.subplots(figsize=(13, 15), dpi=110)
    ax.imshow(img, extent=(ax0, ax1, az1, az0), interpolation='nearest')
    for name, poly in ROUTES.items():
        xs, zs = zip(*poly); ax.plot(xs, zs, color='white', lw=2.2, alpha=0.9, label='GeoFront floor roads' if name == 'trunk' else None)
    xs, zs = zip(*RING); ax.plot(xs, zs, color='#ffb000', lw=1.2, ls='--', alpha=0.8, label='surface ring road (deck y 94)')
    if mtr:
        m = np.array([(x, z) for x, z, y, mode in mtr[::3] if y < 40 and mode == 'TRAIN' and ax0 < x < ax1 and az0 < z < az1])
        if len(m): ax.scatter(m[:, 0], m[:, 1], s=0.3, color='#7fdcff', alpha=0.6, label='MTR track below y 40 (in/under the cavern)')
    for i, r in enumerate(cands):
        col = COLOURS[i % len(COLOURS)]; phi = math.radians(r['bearing']); ux, uz = math.cos(phi), math.sin(phi)
        def P(s): return r['px'] + 0.5 + ux * s, r['pz'] + 0.5 + uz * s
        a0, a1, a2, a3 = P(STATION_LEN), P(r['s_rock']), P(r['s_land']), P(r['s_land'] + STATION_LEN)
        ax.plot([a0[0], a1[0]], [a0[1], a1[1]], color=col, lw=3, ls=(0, (2, 1)))
        ax.plot([a1[0], a2[0]], [a1[1], a2[1]], color=col, lw=3, label=f"{r['name']}: {r['label']}")
        for s0 in (0, r['s_land']):
            pts = station_corners(r['px'] + 0.5, r['pz'] + 0.5, phi, s0, STATION_W / 2)
            xs, zs = zip(*(pts + pts[:1])); ax.fill(xs, zs, color=col, alpha=0.55); ax.plot(xs, zs, color='black', lw=0.8)
        ax.plot(*a1, marker='o', ms=9, mfc='none', mec=col, mew=2)
        ax.annotate(r['name'], P(0), color=col, fontsize=12, weight='bold', xytext=(6, -6), textcoords='offset points')
    ax.set_xlim(ax0, ax1); ax.set_ylim(az1, az0)
    ax.set_xlabel('x'); ax.set_ylabel('z (south down)')
    ax.set_title('Car train candidates: dashed = tunnel, solid = open-cavern track, boxes = stations, ring = portal\n'
                 'dark green/grey = GeoFront floor (lighter = higher), blue = lake, magenta = hanging city, '
                 'faint yellow/grey = surface roads/buildings', fontsize=9)
    ax.legend(loc='lower left', fontsize=8, framealpha=0.85)
    fig.tight_layout(); fig.savefig(path); plt.close(fig)


def render_profile(c, r, prof, path):
    import matplotlib; matplotlib.use('Agg')
    import matplotlib.pyplot as plt
    s = np.array(prof['s']); surf = np.array(prof['surf'], float); ceil = np.array(prof['ceil'], float)
    floor = np.array(prof['floor'], float); cav = np.array(prof['cav'], bool); rail = np.array(prof['rail'], float)
    surf[surf < -9000] = np.nan; ceil[~cav] = np.nan; floor[~cav] = np.nan
    fig, ax = plt.subplots(figsize=(14, 6.5), dpi=110)
    ax.fill_between(s, -560, np.where(cav, floor, np.nan), color='#6b5b45', alpha=0.9, lw=0)
    ax.fill_between(s, np.where(cav, ceil, np.nan), np.nan_to_num(surf, nan=80), color='#8a8a80', alpha=0.85, lw=0)
    ax.fill_between(s, -560, np.where(~cav, np.nan_to_num(surf, nan=80), np.nan), color='#8a8a80', alpha=0.85, lw=0)
    ax.plot(s, surf, color='#3a7d2c', lw=1.5, label='ground surface (top block)')
    ax.plot(s, ceil, color='#c060c0', lw=1.2, label='cavern ceiling underside (hanging city included)')
    ax.plot(s, floor, color='#4a3218', lw=1.2, label='cavern floor')
    ax.fill_between(s, rail, rail + TUNNEL_H, color=COLOURS[r['idx'] % len(COLOURS)], alpha=0.45, lw=0)
    ax.plot(s, rail, color='black', lw=1.6, label='rail / platform level (band = 10-tall envelope)')
    marks = [(STATION_LEN, 'tunnel portal (city)'), (r['s_rock'], 'breaks into cavern'), (r['s_land'], 'floor station')]
    if abs(r['s_portal'] - r['s_rock']) > 8 and r['theta_o'] != r['theta_t']: marks.append((r['s_portal'], 'slope change'))
    for xv, lab in marks:
        ax.axvline(xv, color='k', ls=':', lw=0.8); ax.text(xv + 4, -300, lab, fontsize=8, rotation=90, va='bottom')
    ax.set_ylim(-520, 130); ax.set_xlim(s[0], s[-1])
    ax.set_xlabel('horizontal distance from the surface station entrance (blocks)'); ax.set_ylabel('y')
    ax.set_title(f"{r['name']} profile: bearing {r['bearing']:.0f} deg (0 = +x/east, 90 = +z/south), tunnel {r['theta_t']:.0f} deg, "
                 f"open track {r['theta_o']:.1f} deg, total {r['length_3d']:.0f} blocks", fontsize=10)
    ax.set_aspect('equal'); ax.legend(loc='lower left', fontsize=7, framealpha=0.8)
    fig.tight_layout(); fig.savefig(path); plt.close(fig)


def score(r):
    return (r['tunnel_built'] + r['open_built'] * 2 + r['open_obstruct'] + 3 * r['station_built'] + 3 * r['station_prot']
            + r['floor_built'] + 0.3 * r['near_built'] + 0.5 * r['tunnel_void'])


def evaluate(c, px, pz, ys, bearings, thetas):
    res = []; phis = np.radians(np.asarray(bearings, float))
    for th in thetas:
        L = trace_lines(c, px, pz, ys, phis, th)
        for k in np.nonzero(L['first'] >= 0)[0]:
            o = open_track(c, L, k, th)
            if o is None: continue
            sb, sp_, smax = station_surface(c, px, pz, ys, phis[k])
            r = dict(px=int(px), pz=int(pz), ys=int(ys), bearing=float(np.degrees(phis[k])), theta_t=float(th),
                     tunnel_built=float(L['tunnel_built'][k]), tunnel_void=float(L['tunnel_void'][k]),
                     station_built=sb, station_prot=sp_, station_ground_max=smax, **o)
            r['length'] = r['s_land'] + STATION_LEN; r['score'] = score(r); res.append(r)
    return res


def refine(world, out, cache, n=8):
    """Search around the best distinct coarse lines: entrances every 4 blocks within 24, bearing +-10 by 1, slope by 1."""
    c = Ctx(world, cache)
    lines = json.loads((out / 'search_lines.json').read_text('utf8'))
    lines.sort(key=rank)
    seeds = distinct(lines, n, min_sep=100)
    found = []
    for sd in seeds:
        best = []
        for dx in range(-24, 25, 4):
            for dz in range(-24, 25, 4):
                x, z = sd['px'] + dx, sd['pz'] + dz
                if not (0 <= x - X0 < NX and 0 <= z - Z0 < NZ) or not c.sroad[z - Z0, x - X0]: continue
                ys = int(c.surf[z - Z0, x - X0]) + 1
                best += evaluate(c, x, z, ys, np.arange(sd['bearing'] - 10, sd['bearing'] + 10.1, 1.0),
                                 np.arange(max(25, sd['theta_t'] - 6), min(40, sd['theta_t'] + 4) + 0.1, 1.0))
        best.sort(key=rank)
        print('seed', {k: sd[k] for k in ('px', 'pz', 'bearing', 'theta_t', 'score', 'length')}, '->',
              {k: best[0][k] for k in ('px', 'pz', 'bearing', 'theta_t', 'theta_o', 'score', 'length')} if best else None, flush=True)
        found += best[:20]
    for r in found: r.pop('_land', None)
    (out / 'refined_lines.json').write_text(json.dumps(found, default=npjson), 'utf8')


def main():
    ap = argparse.ArgumentParser(); ap.add_argument('world'); ap.add_argument('out'); ap.add_argument('stage', nargs='?', default='all')
    a = ap.parse_args(); out = Path(a.out); cache = out / 'cache'
    if a.stage in ('scan', 'all'): scan(Path(a.world), cache)
    if a.stage in ('search', 'all'): search(a.world, out, cache)
    if a.stage in ('refine', 'all'): refine(a.world, out, cache)
    if a.stage in ('exact', 'all'): finish(a.world, out, cache)


def rank(r):
    """Conflicts first; 20 blocks of extra length weigh as much as one conflicting cell."""
    return r['score'] + 0.05 * r['length']


def distinct(lines, n, min_sep=150):
    """Best lines whose surface entrances are at least min_sep apart from earlier picks (separate corridors)."""
    picked = []
    for r in lines:
        phi = math.radians(r['bearing'])
        land = (r['px'] + math.cos(phi) * r['s_land'], r['pz'] + math.sin(phi) * r['s_land'])
        if all(math.hypot(r['px'] - q['px'], r['pz'] - q['pz']) > min_sep for q in picked):
            r['_land'] = land; picked.append(r)
        if len(picked) >= n: break
    return picked


SKIN = 'projectseele:nerv_structural_panel'


def exact_rank(r):
    """Block-exact ranking: built cells except the ceiling skin the portal must cut anyway, protected cells, length."""
    e = r['exact']
    skin = sum(g['cells'] for g in e['built'] if g['block'] == SKIN and g['part'] in ('tunnel', 'open track') and g['y'][0] >= 10)
    return e['built_cells'] - skin + e['protected_hits'] + 2 * len(e['mtr_rail_samples']) + 0.05 * r['length_3d']


def polish(c, r, blocks, mtr, n=10):
    """Block-exact pass over small variations of a checked line (entrance +-4, bearing +-2 by 0.5, slope +-1)."""
    var = []
    for dx in (-4, 0, 4):
        for dz in (-4, 0, 4):
            x, z = r['px'] + dx, r['pz'] + dz
            if not c.sroad[z - Z0, x - X0]: continue
            ys = int(c.surf[z - Z0, x - X0]) + 1
            var += evaluate(c, x, z, ys, np.arange(r['bearing'] - 2, r['bearing'] + 2.01, 0.5),
                            [t for t in (r['theta_t'] - 1, r['theta_t'], r['theta_t'] + 1) if 25 <= t <= 40])
    var.sort(key=rank)
    best = r
    for v in var[:n]:
        v = describe(c, dict(v), blocks, mtr); v['exact_rank'] = exact_rank(v)
        if v['exact_rank'] < best['exact_rank']: best = v
    return best


def finish(world, out, cache, chosen=None, keep=3, check=6):
    c = Ctx(world, cache)
    if chosen is None:
        src = out / 'refined_lines.json'
        lines = json.loads((src if src.exists() else out / 'search_lines.json').read_text('utf8'))
        lines.sort(key=rank)
        chosen = distinct(lines, check)
    blocks = Blocks(world); mtr = mtr_paths(world)
    checked = [describe(c, dict(r), blocks, mtr) for r in chosen]
    for r in checked: r['exact_rank'] = exact_rank(r)
    checked = [polish(c, r, blocks, mtr) for r in checked]
    checked.sort(key=lambda r: r['exact_rank'])
    report = []
    for i, r in enumerate(checked[:keep]):
        r['idx'] = i; r['name'] = 'ABCDEF'[i]
        t = time.time()
        r['open_track_clearance'] = clearance(c, r, blocks)
        prof = along(c, r); r['label'] = f"{r['length_3d']:.0f} blocks, {r['exact']['built_cells']} built cells"
        render_profile(c, r, prof, out / f'profile_{r["name"]}.png')
        r['profile_samples'] = {k: v[::5] for k, v in prof.items()}
        print(r['name'], f'{time.time() - t:.0f}s', r['label'], f"rank {r['exact_rank']:.0f}", flush=True)
        report.append(r)
    render_top(c, report, out / 'top_down.png', mtr=mtr)
    others = [dict(entrance=[r['px'], r['pz'], r['ys']], bearing=r['bearing'], length_3d=round(r['length_3d']),
                   built_cells=r['exact']['built_cells'], exact_rank=round(r['exact_rank'])) for r in checked[keep:]]
    for r in report: r.pop('_land', None)
    (out / 'survey.json').write_text(json.dumps(dict(world=str(world), candidates=report, also_checked=others), indent=1,
                                                default=npjson), 'utf8')


def describe(c, r, blocks, mtr):
    """Geometry numbers plus the block-exact envelope check for one line."""
    if True:
        phi = math.radians(r['bearing']); ux, uz = math.cos(phi), math.sin(phi)
        def P(s): return [round(r['px'] + 0.5 + ux * s, 1), round(r['pz'] + 0.5 + uz * s, 1)]
        tun_h = r['s_portal'] - STATION_LEN; open_h = r['s_land'] - r['s_portal']
        tun_l = tun_h / math.cos(math.radians(r['theta_t'])); open_l = open_h / math.cos(math.radians(r['theta_o']))
        r['slope_change_length'] = tun_l; r['gentle_length'] = open_l
        r['length_3d'] = 2 * STATION_LEN + tun_l + open_l
        r['drop'] = r['ys'] - r['y_floor']
        r['ride_s_at_10'] = (tun_l + open_l) / 10.0
        r['s_rock'], r['y_rock'], r['skin_y'] = rock_breakout(c, r)
        yfun = profile(r)
        r['rock_tunnel_length'] = sum(math.hypot(1.0, yfun(s) - yfun(s + 1)) for s in np.arange(STATION_LEN, r['s_rock'], 1.0))
        r['open_air_length'] = (tun_l + open_l) - r['rock_tunnel_length']
        r['points'] = dict(surface_entrance=P(0) + [r['ys']], tunnel_portal_city=P(STATION_LEN) + [r['ys']],
                           cavern_breakout=P(r['s_rock']) + [round(r['y_rock'], 1)],
                           slope_change=P(r['s_portal']) + [round(r['y_portal'], 1)],
                           floor_station_start=P(r['s_land']) + [round(r['y_floor'], 1)],
                           floor_station_exit=P(r['s_land'] + STATION_LEN) + [round(r['y_floor'], 1)])
        r['exact'] = exact(c, r, blocks, mtr); r['near'] = neighbours(c, r, blocks)
        r['road_crossings'], r['under_open_track_blocks'] = crossings(c, r)
        print('checked', r['px'], r['pz'], r['bearing'], r['exact']['built_cells'], flush=True)
    return r


if __name__ == '__main__':
    main()
