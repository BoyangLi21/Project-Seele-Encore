"""The UN forces of the Sachiel prologue (R66): an original VTOL gunship, a fighter jet, a missile battery, an
anti-aircraft gun and the N2 mine, as they are drawn (client-side only, SachielPrologueFxR66).

    python tools/build_prologue_un_r66.py [out.json]

Writes src/main/resources/assets/projectseele/mesh/prologue_un_r66.json unless a path is given.

All shapes are our own and built from boxes, prisms and lofted sections here; nothing is taken from the series' models
or art. Sizes are in blocks, nose (or muzzle) at +z, up at +y, origin at the craft's centre of mass (the gun and the
battery: at their base on the ground; their moving parts about their own pivot, see "pivots").

  gunship      tilt-rotor gunship, 21 long, 25 across the nacelles: a slab-sided hull with a stepped, glazed nose,
               a chin gun, stub wings with two rocket pods each, nacelles at the wing tips standing up (hover), an
               H tail on a short boom. Proprotors are the separate part "gunship_rotor" (three blades, radius 4.6,
               in the plane y 0, spun by the client about +y at each nacelle top: "rotors").
  fighter      single-seat fighter, 16 long, 10.4 span: a lofted fuselage, cheek intakes, a cranked delta wing, twin
               canted fins and small tailplanes; "nozzles" are where the client lights the afterburners.
  launcher_*   a six-cell missile battery: base (pad, turntable, yoke) and pod (pivot at its trunnions).
  gun_*        a twin 35 mm-class anti-aircraft gun: base (pad, ring) and head (housing and barrels, about its pivot).
  n2_mine      the N2 weapon as it falls: a fat finned body with a yellow band, 6 long.

Format: {"stride": 5, "palettes": {name: [[r, g, b], ...]}, "parts": {name: [x, y, z, role, shade, ...]}}; a vertex's
colour is palettes[livery][role] * shade. Liveries: "un" (pale grey with UN blue), "wreck" (burnt).
"""
import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'src/main/resources/assets/projectseele/mesh/prologue_un_r66.json'

SKIN, UNDER, DARK, GLASS, ACCENT, STEEL, EXHAUST, WARN, CONCRETE, OLIVE, LIGHT, WHITE = range(12)
PALETTES = {
    'un': [(178, 186, 190), (150, 158, 163), (36, 40, 46), (24, 44, 62), (46, 112, 168), (112, 120, 126), (70, 60, 54),
           (222, 176, 46), (142, 140, 134), (92, 102, 86), (238, 70, 48), (232, 236, 238)],
    'wreck': [(46, 42, 40), (34, 32, 31), (18, 17, 17), (20, 18, 18), (40, 36, 34), (52, 48, 46), (30, 26, 24),
              (58, 46, 30), (60, 58, 54), (38, 36, 32), (90, 40, 20), (70, 66, 62)],
}

parts = {}
target = 'gunship'


def tri(a, b, c, role, shade=1.0):
    out = parts.setdefault(target, [])
    for p in (a, b, c):
        out.extend([round(p[0], 3), round(p[1], 3), round(p[2], 3), role, round(shade, 3)])


def sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])


def dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def quad(a, b, c, d, role, shade=1.0):
    tri(a, b, c, role, shade)
    tri(a, c, d, role, shade)


def face(points, role, shade=1.0, centre=None):
    """A planar convex face; flipped to point away from centre when one is given."""
    pts = list(points)
    if centre is not None:
        n = cross(sub(pts[1], pts[0]), sub(pts[2], pts[0]))
        mid = tuple(sum(p[k] for p in pts) / len(pts) for k in range(3))
        if dot(n, sub(mid, centre)) < 0:
            pts.reverse()
    for i in range(1, len(pts) - 1):
        tri(pts[0], pts[i], pts[i + 1], role, shade)


def both(points, role, shade=1.0):
    pts = list(points)
    face(pts, role, shade)
    face(pts[::-1], role, shade * .8)


def box(x0, y0, z0, x1, y1, z1, role, shade=1.0, top=None):
    v = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
    faces = ((0, 3, 2, 1), (4, 5, 6, 7), (0, 4, 7, 3), (1, 2, 6, 5), (3, 7, 6, 2), (0, 1, 5, 4))
    for i, f in enumerate(faces):
        r = top if (top is not None and i == 4) else role
        s = shade * (1.0 if i == 4 else .78 if i == 5 else .9)
        quad(*[v[k] for k in f], r, s)


