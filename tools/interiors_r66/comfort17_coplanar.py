"""Coplanar overlaps in the baked Comfort 17 faces (pure Python, shared by the exporter and the offline probe).

Two same-facing parallel faces close together z-fight once the depth buffer runs out of precision: with Minecraft's
0.05 near plane a 24-bit buffer resolves about 1 mm at 30 m, 12 mm at 100 m and 5 cm at 200 m, so a floor left under a
2 cm slab flickers from across the city. Faces facing opposite ways never fight: chunk geometry culls back faces.

resolve() removes the covered part from the face behind. For exactly coplanar faces a face narrower than DETAIL (trim,
frame strips, marks) counts as in front, the narrower first; between wider faces the one drawn later wins (finishes are
drawn after the structure they cover). A gap between the planes must lie inside solids, apart from at most SLIT of air,
or the cut would open a visible crack.
Door leaves move, so a mesh face coplanar with a leaf in either state is pushed back instead of cut.
"""

import math
import collections

COPLANAR = 1e-4
NUDGE = 0.002
DETAIL = 0.5
SLIT = 0.0025


def newell(poly):
    nx = ny = nz = 0.0
    n = len(poly)
    for i in range(n):
        x0, y0, z0 = poly[i]
        x1, y1, z1 = poly[(i + 1) % n]
        nx += (y0 - y1) * (z0 + z1)
        ny += (z0 - z1) * (x0 + x1)
        nz += (x0 - x1) * (y0 + y1)
    m = math.sqrt(nx * nx + ny * ny + nz * nz)
    return (nx / m, ny / m, nz / m, m / 2) if m > 1e-12 else None


def project(poly, k):
    a, b = [i for i in range(3) if i != k]
    return [(p[a], p[b]) for p in poly]


def sarea(p):
    return 0.5 * sum(p[i][0] * p[(i + 1) % len(p)][1] - p[(i + 1) % len(p)][0] * p[i][1] for i in range(len(p)))


def width(poly):
    """Narrowest extent of a face in its own plane (axis-aligned faces exactly)."""
    r = newell(poly)
    if r is None:
        return 0.0
    k = max(range(3), key=lambda j: abs(r[j]))
    p2 = project(poly, k)
    return min(max(p[j] for p in p2) - min(p[j] for p in p2) for j in (0, 1))


def clip_half(poly, a, b, keep_left=True):
    """Clip a 2D polygon by the line a->b, keeping the left (or right) side."""
    out = []
    if not poly:
        return out

    def side(p):
        s = (b[0] - a[0]) * (p[1] - a[1]) - (b[1] - a[1]) * (p[0] - a[0])
        return s if keep_left else -s

    prev = poly[-1]
    sp = side(prev)
    for cur in poly:
        sc = side(cur)
        if (sp >= 0) != (sc >= 0):
            t = sp / (sp - sc)
            out.append((prev[0] + t * (cur[0] - prev[0]), prev[1] + t * (cur[1] - prev[1])))
        if sc >= 0:
            out.append(cur)
        prev, sp = cur, sc
    return out


def intersect(p, q):
    """Convex 2D intersection; q must be anticlockwise."""
    r = p
    for i in range(len(q)):
        r = clip_half(r, q[i], q[(i + 1) % len(q)], True)
        if len(r) < 3:
            return []
    return r


def subtract(p, q, eps=1e-7):
    """Convex 2D p minus convex anticlockwise q, as convex pieces."""
    pieces = []
    rest = p
    for i in range(len(q)):
        a, b = q[i], q[(i + 1) % len(q)]
        out = clip_half(rest, a, b, False)
        if len(out) >= 3 and abs(sarea(out)) > eps:
            pieces.append(out)
        rest = clip_half(rest, a, b, True)
        if len(rest) < 3:
            break
    return pieces


