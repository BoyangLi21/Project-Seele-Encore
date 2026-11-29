#!/usr/bin/env python
"""make_lilith_regrown.py <mesh_dir> <out_dir>

Rebuilds the body of Lilith with the mass of small legs replaced by one pair of adult legs (Project SEELE, R66).

  mesh_dir  folder holding lilith_body.mesh.json and lilith_nails.mesh.json (the private local pack)
  out_dir   where lilith_regrown.mesh.json, report.json and, only if nails lie below the cut,
            lilith_nails_regrown.mesh.json are written

The mesh has two parts: "root", the kept body above the cut, and "legs", the new lower body, so the renderer can draw
the legs on Lilith's own "legs" bone and grow them out of her waist (LilithRenderer; the cut's height is in the header
as "legs_top").

Method: everything above the lowest clean ring of the torso is kept value for value. Below it the lower body is one
smooth implicit shape: two tubes (one per leg) whose horizontal sections are ellipses read from a table of contours
over height; above the crotch the two tubes overlap and are the pelvis and buttocks; a lower belly fills the front.
Near the ring the shape is blended into the torso continued downward with its own slope, so it passes through the
ring. That shape is then sampled the way the torso itself is built: horizontal rings of vertices joined by quads,
each quad cut into two triangles along the torso's own diagonal. The pelvis keeps the torso's 20 columns (its top
ring is the stored ring of the torso); at the crotch that ring and three vertices under the body divide into two
rings of 14, one per leg, which run down through the foot. Toes are small closed prisms set into the end of each
foot. Every triangle carries its own face normal three times, as every triangle of the original does.

Mesh units: 16 = 1 block, Y up, her face toward +Z. Triangles are stored as the original stores them: three
vertices in a row, eight numbers each (x y z u v nx ny nz), cross(e1, e2) pointing against the normal in file
coordinates (the renderer mirrors X).
"""
import json, math, os, sys
import numpy as np

DERIVED = "lower body rebuilt procedurally for Project SEELE (R66)"
NEW_UV = (0.5, 0.5)

# ------------------------------------------------------------------ design (mesh units)
# Right leg: y, outer x, inner x, front z, back z. Above the crotch the inner contour lies beyond the mirror plane,
# so the two tubes overlap; the back contour carries the buttocks, the rows below the ankle are the foot.
# The top row (the ring itself) is taken from the mesh at run time.
RING_INNER_X = -33.0
LEG_TABLE = [
    (236.0, 59.8, -28.0, 43.9, -34.8),
    (228.0, 61.6, -23.0, 43.8, -35.6),
    (220.0, 64.4, -18.0, 43.5, -39.0),
    (212.0, 67.8, -13.0, 43.0, -44.6),
    (204.0, 72.2, -8.5, 42.0, -49.6),
    (196.0, 76.4, -4.5, 41.5, -53.0),   # buttocks fullest
    (188.0, 79.3, -0.5, 41.6, -53.0),
    (180.0, 80.4, 3.6, 42.0, -51.0),    # widest; the crotch is just above
    (171.5, 79.9, 5.3, 42.2, -47.5),
    (162.0, 78.1, 6.2, 42.0, -43.4),
    (151.5, 75.0, 6.9, 41.3, -39.3),
    (139.0, 70.6, 7.8, 40.1, -35.0),    # mid thigh
    (121.0, 63.8, 9.0, 37.7, -28.8),
    (109.0, 59.4, 9.6, 36.4, -24.4),    # above the knee
    (102.5, 57.4, 9.7, 35.2, -22.2),    # knee (its swelling is KNEE_SWELL, not in this table)
    (96.0, 55.8, 10.1, 34.0, -20.8),
    (89.5, 54.6, 10.6, 32.8, -20.4),
    (78.5, 53.8, 11.6, 30.0, -21.6),    # below the knee
    (68.0, 54.3, 10.7, 27.8, -24.6),
    (57.5, 54.8, 10.2, 25.6, -26.8),    # calf
    (45.0, 53.8, 11.0, 23.0, -27.0),
    (32.5, 51.6, 12.6, 20.2, -25.4),
    (14.0, 47.8, 15.6, 16.0, -22.0),
    (-1.5, 44.8, 18.3, 12.6, -18.0),    # ankle
    (-12.0, 43.3, 19.7, 11.6, -18.6),
    (-19.0, 43.5, 19.5, 13.5, -21.6),
    (-26.0, 43.8, 19.3, 15.6, -24.3),   # heel
    (-32.0, 44.1, 19.1, 17.5, -24.6),
    (-38.0, 44.5, 18.8, 19.5, -20.6),   # under the heel: the sole begins
    (-45.0, 45.3, 18.3, 21.7, -12.4),   # instep
    (-52.0, 46.4, 17.6, 24.0, -4.7),
    (-59.0, 47.8, 17.0, 26.3, 3.1),     # ball
    (-66.0, 49.8, 16.6, 28.6, 10.9),
    (-72.0, 51.0, 16.6, 30.5, 17.5),    # toe bases
    (-80.0, 51.2, 16.8, 33.1, 26.4),
]
# the knee: a low swelling on the front of the leg only. Height of its middle, half its extent in height (it is
# zero beyond that, so it spans the three rings at 109, 99 and 89.5), and how high it stands at its middle. Round
# the leg it falls off as the square of the cosine of the angle from straight ahead: nothing at the sides.
KNEE_SWELL = (99.0, 21.0, 2.3)
CONTOUR_SMOOTH = 2.5     # the contours are smoothed over about this height so that no row shows as a kink
# how square the inner half of a section is (2 = ellipse): squarer where the thighs and buttocks meet
INNER_POWER = [(-100.0, 3.2), (-60.0, 3.2), (-38.0, 2.0), (143.0, 2.0), (171.5, 2.8), (188.0, 3.6), (205.0, 3.4),
               (225.0, 2.6), (244.0, 2.0)]
# the same for the outer half: square only in the forefoot, whose section is a rounded slab
OUTER_POWER = [(-100.0, 3.2), (-60.0, 3.2), (-38.0, 2.0), (244.0, 2.0)]
# how softly the two tubes meet at the mirror plane: small below the crotch, large in the pelvis
FOLD_TABLE = [(-100.0, 2.0), (175.8, 2.0), (181.0, 2.6), (186.0, 4.5), (192.0, 6.5), (200.0, 8.0), (215.0, 10.0),
              (236.0, 12.0), (260.0, 12.0)]
# lower belly, filling the front between the tubes: centre, radii
BELLY = ((0.0, 212.0, 2.0), (46.0, 30.0, 41.0))
K_BELLY = 8.0
GAP_TOP = 182.0          # below this height the space between the legs is kept open (the crotch)
K_GAP = 3.0
GAP_INSET, GAP_MIN = 4.5, 3.0   # half width of the kept-open slot: the gap between the legs less this, at least this
TUBE_SLOPE_FADE = 14.0   # the slope of the torso at the ring is continued over about this height
JOIN_BLEND = 30.0        # height below the ring over which the continued torso gives way to the new shapes

