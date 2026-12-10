"""Model the isolation room's furniture and ceiling from the approved elevations. Units are metres."""

from math import cos, pi, sin
from pathlib import Path
import json
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/projectseele"
COLORS = {
    "frame": "#688381",
    "join": "#91a5a1",
    "cap": "#626d70",
    "base": "#acbfba",
    "ticking": "#c5d1c6",
    "linen": "#b5c9bb",
    "hem": "#ccdacf",
    "pillow": "#e5e8dc",
    "plaster": "#e6e7e2",
    "reveal": "#99a8ac",
    "trim": "#b4c2c2",
    "milk": "#d4e0df",
    "upper": "#dce6e3",
    "light": "#e8eff2",
    "gasket": "#a8b6b7",
    "opalrim": "#d2dfe2",
    "cabinet": "#c4cecc",
    "edge": "#a6b2b2",
    "louver": "#939fa2",
    "recess": "#869597",
    "water": "#bacdc9",
    "ceramic": "#e1e3d8",
    "metal": "#a0afb1",
    "rubber": "#61706d",
}
TAU = 2 * pi
# Owner 12-10: the bed read narrow for the room and the chair and table touched it. Each long side of the bed moves out
# by BED_WIDEN (1.38 -> 1.68 wide); the jug table and the visitor seat (joinery.py) stand 0.375 further from the bed.
BED_WIDEN = 0.15
TABLE_BACK = 0.375


class Mesh:
    def __init__(self):
        self.faces = []

    def face(self, mat, pts, away=None):
        pts = np.asarray(pts, dtype=float)
        if (
            away is not None
            and np.dot(np.cross(pts[1] - pts[0], pts[2] - pts[0]), pts.mean(axis=0) - away) < 0
        ):
            pts = pts[::-1]
        self.faces.append((mat, pts))

    def box(self, mat, x, y, z, X, Y, Z):
        p = np.array(
            [(x, y, z), (X, y, z), (X, Y, z), (x, Y, z), (x, y, Z), (X, y, Z), (X, Y, Z), (x, Y, Z)]
        )
        center = p.mean(axis=0)
        for idx in [(0, 1, 2, 3), (4, 5, 6, 7), (0, 1, 5, 4), (3, 2, 6, 7), (0, 3, 7, 4), (1, 2, 6, 5)]:
            self.face(mat, p[list(idx)], center)

    def tube(self, mat, points, radius, sides=12):
        p = np.asarray(points, float)
        ds = np.diff(p, axis=0)
        ds /= np.linalg.norm(ds, axis=1)[:, None]
        tangents = np.vstack([ds[0], ds[:-1] + ds[1:], ds[-1]])
        tangents /= np.linalg.norm(tangents, axis=1)[:, None]
        u = np.eye(3)[np.argmin(abs(tangents[0]))]
        rings = []
        for c, t in zip(p, tangents):
            u = u - t * np.dot(t, u)
            u /= np.linalg.norm(u)
            v = np.cross(t, u)
            rings.append(
                np.array(
                    [
                        c + radius * (cos(TAU * i / sides) * u + sin(TAU * i / sides) * v)
                        for i in range(sides)
                    ]
                )
            )
        for j, (a, b) in enumerate(zip(rings, rings[1:])):
            for i in range(sides):
                k = (i + 1) % sides
                self.face(mat, [a[i], a[k], b[k], b[i]], (p[j] + p[j + 1]) / 2)
        self.face(mat, rings[0], p[1])
        self.face(mat, rings[-1], p[-2])

    def rounded(self, mat, cx, cz, w, d, r, levels):
        # Rounded rectangle with a separate profile for the lip, sides and diffuser.
        rings = []
        for y, shrink in levels:
            pts = []
            for corner, (sx, sz) in enumerate(((1, 1), (-1, 1), (-1, -1), (1, -1))):
                for n in range(7):
                    a = corner * pi / 2 + n * pi / 12
                    pts.append(
                        [
                            cx + sx * (w / 2 - r - shrink) + r * cos(a),
                            y,
                            cz + sz * (d / 2 - r - shrink) + r * sin(a),
                        ]
                    )
            rings.append(np.asarray(pts))
        ctr = np.array([cx, (levels[0][0] + levels[-1][0]) / 2, cz])
        for a, b in zip(rings, rings[1:]):
            for i in range(len(a)):
                j = (i + 1) % len(a)
                self.face(mat, [a[i], a[j], b[j], b[i]], ctr)
        self.face(mat, rings[0], ctr)
        self.face(mat, rings[-1], ctr)

    def vase(self, mat, x, z, rings, sides=20):
        mesh = [
            [
                np.array([x + r * cos(TAU * i / sides), y, z + r * sin(TAU * i / sides)])
                for i in range(sides)
            ]
            for y, r in rings
        ]
        for a, b in zip(mesh, mesh[1:]):
            for i in range(sides):
                j = (i + 1) % sides
                self.face(mat, [a[i], a[j], b[j], b[i]], np.array([x, (a[i][1] + b[i][1]) / 2, z]))
        self.face(mat, mesh[-1], np.array([x, rings[0][0], z]))
        self.face(mat, mesh[0], np.array([x, rings[-1][0], z]))

    def export(self, root, name, part=None):
        models = root / "models/block/residence"
        vertices = {}
        faces = []
        mats = list(COLORS)
        for mat, pts in self.faces:
            if part:
                ps = []
                for a, b in zip(pts, np.roll(pts, -1, axis=0)):
                    da = (a[2] - 1) * (-1 if part == "head" else 1)
                    db = (b[2] - 1) * (-1 if part == "head" else 1)
                    if da >= -1e-8:
                        ps.append(a)
                    if da * db < -1e-12:
                        ps.append(a + (b - a) * da / (da - db))
                pts = np.array(ps)
                if len(pts) < 3:
                    continue
                if part == "foot":
                    pts = pts - [0, 0, 1]
            ids = [
                vertices.setdefault(tuple(round(float(v), 6) for v in p), len(vertices) + 1) for p in pts
            ]
            for i in range(1, len(ids) - 1):
                if np.linalg.norm(np.cross(pts[i] - pts[0], pts[i + 1] - pts[0])) < 1e-8:
                    continue
                faces.append(
                    "f " + " ".join(f"{j}/{mats.index(mat) + 1}" for j in (ids[0], ids[i], ids[i + 1]))
                )
        lines = ["mtllib ward102.mtl", "o " + name, "usemtl surface"]
        lines += ["v " + " ".join(map(str, p)) for p in vertices]
        lines += [f"vt {(i % 8 + 0.5) / 8:.5f} {(i // 8 + 0.5) / 4:.5f}" for i in range(len(mats))]
        (models / (name + ".obj")).write_text("\n".join(lines + faces) + "\n", encoding="ascii")
        dump(
            models / (name + ".json"),
            {
                "loader": "forge:obj",
                "model": "projectseele:models/block/residence/" + name + ".obj",
                "automatic_culling": False,
                "shade_quads": True,
                "flip_v": False,
                "textures": {"particle": "projectseele:block/ward102_materials"},
            },
        )