def prism(section, z0, z1, role, shade=1.0, cap0=True, cap1=True, x=0.0, y=0.0):
    """An extrusion along z of a convex (x, y) section."""
    n = len(section)
    c = (x, y, (z0 + z1) / 2)
    for i in range(n):
        a, b = section[i], section[(i + 1) % n]
        face([(x + a[0], y + a[1], z0), (x + b[0], y + b[1], z0), (x + b[0], y + b[1], z1), (x + a[0], y + a[1], z1)],
             role, shade * (.84 + .16 * max(0.0, (a[1] + b[1]) / (2 * max(1e-6, max(abs(p[1]) for p in section))))), c)
    if cap0:
        face([(x + p[0], y + p[1], z0) for p in section], role, shade * .8, c)
    if cap1:
        face([(x + p[0], y + p[1], z1) for p in section], role, shade * .8, c)


def loft(sections, role_of=None, shade=1.0):
    """Lofts closed rings (lists of points, same count) in order; ends capped."""
    n = len(sections[0])
    for j in range(len(sections) - 1):
        r0, r1 = sections[j], sections[j + 1]
        c = tuple((sum(p[k] for p in r0) + sum(p[k] for p in r1)) / (2 * n) for k in range(3))
        for i in range(n):
            a, b, cc, d = r0[i], r0[(i + 1) % n], r1[(i + 1) % n], r1[i]
            up = (a[1] + b[1] - 2 * c[1])
            role = role_of(i, j) if role_of else SKIN
            face([a, b, cc, d], role, shade * (.8 + .2 * (1 if up > 0 else 0)), c)
    for ring, k in ((sections[0], 0), (sections[-1], -1)):
        c0 = tuple(sum(p[q] for p in ring) / n for q in range(3))
        inner = sections[1] if k == 0 else sections[-2]
        ci = tuple(sum(p[q] for p in inner) / n for q in range(3))
        face(ring, role_of(0, -1) if role_of else SKIN, shade * .75, ci)


def cylinder(p0, p1, r0, r1, role, n=10, shade=1.0, caps=True):
    """A (tapered) cylinder between p0 and p1."""
    axis = sub(p1, p0)
    length = math.sqrt(dot(axis, axis))
    ax = tuple(v / length for v in axis)
    seed = (0, 1, 0) if abs(ax[1]) < .9 else (1, 0, 0)
    u = cross(ax, seed)
    lu = math.sqrt(dot(u, u))
    u = tuple(v / lu for v in u)
    w = cross(ax, u)
    ring = lambda p, r: [tuple(p[k] + r * (math.cos(2 * math.pi * i / n) * u[k] + math.sin(2 * math.pi * i / n) * w[k]) for k in range(3)) for i in range(n)]
    a, b = ring(p0, r0), ring(p1, r1)
    c = tuple((p0[k] + p1[k]) / 2 for k in range(3))
    for i in range(n):
        face([a[i], a[(i + 1) % n], b[(i + 1) % n], b[i]], role, shade * (.8 + .2 * max(0, (a[i][1] - c[1]) / max(r0, 1e-3))), c)
    if caps:
        face(a, role, shade * .75, c)
        face(b, role, shade * .75, c)


def mirror_x(fn):
    for s in (-1, 1):
        fn(s)


# ------------------------------------------------------------------ gunship
GUNSHIP_ROTORS = [(-12.4, 3.6, 0.6), (12.4, 3.6, 0.6)]


