"""The EVA transport's airframe as it is drawn (R66): an original flying wing with four lift fans buried in the wing.

    python tools/build_eva_transport_r66.py [out.json]

Writes src/main/resources/assets/projectseele/mesh/eva_transport_r66.json unless a path is given.

Drawing only. The aircraft's mechanics (sweeps, bearing patches, the underground lift's clearances) still use
un_transport_body in mesh/tv_facilities_r16.json (tools/build_un_transport_r29.py), so this airframe stays inside that
body's box (x -69..69, y -11..19, z -56..58, nose at +z) and keeps what the rig meets: the four winch housings at
(+-14, -11..-7, +-10), the keel under the belly, and the fans where the rotors turn ((+-29, -11) and (+-49, 9), disc at
y 4.8).

The shape is our own: one wing swept back from a round nose, a W trailing edge, a dorsal spine with the flight deck,
two engines each side of it, two fins, a cargo beam under the belly. Nothing is taken from the series' models or art.

Format: {"stride": 5, "palettes": {name: [[r, g, b], ...]}, "parts": {name: [x, y, z, role, shade, ...]}}; a vertex's
colour is palettes[livery][role] * shade. Parts: "body" and "fan" (one fan, about its own axis, blades in the plane y 0).
"""
import json
import math
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / 'src/main/resources/assets/projectseele/mesh/eva_transport_r66.json'

# Colour roles.
SKIN, UNDER, DARK, GLASS, ACCENT, STEEL, EXHAUST, WARN, LINE, PORT, STARBOARD, EDGE = range(12)
PALETTES = {
    # NERV: a near-black airframe, red markings.
    'nerv': [(66, 70, 80), (94, 100, 110), (24, 26, 30), (18, 34, 50), (186, 38, 32), (136, 144, 150), (236, 132, 42),
             (218, 172, 42), (40, 43, 50), (204, 42, 38), (46, 194, 98), (118, 124, 134)],
    # UN: pale grey, blue markings (the colours of the airframe it replaces).
    'un': [(206, 216, 219), (176, 188, 193), (25, 32, 38), (20, 38, 56), (48, 123, 172), (145, 158, 163), (232, 128, 40),
           (221, 168, 54), (120, 134, 141), (200, 40, 36), (44, 190, 96), (93, 110, 119)],
}

FANS = ((-29, -11), (29, -11), (-49, 9), (49, 9))
FAN_HOLE, FAN_IN, FAN_OUT, FAN_LOW, FAN_HIGH = 7.5, 7.0, 8.2, -1.2, 5.6
HALF_SPAN = 69.0

parts = {}
target = 'body'


def tri(a, b, c, role, shade=1.0):
    out = parts.setdefault(target, [])
    for p in (a, b, c):
        out.extend([round(p[0], 3), round(p[1], 3), round(p[2], 3), role, round(shade, 3)])


def quad(a, b, c, d, role, shade=1.0):
    tri(a, b, c, role, shade)
    tri(a, c, d, role, shade)


def box(x0, y0, z0, x1, y1, z1, role, shade=1.0):
    v = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
    for f in ((0, 3, 2, 1), (4, 5, 6, 7), (0, 4, 7, 3), (1, 2, 6, 5), (3, 7, 6, 2), (0, 1, 5, 4)):
        quad(*[v[i] for i in f], role, shade)


# --- the wing ---

def leading(x):
    """Leading edge: swept back from a round nose."""
    a = abs(x)
    return 58 - (math.sqrt(a * a + 16) - 4) * (53 / 65.1)


def trailing(x):
    """Trailing edge: a W, the centre body's tail between two notches."""
    a = abs(x)
    pts = ((0, -54), (7, -52), (15, -40), (24, -38), (33, -47), (69, -9))
    for (x0, z0), (x1, z1) in zip(pts, pts[1:]):
        if a <= x1:
            return z0 + (z1 - z0) * (a - x0) / (x1 - x0)
    return pts[-1][1]


