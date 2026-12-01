"""Xaero 1.47 MapWriter.loadPixel replica (surface mode and full-cave mode) and Codex's GeoFront floor survey
(field-review-759 Floor759/cleanmap) for the shared cave layer, on chunks read from the saved world."""
import sys, struct
from pathlib import Path
import numpy as np
sys.path.insert(0, str(Path(__file__).parent))
import rb_blocks as B
from rb_xraw import state_nbt

WORLD_BOTTOM = -1344
FLOOR_MIN, FLOOR_MAX = -640, -144  # Floor759 survey slab
NAT_STONE = {'minecraft:stone', 'minecraft:deepslate', 'minecraft:tuff', 'minecraft:bedrock', 'minecraft:calcite'}
FLOOR_AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air', 'minecraft:light', 'minecraft:barrier', 'minecraft:structure_void'}


class Classes:
    """Per global state id lookups, grown lazily as the palette grows."""

    def __init__(self, palette):
        self.pal = palette; self.n = 0
        self.code = np.zeros(0, np.int8)    # 0 air, 1 invis, 2 overlay, 3 nocolor, 4 opaque, 5 water block
        self.water = np.zeros(0, bool)      # fluid state is water
        self.grass = np.zeros(0, bool)
        self.fkind = np.zeros(0, np.int8)   # Floor759 kind: 0 air-ish, 1 other, 2 water, 3 natural stone
        self.emit = np.zeros(0, np.int8)
        self.solid = np.zeros(0, bool)      # full light blocker (approx flood)
        self.nbt = []

    def update(self):
        m = len(self.pal.states)
        if m == self.n:
            return
        code = {'air': 0, 'invis': 1, 'overlay': 2, 'nocolor': 3, 'opaque': 4, 'water': 5}
        new = self.pal.states[self.n:]
        self.code = np.concatenate([self.code, [code[B.xaero_class(s)] for s in new]]).astype(np.int8)
        self.water = np.concatenate([self.water, [B.is_water(s) for s in new]]).astype(bool)
        self.grass = np.concatenate([self.grass, [s.startswith('minecraft:grass_block') for s in new]]).astype(bool)
        def fk(s):
            n = s.partition('[')[0]
            return 0 if n in FLOOR_AIR else 2 if n in ('minecraft:water', 'minecraft:bubble_column') else 3 if n in NAT_STONE else 1
        self.fkind = np.concatenate([self.fkind, [fk(s) for s in new]]).astype(np.int8)
        self.emit = np.concatenate([self.emit, [B.emission(s) for s in new]]).astype(np.int8)
        self.solid = np.concatenate([self.solid, [B.blocks_light(s) for s in new]]).astype(bool)
        self.enter = np.concatenate([getattr(self, 'enter', np.zeros(0, bool)), [B.enterable(s) for s in new]]).astype(bool)
        self.nbt.extend(None for _ in new)
        self.n = m

    def state_bytes(self, sid):
        b = self.nbt[sid]
        if b is None:
            b = self.nbt[sid] = state_nbt(self.pal.states[sid])
        return b


def chunk_volume(chunk):
    """[y, z, x] ids from the lowest to the highest stored section, plus light volumes (None when not saved)."""
    if not chunk.sections:
        return None
    lo, hi = min(chunk.sections), max(chunk.sections)
    vol = np.zeros(((hi - lo + 1) * 16, 16, 16), np.int32)
    for sy, a in chunk.sections.items():
        vol[(sy - lo) * 16:(sy - lo + 1) * 16] = a
    has_light = bool(chunk.blight) or bool(chunk.slight) or 'starlight.light_version' in chunk.nbt
    bl = sl = None
    if has_light:
        bl = np.zeros(((hi - lo + 2) * 16, 16, 16), np.int8); sl = np.zeros_like(bl)
        for sy in range(lo, hi + 2):
            if sy in chunk.blight:
                bl[(sy - lo) * 16:(sy - lo + 1) * 16] = chunk.blight[sy]
            if sy in chunk.slight:
                sl[(sy - lo) * 16:(sy - lo + 1) * 16] = chunk.slight[sy]
            elif sy > hi:
                sl[(sy - lo) * 16:(sy - lo + 1) * 16] = 15
    return vol, lo * 16, bl, sl