# ------------------------------------------------------------------ the rings (the facets)
# Heights of the rings below the ring of the torso. The torso's own rings are 9 to 11 apart.
PELVIS_RINGS = [234.5, 225.5, 216.5, 207.5, 198.5, 189.5]
BRIDGE = 3               # vertices under the body between the front and the back of the last pelvis ring
LEG_COLUMNS = 14         # 11 from half the pelvis ring + BRIDGE
COLUMN_EASE = 4          # leg rings over which the columns ease to even spacing
LEG_RINGS = [177.0, 168.0, 159.0, 150.0, 141.0, 131.5, 120.5, 109.0, 99.0, 89.5, 78.5, 68.0, 57.5, 46.0, 34.0,
             22.0, 10.0, -1.5, -12.0, -19.0, -26.0, -32.0, -38.0, -45.0, -52.0, -59.0, -66.0]
FOOT_END_INNER_Y, FOOT_END_SLANT = -74.0, 0.14   # the last ring of a foot: lower at the big toe
SHORTER_DIAGONAL_FROM = 0.3   # a quad is cut along its shorter diagonal when the two differ by more than this share
FOOT_CAP = 3.0           # how far the end of the foot bulges beyond its last ring
# toes of the right foot, big toe first: x of the centre, half width, z of the axis at TOE_REF_Y, y of the tip,
# how far the tip leans outward. Each is a closed eight-sided prism with a blunt end along the toe direction,
# starting TOE_INSET above the end of the foot (so inside it); the big toe stands a little apart, the others touch.
TOE_REF_Y, TOE_INSET = -72.0, 2.0
TOE_PITCH = 55.0         # degrees below horizontal
TOES = [
    (22.3, 4.9, 23.6, -83.2, 0.0),
    (31.2, 3.1, 23.2, -81.6, 0.2),
    (37.2, 2.9, 23.0, -79.4, 0.3),
    (42.7, 2.7, 22.7, -76.8, 0.4),
    (47.8, 2.5, 22.3, -73.8, 0.5),
]
TOE_THICKNESS = 0.9      # thickness over width
# cross-section of a toe in units of its half width and half thickness: flat on top, underneath and at the sides
TOE_SECTION = [(1.0, 0.45), (0.5, 1.0), (-0.5, 1.0), (-1.0, 0.45), (-1.0, -0.45), (-0.5, -1.0), (0.5, -1.0), (1.0, -0.45)]
TOE_RINGS = [(0.0, 1.0), (0.5, 1.0), (0.84, 1.0), (0.96, 0.66)]   # along the toe (0 base, 1 tip): scale of the section
# landmarks used only for the reported proportions
HIP_JOINT_Y = 212.0
MID_THIGH_Y = 141.0
KNEE_Y = 99.0
CALF_Y = 57.5
ANKLE_Y = -12.0


# ------------------------------------------------------------------ small tools
def load_mesh(path):
    """The header and every vertex row, the parts one after another ("root" first)."""
    with open(path, encoding="utf8") as f:
        j = json.load(f)
    rows = [np.array(j["parts"][name]["vertices"], dtype=np.float64).reshape(-1, j["stride"])
            for name in ["root"] + [n for n in j["parts"] if n != "root"]]
    return j, np.concatenate(rows)


def weld(P, scale=1000.0):
    key = np.round(P * scale).astype(np.int64)
    u, inv = np.unique(key, axis=0, return_inverse=True)
    inv = inv.ravel()
    W = np.zeros((len(u), 3)); W[inv] = P
    return W, inv.reshape(-1, 3)


def edge_counts(F):
    E = np.concatenate([F[:, [0, 1]], F[:, [1, 2]], F[:, [2, 0]]])
    return np.unique(np.sort(E, axis=1), axis=0, return_counts=True)


def components(n, edges):
    parent = list(range(n))
    def find(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]; i = parent[i]
        return i
    for a, b in edges.tolist():
        ra, rb = find(a), find(b)
        if ra != rb: parent[ra] = rb
    roots = np.array([find(i) for i in range(n)])
    u, lab = np.unique(roots, return_inverse=True)
    return len(u), lab.ravel()


def edge_loops(edges):
    """Edges in which every vertex has two neighbours -> list of closed loops (ordered vertex ids)."""
    nb = {}
    for a, b in edges:
        nb.setdefault(int(a), []).append(int(b)); nb.setdefault(int(b), []).append(int(a))
    if any(len(v) != 2 for v in nb.values()):
        raise RuntimeError("open edges do not form simple loops")
    loops, seen = [], set()
    for start in nb:
        if start in seen: continue
        loop, prev, cur = [start], None, start
        while True:
            nxt = nb[cur][0] if nb[cur][0] != prev else nb[cur][1]
            if nxt == start: break
            loop.append(nxt); prev, cur = cur, nxt
            if len(loop) > len(nb): raise RuntimeError("loop walk failed")
        seen.update(loop); loops.append(loop)
    return loops


class Pchip:
    """Monotone piecewise cubic through (x, y), x ascending (Fritsch-Carlson slopes)."""
    def __init__(self, x, y):
        x = np.asarray(x, float); y = np.asarray(y, float)
        h = np.diff(x); d = np.diff(y) / h
        m = np.zeros(len(x))
        for k in range(1, len(x) - 1):
            if d[k - 1] * d[k] > 0:
                w1, w2 = 2 * h[k] + h[k - 1], h[k] + 2 * h[k - 1]
                m[k] = (w1 + w2) / (w1 / d[k - 1] + w2 / d[k])
        for e, (h0, h1, d0, d1) in ((0, (h[0], h[1], d[0], d[1])), (-1, (h[-1], h[-2], d[-1], d[-2]))):
            v = ((2 * h0 + h1) * d0 - h0 * d1) / (h0 + h1)
            if v * d0 <= 0: v = 0.0
            elif d0 * d1 <= 0 and abs(v) > 3 * abs(d0): v = 3 * d0
            m[e] = v
        self.x, self.y, self.m, self.h = x, y, m, h

    def __call__(self, q):
        q = np.asarray(q, float)
        i = np.clip(np.searchsorted(self.x, q, side="right") - 1, 0, len(self.x) - 2)
        h = self.h[i]; t = (q - self.x[i]) / h
        y0, y1, m0, m1 = self.y[i], self.y[i + 1], self.m[i], self.m[i + 1]
        return ((2 * t ** 3 - 3 * t ** 2 + 1) * y0 + (t ** 3 - 2 * t ** 2 + t) * h * m0
                + (-2 * t ** 3 + 3 * t ** 2) * y1 + (t ** 3 - t ** 2) * h * m1)