class Face:
    __slots__ = ("poly", "tag", "n", "area", "d", "k", "p2", "bb", "i", "flip", "key")

    def __init__(self, poly, tag, i, order=(DETAIL, 0)):
        self.poly = poly
        self.tag = tag
        self.i = i
        r = newell(poly)
        if r is None:
            self.n = None
            return
        self.n = r[:3]
        self.area = r[3]
        self.d = sum(self.n[j] * poly[0][j] for j in range(3))
        self.k = max(range(3), key=lambda j: abs(self.n[j]))
        p2 = project(poly, self.k)
        self.flip = sarea(p2) < 0
        self.p2 = list(reversed(p2)) if self.flip else p2
        xs = [p[0] for p in self.p2]
        ys = [p[1] for p in self.p2]
        self.bb = (min(xs), min(ys), max(xs), max(ys))
        # order = (width of the authored face, drawing sequence). A fixed sort key keeps "in front of" transitive.
        self.key = (round(self.d / COPLANAR), -min(order[0], DETAIL), order[1], i)


def faces_from(items):
    """items: (poly, tag) or (poly, tag, rank)."""
    out = []
    for i, item in enumerate(items):
        f = Face(item[0], item[1], i, item[2] if len(item) > 2 else (DETAIL, 0))
        if f.n is not None and f.area > 1e-8:
            out.append(f)
    return out


def pairs(faces, tol=0.01, cell=1.0, min_area=1e-5):
    """Same-facing parallel faces within tol along the normal whose projections overlap: (f, g, area, gap)."""
    grid = collections.defaultdict(list)
    for f in faces:
        key = tuple(round(c * 2000) for c in f.n)
        db = math.floor(f.d / tol)
        x0, y0, x1, y1 = f.bb
        for cx in range(math.floor(x0 / cell), math.floor(x1 / cell) + 1):
            for cy in range(math.floor(y0 / cell), math.floor(y1 / cell) + 1):
                grid[(key, db, cx, cy)].append(f)
    seen = set()
    out = []
    for (key, db, cx, cy), lst in list(grid.items()):
        cands = list(lst) + list(grid.get((key, db + 1, cx, cy), ()))
        for f in lst:
            for g in cands:
                if g is f:
                    continue
                pk = (min(f.i, g.i), max(f.i, g.i))
                if pk in seen or abs(f.d - g.d) > tol:
                    continue
                if sum(a * b for a, b in zip(f.n, g.n)) < 0.99999:
                    continue
                if f.bb[2] <= g.bb[0] or g.bb[2] <= f.bb[0] or f.bb[3] <= g.bb[1] or g.bb[3] <= f.bb[1]:
                    continue
                seen.add(pk)
                inter = intersect(f.p2, g.p2)
                if len(inter) < 3:
                    continue
                a = abs(sarea(inter)) / abs(f.n[f.k])
                if a >= min_area:
                    out.append((f, g, a, abs(f.d - g.d)))
    return out


def lift(p2, f):
    """Points in f's projection back onto f's plane."""
    k = f.k
    a, b = [i for i in range(3) if i != k]
    out = []
    for u, v in p2:
        q = [0.0, 0.0, 0.0]
        q[a], q[b] = u, v
        q[k] = (f.d - f.n[a] * u - f.n[b] * v) / f.n[k]
        out.append(tuple(q))
    return out


def samples(poly3):
    c = tuple(sum(p[i] for p in poly3) / len(poly3) for i in range(3))
    out = [c]
    n = len(poly3)
    for j, p in enumerate(poly3):
        q = poly3[(j + 1) % n]
        for t in (0.9, 0.5):
            out.append(tuple(c[i] + t * (p[i] - c[i]) for i in range(3)))
        out.append(tuple(c[i] + 0.9 * ((p[i] + q[i]) / 2 - c[i]) for i in range(3)))
    return out