def approx_light(vol, C):
    """Only for chunks the game has not relit since a write: block light flooded from emitters inside the chunk,
    sky light 15 above the top full blocker of each column (no sideways spread)."""
    C.update()
    h = vol.shape[0] + 16
    em = np.zeros((h, 16, 16), np.int16); em[:vol.shape[0]] = C.emit[vol]
    op = np.zeros((h, 16, 16), bool); op[:vol.shape[0]] = C.solid[vol]
    cur = em.copy()
    if em.any():
        for _ in range(15):
            nxt = cur.copy()
            for ax in (0, 1, 2):
                for d in (1, -1):
                    sh = np.roll(cur, d, axis=ax) - 1
                    if d == 1:
                        idx = [slice(None)] * 3; idx[ax] = 0; sh[tuple(idx)] = 0
                    else:
                        idx = [slice(None)] * 3; idx[ax] = -1; sh[tuple(idx)] = 0
                    nxt = np.maximum(nxt, sh)
            nxt[op] = em[op]
            if np.array_equal(nxt, cur):
                break
            cur = nxt
    bl = np.clip(cur, 0, 15).astype(np.int8)
    sl = np.zeros((h, 16, 16), np.int8)
    covered = np.zeros((16, 16), bool)
    for y in range(h - 1, -1, -1):
        if y < vol.shape[0]:
            covered |= op[y]
        sl[y] = np.where(covered, 0, 15)
    return bl, sl


def world_surface(vol, C):
    """Index of the highest non-air block per column (Heightmap WORLD_SURFACE - 1), -1 when empty."""
    na = C.code[vol] != 0
    any_ = na.any(axis=0)
    top = vol.shape[0] - 1 - np.argmax(na[::-1], axis=0)
    return np.where(any_, top, -1)


def _pixel(C, state_sid, h, topH, light, overlays, biome):
    """Encode an Xaero pixel tuple (as rb_xraw.decode returns)."""
    grass = C.grass[state_sid] if state_sid is not None else False
    v = 0 if grass else 1
    if overlays:
        v |= 2
    v |= (light & 15) << 8
    v |= (h & 0xFF) << 12
    v |= ((h >> 8) & 0xF) << 25
    if biome is not None:
        v |= 0x100000
    extra = b''
    if h != topH:
        v |= 0x1000000; extra = bytes([topH & 0xFF])
    st = None if grass else C.state_bytes(state_sid if state_sid is not None else 0)
    ov = tuple(overlays)
    return (v, st, extra, ov, biome)


def sample_column(C, col, base, start, low, cave, full, bl, sl, mapped):
    """Replica of MapWriter.loadPixel for one column. col: ids indexed by (y - base). Returns
    (state_sid or None for air, h, topH, light, [(overlay_param, overlay_state_bytes)])."""
    code = C.code; water = C.water
    underair = (not cave) or full
    enter = full
    topH = low
    ovs = []  # [state_sid_or_None(water), opacity, light]
    first_t = None
    wl = 0; skl = 15
    opaque = None
    h = start
    def light_at(arr, y):
        i = y - base
        return int(arr[i]) if arr is not None and 0 <= i < len(arr) else (15 if arr is sl and arr is not None else 0)
    n = len(col)
    while h >= low:
        i = h - base
        s = int(col[i]) if 0 <= i < n else 0
        wl = light_at(bl, h + 1)
        if cave and wl < 15:
            skl = 15 if (not full and start >= mapped) else light_at(sl, h + 1)
        isw = water[s]
        if isw and not (cave and enter):
            underair = True
            # loadPixelHelp(water block): overlay
            if not (cave and not underair):
                if h > topH:
                    topH = h
                lt = wl
                if not ovs:
                    first_t = h
                    if cave and skl > lt:
                        lt = skl
                if ovs and ovs[-1][0] is None:
                    ovs[-1][1] += 1
                else:
                    ovs.append([None, 1, lt])
        c = code[s]
        if c == 0:
            underair = True
        elif underair and c != 5:
            if cave and enter:
                if C.enter[s]:
                    underair = False; enter = False
            else:
                if c == 1 or c == 3:
                    pass
                elif c == 2:
                    if h > topH:
                        topH = h
                    lt = wl
                    if not ovs:
                        first_t = h
                        if cave and skl > lt:
                            lt = skl
                    if ovs and ovs[-1][0] == s:
                        pass  # same sprite: glass opacity 0
                    else:
                        ovs.append([s, 0, lt])
                else:
                    if h > topH:
                        topH = h
                    opaque = s
                    break
        h -= 1
    light = 0
    if opaque is not None:
        light = wl
        if cave and light < 15 and not ovs and skl > light:
            light = skl
        hh = h
    else:
        hh = WORLD_BOTTOM
    ol = []
    for s, op, lt in ovs:
        param = (0 if s is None else 1) | ((lt & 15) << 4) | ((op & 0xF) << 11)
        ol.append((param, None if s is None else C.state_bytes(s)))
    return opaque, hh, topH, light, ol