class Smooth:
    """A twice differentiable curve near the rows (x, y): the monotone cubic sampled every unit, smoothed with a
    Gaussian of CONTOUR_SMOOTH and read back as a uniform cubic B-spline. Constant beyond the ends."""
    def __init__(self, x, y, pad=12):
        p = Pchip(x, y)
        self.x0 = math.floor(min(x)) - pad
        xs = self.x0 + np.arange(int(math.ceil(max(x)) - self.x0) + pad + 1)
        v = p(np.clip(xs, min(x), max(x)))
        r = int(math.ceil(3 * CONTOUR_SMOOTH))
        k = np.exp(-0.5 * (np.arange(-r, r + 1) / CONTOUR_SMOOTH) ** 2); k /= k.sum()
        self.c = np.convolve(np.pad(v, r, mode="edge"), k, mode="valid")

    def __call__(self, q):
        t = np.clip(np.asarray(q, float) - self.x0, 1.0, len(self.c) - 2.001)
        i = np.floor(t).astype(int); u = t - i
        c = self.c
        return ((1 - u) ** 3 * c[i - 1] + (3 * u ** 3 - 6 * u ** 2 + 4) * c[i]
                + (-3 * u ** 3 + 3 * u ** 2 + 3 * u + 1) * c[i + 1] + u ** 3 * c[i + 2]) / 6.0


class PeriodicSpline:
    """Periodic cubic spline of r over an angle in [0, 2 pi)."""
    def __init__(self, th, r):
        o = np.argsort(th); th = np.asarray(th, float)[o]; r = np.asarray(r, float)[o]
        n = len(th)
        h = np.diff(np.append(th, th[0] + 2 * math.pi))
        A = np.zeros((n, n)); b = np.zeros(n)
        for i in range(n):
            hp, hn = h[i - 1], h[i]
            A[i, i - 1] += hp; A[i, i] += 2 * (hp + hn); A[i, (i + 1) % n] += hn
            b[i] = 6 * ((r[(i + 1) % n] - r[i]) / hn - (r[i] - r[i - 1]) / hp)
        self.th, self.r, self.h, self.M = th, r, h, np.linalg.solve(A, b)

    def __call__(self, q):
        q = (np.asarray(q, float) - self.th[0]) % (2 * math.pi) + self.th[0]
        n = len(self.th)
        i = np.clip(np.searchsorted(self.th, q, side="right") - 1, 0, n - 1)
        j = (i + 1) % n
        h = self.h[i]; a = q - self.th[i]; c = h - a
        return (self.M[i] * c ** 3 + self.M[j] * a ** 3) / (6 * h) + (self.r[i] / h - self.M[i] * h / 6) * c \
            + (self.r[j] / h - self.M[j] * h / 6) * a


# ------------------------------------------------------------------ the cut
def find_cut(a):
    """Triangles to keep, the cut ring and the ring above it (ordered positions), and facts about the cut.
    The ring is the lowest closed ring of the main surface that lies above every separate small-leg piece."""
    P = a[:, :3]
    W, F = weld(P)
    ue, cnt = edge_counts(F)
    nc, lab = components(len(W), ue)
    sizes = np.bincount(lab); main = int(sizes.argmax())
    tri_comp = lab[F[:, 0]]
    height = W[:, 1].max()
    ymax_c = np.full(nc, -1e9); np.maximum.at(ymax_c, lab, W[:, 1])
    leg_comp = (ymax_c < 0.5 * height); leg_comp[main] = False
    leg_top = float(ymax_c[leg_comp].max())
    main_v = np.nonzero(lab == main)[0]
    levels = np.unique(np.round(W[main_v, 1], 2))
    nbr = {}
    for e0, e1 in ue.tolist():
        nbr.setdefault(e0, set()).add(e1); nbr.setdefault(e1, set()).add(e0)
    cut = None
    for lv in levels:
        if lv <= leg_top + 1e-6: continue
        ring = main_v[np.abs(W[main_v, 1] - lv) < 0.02]
        rs = set(int(v) for v in ring)
        re = [(v, w) for v in rs for w in nbr[v] if w in rs and v < w]
        try:
            loops = edge_loops(re)
        except RuntimeError:
            continue
        if len(loops) == 1 and len(loops[0]) == len(rs) and len(rs) >= 8:
            cut = loops[0]; break
    if cut is None: raise RuntimeError("no clean ring above the leg mass")
    y_cut = float(W[cut[0], 1])
    tri_ymax = W[F, 1].max(1)
    keep = ~leg_comp[tri_comp] & ~((tri_comp == main) & (tri_ymax <= y_cut + 1e-6))
    ke, kc = edge_counts(F[keep])
    orig_open = set(map(tuple, ue[cnt == 1].tolist()))
    kept_open = [tuple(e) for e in ke[kc == 1].tolist()]
    new_open = [e for e in kept_open if e not in orig_open]
    rs = set(cut)
    if len(new_open) != len(cut) or any(e[0] not in rs or e[1] not in rs for e in new_open):
        raise RuntimeError("cut does not open the torso along one ring")
    # the ring above, vertex for vertex (the neighbour straight up), and the diagonal the torso cuts its quads by
    up, kept_edges = [], set(map(tuple, ke.tolist()))
    for v in cut:
        above = [w for w in nbr[v] if W[w, 1] > y_cut + 0.5]
        up.append(min(above, key=lambda w: abs(W[w, 0] - W[v, 0]) + abs(W[w, 2] - W[v, 2])))
    diag = []
    for i in range(len(cut)):
        j = (i + 1) % len(cut)
        diag.append((tuple(sorted((cut[j], up[i]))) in kept_edges) - (tuple(sorted((cut[i], up[j]))) in kept_edges))
    if 0 in diag: raise RuntimeError("the torso above the ring is not rings of quads")
    facts = dict(y_cut=y_cut, leg_mass_top=leg_top, ring_vertices=len(cut), ring_above_y=float(np.mean(W[up, 1])),
                 original_triangles=len(F), removed_triangles=int((~keep).sum()), kept_triangles=int(keep.sum()),
                 original_open_edges=int((cnt == 1).sum()),
                 original_open_edges_in_kept_part=len(kept_open) - len(new_open))
    # diag[i] > 0: in the quad above ring edge i (upper i, upper j, lower j, lower i), the ring walked in this order,
    # the torso joins lower j to upper i; < 0: lower i to upper j
    return keep, W[cut], W[up], np.array(diag), facts


# ------------------------------------------------------------------ implicit shape
def smin(a, b, k):
    h = np.clip(0.5 + 0.5 * (b - a) / k, 0.0, 1.0)
    return b * (1 - h) + a * h - k * h * (1 - h)


