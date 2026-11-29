"""R66 car train, route A: shared geometry, the block reader and the road rasteriser for cartrain_r66_build.py.

Frame: s = horizontal distance along the bearing from the surface entrance (-376.5, 336.5), b = signed sideways offset
(+b is to the right of a car heading downhill, i.e. towards the south-west). Cells are judged at their centres.

Route A after the R66 re-check with the 14 x 20 envelope (see cartrain_r66_build.py for why each number moved):
  rail top Y_TOP from the surface pit start PIT0 to the incline start S_P, then 40 degrees down to Y_BOT at S_B,
  then flat to S_END.
"""
import io, math, zlib
from pathlib import Path

import nbtlib
import numpy as np

from cartrain_survey_r66 import decode as section_decode, category, AIR as K_AIR, NATURAL as K_NAT, FLUID as K_FLUID, \
    SOFT as K_SOFT, BUILT as K_BUILT, LIGHT as K_LIGHT  # noqa: F401

REGION = 'dimensions/projectseele/geofront/region'
Y0W, NYW = -608, 928

PHI = math.radians(49.5)
UX, UZ = math.cos(PHI), math.sin(PHI)
EX, EZ = -376.5, 336.5
T40, C40 = math.tan(math.radians(40.0)), math.cos(math.radians(40.0))

Y_TOP = 83            # surface rail top: station floor (rail + 2 = 85) flush with the winding road's asphalt at the front
Y_BOT = -451          # floor rail top: bed underside -453 leaves 6 clear over the trunk road (top -459) that passes under
PIT0 = 22.0           # surface pit start = rail polyline start; forecourt in front of it
S_P = 60.4            # incline start (portal end of the surface hall); bound by the Tokyo-3 street curb at s 89, b -7
S_B = S_P + (Y_TOP - Y_BOT) / T40   # incline end = floor station start
S_END = 770.0         # floor station far end (the survey's exit, unchanged)
ENV_HALF, BAND = 7.0, 1.42          # envelope half width; a band this wide in b is 4-connected on the 49.5 deg grid
H_INCLINE, H_FLAT = 20.0, 9.0


def set_sp(sp):
    global S_P, S_B
    S_P = sp; S_B = S_P + (Y_TOP - Y_BOT) / T40


def sb(x, z):
    dx, dz = x + 0.5 - EX, z + 0.5 - EZ
    return dx * UX + dz * UZ, -dx * UZ + dz * UX


def xz(s, b=0.0):
    return EX + UX * s - UZ * b, EZ + UZ * s + UX * b


def rail(s):
    if s <= S_P: return float(Y_TOP)
    if s >= S_B: return float(Y_BOT)
    return Y_TOP - (s - S_P) * T40


def env_h(s):
    """Clear height above the rail: 9 on the surface flat, 20 on the incline, and on the floor flat 9 plus what a deck
    whose uphill end is still on the incline needs (it stays level, so it stands up to 12 x tan40 higher)."""
    if s < S_P: return H_FLAT
    if s <= S_B: return H_INCLINE
    return min(H_INCLINE, max(H_FLAT, H_FLAT + (S_B + 12.0 - s) * T40))


def env_cells(s):
    """(first, last) y of the envelope cells of a column: every cell meeting [rail, rail + h]."""
    r = rail(s); return math.floor(r), math.ceil(r + env_h(s)) - 1


def rail_len(s):
    """3D distance along the rail from PIT0 to horizontal distance s."""
    a = min(s, S_P) - PIT0
    if s <= S_P: return a
    b = (min(s, S_B) - S_P) / C40
    return a + b + max(0.0, s - S_B)


def columns(s0, s1, bmax, bmin=None):
    """Cells (x, z, s, b) whose centre lies in s0 <= s < s1 and |b| < bmax (and |b| >= bmin when given)."""
    pts = [xz(s, b) for s in (s0, s1) for b in (-bmax, bmax)]
    x0 = int(math.floor(min(p[0] for p in pts))) - 1; x1 = int(math.ceil(max(p[0] for p in pts))) + 1
    z0 = int(math.floor(min(p[1] for p in pts))) - 1; z1 = int(math.ceil(max(p[1] for p in pts))) + 1
    xs, zs = np.meshgrid(np.arange(x0, x1 + 1), np.arange(z0, z1 + 1), indexing='ij')
    dx, dz = xs + 0.5 - EX, zs + 0.5 - EZ
    S = dx * UX + dz * UZ; Bb = -dx * UZ + dz * UX
    m = (S >= s0) & (S < s1) & (np.abs(Bb) < bmax)
    if bmin is not None: m &= np.abs(Bb) >= bmin
    return [(int(x), int(z), float(s), float(b)) for x, z, s, b in zip(xs[m], zs[m], S[m], Bb[m])]