def thickness(x):
    """Greatest thickness of the section at x."""
    a = abs(x)
    pts = ((0, 13.5), (10, 12.2), (18, 7.8), (30, 5.4), (50, 3.6), (66, 2.0), (69, 1.0))
    for (x0, t0), (x1, t1) in zip(pts, pts[1:]):
        if a <= x1:
            s = (a - x0) / (x1 - x0)
            return t0 + (t1 - t0) * s
    return pts[-1][1]


def middle(x):
    """Height of the section's middle: the wing sits a little above the centre body's."""
    a = abs(x)
    s = min(1, max(0, (a - 8) / 16))
    return .5 + (2.3 - .5) * (s * s * (3 - 2 * s)) + max(0, a - 40) * .012


def section(v):
    """Half thickness along the chord (v 0 at the leading edge, 1 at the trailing edge), 1 at its greatest."""
    v = min(1, max(0, v))
    return (v ** .7) * ((1 - v) ** 1.05) / ((.4 ** .7) * (.6 ** 1.05))


def surface(x, v, top):
    z = leading(x) + (trailing(x) - leading(x)) * v
    h = thickness(x) / 2 * section(v)
    return (x, middle(x) + (h if top else -h), z)


def wing():
    # Columns across the span (finer near the centre and the tip), rows along the chord (finer at the nose).
    xs = sorted(set([round(-HALF_SPAN + i * 1.5, 3) for i in range(93)] + [-68.4, 68.4, -.75, .75]))
    vs = [0, .02, .05, .066, .11, .17, .24, .32, .40, .48, .56, .64, .72, .80, .885, .9, .95, 1]
    for top in (True, False):
        grid = [[surface(x, v, top) for v in vs] for x in xs]
        # Vertices inside a fan's hole go out to its wall; a cell wholly inside is left out.
        inside = [[False] * len(vs) for _ in xs]
        for i, row in enumerate(grid):
            for j, p in enumerate(row):
                for fx, fz in FANS:
                    dx, dz = p[0] - fx, p[2] - fz
                    r = math.hypot(dx, dz)
                    if r < FAN_HOLE:
                        inside[i][j] = True
                        k = FAN_HOLE / max(r, 1e-6)
                        nx, nz = fx + dx * k, fz + dz * k
                        row[j] = (nx, p[1], nz)
        for i in range(len(xs) - 1):
            for j in range(len(vs) - 1):
                if inside[i][j] and inside[i + 1][j] and inside[i][j + 1] and inside[i + 1][j + 1]:
                    continue
                a, b, c, d = grid[i][j], grid[i + 1][j], grid[i + 1][j + 1], grid[i][j + 1]
                x = (xs[i] + xs[i + 1]) / 2
                v = (vs[j] + vs[j + 1]) / 2
                role, shade = panel(x, v, top)
                if top:
                    quad(a, d, c, b, role, shade)
                else:
                    quad(a, b, c, d, role, shade)
    # The tips are closed by the section itself (thin there).
    for side in (-1, 1):
        x = side * HALF_SPAN
        for j in range(len(vs) - 1):
            a, b = surface(x, vs[j], True), surface(x, vs[j + 1], True)
            c, d = surface(x, vs[j + 1], False), surface(x, vs[j], False)
            quad(a, b, c, d, PORT if side < 0 else STARBOARD)