def smax(a, b, k):
    return -smin(-a, -b, k)


def ellipsoid(dx, dy, dz, r):
    k0 = np.sqrt((dx / r[0]) ** 2 + (dy / r[1]) ** 2 + (dz / r[2]) ** 2)
    k1 = np.sqrt((dx / r[0] ** 2) ** 2 + (dy / r[1] ** 2) ** 2 + (dz / r[2] ** 2) ** 2)
    return k0 * (k0 - 1.0) / np.maximum(k1, 1e-9)


class Shape:
    """F(P) < 0 inside the new lower body (without the toes)."""
    def __init__(self, ring, ring_up):
        self.y_cut = float(ring[:, 1].mean())
        self.y_up = float(ring_up[:, 1].mean())
        self.z0 = 0.5 * (ring[:, 2].min() + ring[:, 2].max())
        self.r_cut = self._polar(ring)
        self.r_up = self._polar(ring_up)
        top = (self.y_cut, float(np.abs(ring[:, 0]).max()), RING_INNER_X, float(ring[:, 2].max()), float(ring[:, 2].min()))
        t = np.array([top] + LEG_TABLE)[::-1]
        self.xo = Smooth(t[:, 0], t[:, 1]); self.xi = Smooth(t[:, 0], t[:, 2])
        self.zf = Smooth(t[:, 0], t[:, 3]); self.zb = Smooth(t[:, 0], t[:, 4])
        self.leg_y0, self.leg_y1 = float(t[0, 0]), float(t[-1, 0])
        f = np.array(FOLD_TABLE); self.fold = Smooth(f[:, 0], f[:, 1]); self.fold_y = (float(f[0, 0]), float(f[-1, 0]))
        p = np.array(INNER_POWER); self.power = Smooth(p[:, 0], p[:, 1])
        p = np.array(OUTER_POWER); self.power_out = Smooth(p[:, 0], p[:, 1])

    def _polar(self, ring):
        th = np.arctan2(ring[:, 0], ring[:, 2] - self.z0) % (2 * math.pi)
        r = np.hypot(ring[:, 0], ring[:, 2] - self.z0)
        return PeriodicSpline(th, r)

    def centre(self, y):
        """Centre (x, z) of the right leg's section at height y."""
        return 0.5 * (self.xo(y) + self.xi(y)), 0.5 * (self.zf(y) + self.zb(y))

    def tube(self, x, y, z):
        """The torso continued downward through the ring, with its slope at the ring."""
        th = np.arctan2(x, z - self.z0) % (2 * math.pi)
        r = np.hypot(x, z - self.z0)
        rc = self.r_cut(th)
        slope = (self.r_up(th) - rc) / (self.y_up - self.y_cut)
        d = self.y_cut - y
        g = np.where(d > 0, -TUBE_SLOPE_FADE * (1 - np.exp(-np.maximum(d, 0) / TUBE_SLOPE_FADE)), -d)
        return r - (rc + slope * g)

    def legs(self, x, y, z):
        """Both leg tubes with their feet: the right one evaluated at a softened |x|."""
        e = self.fold(np.clip(y, *self.fold_y))
        ax = np.abs(x) + e * np.exp(-np.abs(x) / e)
        yc = np.clip(y, self.leg_y0, self.leg_y1)
        xo, xi, zf, zb = self.xo(yc), self.xi(yc), self.zf(yc), self.zb(yc)
        rx, rz = 0.5 * (xo - xi), 0.5 * (zf - zb)
        dx, dz = (ax - 0.5 * (xo + xi)) / rx, (z - 0.5 * (zf + zb)) / rz
        n = np.where(dx < 0, self.power(yc), self.power_out(yc))
        q = (np.abs(dx) ** n + np.abs(dz) ** n) ** (1.0 / n)
        # the knee: the surface moved outward by h * w along the ray from the axis of the leg (q grows linearly
        # along such a ray, so q / r is one over the distance from the axis to the surface)
        ky, span, height = KNEE_SWELL
        h = height * np.cos(0.5 * math.pi * np.clip((y - ky) / span, -1.0, 1.0)) ** 2
        r = np.maximum(np.hypot(dx * rx, dz * rz), 1e-9)
        w = np.clip(dz * rz / r, 0.0, 1.0) ** 2
        q = q - h * w * q / r
        return np.maximum((q - 1.0) * np.minimum(rx, rz), self.leg_y0 - y)

    def new_parts(self, x, y, z):
        c, r = BELLY
        u = smin(self.legs(x, y, z), ellipsoid(x - c[0], y - c[1], z - c[2], r), K_BELLY)
        half = np.maximum(self.xi(np.clip(y, self.leg_y0, self.leg_y1)) - GAP_INSET, GAP_MIN)
        gap = smax(np.abs(x) - half, y - GAP_TOP, K_GAP)
        return smax(u, -gap, K_GAP)

    def __call__(self, P):
        x, y, z = P[..., 0], P[..., 1], P[..., 2]
        t = np.clip((self.y_cut - y) / JOIN_BLEND, 0.0, 1.0)
        w = t * t * (3 - 2 * t)
        return w * self.new_parts(x, y, z) + (1 - w) * self.tube(x, y, z)

    def grad(self, P, h=0.05):
        g = np.empty_like(P)
        for i in range(3):
            d = np.zeros(3); d[i] = h
            g[..., i] = (self(P + d) - self(P - d)) / (2 * h)
        return g

    def cast(self, origin, direction, from_inside=True, r_max=150.0, step=0.5):
        """Where each ray first crosses the surface: from inside outward, or from outside inward."""
        origin = np.atleast_2d(np.asarray(origin, float)); direction = np.atleast_2d(np.asarray(direction, float))
        origin, direction = np.broadcast_arrays(origin, direction)
        r = np.arange(0.0, r_max + step, step)
        inside = self(origin[:, None, :] + r[None, :, None] * direction[:, None, :]) < 0
        if (inside[:, 0] != from_inside).any(): raise RuntimeError("a ray starts on the wrong side of the surface")
        k = np.argmax(inside != from_inside, axis=1)
        if (k == 0).any(): raise RuntimeError("a ray never reaches the surface")
        lo, hi = r[k - 1], r[k]
        for _ in range(40):
            mid = 0.5 * (lo + hi)
            same = (self(origin + mid[:, None] * direction) < 0) == from_inside
            lo, hi = np.where(same, mid, lo), np.where(same, hi, mid)
        return origin + (0.5 * (lo + hi))[:, None] * direction


# ------------------------------------------------------------------ the rings
def around(angles):
    return np.stack([np.sin(angles), np.zeros_like(angles), np.cos(angles)], 1)