class Reader:
    """Block state names of a stopped world, whole chunks at a time, with block entity cells and present sections."""
    def __init__(self, world):
        self.world = Path(world); self.names, self.index = [], {}; self.chunks = {}; self.bufs = {}
        self.bes = {}; self.sections = {}; self.cats = []

    def chunk(self, cx, cz):
        k = (cx, cz)
        if k in self.chunks: return self.chunks[k]
        rk = (cx >> 5, cz >> 5)
        if rk not in self.bufs:
            p = self.world / REGION / f'r.{rk[0]}.{rk[1]}.mca'
            self.bufs[rk] = p.read_bytes() if p.exists() else b''
        buf = self.bufs[rk]; arr = None; be = set(); secs = set()
        if len(buf) >= 8192:
            i = (cx & 31) + (cz & 31) * 32
            loc = int.from_bytes(buf[4 * i:4 * i + 3], 'big')
            if loc:
                ln = int.from_bytes(buf[loc * 4096:loc * 4096 + 4], 'big'); comp = buf[loc * 4096 + 4]
                raw = buf[loc * 4096 + 5:loc * 4096 + 4 + ln]
                root = nbtlib.File.parse(io.BytesIO(zlib.decompress(raw) if comp == 2 else raw))
                air = self.index.setdefault('minecraft:air', len(self.index))
                if air >= len(self.names): self.names.append('minecraft:air')
                arr = np.full((NYW, 16, 16), air, np.int32)
                for s in root.get('sections', []):
                    if 'block_states' not in s: continue
                    secs.add(int(s['Y']))
                    sy = int(s['Y']) * 16 - Y0W
                    if sy < 0 or sy >= NYW: continue
                    arr[sy:sy + 16] = section_decode(s['block_states'], self.names, self.index).reshape(16, 16, 16)
                for e in root.get('block_entities', []) or []:
                    be.add((int(e['x']), int(e['y']), int(e['z'])))
        while len(self.cats) < len(self.names): self.cats.append(category(self.names[len(self.cats)]))
        self.chunks[k] = arr; self.bes[k] = be; self.sections[k] = secs
        return arr

    def get(self, x, y, z):
        a = self.chunk(x >> 4, z >> 4)
        if a is None or not (Y0W <= y < Y0W + NYW): return 'unknown'
        return self.names[a[y - Y0W, z & 15, x & 15]]

    def cat(self, x, y, z):
        a = self.chunk(x >> 4, z >> 4)
        if a is None or not (Y0W <= y < Y0W + NYW): return K_BUILT
        return self.cats[a[y - Y0W, z & 15, x & 15]]

    def column(self, x, z):
        """(names list, category array) for a whole column, index y - Y0W."""
        a = self.chunk(x >> 4, z >> 4)
        if a is None: return None, None
        ids = a[:, z & 15, x & 15]
        return ids, np.array(self.cats, np.uint8)[ids]

    def has_be(self, x, y, z):
        self.chunk(x >> 4, z >> 4); return (x, y, z) in self.bes[(x >> 4, z >> 4)]

    def has_section(self, x, y, z):
        self.chunk(x >> 4, z >> 4); return (y >> 4) in self.sections[(x >> 4, z >> 4)]


def arc_line(points, step=0.25):
    """Dense samples (x, z, arc) along a polyline of (x, z) points."""
    out = []; arc = 0.0
    for (ax, az), (bx, bz) in zip(points, points[1:]):
        L = math.hypot(bx - ax, bz - az); n = max(1, int(L / step))
        for i in range(n):
            t = i / n; out.append((ax + (bx - ax) * t, az + (bz - az) * t, arc + L * t))
        arc += L
    out.append((points[-1][0], points[-1][1], arc))
    return np.array(out)


def fillet(p0, p1, p2, r, n=24):
    """Points replacing the corner p1 of p0-p1-p2 with a circular arc of radius r."""
    v1 = np.subtract(p0, p1); v2 = np.subtract(p2, p1)
    l1, l2 = np.linalg.norm(v1), np.linalg.norm(v2); v1, v2 = v1 / l1, v2 / l2
    ang = math.acos(max(-1.0, min(1.0, float(np.dot(v1, v2)))))
    if ang > math.pi - 1e-3: return [tuple(p1)]
    d = r / math.tan(ang / 2)
    a = np.add(p1, v1 * d); c = np.add(p1, v2 * d)
    bis = (v1 + v2) / np.linalg.norm(v1 + v2); centre = np.add(p1, bis * (r / math.sin(ang / 2)))
    a0 = math.atan2(a[1] - centre[1], a[0] - centre[0]); a1 = math.atan2(c[1] - centre[1], c[0] - centre[0])
    da = (a1 - a0 + math.pi) % (2 * math.pi) - math.pi
    return [(centre[0] + r * math.cos(a0 + da * i / n), centre[1] + r * math.sin(a0 + da * i / n)) for i in range(n + 1)]


def smooth(points, radius):
    out = [points[0]]
    for i in range(1, len(points) - 1): out += fillet(points[i - 1], points[i], points[i + 1], radius)
    out.append(points[-1])
    return out