def panel(x, v, top):
    """Colour of a wing cell: skin in panels of slightly different shade, a pale leading edge, dark control surfaces."""
    a = abs(x)
    if v < .05:
        return EDGE, 1.0
    if v < .066 and a > 14:
        return ACCENT, 1.0
    if top:
        if v > .9 and a > 34:
            return LINE, 1.0  # elevons
        if .885 < v <= .9 and a > 34:
            return DARK, 1.0
        if a > 66.5:
            return ACCENT, 1.0
        if 58 < a < 59.6 and .1 < v < .86:
            return ACCENT, 1.0
        shade = 1.0 + .045 * (((int(a // 6) * 7 + int(v * 6) * 13) % 5) - 2) / 2
        return SKIN, shade
    if a > 66.5 or 58 < a < 59.6 and .1 < v < .86:
        return ACCENT, 1.0
    if v > .9 and a > 34:
        return LINE, 1.0
    shade = 1.0 + .04 * (((int(a // 6) * 5 + int(v * 6) * 11) % 5) - 2) / 2
    return UNDER, shade


# --- lofted bodies ---

def loft(rings, role, shade=1.0, close_first=True, close_last=True, roles=None):
    """Skin over rings of the same number of points (each ring a closed loop, counter-clockwise seen from +z)."""
    n = len(rings[0])
    for k, (a, b) in enumerate(zip(rings, rings[1:])):
        for i in range(n):
            j = (i + 1) % n
            r = roles(k, i) if roles else (role, shade)
            quad(a[i], a[j], b[j], b[i], r[0], r[1])
    for ring, flip in ((rings[0], True), (rings[-1], False)):
        if (flip and not close_first) or (not flip and not close_last):
            continue
        cx = sum(p[0] for p in ring) / n
        cy = sum(p[1] for p in ring) / n
        cz = sum(p[2] for p in ring) / n
        for i in range(n):
            j = (i + 1) % n
            if flip:
                tri((cx, cy, cz), ring[j], ring[i], role, shade)
            else:
                tri((cx, cy, cz), ring[i], ring[j], role, shade)


def arch(z, half, base, height, n=12, x=0.0, flat=.0):
    """Half an ellipse standing on y = base, as a closed ring (the base closes it)."""
    ring = []
    for i in range(n + 1):
        t = math.pi * i / n
        ring.append((x + half * math.cos(t), base + height * (math.sin(t) ** (1 - flat)), z))
    return ring


def wing_top(x, z):
    v = (leading(x) - z) / (leading(x) - trailing(x))
    return middle(x) + thickness(x) / 2 * section(v)


def wing_bottom(x, z):
    v = (leading(x) - z) / (leading(x) - trailing(x))
    return middle(x) - thickness(x) / 2 * section(v)


def spine():
    """The dorsal body: flight deck forward, a ridge running aft to the tail. It stands sunk into the centre body."""
    stations = ((56.6, 1.2, 2.6), (52.0, 4.6, 6.4), (46.5, 7.4, 9.4), (40.0, 9.2, 11.4), (30.0, 10.6, 12.6),
                (14.0, 11.0, 12.8), (-8.0, 10.0, 11.8), (-26.0, 8.0, 9.8), (-40.0, 5.4, 7.2), (-51.0, 2.6, 4.0))
    rings = []
    for z, half, crest in stations:
        base = wing_top(0, z) - 2.0
        rings.append(list(reversed(arch(z, half, base, crest - base))))
    n = len(rings[0])

    def roles(k, i):
        j = n - 2 - i  # counted from the right-hand side over the top
        if i == n - 1:
            return SKIN, 1.0  # the base, inside the wing
        if k in (1, 2) and 2 <= j <= 9:
            return GLASS, 1.0 if (j + k) % 2 else 1.15
        if k == 3 and 4 <= j <= 7:
            return DARK, 1.0
        if j in (5, 6) and k >= 4:
            return LINE, 1.0
        return SKIN, 1.05 if k % 2 else .97
    loft(rings, SKIN, roles=roles)
    # Antenna blade and a beacon.
    box(-.25, 12.6, 2, .25, 15.2, 6, STEEL)
    box(-.5, 12.3, -18, .5, 13.1, -17, ACCENT)


def engine(x):
    """One engine on the upper surface: a raked intake, a nacelle to the trailing edge, an exhaust."""
    side = 1 if x > 0 else -1
    half = 2.5
    zs = (4.0, 0.0, -10.0, -24.0, -36.0, trailing(x) - 1.5)
    rings = []
    for k, z in enumerate(zs):
        v = (leading(x) - z) / (leading(x) - trailing(x))
        base = middle(x) + thickness(x) / 2 * section(v) - .6
        height = (2.6, 4.4, 4.8, 4.6, 3.8, 2.8)[k]
        rings.append(list(reversed(arch(z, half, base, height, n=8, x=x, flat=.35))))
    loft(rings, SKIN, roles=lambda k, i: (LINE, 1.0) if k == 0 else (SKIN, 1.03 if k % 2 else .97), close_first=False, close_last=False)
    # Intake mouth and exhaust: dark discs set in, a hot ring at the back.
    for ring, role, inset in ((rings[0], DARK, .0), (rings[-1], DARK, .0)):
        n = len(ring)
        cx = sum(p[0] for p in ring) / n
        cy = sum(p[1] for p in ring) / n
        cz = ring[0][2]
        front = ring is rings[0]
        for i in range(n):
            j = (i + 1) % n
            if front:
                tri((cx, cy, cz - 1.2), ring[j], ring[i], role)
            else:
                mid_i = tuple(cx + (ring[i][m] - cx) * .62 if m == 0 else (cy + (ring[i][m] - cy) * .62 if m == 1 else cz) for m in range(3))
                mid_j = tuple(cx + (ring[j][m] - cx) * .62 if m == 0 else (cy + (ring[j][m] - cy) * .62 if m == 1 else cz) for m in range(3))
                quad(ring[i], ring[j], mid_j, mid_i, STEEL)
                tri((cx, cy, cz + 1.0), mid_i, mid_j, EXHAUST)
    _ = side


def fin(x):
    """A swept fin on the outer engine."""
    t = .45
    base = wing_top(x, -30) + 1.0
    outline = ((-40.0, base), (-18.0, base), (-32.0, 18.6), (-42.0, 18.6))
    for sx, flip in ((x - t, True), (x + t, False)):
        p = [(sx, y, z) for z, y in outline]
        if flip:
            quad(p[0], p[3], p[2], p[1], SKIN, 1.05)
        else:
            quad(p[0], p[1], p[2], p[3], SKIN, 1.05)
    for (z0, y0), (z1, y1) in zip(outline, outline[1:] + outline[:1]):
        a, b, c, d = (x - t, y0, z0), (x + t, y0, z0), (x + t, y1, z1), (x - t, y1, z1)
        quad(a, b, c, d, EDGE)
        quad(d, c, b, a, EDGE)
    # A marking band across the top, a rudder line.
    for sx in (x - t - .03, x + t + .03):
        quad((sx, 16.6, -41.7), (sx, 16.6, -30.5), (sx, 17.6, -31.3), (sx, 17.6, -41.8), ACCENT)
        quad((sx, 17.6, -41.8), (sx, 17.6, -31.3), (sx, 16.6, -30.5), (sx, 16.6, -41.7), ACCENT)


def fan_duct(fx, fz):
    """The shroud of a lift fan: a ring standing a little proud of both wing surfaces, a warning band round its lip."""
    n = 40
    for i in range(n):
        a, b = 2 * math.pi * i / n, 2 * math.pi * (i + 1) / n

        def p(angle, r, y):
            return (fx + r * math.cos(angle), y, fz + r * math.sin(angle))
        # Outer wall, lip, inner wall, lower lip.
        quad(p(a, FAN_OUT, FAN_LOW), p(a, FAN_OUT, FAN_HIGH), p(b, FAN_OUT, FAN_HIGH), p(b, FAN_OUT, FAN_LOW), EDGE)
        quad(p(a, FAN_OUT, FAN_HIGH), p(a, FAN_IN, FAN_HIGH), p(b, FAN_IN, FAN_HIGH), p(b, FAN_OUT, FAN_HIGH), WARN if (i // 5) % 2 == 0 else DARK)
        quad(p(a, FAN_IN, FAN_HIGH), p(a, FAN_IN, FAN_LOW), p(b, FAN_IN, FAN_LOW), p(b, FAN_IN, FAN_HIGH), DARK)
        quad(p(a, FAN_IN, FAN_LOW), p(a, FAN_OUT, FAN_LOW), p(b, FAN_OUT, FAN_LOW), p(b, FAN_IN, FAN_LOW), STEEL)
    # Three struts under the fan carry its hub.
    for k in range(3):
        angle = 2 * math.pi * k / 3 + .5
        c, s = math.cos(angle), math.sin(angle)
        for y0, y1 in ((.2, .9),):
            a = (fx + c * 1.2 - s * .35, y0, fz + s * 1.2 + c * .35)
            b = (fx + c * FAN_IN - s * .35, y0, fz + s * FAN_IN + c * .35)
            cc = (fx + c * FAN_IN + s * .35, y0, fz + s * FAN_IN - c * .35)
            d = (fx + c * 1.2 + s * .35, y0, fz + s * 1.2 - c * .35)
            quad(a, b, cc, d, STEEL)
            quad(d, cc, b, a, STEEL)
            quad((a[0], y1, a[2]), (d[0], y1, d[2]), (cc[0], y1, cc[2]), (b[0], y1, b[2]), STEEL)
            quad(a, (a[0], y1, a[2]), (b[0], y1, b[2]), b, STEEL)
            quad(d, cc, (cc[0], y1, cc[2]), (d[0], y1, d[2]), STEEL)
    box(fx - 1.3, .0, fz - 1.3, fx + 1.3, 4.6, fz + 1.3, STEEL)


def belly():
    """The cargo beam under the belly, the keel, and the four winch housings the rig hangs from."""
    # Beam: a long box with raked ends; its walls end a little inside the wing's underside.
    x, low = 15.5, -7.0
    zs = [(-37.0, -3.4), (-32.0, low)] + [(float(z), low) for z in range(-26, 27, 6)] + [(29.0, low), (35.0, -3.4)]

    def roof(z):
        return wing_bottom(x, z) + .35
    for (z0, y0), (z1, y1) in zip(zs, zs[1:]):
        quad((-x, y0, z0), (x, y0, z0), (x, y1, z1), (-x, y1, z1), UNDER, .92)
        for side in (-1, 1):
            a, b, c, d = (side * x, y0, z0), (side * x, roof(z0), z0), (side * x, roof(z1), z1), (side * x, y1, z1)
            if side > 0:
                quad(a, b, c, d, UNDER, 1.0)
            else:
                quad(d, c, b, a, UNDER, 1.0)
    quad((-x, zs[0][1], zs[0][0]), (-x, roof(zs[0][0]), zs[0][0]), (x, roof(zs[0][0]), zs[0][0]), (x, zs[0][1], zs[0][0]), UNDER)
    quad((x, zs[-1][1], zs[-1][0]), (x, roof(zs[-1][0]), zs[-1][0]), (-x, roof(zs[-1][0]), zs[-1][0]), (-x, zs[-1][1], zs[-1][0]), UNDER)
    # Warning bands along the beam's lower edges, frames across its floor.
    for side in (-1, 1):
        for k, z in enumerate(range(-32, 29, 4)):
            box(side * x - .06 if side < 0 else side * x - .0, low, z, side * x + .0 if side < 0 else side * x + .06, low + 1.0, min(29, z + 4),
                WARN if k % 2 == 0 else DARK)
    for z in range(-30, 31, 6):
        box(-x + .4, low - .18, z, x - .4, low, z + .5, LINE)
    # Keel and its wear strip (as on the airframe this replaces).
    box(-6, -10, -31, 6, low, 27, DARK)
    box(-4, -10.5, -30, 4, -10, 26, STEEL)
    # Winch housings: unchanged boxes, the rig's rods start under them.
    for hx in (-14, 14):
        for hz in (-10, 10):
            box(hx - 1.3, -11, hz - 1.3, hx + 1.3, low, hz + 1.3, EDGE)
            box(hx - 1.6, low - .5, hz - 1.6, hx + 1.6, low, hz + 1.6, STEEL)
    # Main gear fairings under the wing roots and a nose fairing: closed doors, not legs.
    for side in (-1, 1):
        rings = []
        for z, half, depth in ((-30.0, .4, .2), (-24.0, 2.2, 1.6), (-8.0, 2.6, 2.0), (4.0, 2.0, 1.4), (10.0, .4, .2)):
            cx = side * 21.5
            base = wing_bottom(cx, z) + .25
            ring = [(cx + half * math.cos(math.pi * i / 8), base - depth * math.sin(math.pi * i / 8), z) for i in range(9)]
            rings.append(ring)
        loft(rings, UNDER, .9)
    rings = []
    for z, half, depth in ((36.0, .4, .2), (40.0, 2.4, 1.2), (47.0, 2.0, 1.0), (51.0, .3, .2)):
        v = (leading(0) - z) / (leading(0) - trailing(0))
        base = middle(0) - thickness(0) / 2 * section(v) + .3
        rings.append([(half * math.cos(math.pi * i / 8), base - depth * math.sin(math.pi * i / 8), z) for i in range(9)])
    loft(rings, UNDER, .9)


def lights():
    for side, role in ((-1, PORT), (1, STARBOARD)):
        x = side * 68.2
        z = (leading(x) + trailing(x)) / 2
        box(min(x, x + side * .8), middle(x) - .5, z - 1.5, max(x, x + side * .8), middle(x) + .5, z + 1.5, role)


def fan():
    """One fan about its own axis: nine broad blades and a spinner, blades in the plane y 0 (the rotor disc)."""
    global target
    target = 'fan'
    n = 9
    for k in range(n):
        a = 2 * math.pi * k / n

        def p(r, angle, y):
            return (r * math.cos(angle), y, r * math.sin(angle))
        r0, r1 = 1.2, 6.75
        a0, a1, b0, b1 = a, a + .34, a + .16, a + .52
        top = [p(r0, a0, .12), p(r1, b0, .30), p(r1, b1, -.05), p(r0, a1, -.10)]
        quad(top[0], top[1], top[2], top[3], LINE)
        quad(top[3], top[2], top[1], top[0], DARK)
    # Spinner.
    m = 10
    for i in range(m):
        a, b = 2 * math.pi * i / m, 2 * math.pi * (i + 1) / m
        quad((1.5 * math.cos(a), -.2, 1.5 * math.sin(a)), (1.5 * math.cos(a), .5, 1.5 * math.sin(a)),
             (1.5 * math.cos(b), .5, 1.5 * math.sin(b)), (1.5 * math.cos(b), -.2, 1.5 * math.sin(b)), STEEL)
        tri((0, 1.3, 0), (1.5 * math.cos(b), .5, 1.5 * math.sin(b)), (1.5 * math.cos(a), .5, 1.5 * math.sin(a)), ACCENT)
    target = 'body'


def build():
    wing()
    spine()
    for x in (-18.1, -12.9, 12.9, 18.1):
        engine(x)
    for x in (-18.1, 18.1):
        fin(x)
    for fx, fz in FANS:
        fan_duct(fx, fz)
    belly()
    lights()
    fan()
    return {'stride': 5, 'schema': 'projectseele.eva-transport.r66.v1',
            'fans': [[x, 4.8, z] for x, z in FANS],
            'marking': {'x': 18.1 + .45 + .04, 'y0': 10.4, 'y1': 15.4, 'z0': -40.4, 'z1': -31.1},
            'palettes': {k: [list(c) for c in v] for k, v in PALETTES.items()}, 'parts': parts}


if __name__ == '__main__':
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else OUT
    data = build()
    xs = data['parts']['body'][0::5]
    ys = data['parts']['body'][1::5]
    zs = data['parts']['body'][2::5]
    print('body triangles', len(xs) // 3, 'fan triangles', len(data['parts']['fan']) // 15)
    print('box x %.2f..%.2f y %.2f..%.2f z %.2f..%.2f' % (min(xs), max(xs), min(ys), max(ys), min(zs), max(zs)))
    assert min(xs) >= -69.001 and max(xs) <= 69.001 and min(ys) >= -11.001 and max(ys) <= 19.001 and min(zs) >= -56.001 and max(zs) <= 58.001, \
        'outside the box of the body the mechanics use'
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(data, separators=(',', ':')), encoding='utf-8')
    print('wrote', out, out.stat().st_size, 'bytes')