def surface_tile(C, chunk_vol, biome):
    vol, base, bl, sl = chunk_vol
    ws = world_surface(vol, C)
    px = [None] * 256
    for x in range(16):
        for z in range(16):
            top = ws[z, x]
            start = base + top if top >= 0 else 0
            col = vol[:, z, x]
            s, h, t, l, ol = sample_column(C, col, base, start, WORLD_BOTTOM, False, False,
                                           None if bl is None else bl[:, z, x], None if sl is None else sl[:, z, x], start)
            px[x * 16 + z] = _pixel(C, s, h, t, l, ol, biome)
    return px


def fullcave_tile(C, chunk_vol, biome):
    vol, base, bl, sl = chunk_vol
    ws = world_surface(vol, C)
    px = [None] * 256
    for x in range(16):
        for z in range(16):
            top = ws[z, x]
            start = base + top if top >= 0 else 0
            col = vol[:, z, x]
            s, h, t, l, ol = sample_column(C, col, base, start, WORLD_BOTTOM, True, True,
                                           None if bl is None else bl[:, z, x], None if sl is None else sl[:, z, x], start)
            px[x * 16 + z] = _pixel(C, s, h, t, l, ol, biome)
    return px


def floor_column(C, col, base, bl, top, lo):
    """Floor759 survey for one column. Returns (top_sid, ty, bed_sid, by, light) or None when nothing in range."""
    fk = C.fkind
    def k(y):
        i = y - base
        return fk[int(col[i])] if 0 <= i < len(col) and FLOOR_MIN <= y < FLOOR_MAX else 0
    def s(y):
        i = y - base
        return int(col[i]) if 0 <= i < len(col) and FLOOR_MIN <= y < FLOOR_MAX else 0
    y = top
    if k(y) == 3 and k(y + 1) == 3:
        while y >= lo and k(y) != 0:
            y -= 1
    while y >= lo and k(y) == 0:
        y -= 1
    if y < lo:
        return None
    tsid, ty = s(y), y
    i = y + 1 - base
    light = int(bl[i]) if bl is not None and 0 <= i < len(bl) and FLOOR_MIN <= y + 1 < FLOOR_MAX else 0
    if k(y) == 2:
        while y > FLOOR_MIN + 1 and k(y) in (0, 2):
            y -= 1
    return tsid, ty, s(y), y, light


BOUNDS_DIR = Path('F:/eva/.claude/field-review-759/floor-survey')
_bounds = {}


def bounds(rx, rz):
    """Codex 759 per-column survey range (top, low) for the GeoFront floor, or None outside the surveyed regions."""
    k = (rx, rz)
    if k not in _bounds:
        f = BOUNDS_DIR / f'{rx}_{rz}.bounds'
        _bounds[k] = np.fromfile(f, '>i2').reshape(512, 512, 2).astype(np.int32) if f.exists() else None
    return _bounds[k]


def cave_tile(C, chunk_vol, cx, cz, old_pixels, info=None):
    """Shared cave layer: Codex floor survey inside the GeoFront mask, Xaero full-cave mode elsewhere.
    info (dict) receives {pixel index: (top state id, top y, light)} for the mask columns (for Codex's colouring)."""
    vol, base, bl, sl = chunk_vol
    bd = bounds(cx >> 5, cz >> 5)
    full = None
    px = [None] * 256
    for x in range(16):
        for z in range(16):
            i = x * 16 + z
            top = lo = -32768
            if bd is not None:
                top, lo = bd[(cz & 31) * 16 + z, (cx & 31) * 16 + x]
            if top == -32768:
                if full is None:
                    full = fullcave_tile(C, chunk_vol, old_pixels[0][4])
                px[i] = full[i]
                continue
            r = floor_column(C, vol[:, z, x], base, None if bl is None else bl[:, z, x], int(top), int(lo))
            ov_old = old_pixels[i]
            if r is None:
                ys, sid, ty, light, water = int(top), 0, -32768, 0, False
                if info is not None:
                    info[i] = (0, -32768, 0)
            else:
                tsid, ty, bsid, by, light = r
                if info is not None:
                    info[i] = (tsid, ty, light)
                water = C.fkind[tsid] == 2
                ys, sid = by, bsid
            flags = 1 | ((ys & 255) << 12) | (((ys >> 8) & 15) << 25) | (light << 8) | (0x1000002 if water else 0)
            px[i] = (flags | (ov_old[0] & 0x100000), C.state_bytes(sid if ty != -32768 else 0),
                     bytes([ty & 255]) if water else b'', ((0x7800, None),) if water else (), ov_old[4])
    return px