def dump(path, data):
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="ascii")


def bed():
    m = Mesh()
    # A plain tube frame, open below the blanket. The head rail rises above the foot rail.
    for z, h in ((0.035, 1.175), (2.105, 0.929)):
        lo, hi = -0.165, 1.165
        pts = [(lo, 0.026, z), (lo, h - 0.080, z)]
        for i in range(1, 8):
            a = pi - i * pi / 14
            pts.append((lo + 0.08 + 0.08 * cos(a), h - 0.08 + 0.08 * sin(a), z))
        pts.append((hi - 0.08, h, z))
        for i in range(1, 8):
            a = pi / 2 - i * pi / 14
            pts.append((hi - 0.08 + 0.08 * cos(a), h - 0.08 + 0.08 * sin(a), z))
        pts.append((hi, 0.026, z))
        m.tube("frame", pts, 0.027)
        m.tube("frame", [(lo + 0.01, 0.445, z), (hi - 0.01, 0.445, z)], 0.024)
        for x in (lo, hi):
            m.vase("rubber", x, z, [(0.010, 0.029), (0.032, 0.032), (0.052, 0.028)])
        if z < 0.1:
            for x in (-0.035, 0.18, 0.82, 1.035):
                m.tube("join", [(x, 0.58, z), (x, h - 0.018, z)], 0.014)
    for x in (-0.126, 1.126):
        m.tube("frame", [(x, 0.48, 0.032), (x, 0.48, 2.107)], 0.026)
    m.rounded("base", 0.5, 1.07, 1.26, 2.018, 0.052, [(0.47, 0.018), (0.5, 0), (0.536, 0.008)])
    m.rounded(
        "ticking", 0.5, 1.066, 1.245, 2.01, 0.08, [(0.524, 0.026), (0.55, 0), (0.656, 0), (0.683, 0.026)]
    )
    m.rounded(
        "pillow",
        0.5,
        0.30,
        0.84,
        0.414,
        0.11,
        [(0.680, 0.057), (0.704, 0), (0.770, 0.024), (0.796, 0.112)],
    )
    # A stitched turnback and a hem that hangs over the end, with shallow creases modelled into the cloth.
    widths = [
        (-0.143, 0.157),
        (-0.150, 0.095),
        (-0.141, 0.042),
        (-0.119, 0.01),
        (-0.08, 0),
        (0.04, 0),
        (0.19, 0),
        (0.35, 0),
        (0.52, 0),
        (0.69, 0),
        (0.86, 0),
        (1.0, 0),
        (1.09, 0),
        (1.13, 0.016),
        (1.145, 0.064),
        (1.139, 0.158),
    ]
    zs = [
        0.51,
        0.55,
        0.62,
        0.69,
        0.78,
        0.93,
        1.10,
        1.29,
        1.48,
        1.65,
        1.81,
        1.99,
        2.055,
        2.085,
        2.101,
        2.094,
    ]

    def vertex(i, j):
        x, fall = widths[i]
        z = zs[j]
        waves = 0.009 * sin(x * 11 + z * 4) + 0.012 * cos(z * 7 - x * 9) + 0.006 * sin(17 * z + x * 6)
        foot = (0 if j < 13 else (0.014, 0.061, 0.133)[j - 13]) * (0.87 + 0.17 * cos(x * 21))
        return [
            x + 0.009 * sin(z * 16 + i) * min(fall * 6, 1),
            0.719 + waves - fall * (0.95 + 0.18 * sin(18 * z)) - foot,
            z + 0.008 * cos(x * 17) * max(fall * 5, foot * 5),
        ]

    for i in range(len(widths) - 1):
        for j in range(len(zs) - 1):
            a, b, c, d = vertex(i, j), vertex(i, j + 1), vertex(i + 1, j + 1), vertex(i + 1, j)
            for tri in [(a, b, c), (a, c, d)]:
                m.face("hem" if j < 2 else "linen", tri)
    # Move every vertex off the centre line outwards. Tubes and legs keep their section; the pillow keeps its width.
    m.faces = [
        (mat, pts if mat == "pillow" else pts + np.outer(np.sign(np.round(pts[:, 0] - 0.5, 9)), [BED_WIDEN, 0, 0]))
        for mat, pts in m.faces
    ]
    return m