def gunship():
    global target
    target = 'gunship'
    # Hull: an eight-sided section, slab sides, flat belly; lofted from the nose to the boom.
    def sec(z, w, h, y0, chin=0.0):
        hw, top = w / 2, y0 + h
        return [(-hw, y0 + chin, z), (hw, y0 + chin, z), (hw * 1.06, y0 + h * .45, z), (hw * .8, top - h * .1, z),
                (hw * .45, top, z), (-hw * .45, top, z), (-hw * .8, top - h * .1, z), (-hw * 1.06, y0 + h * .45, z)]
    hull = [sec(-6.5, 3.2, 3.0, -1.4), sec(-2.0, 3.6, 3.6, -1.8), sec(3.5, 3.6, 3.6, -1.8), sec(6.5, 3.4, 3.2, -1.7),
            sec(8.8, 2.8, 2.5, -1.5, .3), sec(10.3, 1.6, 1.5, -1.2, .4)]
    loft(hull, lambda i, j: UNDER if i == 0 else SKIN)
    # Glazed, stepped nose: two canopy panels over the front sections.
    for s in (-1, 1):
        face([(s * 1.38, 1.0, 6.5), (s * 1.12, 0.62, 8.8), (s * .5, .95, 8.8), (s * .76, 1.45, 6.5)], GLASS, 1.0, (0, 0, 7))
        face([(s * 1.55, .6, 3.6), (s * 1.38, 1.0, 6.5), (s * .76, 1.45, 6.5), (s * .82, 1.8, 3.6)], GLASS, .9, (0, 0, 5))
    face([(-.76, 1.45, 6.5), (.76, 1.45, 6.5), (.5, .95, 8.8), (-.5, .95, 8.8)], GLASS, 1.1, (0, 0, 7))
    # Cabin door outlines and the UN band along the hull.
    for s in (-1, 1):
        box(s * 1.92 - .04, -.9, -1.2, s * 1.92 + .04, .9, 1.6, DARK)
        box(s * 1.93 - .03, -1.1, -6.2, s * 1.93 + .03, -.6, 5.8, ACCENT)
    # Tail boom and H tail.
    boom = [sec(-6.5, 2.2, 2.0, -.6), sec(-10.6, 1.0, 1.0, .1)]
    loft(boom, lambda i, j: UNDER if i == 0 else SKIN)
    box(-3.4, .7, -10.9, 3.4, .95, -9.3, SKIN)
    for s in (-1, 1):
        face([(s * 3.4, .6, -10.9), (s * 3.4, .6, -9.3), (s * 3.3, 3.6, -9.9), (s * 3.3, 3.6, -11.2)], SKIN, 1.0, (0, 1.5, -10))
        face([(s * 3.4, .6, -10.9), (s * 3.3, 3.6, -11.2), (s * 3.3, 3.6, -9.9), (s * 3.4, .6, -9.3)], SKIN, .8, (s * 6, 1.5, -10))
        box(s * 3.36 - .05, 2.3, -11.1, s * 3.36 + .05, 3.4, -9.9, ACCENT)
    # Stub wings, slightly anhedral, with two rocket pods each, nacelles at the tips.
    for s in (-1, 1):
        root, tip = 1.7, 11.6
        for top, y0, y1 in ((True, 1.3, 1.0), (False, 1.0, .75)):
            pts = [(s * root, y0, 1.6), (s * tip, y1, 1.2), (s * tip, y1, -1.0), (s * root, y0, -1.4)]
            face(pts, SKIN if top else UNDER, 1.0 if top else .8, (s * 6, 1.1 + (-1 if top else 1), 0))
        face([(s * root, 1.3, 1.6), (s * tip, 1.0, 1.2), (s * tip, .75, 1.2), (s * root, 1.0, 1.6)], SKIN, .9, (s * 6, 1.1, 0))
        face([(s * root, 1.3, -1.4), (s * tip, 1.0, -1.0), (s * tip, .75, -1.0), (s * root, 1.0, -1.4)], SKIN, .8, (s * 6, 1.1, 0))
        for px in (4.6, 7.4):
            cylinder((s * px, -.2, 2.6), (s * px, -.2, -1.6), .62, .62, DARK, 8)
            cylinder((s * px, -.2, 2.62), (s * px, -.2, 2.9), .62, .5, STEEL, 8)
            box(s * px - .12, .1, -.4, s * px + .12, .95, .8, STEEL)
        # Nacelle: standing up for hover; intake ring and exhaust at its foot.
        nx = s * 12.4
        cylinder((nx, -2.4, .6), (nx, 3.2, .6), 1.25, 1.35, SKIN, 12)
        cylinder((nx, 3.2, .6), (nx, 3.7, .6), 1.35, .7, STEEL, 12)
        cylinder((nx, -2.4, .6), (nx, -2.9, .6), 1.25, 1.0, EXHAUST, 12)
        box(nx - .05 - .0, -1.0, .6 - 1.36, nx + .05, 1.6, .6 - 1.3, ACCENT)
    # Chin gun under the nose.
    box(-.55, -2.35, 6.6, .55, -1.65, 7.7, DARK)
    cylinder((0, -2.0, 7.7), (0, -2.0, 10.6), .16, .14, STEEL, 6)
    # Sensor ball, skids.
    box(-.4, -2.1, 4.4, .4, -1.6, 5.2, GLASS)
    for s in (-1, 1):
        box(s * 1.5 - .12, -2.6, -4.5, s * 1.5 + .12, -1.8, -4.1, STEEL)
        box(s * 1.5 - .12, -2.6, 3.0, s * 1.5 + .12, -1.8, 3.4, STEEL)
        box(s * 1.5 - .2, -2.85, -5.2, s * 1.5 + .2, -2.6, 4.2, STEEL)
    # Lights: red port, green starboard (green stays as the light role with a different shade is not needed).
    box(-11.7, 1.0, -.1, -11.5, 1.2, .3, LIGHT)