def build_body(shape, ring, diag):
    """Vertices, quads (upper a, upper b, lower b, lower a, diagonal), fans (a, b, apex), the direction of the toes.
    ring: the stored ring of the torso, ordered from the front of the mirror plane toward +x; diag: for each of
    its edges the diagonal the torso cuts the quad above it by, which every quad below it in the same column
    takes over (so the pattern of the torso runs on down the pelvis and the outer sides of the legs)."""
    V = [p for p in ring]
    quads, fans = [], []
    def add(points):
        ids = list(range(len(V), len(V) + len(points))); V.extend(points); return ids
    def band(up, low, codes):
        n = len(up)
        for i in range(n):
            j = (i + 1) % n
            quads.append((up[i], up[j], low[j], low[i], codes[i]))
    n = len(ring)
    th = np.arctan2(ring[:, 0], ring[:, 2] - shape.z0) % (2 * math.pi)
    half = n // 2
    if abs(ring[0, 0]) > 1e-6 or abs(ring[half, 0]) > 1e-6: raise RuntimeError("the ring has no vertex on the mirror plane")
    prev = list(range(n))
    for y in PELVIS_RINGS:
        c = float(shape.centre(y)[1])
        pts = shape.cast([0.0, y, c], around(th))
        pts[0, 0] = pts[half, 0] = 0.0
        pts[half + 1:] = pts[half - 1:0:-1] * [-1, 1, 1]        # exact mirror
        cur = add(pts); band(prev, cur, diag); prev = cur
    # under the body, on the mirror plane, from the back vertex toward the front one
    front, back = V[prev[0]], V[prev[half]]
    zs = back[2] + (front[2] - back[2]) * (np.arange(BRIDGE) + 1) / (BRIDGE + 1)
    bridge = add(shape.cast(np.stack([np.zeros(BRIDGE), np.full(BRIDGE, GAP_TOP - 30.0), zs], 1), [0.0, 1.0, 0.0], False))
    if half + 1 + BRIDGE != LEG_COLUMNS: raise RuntimeError("LEG_COLUMNS must be half the ring + 1 + BRIDGE")
    right = prev[:half + 1] + bridge                       # front, outer side, back, then under the body
    left = bridge[::-1] + prev[half:] + prev[:1]           # its mirror image, walked the same way round
    common = lambda d: 1 if d.sum() >= 0 else -1
    right_diag = list(diag[:half]) + [common(diag[:half])] * (BRIDGE + 1)
    left_diag = [common(diag[half:])] * BRIDGE + list(diag[half:]) + [common(diag[half:])]
    step = 2 * math.pi / LEG_COLUMNS
    # column angles about the leg's own axis (0 = front, 90 degrees = outer side). Lower down they are evenly
    # spaced, turned a quarter step off the outer side so that the outer, inner, front and back extremes of a
    # section all lie within a quarter step of a column. The vertices of the ring above are not evenly spaced
    # (the pelvis ring is, the three under the body are closer), so the first COLUMN_EASE rings ease from the
    # angles of those vertices to the even ones; no quad is then sheared.
    cx, cz = shape.centre(LEG_RINGS[0])
    above = np.array([V[i] for i in right])
    seen = np.arctan2(above[:, 0] - cx, above[:, 2] - cz)
    base = (math.pi / 2 + 0.25 * step) + step * np.arange(LEG_COLUMNS)
    off = lambda k: np.angle(np.exp(1j * (base + step * k - seen)))
    even_from_seen = off(int(np.argmin([np.abs(off(k)).sum() for k in range(LEG_COLUMNS)])))
    def leg_ring(ys, ease=1.0):
        phi = seen + even_from_seen * ease
        cx, cz = shape.centre(ys)
        o = np.stack([cx * np.ones(LEG_COLUMNS), ys * np.ones(LEG_COLUMNS), cz * np.ones(LEG_COLUMNS)], 1)
        return shape.cast(o, around(phi))
    def mirrored(pts):
        return (pts * [-1, 1, 1])[::-1]
    for m, y in enumerate(LEG_RINGS):
        t = min(1.0, (m + 1.0) / COLUMN_EASE)
        pts = leg_ring(y, t * t * (3 - 2 * t))
        r, l = add(pts), add(mirrored(pts))
        band(right, r, right_diag); band(left, l, left_diag); right, left = r, l
    # the end of the foot: a slanted last ring (lower at the big toe) and a low cap
    ys = np.full(LEG_COLUMNS, FOOT_END_INNER_Y)
    for _ in range(4):
        pts = leg_ring(ys)
        ys = FOOT_END_INNER_Y + FOOT_END_SLANT * (pts[:, 0] - pts[:, 0].min())
    toe_dir = np.array([0.0, -math.sin(math.radians(TOE_PITCH)), math.cos(math.radians(TOE_PITCH))])
    for pts, side, codes in ((pts, right, right_diag), (mirrored(pts), left, left_diag)):
        r = add(pts); band(side, r, codes)
        apex = add([pts.mean(0) + FOOT_CAP * toe_dir])[0]
        for i in range(LEG_COLUMNS):
            fans.append((r[i], r[(i + 1) % LEG_COLUMNS], apex))
    return np.array(V), np.array(quads), np.array(fans), toe_dir, float(np.abs(pts[:, 0]).min())


def build_toes(toe_dir, inner_x):
    """Closed prisms: vertices, triangles, and for each triangle a point on its toe's axis."""
    V, T, axis = [], [], []
    lat = np.array([1.0, 0.0, 0.0]); up = np.cross(toe_dir, lat)   # toward the instep
    sec = np.array(TOE_SECTION); n = len(sec)
    for mirror in (1.0, -1.0):
        for x, rw, z_ref, y_tip, lean in TOES:
            start = FOOT_END_INNER_Y + FOOT_END_SLANT * (x - inner_x) + TOE_INSET
            base = np.array([x, start, z_ref + (start - TOE_REF_Y) * toe_dir[2] / toe_dir[1]])
            length = (y_tip - start) / toe_dir[1]
            direction = toe_dir + np.array([lean / length, 0.0, 0.0])
            rings = []
            for s, scale in TOE_RINGS:
                c = base + s * length * direction
                pts = c + scale * rw * (sec[:, :1] * lat + TOE_THICKNESS * sec[:, 1:] * up)
                rings.append(list(range(len(V), len(V) + n))); V.extend(pts * [mirror, 1, 1])
            tip = len(V); V.append((base + length * direction) * [mirror, 1, 1])
            butt = len(V); V.append((base - 0.5 * direction) * [mirror, 1, 1])
            tris = []
            for a, b in zip(rings[:-1], rings[1:]):
                for i in range(n):
                    j = (i + 1) % n
                    tris += [(a[i], a[j], b[j]), (a[i], b[j], b[i])]
            for i in range(n):
                j = (i + 1) % n
                tris += [(rings[-1][i], rings[-1][j], tip), (rings[0][j], rings[0][i], butt)]
            T += tris; axis += [(base + 0.5 * length * direction) * [mirror, 1, 1]] * len(tris)
    return np.array(V), np.array(T), np.array(axis)