def ceiling_light():
    m = Mesh()
    for mat, w, d, r, ys in [
        ("gasket", 2.46, 3.38, 0.114, [(0.942, 0.015), (0.977, 0), (0.997, 0)]),
        ("opalrim", 2.425, 3.345, 0.113, [(0.887, 0.045), (0.925, 0.01), (0.959, 0)]),
        ("light", 2.39, 3.31, 0.112, [(0.869, 0.057), (0.880, 0.018), (0.912, 0)]),
    ]:
        m.rounded(mat, 0.5, 0.5, w, d, r, ys)
    # The thin ceiling-mounted track beyond the headboard and the small sprinkler below the lamp in pillow view.
    railx = 2.09
    m.tube(
        "metal",
        [
            (railx, 0.98, -0.46),
            (railx, 0.85, -0.46),
            (railx, 0.82, -0.43),
            (railx, 0.82, 1.43),
            (railx, 0.85, 1.46),
            (railx, 0.98, 1.46),
        ],
        0.012,
    )
    m.tube("metal", [(railx, 0.986, 0.5), (railx, 0.83, 0.5)], 0.013)
    m.vase(
        "trim",
        -1.16,
        0.5,
        [
            (0.82, 0.045),
            (0.84, 0.077),
            (0.88, 0.072),
            (0.90, 0.100),
            (0.935, 0.105),
            (0.94, 0.077),
            (0.994, 0.078),
        ],
    )
    return m


def luminous_wall():
    m = Mesh()
    # Two metres per bay. The transom and opaque plinth continue around the real room wall.
    m.box("trim", 0, 0.002, 0.828, 2, 3.995, 0.876)
    m.box("milk", 0.025, 0.144, 0.806, 1.977, 3.16, 0.842)
    m.box("upper", 0.025, 3.202, 0.806, 1.977, 3.85, 0.842)
    m.box("edge", 0, 0.010, 0.791, 2, 0.119, 0.857)
    m.box("reveal", 0, 3.87, 0.805, 2, 3.993, 0.863)
    m.box("trim", 0.002, 0.117, 0.786, 0.025, 3.868, 0.86)
    m.box("trim", 1.975, 0.117, 0.786, 1.998, 3.868, 0.86)
    return m