def convex_solid(verts, faces):
    """Bounds and outward planes of a closed convex piece, or None."""
    if len(faces) < 4:
        return None
    edges = collections.Counter()
    for f in faces:
        for j in range(len(f)):
            edges[frozenset((f[j], f[(j + 1) % len(f)]))] += 1
    if any(c != 2 for c in edges.values()):
        return None
    c = tuple(sum(v[i] for v in verts) / len(verts) for i in range(3))
    planes = []
    for f in faces:
        r = newell([verts[j] for j in f])
        if r is None:
            return None
        n = r[:3]
        d = sum(n[i] * verts[f[0]][i] for i in range(3))
        if sum(n[i] * c[i] for i in range(3)) > d:
            n = tuple(-x for x in n)
            d = -d
        if d - sum(n[i] * c[i] for i in range(3)) < 1e-6:
            return None
        if any(sum(n[i] * v[i] for i in range(3)) > d + 1e-6 for v in verts):
            return None
        planes.append((n, d))
    lo = tuple(min(v[i] for v in verts) for i in range(3))
    hi = tuple(max(v[i] for v in verts) for i in range(3))
    return lo + hi, planes


class SolidIndex:
    """Closed convex pieces (map coordinates). Door cells count as open air: their geometry is trimmed away."""

    def __init__(self, solids, open_cells=(), cell=2.0):
        self.cell = cell
        self.grid = collections.defaultdict(list)
        self.open = set(open_cells)
        for s in solids:
            b = s[0]
            for cx in range(math.floor(b[0] / cell), math.floor(b[3] / cell) + 1):
                for cy in range(math.floor(b[1] / cell), math.floor(b[4] / cell) + 1):
                    for cz in range(math.floor(b[2] / cell), math.floor(b[5] / cell) + 1):
                        self.grid[(cx, cy, cz)].append(s)

    def inside(self, p, m=1e-4):
        if (math.floor(p[0]), math.floor(p[1]), math.floor(p[2])) in self.open:
            return False
        for b, planes in self.grid.get(tuple(math.floor(p[i] / self.cell) for i in range(3)), ()):
            if all(b[i] - m < p[i] < b[i + 3] + m for i in range(3)) and all(
                n[0] * p[0] + n[1] * p[1] + n[2] * p[2] < d - m for n, d in planes
            ):
                return True
        return False

    def covered(self, q, n, length):
        """Length of the segment q + t n, 0 <= t <= length, that lies inside solids."""
        mid = tuple(q[i] + n[i] * length / 2 for i in range(3))
        if (math.floor(mid[0]), math.floor(mid[1]), math.floor(mid[2])) in self.open:
            return 0.0
        keys = {tuple(math.floor((q[i] + n[i] * t) / self.cell) for i in range(3)) for t in (0.0, length)}
        spans = []
        seen = set()
        for key in keys:
            for s in self.grid.get(key, ()):
                if id(s) in seen:
                    continue
                seen.add(id(s))
                lo, hi = 0.0, length
                for pn, d in s[1]:
                    a = pn[0] * q[0] + pn[1] * q[1] + pn[2] * q[2] - d
                    b = pn[0] * n[0] + pn[1] * n[1] + pn[2] * n[2]
                    if abs(b) < 1e-12:
                        if a > -1e-5:
                            lo = hi
                            break
                        continue
                    t = -a / b
                    if b > 0:
                        hi = min(hi, t)
                    else:
                        lo = max(lo, t)
                    if hi <= lo:
                        break
                if hi > lo:
                    spans.append((lo, hi))
        total, end = 0.0, 0.0
        for lo, hi in sorted(spans):
            lo = max(lo, end)
            if hi > lo:
                total += hi - lo
                end = hi
        return total

    def visible(self, pts3, n, off=0.002):
        """Any sample just in front of the face lies outside every solid."""
        return any(not self.inside(tuple(q[i] + n[i] * off for i in range(3))) for q in pts3)


def gap_closed(index, region, n, gap):
    """The slab between a face region and a parallel plane gap ahead holds no more than SLIT of air anywhere."""
    c = tuple(sum(p[i] for p in region) / len(region) for i in range(3))
    probes = [c] + [tuple(c[i] + 0.95 * (p[i] - c[i]) for i in range(3)) for p in region]
    return all(gap - index.covered(q, n, gap) <= SLIT for q in probes)