def cut_quads(V, Q):
    """Two triangles per quad (upper a, upper b, lower b, lower a, diagonal), cut by the diagonal the torso uses in
    that column. Only where a quad is sheared so far that one diagonal is much the shorter is that one taken
    instead, so that no needle-thin triangle appears."""
    a1, a2 = Q[:, [0, 1, 2]], Q[:, [0, 2, 3]]          # lower b to upper a
    b1, b2 = Q[:, [0, 1, 3]], Q[:, [1, 2, 3]]          # lower a to upper b
    da = np.linalg.norm(V[Q[:, 2]] - V[Q[:, 0]], axis=1)
    db = np.linalg.norm(V[Q[:, 3]] - V[Q[:, 1]], axis=1)
    use_a = np.where(np.abs(da - db) > SHORTER_DIAGONAL_FROM * np.minimum(da, db), da < db, Q[:, 4] > 0)
    return np.concatenate([np.where(use_a[:, None], a1, b1), np.where(use_a[:, None], a2, b2)]), int((use_a != (Q[:, 4] > 0)).sum())


def flat_rows(V, T, outward):
    """Rows of the file for triangles T with face normals; outward: a vector per triangle the normal must follow."""
    P = V[T]
    n = np.cross(P[:, 1] - P[:, 0], P[:, 2] - P[:, 0])
    flip = (n * outward).sum(1) > 0            # the file wants cross(e1, e2) against the normal
    P = np.where(flip[:, None, None], P[:, [0, 2, 1]], P)
    n = -np.cross(P[:, 1] - P[:, 0], P[:, 2] - P[:, 0])
    n /= np.linalg.norm(n, axis=1, keepdims=True)
    rows = np.empty((len(T), 3, 8))
    rows[:, :, :3] = P; rows[:, :, 3], rows[:, :, 4] = NEW_UV; rows[:, :, 5:8] = n[:, None, :]
    return rows.reshape(-1, 8)