def equipment(locker):
    m = Mesh()
    if locker:
        m.box("edge", 0.087, 0.012, 0.21, 0.90, 0.091, 0.909)
        m.rounded("cabinet", 0.49, 0.56, 0.82, 0.69, 0.027, [(0.08, 0), (1.88, 0)])
        m.box("ceramic", 0.10, 1.84, 0.21, 0.88, 1.89, 0.90)
        for y in (0.43, 0.51, 1.27, 1.37, 1.47, 1.59):
            m.box("louver", 0.173, y, 0.202, 0.80, y + 0.035, 0.218)
        m.box("edge", 0.16, 0.147, 0.204, 0.83, 0.37, 0.216)
        m.box("cabinet", 0.175, 0.161, 0.195, 0.812, 0.355, 0.205)
        m.box("recess", 0.708, 0.291, 0.187, 0.778, 0.314, 0.204)
    else:
        m.rounded("edge", 0.5, 0.50, 0.54, 0.52, 0.024, [(0.028, 0.014), (0.062, 0), (0.713, 0)])
        m.box("cabinet", 0.247, 0.075, 0.225, 0.751, 0.683, 0.762)
        m.box("ceramic", 0.221, 0.70, 0.225, 0.777, 0.743, 0.781)
        m.box("trim", 0.267, 0.406, 0.212, 0.732, 0.417, 0.229)
        m.box("recess", 0.414, 0.632, 0.205, 0.578, 0.649, 0.228)
        m.vase(
            "ceramic",
            0.448,
            0.50,
            [
                (0.744, 0.081),
                (0.753, 0.100),
                (0.94, 0.078),
                (1.025, 0.093),
                (1.041, 0.102),
                (1.05, 0.09),
            ],
        )
        m.vase("water", 0.448, 0.50, [(1.048, 0.083), (1.049, 0.083)])
        m.tube(
            "ceramic",
            [
                (0.525, 1.012, 0.50),
                (0.578, 1.004, 0.50),
                (0.597, 0.97, 0.50),
                (0.585, 0.904, 0.50),
                (0.535, 0.876, 0.50),
            ],
            0.014,
        )
        m.face("ceramic", [(0.371, 1.035, 0.46), (0.32, 1.07, 0.49), (0.362, 1.024, 0.536)])
        m.vase("ceramic", 0.634, 0.34, [(0.744, 0.038), (0.836, 0.046), (0.845, 0.044)])
        # Placed facing west on the bed's north side, local +x is away from the bed.
        m.faces = [(mat, pts + [TABLE_BACK, 0, 0]) for mat, pts in m.faces]
    return m


def ceiling_textures(root):
    output = root / "textures/block"
    models = root / "models/block/residence"
    for name, vertical, horizontal in (
        ("ward_panel", False, False),
        ("ward_panel_seam", True, False),
        ("ward_panel_cross", True, True),
    ):
        im = Image.new("RGB", (128, 128), (195, 207, 212))
        d = ImageDraw.Draw(im)
        if vertical:
            d.line((0, 0, 0, 127), fill=(160, 173, 177))
            d.line((1, 0, 1, 127), fill=(191, 202, 204))
        if horizontal:
            d.line((0, 0, 127, 0), fill=(160, 173, 177))
            d.line((0, 1, 127, 1), fill=(191, 202, 204))
        im.save(output / (name + ".png"), optimize=True)
        dump(
            models / (name + ".json"),
            {"parent": "minecraft:block/cube_all", "textures": {"all": "projectseele:block/" + name}},
        )
    cove = Mesh()
    cove.box("plaster", 0, 0, 0.875, 1, 1, 1)
    cove.box("reveal", 0, 0.897, 0.86, 1, 1, 1)
    cove.export(root, "ward_cove")


def export(root=ASSETS):
    modeldir = root / "models/block/residence"
    output = root / "textures/block"
    atlas = Image.new("RGB", (128, 64))
    draw = ImageDraw.Draw(atlas)
    for i, col in enumerate(COLORS.values()):
        x, y = (i % 8) * 16, (i // 8) * 16
        draw.rectangle((x, y, x + 15, y + 15), fill=col)
    atlas.save(output / "ward102_materials.png", optimize=True)
    (modeldir / "ward102.mtl").write_text(
        "newmtl surface\nKa 0 0 0\nKd 1 1 1\nmap_Kd projectseele:block/ward102_materials\n", "ascii"
    )
    mattress = bed()
    for part in ("head", "foot"):
        mattress.export(root, "clinical_bed_" + part, part)
    ceiling_light().export(root, "ward_diffuser")
    luminous_wall().export(root, "ward_light_wall")
    equipment(True).export(root, "ward_locker")
    equipment(False).export(root, "ward_jug_table")
    ceiling_textures(root)
    state = root / "blockstates/residential_fixture.json"
    variants = json.loads(state.read_text("utf8"))["variants"]
    for name in (
        "ward_diffuser",
        "ward_light_wall",
        "ward_cove",
        "ward_panel",
        "ward_panel_seam",
        "ward_panel_cross",
        "ward_locker",
        "ward_jug_table",
    ):
        for j, facing in enumerate(("north", "east", "south", "west")):
            variants[f"facing={facing},kind={name}"] = {
                "model": "projectseele:block/residence/" + name,
                "y": 90 * j,
            }
    dump(state, {"variants": variants})


if __name__ == "__main__":
    export()