def gunship_rotor():
    global target
    target = 'gunship_rotor'
    n = 3
    for k in range(n):
        a = 2 * math.pi * k / n
        r0, r1 = .55, 4.6
        def p(r, ang, y):
            return (r * math.cos(ang), y, r * math.sin(ang))
        a0, a1 = a - .09, a + .09
        b0, b1 = a - .05, a + .03
        top = [p(r0, a0, .05), p(r1, b0, .14), p(r1, b1, .06), p(r0, a1, -.04)]
        both(top, DARK)
        # A painted tip.
        tipa, tipb = p(r1 - .7, b0 - .01, .13), p(r1 - .7, b1 + .01, .07)
        both([tipa, top[1], top[2], tipb], WARN)
    cylinder((0, -.25, 0), (0, .35, 0), .6, .45, STEEL, 10)
    cylinder((0, .35, 0), (0, .7, 0), .45, .05, SKIN, 10, caps=False)


# ------------------------------------------------------------------ fighter
FIGHTER_NOZZLES = [(-.62, -.05, -8.3), (.62, -.05, -8.3)]


def fighter():
    global target
    target = 'fighter'
    def ring(z, w, h, y=0.0, flat=0.0):
        pts = []
        for i in range(10):
            a = 2 * math.pi * i / 10
            x, yy = math.cos(a) * w / 2, math.sin(a) * h / 2
            if yy < 0:
                yy *= (1 - flat)
            pts.append((x, y + yy, z))
        return pts
    stations = [(8.4, .05, .05, .0), (7.4, .55, .5, -.02), (5.8, 1.05, .95, -.04), (3.6, 1.5, 1.35, .0),
                (1.0, 2.2, 1.3, .0, .3), (-3.0, 2.4, 1.2, .0, .35), (-6.4, 2.2, 1.05, .0, .3), (-8.3, 1.9, .9, .0, .2)]
    rings = [ring(st[0], st[1], st[2], st[3], st[4] if len(st) > 4 else 0) for st in stations]
    loft(rings, lambda i, j: UNDER if i in (6, 7, 8) else SKIN)
    # Canopy.
    can = [(-.42, .5, 4.6), (.42, .5, 4.6), (.36, .5, 1.6), (-.36, .5, 1.6)]
    face([(-.42, .5, 4.6), (0, 1.05, 3.4), (.42, .5, 4.6)], GLASS, 1.1, (0, 0, 3))
    face([(.42, .5, 4.6), (0, 1.05, 3.4), (0, 1.0, 2.0), (.36, .5, 1.6)], GLASS, 1.0, (-1, 0, 3))
    face([(-.42, .5, 4.6), (-.36, .5, 1.6), (0, 1.0, 2.0), (0, 1.05, 3.4)], GLASS, 1.0, (1, 0, 3))
    face([(.36, .5, 1.6), (0, 1.0, 2.0), (-.36, .5, 1.6)], SKIN, .9, (0, 0, 3))
    # Cheek intakes.
    for s in (-1, 1):
        prism([(-.42, -.45), (.42, -.45), (.42, .35), (-.42, .35)], -3.2, 2.6, SKIN, .95, x=s * 1.25, y=-.15)
        face([(s * 1.25 - .32, -.5, 2.62), (s * 1.25 + .32, -.5, 2.62), (s * 1.25 + .32, .25, 2.62), (s * 1.25 - .32, .25, 2.62)], DARK, 1.0, (s * 1.25, 0, 0))
    # Cranked delta wing, thin slab.
    for s in (-1, 1):
        plan = [(s * 1.1, 1.8), (s * 2.4, .2), (s * 5.2, -4.4), (s * 5.2, -5.4), (s * 1.1, -6.2)]
        for top, y in ((True, .12), (False, -.12)):
            pts = [(x, y, z) for x, z in plan]
            face(pts, SKIN if top else UNDER, 1.0 if top else .8, (s * 3, -1 if top else 1, -2))
        for i in range(len(plan) - 1):
            (xa, za), (xb, zb) = plan[i], plan[i + 1]
            face([(xa, .12, za), (xb, .12, zb), (xb, -.12, zb), (xa, -.12, za)], SKIN, .85, (s * 2.5, 0, -2.5))
        box(s * 5.1 - .04, -.13, -5.3, s * 5.1 + .04, .13, -4.5, ACCENT)
        box(s * 5.15 - .05, .0, -5.4, s * 5.15 + .05, .12, -4.4, LIGHT)
        # Tailplane.
        tp = [(s * 1.0, -6.6), (s * 3.2, -8.2), (s * 3.2, -8.9), (s * 1.0, -8.6)]
        for top, y in ((True, .06), (False, -.08)):
            face([(x, y, z) for x, z in tp], SKIN if top else UNDER, 1.0 if top else .8, (s * 2, -1 if top else 1, -7.8))
        # Canted fin.
        lean = .28
        base = [(s * .75, .55, -5.6), (s * .75, .55, -8.4)]
        topp = [(s * (.75 + lean * 2.6), 3.15, -7.6), (s * (.75 + lean * 2.6), 3.15, -8.6)]
        face([base[0], base[1], topp[1], topp[0]], SKIN, 1.0, (s * -3, 1, -7))
        face([base[0], topp[0], topp[1], base[1]], SKIN, .85, (s * 3, 1, -7))
        face([(s * (.75 + lean * 2.0), 2.4, -7.2), (s * (.75 + lean * 2.6), 3.15, -7.6), (s * (.75 + lean * 2.6), 3.15, -8.6),
              (s * (.75 + lean * 2.0), 2.4, -8.5)], ACCENT, 1.0, (s * -3, 1, -8))
    # Nozzles.
    for x, y, z in FIGHTER_NOZZLES:
        cylinder((x, y, z + .5), (x, y, z), .55, .5, EXHAUST, 10)
    # A missile under each wing.
    for s in (-1, 1):
        cylinder((s * 3.2, -.42, .4), (s * 3.2, -.42, -3.0), .16, .16, WHITE, 6)
        cylinder((s * 3.2, -.42, .4), (s * 3.2, -.42, .85), .16, .02, WHITE, 6, caps=False)