# ------------------------------------------------------------------ build
def build(mesh_dir, out_dir, log=print):
    header, a = load_mesh(os.path.join(mesh_dir, "lilith_body.mesh.json"))
    if header["stride"] != 8 or list(header["parts"].keys()) != ["root"]:
        raise RuntimeError("unexpected body mesh layout")
    keep, ring, ring_up, diag, facts = find_cut(a)
    shape = Shape(ring, ring_up)
    # walk the ring from the front of the mirror plane toward +x, as the angle about the vertical axis rises
    th = np.unwrap(np.arctan2(ring[:, 0], ring[:, 2] - shape.z0))
    if th[-1] < th[0]:
        ring, ring_up, diag = ring[::-1], ring_up[::-1], -np.roll(diag[::-1], -1)
    start = int(np.argmin(np.where(np.abs(ring[:, 0]) < 1e-6, -ring[:, 2], 1e9)))
    ring, ring_up, diag = np.roll(ring, -start, axis=0), np.roll(ring_up, -start, axis=0), np.roll(diag, -start)

    V, Q, fans, toe_dir, inner_x = build_body(shape, ring, diag)
    T, twisted = cut_quads(V, Q)
    body = flat_rows(V, T, shape.grad(V[T].mean(1)))
    caps = flat_rows(V, fans, np.broadcast_to(toe_dir, (len(fans), 3)))
    TV, TT, axis = build_toes(toe_dir, inner_x)
    toes = flat_rows(TV, TT, TV[TT].mean(1) - axis)
    new = np.concatenate([body, caps, toes])

    kept = np.asarray(header["parts"]["root"]["vertices"], dtype=object).reshape(-1, 8)[np.repeat(keep, 3)]
    pivot = header["parts"]["root"]["pivot"]
    legs = [float(v) for v in np.round(new, 5).ravel()]
    values = kept.ravel().tolist() + legs
    out = {}
    for k, v in header.items():
        if k == "parts":
            out[k] = {"root": {"pivot": pivot, "vertices": kept.ravel().tolist()},
                      "legs": {"pivot": pivot, "vertices": legs}}
        elif k == "release_approved": out[k] = False
        elif k == "triangle_count": out[k] = len(values) // 24
        else: out[k] = v
    out["derived"] = DERIVED
    out["legs_top"] = round(float(facts["y_cut"]), 5)
    os.makedirs(out_dir, exist_ok=True)
    path = os.path.join(out_dir, "lilith_regrown.mesh.json")
    with open(path, "w", encoding="utf8") as f:
        json.dump(out, f, separators=(",", ":"), ensure_ascii=False)
    facts.update(new_triangles=len(new) // 3, ring_triangles=len(body) // 3, foot_cap_triangles=len(caps) // 3,
                 toe_triangles=len(toes) // 3, quads=len(Q), quads_cut_on_the_other_diagonal=twisted,
                 total_triangles=len(values) // 24, new_vertices=int(len(V) + len(TV)),
                 file=path.replace("\\", "/"), file_bytes=os.path.getsize(path),
                 original_bytes=os.path.getsize(os.path.join(mesh_dir, "lilith_body.mesh.json")))
    log("wrote %s: %d triangles (%d kept, %d new)" % (path, facts["total_triangles"], facts["kept_triangles"], len(new) // 3))
    return facts


def nails(mesh_dir, out_dir, y_cut, log=print):
    """Nails below the cut would be toenails of the small legs: drop them. Returns what was found."""
    path = os.path.join(mesh_dir, "lilith_nails.mesh.json")
    if not os.path.exists(path): return dict(nails_file="missing")
    header, a = load_mesh(path)
    low = (a[:, 1].reshape(-1, 3) < y_cut).any(1)
    out = dict(nails_triangles=int(len(low)), nails_triangles_below_cut=int(low.sum()), nails_lowest_y=float(a[:, 1].min()))
    if low.any():
        rows = np.repeat(~low, 3)
        values = np.asarray(header["parts"]["root"]["vertices"], dtype=object).reshape(-1, 8)[rows].ravel().tolist()
        header["parts"]["root"]["vertices"] = values
        header["triangle_count"] = len(values) // 24
        header["release_approved"] = False
        header["derived"] = "toenails of the removed small legs dropped for Project SEELE (R66)"
        p = os.path.join(out_dir, "lilith_nails_regrown.mesh.json")
        with open(p, "w", encoding="utf8") as f:
            json.dump(header, f, separators=(",", ":"), ensure_ascii=False)
        log("wrote %s: %d nail triangles removed" % (p, int(low.sum())))
    return out


# ------------------------------------------------------------------ checks, read back from the written file
def section(T, y):
    """Points where the triangles T (n,3,3) cross the height y."""
    pts = []
    for i0, i1 in ((0, 1), (1, 2), (2, 0)):
        pa, pb = T[:, i0], T[:, i1]
        m = (pa[:, 1] - y) * (pb[:, 1] - y) < 0
        t = (y - pa[m, 1]) / (pb[m, 1] - pa[m, 1])
        pts.append(pa[m] + t[:, None] * (pb[m] - pa[m]))
    return np.concatenate(pts)


def edge_lengths(T):
    return np.concatenate([np.linalg.norm(T[:, i] - T[:, (i + 1) % 3], axis=1) for i in range(3)])


def edge_kinds(T):
    """Median length of the edges along a ring, of those between rings, and of the diagonals, for ring-built parts."""
    hor, ver = [], []
    for i in range(3):
        d = T[:, i] - T[:, (i + 1) % 3]; L = np.linalg.norm(d, axis=1)
        flat = np.abs(d[:, 1]) < 0.25 * L
        hor += list(L[flat]); ver += list(L[~flat])
    ver = np.sort(ver)
    return float(np.median(hor)), float(np.median(ver[:len(ver) // 2])), float(np.median(ver[len(ver) // 2:]))


def verify(mesh_dir, out_dir):
    header, a = load_mesh(os.path.join(mesh_dir, "lilith_body.mesh.json"))
    out_header, b = load_mesh(os.path.join(out_dir, "lilith_regrown.mesh.json"))
    keep, ring, ring_up, diag, facts = find_cut(a)
    y_cut = facts["y_cut"]
    nk = int(keep.sum()) * 3
    r = {}
    r["header_keys_same_order"] = [k for k in out_header if k not in ("derived", "legs_top")] == list(header)
    r["parts"] = {k: len(v["vertices"]) // 24 for k, v in out_header["parts"].items()}
    r["legs_top"] = out_header.get("legs_top")
    r["license_and_attribution_unchanged"] = out_header["license"] == header["license"] and out_header["attribution"] == header["attribution"]
    r["release_approved"] = out_header["release_approved"]
    r["derived"] = out_header.get("derived")
    r["triangle_count_field"] = out_header["triangle_count"]
    r["triangle_count_actual"] = len(b) // 3
    r["kept_vertices_identical"] = bool(np.array_equal(b[:nk], a[np.repeat(keep, 3)]))
    r["kept_part_lowest_y"] = float(b[:nk, 1].min())
    new = b[nk:]
    T = new[:, :3].reshape(-1, 3, 3); N = new[:, 5:8].reshape(-1, 3, 3)
    r["new_triangles"] = len(T)
    r["new_vertex_highest_y"] = float(new[:, 1].max())
    r["new_vertices_above_cut"] = int((new[:, 1] > y_cut + 1e-6).sum())
    r["lowest_y"] = float(new[:, 1].min())
    r["all_values_finite"] = bool(np.isfinite(b).all())
    r["uv_values"] = np.unique(new[:, 3:5], axis=0).tolist()
    # flat shading and winding exactly as the original has them
    def flat_stats(T, N):
        fn = np.cross(T[:, 1] - T[:, 0], T[:, 2] - T[:, 0])
        fn /= np.maximum(np.linalg.norm(fn, axis=1, keepdims=True), 1e-12)
        same = (np.abs(N[:, 0] - N[:, 1]).max(1) < 1e-9) & (np.abs(N[:, 0] - N[:, 2]).max(1) < 1e-9)
        return int(same.sum()), float((-(fn * N[:, 0]).sum(1)).min())
    ta = a[:, :3].reshape(-1, 3, 3); na = a[:, 5:8].reshape(-1, 3, 3)
    r["original_triangles_with_one_normal_and_min_cos_to_minus_cross"] = list(flat_stats(ta, na))
    r["new_triangles_with_one_normal_and_min_cos_to_minus_cross"] = list(flat_stats(T, N))
    r["new_degenerate_triangles"] = int((np.linalg.norm(np.cross(T[:, 1] - T[:, 0], T[:, 2] - T[:, 0]), axis=1) < 1e-6).sum())
    r["normal_length_min_max"] = [float(np.linalg.norm(new[:, 5:8], axis=1).min()), float(np.linalg.norm(new[:, 5:8], axis=1).max())]
    # edges: the whole file welded; every edge of the new part and of the join must be shared by two triangles,
    # and walked in opposite directions by the two (so no triangle is turned over)
    W, F = weld(b[:, :3])
    ue, cnt = edge_counts(F)
    Fn = F[nk // 3:]
    is_new = np.zeros(len(W), bool); is_new[Fn.ravel()] = True
    touches_new = is_new[ue[:, 0]] & is_new[ue[:, 1]]
    r["open_edges_whole_file"] = int((cnt == 1).sum())
    r["open_edges_original_kept_part"] = facts["original_open_edges_in_kept_part"]
    r["open_edges_in_new_part_or_join"] = int(((cnt == 1) & touches_new).sum())
    r["edges_with_more_than_two_triangles_in_new_part"] = int(((cnt > 2) & touches_new).sum())
    directed = np.concatenate([Fn[:, [0, 1]], Fn[:, [1, 2]], Fn[:, [2, 0]]])
    seen = set(map(tuple, directed.tolist()))
    r["new_edges_walked_twice_the_same_way"] = len(directed) - len(seen)
    ring_ids = [int(np.argmin(np.abs(W - p).sum(1))) for p in ring]
    rs = set(ring_ids)
    ring_edges = [c for e, c in zip(ue.tolist(), cnt.tolist()) if e[0] in rs and e[1] in rs]
    r["ring_edges_and_their_triangle_counts"] = [len(ring_edges), sorted(set(ring_edges))]
    top = new[new[:, 1] > y_cut - 0.01, :3]
    kept_ring = b[:nk][np.abs(b[:nk, 1] - y_cut) < 0.01, :3]
    r["new_vertices_on_ring"] = int(len(np.unique(np.round(top, 4), axis=0)))
    r["new_ring_vertex_to_stored_ring_position_max_distance"] = float(max(np.abs(kept_ring - p).sum(1).min() for p in top))
    # pieces of the new part: the body (open only along the ring, where the torso closes it) and the toes
    ne, _ = edge_counts(Fn)
    nc, lab = components(len(W), ne)
    comp = lab[Fn[:, 0]]
    vol = (T[:, 0] * np.cross(T[:, 1], T[:, 2])).sum(1) / 6
    pieces = sorted(((int((comp == c).sum()), float(vol[comp == c].sum())) for c in np.unique(comp)), reverse=True)
    r["new_pieces"] = len(pieces)
    r["body_piece_triangles"] = pieces[0][0]
    # the body's volume with the ring closed by a flat lid (the lid wound like the rest: seen from above)
    c0 = ring.mean(0); lid = 0.0
    order = np.argsort(np.arctan2(ring[:, 0] - c0[0], ring[:, 2] - c0[2]))
    for i in range(len(order)):
        p, q = ring[order[i]], ring[order[(i + 1) % len(order)]]
        lid += float(c0 @ np.cross(p, q)) / 6
    r["body_signed_volume_with_lid"] = pieces[0][1] + lid
    r["toe_pieces_and_closed_and_volume_sign_negative"] = [len(pieces) - 1, int(((cnt == 1) & touches_new).sum()) == 0, all(v < 0 for _, v in pieces[1:])]
    r["original_signed_volume"] = float((ta[:, 0] * np.cross(ta[:, 1], ta[:, 2])).sum() / 6)
    key_p = set(map(tuple, np.round(new[:, :3], 2).tolist()))
    r["new_vertices_without_mirror_twin"] = int(sum((-p[0] if p[0] else 0.0, p[1], p[2]) not in key_p for p in key_p))
    # facet size: the torso just above the ring against the new part
    tk = b[:nk, :3].reshape(-1, 3, 3)
    waist = tk[(tk[:, :, 1].min(1) >= y_cut - 0.01) & (tk[:, :, 1].max(1) < y_cut + 42) & (np.abs(tk[:, :, 0]).max(1) < 80)]
    body_t = T[comp == np.unique(comp)[np.argmax([(comp == c).sum() for c in np.unique(comp)])]]
    def area(t): return 0.5 * np.linalg.norm(np.cross(t[:, 1] - t[:, 0], t[:, 2] - t[:, 0]), axis=1)
    r["torso_above_ring_triangles_edge_median_ring_between_diagonal_area"] = [len(waist), float(np.median(edge_lengths(waist)))] + list(edge_kinds(waist)) + [float(np.median(area(waist)))]
    for name, lo, hi in (("pelvis_and_thighs", KNEE_Y, y_cut), ("shanks", ANKLE_Y, KNEE_Y), ("feet", -1e9, ANKLE_Y), ("whole_new_body", -1e9, y_cut)):
        t = body_t[(body_t[:, :, 1].mean(1) > lo) & (body_t[:, :, 1].mean(1) <= hi)]
        r[name + "_triangles_edge_median_ring_between_diagonal_area"] = [len(t), float(np.median(edge_lengths(t)))] + list(edge_kinds(t)) + [float(np.median(area(t)))]
    # proportions measured on the mesh
    def width(y, side=True):
        s = section(body_t, y)
        if side: s = s[s[:, 0] > 0]
        return float(s[:, 0].max() - s[:, 0].min()), float(s[:, 2].max() - s[:, 2].min()), float(s[:, 0].min())
    waist_w = float(ring[:, 0].max() - ring[:, 0].min()); waist_d = float(ring[:, 2].max() - ring[:, 2].min())
    head_top = float(a[:, 1].max())
    r["waist_width_depth_at_cut"] = [waist_w, waist_d]
    hip = max(((width(y, False)[0], y) for y in np.arange(150.37, y_cut - 1, 1.0)))
    r["hip_width_and_height"] = [hip[0], float(hip[1])]
    r["hip_width_over_waist"] = hip[0] / waist_w
    crotch = None
    for y in np.arange(120.13, 200.0, 0.5):      # the crotch: the lowest height at which a section reaches the mirror plane
        s = section(body_t, y)
        if np.abs(s[:, 0]).min() < 0.6: crotch = float(y); break
    r["crotch_y"] = crotch
    for name, y in (("thigh_top", (crotch or 182.0) - 6.0), ("mid_thigh", MID_THIGH_Y), ("knee", KNEE_Y), ("calf", CALF_Y), ("ankle", ANKLE_Y)):
        w, d, inner = width(y - 0.01)
        r[name + "_y_width_depth_over_waist"] = [float(y), w, d, w / waist_w]
        r[name + "_gap_between_legs"] = 2 * inner
    below = new[(new[:, 1] < MID_THIGH_Y + 0.01) & (new[:, 0] > 0)]
    r["smallest_gap_between_legs_below_mid_thigh"] = float(2 * below[:, 0].min())
    r["smallest_gap_y"] = float(below[np.argmin(below[:, 0]), 1])
    feet = new[(new[:, 1] < ANKLE_Y - 10) & (new[:, 0] > 0)]
    r["smallest_gap_between_feet"] = float(2 * feet[:, 0].min())
    r["vertices_at_mirror_plane_below_crotch"] = int(((new[:, 1] < (crotch or 182.0) - 1) & (np.abs(new[:, 0]) < 0.5)).sum())
    r["head_top_y"] = head_top
    r["hip_joint_y_nominal"] = HIP_JOINT_Y
    r["leg_hip_joint_to_lowest"] = HIP_JOINT_Y - r["lowest_y"]
    r["hip_joint_to_head_top"] = head_top - HIP_JOINT_Y
    r["leg_over_upper"] = r["leg_hip_joint_to_lowest"] / r["hip_joint_to_head_top"]
    side = body_t[(body_t[:, :, 0] > 0).all(1)].reshape(-1, 3)
    front = lambda lo, hi: float(side[(side[:, 1] > lo) & (side[:, 1] < hi)][:, 2].max())
    r["knee_front_z_above_at_below"] = [front(KNEE_Y + 9.4, KNEE_Y + 10.6), front(KNEE_Y - 4, KNEE_Y + 4), front(KNEE_Y - 10.1, KNEE_Y - 8.9)]
    heel = side[(side[:, 1] < ANKLE_Y + 1) & (side[:, 1] > ANKLE_Y - 32)]
    r["ankle_back_z_and_heel_rearmost_z"] = [float(side[np.abs(side[:, 1] - ANKLE_Y) < 0.6][:, 2].min()), float(heel[:, 2].min())]
    r["toe_tip_foremost_z"] = float(new[new[:, 1] < -60][:, 2].max())
    r["extent_new_part"] = [new[:, :3].min(0).round(2).tolist(), new[:, :3].max(0).round(2).tolist()]
    r["budget_new_triangles_max_8000"] = len(T) <= 8000
    return r


def main(argv):
    if len(argv) < 3: sys.exit(__doc__)
    mesh_dir, out_dir = argv[1], argv[2]
    facts = build(mesh_dir, out_dir)
    facts.update(nails(mesh_dir, out_dir, facts["y_cut"]))
    facts["checks"] = verify(mesh_dir, out_dir)
    with open(os.path.join(out_dir, "report.json"), "w", encoding="utf8") as f:
        json.dump(facts, f, indent=1)
    for k, v in facts.items():
        if k != "checks": print("  %-40s %s" % (k, v))
    for k, v in facts["checks"].items(): print("  check %-70s %s" % (k, v))


if __name__ == "__main__":
    main(sys.argv)