def door_boxes(door_list):
    """door_list: (pos, facing, hinge, tag). Vanilla DoorBlock shapes over both halves, closed and open."""
    t = 3 / 16
    # Vanilla EAST/WEST/SOUTH/NORTH_AABB.
    shapes = {
        "E": (0, 0, 0, t, 1, 1),
        "W": (1 - t, 0, 0, 1, 1, 1),
        "S": (0, 0, 0, 1, 1, t),
        "N": (0, 0, 1 - t, 1, 1, 1),
    }
    swing = {"east": ("E", "N", "S"), "south": ("S", "E", "W"), "west": ("W", "S", "N"), "north": ("N", "W", "E")}
    out = []
    for (x, y, z), facing, hinge, tag in door_list:
        closed, right, left = swing[facing]
        for state, name in (("closed", closed), ("open", right if hinge == "right" else left)):
            s = shapes[name]
            out.append(((x + s[0], y + s[1], z + s[2], x + s[3], y + 1 + s[4], z + s[5]), tag, state))
    return out


def box_faces(b):
    x0, y0, z0, x1, y1, z1 = b
    c = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
    quads = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (2, 3, 7, 6), (1, 2, 6, 5), (3, 0, 4, 7)]
    return [[c[i] for i in q] for q in quads]


def leaf_faces(doors):
    """Faces of every door leaf in both states and with either hinge: (pos, facing) -> [(poly, label)]."""
    listed = [(p, facing, hinge, "%s %s" % (facing, hinge)) for p, facing in doors for hinge in ("left", "right")]
    return [(q, "%s %s" % (tag, state)) for b, tag, state in door_boxes(listed) for q in box_faces(b)]


def resolve(items, solids, open_cells, doors=(), tol=0.05):
    """items: (poly, tag, rank). Returns (items as (poly, tag), stats)."""
    faces = faces_from(items)
    index = SolidIndex(solids, open_cells)
    fronts = collections.defaultdict(list)
    stats = collections.Counter()
    for f, g, a, gap in pairs(faces, tol=tol, min_area=1e-6):
        front, back = (f, g) if f.key > g.key else (g, f)
        inter = intersect(f.p2, g.p2)
        if not index.visible(samples(lift(inter, front)), front.n):
            stats["hidden pairs"] += 1
            continue
        if gap >= COPLANAR and not gap_closed(index, lift(inter, back), back.n, gap):
            stats["open gap pairs kept"] += 1
            continue
        fronts[back.i].append(front)
        stats["cut pairs"] += 1
        stats["cut area m2"] += a
    # A mesh face lying on a leaf (any state) steps back so the leaf wins whenever it stands there.
    leaves = faces_from(leaf_faces(doors))
    for j, leaf in enumerate(leaves):
        leaf.i = -1 - j
    pushed = set()
    for f, g, a, gap in pairs(faces + leaves, tol=COPLANAR, min_area=1e-6):
        if (f.i < 0) == (g.i < 0):
            continue
        mesh = f if f.i >= 0 else g
        if mesh.i not in pushed:
            pushed.add(mesh.i)
            stats["faces pushed behind leaves"] += 1
    out = []
    by_i = {f.i: f for f in faces}
    for i, item in enumerate(items):
        poly, tag = item[0], item[1]
        f = by_i.get(i)
        if f is None:
            out.append((poly, tag))
            continue
        pieces = [f.p2]
        for front in fronts.get(i, ()):
            pieces = [q for p in pieces for q in subtract(p, front.p2)]
            if not pieces:
                break
        if i not in fronts:
            polys = [poly]
        else:
            polys = [lift(list(reversed(p)) if f.flip else p, f) for p in pieces if abs(sarea(p)) >= 1e-7]
        if i in pushed:
            polys = [[tuple(q[k] - f.n[k] * NUDGE for k in range(3)) for q in p] for p in polys]
        out.extend((p, tag) for p in polys)
    stats["faces in"] = len(items)
    stats["faces out"] = len(out)
    stats["cut area m2"] = round(stats["cut area m2"], 2)
    return out, stats