# ------------------------------------------------------------------ ground weapons
LAUNCHER_PIVOT = (0.0, 2.9, 0.0)
GUN_PIVOT = (0.0, 2.2, 0.0)


def launcher():
    global target
    target = 'launcher_base'
    octa = [(math.cos(math.pi / 8 + i * math.pi / 4) * 4.4, math.sin(math.pi / 8 + i * math.pi / 4) * 4.4) for i in range(8)]
    for i in range(8):
        a, b = octa[i], octa[(i + 1) % 8]
        face([(a[0], -1.5, a[1]), (b[0], -1.5, b[1]), (b[0], .6, b[1]), (a[0], .6, a[1])], CONCRETE, .9, (0, 0, 0))
    face([(p[0], .6, p[1]) for p in octa], CONCRETE, 1.0, (0, -1, 0))
    cylinder((0, .6, 0), (0, 1.5, 0), 2.6, 2.4, OLIVE, 12)
    for s in (-1, 1):
        box(s * 1.9, 1.5, -.8, s * 2.4, 3.3, .8, OLIVE)
    box(-2.0, .6, 2.6, -1.0, 1.4, 3.6, WARN)
    target = 'launcher_pod'
    # About its trunnion pivot; cells open at +z.
    box(-1.85, -1.4, -3.2, 1.85, 1.4, 3.0, OLIVE)
    box(-1.86, -1.0, -2.4, 1.86, -.6, 2.4, ACCENT)
    for cx in (-1.2, 0, 1.2):
        for cy in (-.65, .65):
            box(cx - .45, cy - .45, 3.0, cx + .45, cy + .45, 3.06, DARK)
            box(cx - .3, cy - .3, 3.06, cx + .3, cy + .3, 3.08, WARN)


def gun():
    global target
    target = 'gun_base'
    hexa = [(math.cos(i * math.pi / 3) * 3.4, math.sin(i * math.pi / 3) * 3.4) for i in range(6)]
    for i in range(6):
        a, b = hexa[i], hexa[(i + 1) % 6]
        face([(a[0], -1.5, a[1]), (b[0], -1.5, b[1]), (b[0], .4, b[1]), (a[0], .4, a[1])], CONCRETE, .9, (0, 0, 0))
    face([(p[0], .4, p[1]) for p in hexa], CONCRETE, 1.0, (0, -1, 0))
    cylinder((0, .4, 0), (0, 1.4, 0), 1.9, 1.7, OLIVE, 12)
    target = 'gun_head'
    box(-1.6, -.8, -1.8, 1.6, 1.0, 1.4, OLIVE)
    face([(-1.6, 1.0, 1.4), (1.6, 1.0, 1.4), (1.3, .2, 2.3), (-1.3, .2, 2.3)], OLIVE, 1.0, (0, -1, 0))
    face([(-1.6, -.8, 1.4), (-1.3, .2, 2.3), (1.3, .2, 2.3), (1.6, -.8, 1.4)], OLIVE, .85, (0, 1, 0))
    box(-1.0, 1.0, -1.2, .4, 1.5, .2, DARK)
    for s in (-1, 1):
        cylinder((s * 1.95, .1, -.4), (s * 1.95, .1, 1.6), .42, .42, OLIVE, 8)
        cylinder((s * 1.95, .1, 1.6), (s * 1.95, .1, 6.4), .14, .12, STEEL, 6)
        cylinder((s * 1.95, .1, 6.4), (s * 1.95, .1, 7.0), .22, .22, DARK, 6)
    box(-1.62, -.3, -1.0, 1.62, .1, .2, ACCENT)


def n2_mine():
    global target
    target = 'n2_mine'
    cylinder((0, 0, 3.0), (0, 0, -2.0), .95, .95, DARK, 14)
    cylinder((0, 0, 3.0), (0, 0, 3.9), .95, .25, DARK, 14, caps=False)
    cylinder((0, 0, -2.0), (0, 0, -3.0), .95, .55, DARK, 14)
    cylinder((0, 0, 1.2), (0, 0, .5), .97, .97, WARN, 14)
    for k in range(4):
        a = math.pi / 4 + k * math.pi / 2
        dx, dy = math.cos(a), math.sin(a)
        both([(dx * .6, dy * .6, -1.6), (dx * 1.9, dy * 1.9, -2.6), (dx * 1.9, dy * 1.9, -3.2), (dx * .55, dy * .55, -3.0)], STEEL)


def build():
    gunship()
    gunship_rotor()
    fighter()
    launcher()
    gun()
    n2_mine()
    return {'stride': 5, 'schema': 'projectseele.prologue-un.r66.v1',
            'rotors': [list(p) for p in GUNSHIP_ROTORS], 'nozzles': [list(p) for p in FIGHTER_NOZZLES],
            'pivots': {'launcher_pod': list(LAUNCHER_PIVOT), 'gun_head': list(GUN_PIVOT)},
            'palettes': {k: [list(c) for c in v] for k, v in PALETTES.items()}, 'parts': parts}


if __name__ == '__main__':
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else OUT
    data = build()
    for name, values in data['parts'].items():
        xs, ys, zs = values[0::5], values[1::5], values[2::5]
        print('%-14s %5d triangles  x %6.2f..%6.2f  y %6.2f..%6.2f  z %6.2f..%6.2f' % (
            name, len(xs) // 3, min(xs), max(xs), min(ys), max(ys), min(zs), max(zs)))
        assert len(values) % 15 == 0
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(data, separators=(',', ':')), encoding='utf-8')
    print('wrote', out, out.stat().st_size, 'bytes')
