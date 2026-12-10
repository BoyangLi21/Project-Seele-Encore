"""Editable Comfort 17 exterior, in metres. Blender +Y faces Tokyo-3 (-Z in the map)."""

from math import cos, sin, pi
from random import Random

import bpy
from mathutils import Vector

from comfort17_layout import (
    WEST,
    EAST,
    SOUTH,
    MID,
    SPANS,
    EDGES,
    PIERS,
    HEIGHTS,
    FIRST_TERRACE,
    TOP_FLOOR,
    FIRST_RESIDENTIAL,
    MISATO_FLOOR,
    MISATO_UNIT,
    BREAK,
    ROOF,
    RETREAT,
    DECK,
    COURT_X,
    COURT_N,
    DOOR_X,
    DOOR_N,
    LONG_GALLERY_Y,
    PARTY_CORNER_X,
    SIDE_AXIS,
    ENTRY_CENTERS,
    BATH_TILE,
    TATAMI,
    GENKAN,
    ms,
    INNER,
    partition_jog,
    LOBBY_X,
    MISATO_WALLS,
    MISATO_FITTINGS,
    WINDOW_SPLITS,
    BALCONY_DOORS,
    VERANDAH_PASS,
    katsuragi_outline,
    floor_z,
    flat_outline,
    front,
    glazing_line,
    panels,
    mirror,
)


def srgb(color):
    values = [int(color[i : i + 2], 16) / 255 for i in (0, 2, 4)]
    return tuple(v / 12.92 if v <= 0.04045 else ((v + 0.055) / 1.055) ** 2.4 for v in values) + (1,)


class Geometry:
    """One editable mesh per architectural assembly; material slots retain the finishes."""

    def __init__(self):
        self.parts = {}
        self.materials = {}
        self.group = "Site"
        self.south = False
        self.rng = Random(17)

    def finish(self, name, color, rough=0.65, metal=0, texture=False):
        mat = bpy.data.materials.new(name)
        mat.diffuse_color = srgb(color)
        mat.use_nodes = True
        tree = mat.node_tree
        shader = tree.nodes.get("Principled BSDF")
        shader.inputs["Base Color"].default_value = srgb(color)
        shader.inputs["Roughness"].default_value = rough
        shader.inputs["Metallic"].default_value = metal
        if texture:
            coord = tree.nodes.new("ShaderNodeTexCoord")
            noise = tree.nodes.new("ShaderNodeTexNoise")
            noise.inputs["Scale"].default_value = 22
            noise.inputs["Detail"].default_value = 2
            tree.links.new(coord.outputs["Object"], noise.inputs["Vector"])
            bump = tree.nodes.new("ShaderNodeBump")
            bump.inputs["Strength"].default_value = 0.10
            bump.inputs["Distance"].default_value = 0.012
            tree.links.new(noise.outputs["Fac"], bump.inputs["Height"])
            tree.links.new(bump.outputs["Normal"], shader.inputs["Normal"])
        self.materials[name] = mat
        return mat

    def piece(self, verts, faces, mat, smooth=False):
        group = ("South " + self.group) if self.south else self.group
        vs, fs, ms, normals = self.parts.setdefault(group, ([], [], [], []))
        if self.south:
            verts = [(x, mirror(y), z) for x, y, z in verts]
            faces = [tuple(reversed(f)) for f in faces]
        offset = len(vs)
        vs.extend(tuple(v) for v in verts)
        fs.extend(tuple(offset + i for i in face) for face in faces)
        ms.extend([mat] * len(faces))
        normals.extend([smooth] * len(faces))

    def box(self, mat, x, y, z, X, Y, Z):
        if not (x < X and y < Y and z < Z):
            raise ValueError((self.group, mat, (x, y, z), (X, Y, Z)))
        self.piece(
            [(x, y, z), (X, y, z), (X, Y, z), (x, Y, z), (x, y, Z), (X, y, Z), (X, Y, Z), (x, Y, Z)],
            [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (1, 2, 6, 5), (2, 3, 7, 6), (3, 0, 4, 7)],
            mat,
        )

    def profile(self, mat, x, X, yz):
        # Profile in the YZ plane, anticlockwise when viewed from +X.
        if (
            sum(
                yz[i][0] * yz[(i + 1) % len(yz)][1] - yz[(i + 1) % len(yz)][0] * yz[i][1]
                for i in range(len(yz))
            )
            < 0
        ):
            yz = list(reversed(yz))
        n = len(yz)
        self.piece(
            [(xx, y, z) for xx in (x, X) for y, z in yz],
            [tuple(reversed(range(n))), tuple(range(n, 2 * n))]
            + [(i, (i + 1) % n, (i + 1) % n + n, i + n) for i in range(n)],
            mat,
        )

    def rod(self, mat, a, b, r, top=None, sides=10):
        a, b = Vector(a), Vector(b)
        axis = (b - a).normalized()
        tangent = axis.cross(Vector((1, 0, 0)) if abs(axis.x) < 0.82 else Vector((0, 1, 0))).normalized()
        bitan = axis.cross(tangent)
        ring = [
            cos(2 * pi * i / sides) * tangent + sin(2 * pi * i / sides) * bitan for i in range(sides)
        ]
        self.piece(
            [p + d * rr for p, rr in ((a, r), (b, r if top is None else top)) for d in ring],
            [tuple(reversed(range(sides))), tuple(range(sides, 2 * sides))]
            + [(i, (i + 1) % sides, (i + 1) % sides + sides, i + sides) for i in range(sides)],
            mat,
            True,
        )

    def joined(self):
        for group, (verts, faces, materials, smooth) in self.parts.items():
            mesh = bpy.data.meshes.new(group)
            mesh.from_pydata(verts, [], faces)
            mesh.update()
            names = list(dict.fromkeys(materials))
            for name in names:
                mesh.materials.append(self.materials[name])
            lookup = {name: i for i, name in enumerate(names)}
            mesh.polygons.foreach_set("material_index", [lookup[n] for n in materials])
            mesh.polygons.foreach_set("use_smooth", smooth)
            obj = bpy.data.objects.new(group, mesh)
            collection_name = group.split(" | ")[0]
            collection = bpy.data.collections.get(collection_name)
            if collection is None:
                collection = bpy.data.collections.new(collection_name)
                bpy.context.scene.collection.children.link(collection)
            collection.objects.link(obj)


def finishes(g):
    for name, color in {
        "terracotta": "a26256",
        "apron": "c77e70",
        "rose edge": "d5a18e",
        "bronze trim": "735b52",
        "side plaster": "cead99",
        "podium plaster": "ad9184",
        "recess": "856c62",
        "soffit": "c9baaa",
        "concrete": "b4ada6",
        "roof": "a69e94",
        "balcony paving": "b8b3ad",
        "paving joint": "9b9590",
        "street": "77797a",
        "sidewalk": "c4bdb0",
        "curb": "d5cdbf",
        "lawn": "84927b",
        "roof gravel": "96918b",
        "cream": "e7dfcc",
        "porcelain": "e4ddd5",
        "umber": "695951",
        "chair canvas": "d1b79b",
        "indigo": "7c8a9f",
        "slate": "87949c",
        "sage": "96aaa2",
        "pale mint": "c1d2c0",
        "linen": "efeadb",
        "dove": "d5d4d4",
        "pink": "d6a6a4",
        "pot": "ae765b",
        "pale pot": "c4b3a2",
        "soil": "5b5246",
        "bark": "72624e",
        "leaf shade": "495e42",
        "leaf middle": "71824e",
        "leaf sun": "9ca26a",
        "glass shadow": "738486",
        "curtain": "d6e1db",
        "curtain shade": "b1c7c9",
        "far roofs": "929d99",
        "hill shadow": "8fa69b",
        "hill green": "a0b4a5",
        "tree dark": "5a7159",
        "tree green": "788969",
        "tree light": "91a17a",
        "tree bark": "736d60",
        "gallery wall": "8b7774",
        "gallery door": "806e70",
        "gallery rim": "ba9c95",
        "gallery rail": "d5b8a8",
        "gallery cap": "e3cfc0",
        "gallery floor": "a9978b",
        "nameplate": "d7c8b9",
        "lobby tiles": "c9c3b9",
        "stone joint": "a79e91",
        "brass": "bca57f",
        "foyer oak": "9b7f62",
        "mat floor": "696b68",
        "neighbour": "c6c7bb",
        "parapet joint": "977266",
        "door panel": "826b5b",
    }.items():
        g.finish(
            name,
            color,
            texture=name
            in ("terracotta", "apron", "side plaster", "recess", "concrete", "street", "roof"),
        )
    for name in ("curtain", "curtain shade"):
        shader = g.materials[name].node_tree.nodes.get("Principled BSDF")
        shader.inputs["Emission Color"].default_value = srgb("cdd9d3")
        shader.inputs["Emission Strength"].default_value = 0.18
    for name, color, metal, rough in [
        ("aluminium", "b7b6aa", 0.62, 0.30),
        ("anodized", "534e4c", 0.55, 0.32),
        ("rail", "c4c0b2", 0.62, 0.29),
        ("charcoal", "474947", 0.45, 0.37),
        ("glass teal", "8eaba9", 0.33, 0.22),
        ("clear glass", "abc1ba", 0.18, 0.12),
    ]:
        mat = g.finish(name, color, rough, metal)
        if name == "clear glass":
            tree = mat.node_tree
            nodes = tree.nodes
            links = tree.links
            clear = nodes.new("ShaderNodeBsdfTransparent")
            clear.inputs["Color"].default_value = (0.89, 0.96, 0.98, 1)
            reflection = nodes.new("ShaderNodeBsdfGlossy")
            reflection.inputs["Color"].default_value = (0.78, 0.87, 0.89, 1)
            reflection.inputs["Roughness"].default_value = 0.10
            edge = nodes.new("ShaderNodeFresnel")
            edge.inputs["IOR"].default_value = 1.52
            blend = nodes.new("ShaderNodeMixShader")
            links.new(edge.outputs[0], blend.inputs[0])
            links.new(clear.outputs[0], blend.inputs[1])
            links.new(reflection.outputs[0], blend.inputs[2])
            links.new(blend.outputs[0], nodes.get("Material Output").inputs["Surface"])
        elif name == "glass teal":
            p = mat.node_tree.nodes.get("Principled BSDF")
            p.inputs["Transmission Weight"].default_value = 0.05
            p.inputs["IOR"].default_value = 1.47


def curtain(g, x, X, y, z, Z, rng):
    # Paired, partly drawn sheers. Actual folded cloth is visible behind the glass.
    for left in (True, False):
        span = (X - x) * rng.uniform(0.20, 0.47)
        anchor = x if left else X - span
        vs = []
        for j in range(13):
            t = j / 12
            for top in (False, True):
                xx = anchor + span * t
                yy = y + 0.075 * cos(t * 8 * pi)
                vs.append((xx, yy, Z - 0.06 if top else z + 0.03 + 0.022 * cos(t * 8 * pi)))
        g.piece(
            vs,
            [(2 * j, 2 * j + 1, 2 * j + 3, 2 * j + 2) for j in range(12)],
            "curtain" if rng.random() < 0.72 else "curtain shade",
            True,
        )


def glazing(g, x, X, y, h, height, sliding=False, rng=None):
    box = g.box
    rng = rng or g.rng
    count = max(2, round((X - x) / 1.65)) if sliding else 3
    if not sliding:
        box("glass shadow", x - 0.03, y - 0.42, h - 0.03, X + 0.03, y - 0.38, h + height + 0.02)
    curtain(g, x + 0.03, X - 0.03, y - 0.21, h, h + height, rng)
    for j in range(count):
        lo = x + (X - x) * j / count
        hi = x + (X - x) * (j + 1) / count
        track = 0.044 * (j % 2) if sliding else 0
        yy = y + 0.002 + track
        g.piece(
            [
                (lo + 0.032, yy, h + 0.05),
                (lo + 0.032, yy, h + height - 0.05),
                (hi - 0.032, yy, h + height - 0.05),
                (hi - 0.032, yy, h + 0.05),
            ],
            [(0, 1, 2, 3)],
            "clear glass" if sliding else "glass teal",
        )
        box("anodized", lo - 0.025, y + 0.004 + track, h, lo + 0.026, y + 0.079 + track, h + height)
    box("anodized", X - 0.032, y + 0.002, h, X + 0.026, y + 0.08, h + height)
    for zz in (h, h + height - 0.064):
        box("aluminium", x - 0.036, y - 0.01, zz, X + 0.036, y + 0.083, zz + 0.061)
    if sliding:
        c = (x + X) * 0.5
        box("charcoal", c + 0.055, y + 0.066, h + 0.86, c + 0.085, y + 0.115, h + 1.06)
        box("concrete", x - 0.10, y - 0.10, h - 0.085, X + 0.10, y + 0.145, h - 0.015)


def plant(g, x, y, z, scale, seed):
    r = Random(seed)
    pot = "pot" if seed % 3 else "pale pot"

    def pt(a, b, c):
        return (x + a * scale, y + b * scale, z + c * scale)

    def stem(a, b, rad, material="bark"):
        g.rod(material, pt(*a), pt(*b), rad * scale, sides=7)

    g.rod(pot, pt(0, 0, 0), pt(0, 0, 0.36), 0.17 * scale, 0.23 * scale)
    g.rod(pot, pt(0, 0, 0.31), pt(0, 0, 0.38), 0.236 * scale)
    g.rod("soil", pt(0, 0, 0.378), pt(0, 0, 0.385), 0.203 * scale)
    for i in range(9):
        angle = 2 * pi * i / 9 + r.uniform(-0.35, 0.35)
        dx, dy = cos(angle), sin(angle)
        length = r.uniform(0.16, 0.34)
        height = r.uniform(0.74, 1.19)
        stem((0, 0, 0.34), (dx * length, dy * length, height), 0.015)
        for j in range(7):
            t = 0.30 + j * 0.102
            start = Vector(pt(dx * length * t, dy * length * t, 0.34 + (height - 0.34) * t))
            th = angle + (-1 if j % 2 else 1) * r.uniform(0.24, 1.12)
            direction = Vector((cos(th), sin(th), r.uniform(0.42, 0.9)))
            sz = scale * r.uniform(0.14, 0.25) * (1 - 0.34 * t)
            mid = start + direction * sz * 0.52
            tip = start + direction * sz
            side = Vector((-sin(th), cos(th), 0)) * sz * 0.27
            g.piece(
                [start, mid + side, mid + Vector((0, 0, 0.034 * scale)), mid - side, tip],
                [(0, 1, 2), (0, 2, 3), (2, 1, 4), (3, 2, 4)],
                r.choice(("leaf middle", "leaf middle", "leaf shade", "leaf sun")),
                True,
            )


def hanging(g, mat, x, y, z, width, drop, phase=0, shirt=False):
    # Draped fabric with a second, shorter fall on the far side of the line.
    for back in (False, True):
        vs = []
        faces = []
        length = drop * (0.73 if back else 1)
        for j in range(11):
            a = j / 10
            for k in range(7):
                b = k / 6
                hem = 0.045 * cos(a * 3 * pi + phase) + 0.019 * sin(a * 7 * pi)
                yy = (
                    y
                    + (-0.045 if back else 0.034)
                    + 0.028 * cos(a * 4 * pi + phase) * (1 - 0.33 * b)
                    + 0.048 * b * b
                )
                xx = x + width * a + 0.024 * sin(phase + 2 * b) * b
                vs.append((xx, yy, z - b * (length + hem)))
        for j in range(10):
            for k in range(6):
                if shirt and (j in (0, 9) and k > 1 or j in (1, 8) and k > 2):
                    continue
                p = j * 7 + k
                faces.append((p, p + 1, p + 8, p + 7))
        g.piece(vs, faces, mat, True)


def rack(g, x, y, z, seed):
    rng = Random(seed)
    width = rng.uniform(1.45, 2.15)
    for xx in (x, x + width):
        for yy, other in ((-0.32, 0.27), (0.32, -0.27)):
            g.rod("rail", (xx, y + yy, z + 0.05), (xx, y + other, z + 1.42), 0.022)
        g.rod("anodized", (xx - 0.04, y, z + 0.80), (xx + 0.04, y, z + 0.80), 0.042)
    for off in (-0.27, 0, 0.27):
        g.rod("rail", (x - 0.13, y + off, z + 1.40), (x + width + 0.13, y + off, z + 1.40), 0.019)
    mats = ["linen", "dove", "sage", "pink", "slate", "pale mint"]
    for j in range(3):
        xx = x + 0.03 + j * width / 3
        hanging(
            g,
            rng.choice(mats if j == 2 else ["linen", "dove", "linen", "sage"]),
            xx,
            y + 0.23,
            z + 1.40,
            width / 3 - 0.09,
            rng.uniform(0.53, 0.79),
            j * 0.7,
            shirt=j != 1,
        )
        for dx in (0.048, width / 3 - 0.14):
            g.box("cream", xx + dx, y + 0.215, z + 1.37, xx + dx + 0.022, y + 0.258, z + 1.443)


def terrace_table(g, x, y, z):
    g.rod("porcelain", (x, y, z + 0.63), (x, y, z + 0.70), 0.40, sides=30)
    g.rod("anodized", (x, y, z + 0.03), (x, y, z + 0.64), 0.031)
    for t in range(3):
        a = 2 * pi * t / 3
        g.rod("rail", (x, y, z + 0.085), (x + 0.28 * cos(a), y + 0.28 * sin(a), z + 0.035), 0.022)


def patio_chair(g, x, y, z, toward):
    """Folding slatted chair; toward is +1 or -1, the side of x the sitter faces."""
    b = g.box
    w = 0.21
    for dx in (-w + 0.02, w - 0.02):
        for dy in (-w + 0.02, w - 0.02):
            g.rod("anodized", (x + dx, y + dy, z + 0.02), (x + dx, y + dy, z + 0.44), 0.012, sides=8)
    for j in range(4):
        a = x - w + j * 0.105
        b("foyer oak", a + 0.005, y - w, z + 0.44, a + 0.1, y + w, z + 0.465)
    back = x - toward * (w - 0.01)
    g.rod("anodized", (back, y - w + 0.02, z + 0.44), (back - toward * 0.04, y - w + 0.02, z + 0.86), 0.012, sides=8)
    g.rod("anodized", (back, y + w - 0.02, z + 0.44), (back - toward * 0.04, y + w - 0.02, z + 0.86), 0.012, sides=8)
    for j in range(3):
        zz = z + 0.58 + j * 0.1
        lo, hi = sorted((back - toward * 0.012, back - toward * 0.035))
        b("foyer oak", lo, y - w, zz, hi, y + w, zz + 0.07)


def lounger(g, x, y, z):
    """Teak sun lounger parallel to the glass: slatted bed on a frame, raised back at the west end,
    a two-part cushion, a folded towel and a small side tray. x is the west end, y the centre line."""
    b = g.box
    L, W, seat = 1.96, 0.68, 0.34
    x1, y0, y1 = x + L, y - W / 2, y + W / 2
    for yy in (y0, y1 - 0.05):
        b("foyer oak", x + 0.04, yy, z + seat - 0.075, x1, yy + 0.05, z + seat)
    for xx in (x + 0.1, x1 - 0.14):
        for yy in (y0 + 0.005, y1 - 0.045):
            b("umber", xx, yy, z + 0.035, xx + 0.04, yy + 0.04, z + seat - 0.075)
    for xx in (x + 0.1, x1 - 0.14):
        b("umber", xx, y0 + 0.04, z + 0.12, xx + 0.04, y1 - 0.04, z + 0.15)
    hinge = x + 0.66
    n = 10
    for j in range(n):
        a = hinge + j * (x1 - hinge) / n
        b("foyer oak", a + 0.01, y0 + 0.05, z + seat, a + (x1 - hinge) / n - 0.01, y1 - 0.05, z + seat + 0.024)

    def slab(mat, xa, za, xb, zb, t, inset):
        # A plank whose underside runs from (xa, za) to (xb, zb), thickness t on its upper side.
        dx, dz = xb - xa, zb - za
        length = (dx * dx + dz * dz) ** 0.5
        nx, nz = dz / length * t, -dx / length * t
        if nz < 0:
            nx, nz = -nx, -nz
        quad = [(xa, za), (xb, zb), (xb + nx, zb + nz), (xa + nx, za + nz)]
        verts = [(px, yy, z + pz) for px, pz in quad for yy in (y0 + inset, y1 - inset)]
        faces = [(0, 2, 4, 6), (1, 7, 5, 3)] + [(2 * i, 2 * i + 1, 2 * ((i + 1) % 4) + 1, 2 * ((i + 1) % 4)) for i in range(4)]
        g.piece(verts, faces, mat)

    top = (x + 0.12, seat + 0.62)
    base = (hinge, seat + 0.01)
    for j in range(7):
        t0, t1 = j / 7 + 0.01, (j + 1) / 7 - 0.01
        a = (base[0] + (top[0] - base[0]) * t0, base[1] + (top[1] - base[1]) * t0)
        c = (base[0] + (top[0] - base[0]) * t1, base[1] + (top[1] - base[1]) * t1)
        slab("foyer oak", a[0], a[1], c[0], c[1], 0.024, 0.05)
    g.rod("umber", (x + 0.32, y0 + 0.07, z + seat), (x + 0.3, y0 + 0.07, z + seat + 0.36), 0.014, sides=8)
    g.rod("umber", (x + 0.32, y1 - 0.07, z + seat), (x + 0.3, y1 - 0.07, z + seat + 0.36), 0.014, sides=8)
    b("pale mint", hinge + 0.02, y0 + 0.07, z + seat + 0.024, x1 - 0.04, y1 - 0.07, z + seat + 0.09)
    b("linen", hinge + 0.02, y0 + 0.07, z + seat + 0.09, x1 - 0.04, y0 + 0.085, z + seat + 0.092)
    slab("pale mint", base[0] - 0.02, base[1] + 0.045, top[0] + 0.05, top[1] + 0.02, 0.06, 0.07)
    b("linen", x1 - 0.46, y0 + 0.12, z + seat + 0.09, x1 - 0.14, y0 + 0.40, z + seat + 0.135)
    b("indigo", x1 - 0.46, y0 + 0.12, z + seat + 0.135, x1 - 0.14, y0 + 0.40, z + seat + 0.14)
    for yy in (y0 + 0.02, y1 - 0.02):
        g.rod("charcoal", (x1 - 0.12, yy, z + 0.07), (x1 - 0.12, yy + (0.03 if yy < y else -0.03), z + 0.07), 0.055, sides=14)
    # Side tray on the east end with a glass.
    tx = x1 + 0.28
    g.rod("anodized", (tx, y, z + 0.03), (tx, y, z + 0.46), 0.018)
    g.rod("foyer oak", (tx, y, z + 0.46), (tx, y, z + 0.49), 0.19, sides=20)
    g.rod("glass teal", (tx + 0.05, y + 0.03, z + 0.49), (tx + 0.05, y + 0.03, z + 0.62), 0.035, 0.04, 12)


def site(g):
    g.group = "Site | street and pavement"
    b = g.box
    b("lawn", -450, -450, -1.2, 450, 450, -0.38)
    b("sidewalk", WEST - 3.1, SOUTH - 2.5, -0.38, EAST + 3.6, 3.80, -0.095)
    b("curb", -64, 4.40, -0.38, 64, 4.65, -0.12)
    b("street", -160, 4.65, -0.38, 160, 12.5, -0.27)
    b("curb", -67, 12.52, -0.38, 67, 12.77, -0.13)
    b("sidewalk", -69, 12.78, -0.38, 69, 15.0, -0.16)
    for x in range(-68, 70, 9):
        b("cream", x, 8.49, -0.269, x + 3.3, 8.59, -0.261)
    # Deliberately quiet surroundings; this is a massing approval, not a survey of the district.
    for x, y, dx, dy in [(-36, -29, 6, 10), (40, -39, 7, 12), (-51, -57, 14, 10), (47, -67, 12, 8)]:
        g.group = "Context | surrounding massing"
        b("neighbour", x, y, -0.37, x + dx, y + dy, 3.86)
        b("roof gravel", x - 0.1, y - 0.1, 3.87, x + dx + 0.1, y + dy + 0.1, 4.08)


def tree(g, x, y, height, rng):
    crown = height * 0.31
    trunk = height * 0.52
    g.rod("tree bark", (x, y, -0.37), (x, y, trunk + 0.15), height * 0.023, height * 0.014, 8)
    for i in range(5):
        angle = i * 2 * pi / 5 + rng.uniform(-0.35, 0.35)
        spread = crown * rng.uniform(0.3, 0.78) if i else 0.14
        dx = spread * cos(angle)
        dy = spread * sin(angle)
        cz = height * (0.64 if i else 0.79) + rng.uniform(-0.22, 0.22)
        g.rod("tree bark", (x, y, trunk * 0.70), (x + dx, y + dy, cz), height * 0.012, height * 0.005, 7)
        verts = []
        faces = []
        segs = 10
        layers = 6
        radius = crown * rng.uniform(0.76, 1.08)
        for j in range(layers + 1):
            lat = (j / layers - 0.5) * pi
            for n in range(segs):
                phi = (n + 0.5 * (j % 2)) * 2 * pi / segs
                r = radius * (1 + 0.10 * cos(phi * 3.0 + j * 0.26) + 0.035 * rng.random())
                verts.append(
                    (
                        x + dx + r * cos(lat) * cos(phi),
                        y + dy + r * cos(lat) * sin(phi),
                        cz + r * 1.12 * sin(lat),
                    )
                )
        for j in range(layers):
            for n in range(segs):
                a = j * segs + n
                b = j * segs + (n + 1) % segs
                faces.append((a, b, b + segs, a + segs))
        g.piece(
            verts, faces, ("tree green", "tree dark", "tree green", "tree light", "tree green")[i], True
        )


def surroundings(g):
    rng = Random(1702)
    g.group = "Context | planting"
    for x, y, h in [
        (-32, -10, 4.4),
        (-32, -24, 5.1),
        (-30, 1, 3.7),
        (31, -25, 4.3),
        (-44, 15.8, 5.0),
        (54, 16.1, 4.6),
        (-40, -38, 7.4),
        (48, -58, 6.6),
    ]:
        tree(g, x, y, h, rng)
    for j in range(150):
        x = rng.uniform(-260, 260)
        y = rng.uniform(-258, 160)
        if abs(x) < 60 and y > -72:
            continue
        tree(g, x, y, rng.uniform(3.6, 9.8), rng)
    g.group = "Context | distant neighbourhood"
    for row in range(4):
        for col in range(12):
            x = col * 16 - 95 + rng.uniform(-2.5, 2.5)
            y = -72 - row * 18 + rng.uniform(-1.9, 1.9)
            dx = rng.uniform(5.7, 9.5)
            dy = rng.uniform(6.2, 9.3)
            h = rng.uniform(3.3, 6.5)
            g.box("neighbour", x, y, -0.34, x + dx, y + dy, h)
            g.profile(
                "far roofs",
                x - 0.25,
                x + dx + 0.25,
                [
                    (y - 0.32, h),
                    (y + dy * 0.5, h + 1.45),
                    (y + dy + 0.32, h),
                    (y + dy + 0.32, h - 0.14),
                    (y - 0.32, h - 0.14),
                ],
            )
    g.group = "Context | foothills"
    for band in range(2):
        vs = []
        faces = []
        for j in range(81):
            x = -600 + j * 15
            for r in range(4):
                y = -218 - band * 105 - r * 38
                peak = (
                    9
                    + 7 * band
                    + 5.2 * cos(x * 0.027 + band)
                    + 5.1 * sin(x * 0.046 + band)
                    + 7.6 * cos(0.012 * x + 0.6)
                ) * [0, 0.53, 1, 0.85][r]
                vs.append((x, y, peak - 0.45))
        for j in range(80):
            for r in range(3):
                i = j * 4 + r
                faces.append((i, i + 1, i + 5, i + 4))
        g.piece(vs, faces, "hill shadow" if not band else "hill green", True)


def perimeter_slab(g, k, h, z0, z1, mat, north):
    """Half of a rectangular ring. The south wing is its mirror, with an uninterrupted sky well."""
    b = g.box
    b(mat, WEST, COURT_N, h + z0, EAST, north, h + z1)
    # Keep the stair aperture open on upper floors. The east lift has an actual shaft.
    for x, X in ((WEST, -COURT_X), (COURT_X, EAST)):
        a, A = (-22.72, -17.98) if x < 0 else (18.1, 20.63)
        cut = MID + 1.06 if x < 0 else -16.80
        if k == 1:
            b(mat, x, MID, h + z0, X, COURT_N, h + z1)
        else:
            b(mat, x, MID, h + z0, a, COURT_N, h + z1)
            b(mat, A, MID, h + z0, X, COURT_N, h + z1)
            b(mat, a, cut, h + z0, A, COURT_N, h + z1)


def windows(g, x, X, y, h, H, split=None):
    b = g.box
    groups = 2 if X - x > 10 else 1
    ranges = [(x + j * (X - x) / groups, x + (j + 1) * (X - x) / groups) for j in range(groups)]
    if split is not None:
        ranges = [(x, split), (split, X)]
    for a, end in ranges:
        lo = a + 0.64
        hi = end - 0.67
        head = min(2.66, H - 0.29)
        b("recess", a, y - 0.21, h, lo, y, h + H - 0.12)
        b("recess", hi, y - 0.21, h, end, y, h + H - 0.12)
        b("recess", lo, y - 0.21, h + head, hi, y, h + H - 0.12)
        b("bronze trim", lo - 0.02, y, h + head - 0.015, hi + 0.02, y + 0.065, h + head + 0.058)
        glazing(g, lo, hi, y + 0.014, h + 0.09, head - 0.09, True)


def facade(g):
    b = g.box
    for k in range(FIRST_RESIDENTIAL, TOP_FLOOR + 1):
        h = floor_z(k)
        H = HEIGHTS[k - 1]
        e = front(k)
        upper = k >= FIRST_TERRACE
        g.group = f"Floor plates | {k:02d} court opening"
        perimeter_slab(g, k, h, -0.18, 0.035, "soffit", e - (0.43 if upper else 0.02))
        for i, (x, X) in enumerate(SPANS):
            g.group = f"Balconies | {k:02d} flat {i + 1}"
            y = e - (0.40 if upper else 0)
            b("balcony paving", x, glazing_line(k) - 0.08, h + 0.035, X, y - 0.025, h + 0.053)
            b("terracotta", x + 0.075, y - 0.26, h - 0.185, X - 0.075, y, h + 0.89)
            b(
                "apron" if upper else "podium plaster",
                x + 0.082,
                y - 0.01,
                h - 0.155,
                X - 0.082,
                y + 0.015,
                h + 0.87,
            )
            b("bronze trim", x + 0.07, y - 0.265, h + 0.86, X - 0.07, y + 0.036, h + 0.91)
            b("rose edge", x + 0.06, y - 0.28, h + 0.91, X - 0.06, y + 0.048, h + 0.977)
            if not upper:
                b("podium plaster", x, -0.22, h + H - 0.55, X, 0.018, h + H - 0.16)
            katsuragi = k == MISATO_FLOOR and not g.south
            windows(g, x, X, glazing_line(k), h, H, WINDOW_SPLITS.get(i) if katsuragi else None)
            # Balcony door: the leaf is one map block; frame it and keep the glazing above as a transom.
            centres = ((x + X) / 2 + (2.5 if X - x > 10 else 0.5),)
            if katsuragi and i in BALCONY_DOORS:
                centres = BALCONY_DOORS[i]
            gl = glazing_line(k)
            for cx in centres:
                for a in (cx - 0.56, cx + 0.5):
                    b("anodized", a, gl - 0.10, h + 0.055, a + 0.06, gl + 0.10, h + 2.115)
                b("anodized", cx - 0.56, gl - 0.10, h + 2.055, cx + 0.56, gl + 0.10, h + 2.115)
            if not upper and (k * 3 + i + (1 if g.south else 0)) % 7 == 0:
                plant(g, x + 0.85, -0.68, h + 0.054, 0.87, k * 19 + i)
        for i, x in enumerate(EDGES):
            g.group = f"Dividers | {k:02d} axis {i + 1}"
            major = x in PIERS
            thick = 0.205 if major else 0.118
            if upper:
                inside = e - DECK - 0.045 if x not in (WEST, EAST) else -9.8
                outline = [(inside, h), (e + 0.13, h), (e + 0.13 - RETREAT, h + H), (inside, h + H)]
                if k == MISATO_FLOOR and not g.south and x == SPANS[MISATO_UNIT][0]:
                    # Katsuragi's verandah runs through this divider: a glass-side strip, an outer wedge under the
                    # rake and the full fin above head height, each convex so that its collision is exact.
                    near, far, top = VERANDAH_PASS
                    rake = e + 0.13 - RETREAT * top / H
                    outline = [(inside, h + top), (rake, h + top), (e + 0.13 - RETREAT, h + H), (inside, h + H)]
                    g.profile("terracotta", x - thick, x + thick, [(inside, h), (near, h), (near, h + top), (inside, h + top)])
                    g.profile("terracotta", x - thick, x + thick, [(far, h), (e + 0.13, h), (rake, h + top), (far, h + top)])
                g.profile("terracotta", x - thick, x + thick, outline)
            else:
                b(
                    "side plaster" if major else "podium plaster",
                    x - thick,
                    glazing_line(k) - 0.02,
                    h,
                    x + thick,
                    0.11,
                    h + H,
                )
                if major:
                    b("bronze trim", x - 0.15, 0.09, h, x + 0.15, 0.22, h + H)
                    for xx in (x - 0.195, x + 0.14):
                        b("rose edge", xx, 0.18, h, xx + 0.05, 0.264, h + H)
    end = front(TOP_FLOOR) - RETREAT
    for x in EDGES:
        major = x in PIERS
        g.group = f"Dividers | continuous coping {x:+g}"
        w = 0.212 if major else 0.122
        g.profile(
            "bronze trim",
            x - w - 0.025,
            x + w + 0.025,
            [(0.126, BREAK), (0.215, BREAK), (end + 0.215, ROOF), (end + 0.126, ROOF)],
        )
        g.profile(
            "rose edge",
            x - w,
            x + w,
            [(0.20, BREAK), (0.29, BREAK), (end + 0.29, ROOF), (end + 0.20, ROOF)],
        )
        if major:
            for xx in (x - w + 0.018, x + w - 0.018):
                g.rod("apron", (xx, 0.292, BREAK), (xx, end + 0.292, ROOF), 0.023, sides=8)
            for ey, ez in ((0.29, BREAK + 0.02), (end + 0.29, ROOF + 0.12)):
                b("charcoal", x - 0.105, ey - 0.035, ez - 0.06, x + 0.105, ey + 0.055, ez + 0.06)
                b("marker", x - 0.053, ey + 0.053, ez - 0.034, x + 0.053, ey + 0.073, ez + 0.037)
    g.group = "Roof | coping and open courtyard"
    perimeter_slab(g, TOP_FLOOR + 1, ROOF, -0.19, 0.04, "roof", end - 0.025)
    b("terracotta", WEST, end - 0.32, ROOF, EAST, end - 0.07, ROOF + 0.34)
    b("rose edge", WEST - 0.03, end - 0.34, ROOF + 0.34, EAST + 0.03, end - 0.04, ROOF + 0.40)
    # The coping is a 0.35 m lip; a guard rail on it keeps the roof walkable.
    g.group = "Roof | guard rail"
    guard_rail(g, "x", end - 0.195, WEST + 0.12, EAST - 0.12)


def outdoor_fittings(g):
    for k in range(FIRST_TERRACE, TOP_FLOOR + 1):
        h = floor_z(k) + 0.055
        e = front(k)
        for i, (x, X) in enumerate(SPANS):
            g.group = f"Outdoor furniture | {k:02d} flat {i + 1}"
            seed = k * 100 + i + (640 if g.south else 0)
            rng = Random(seed)
            if (k, i) == (MISATO_FLOOR, MISATO_UNIT) and not g.south:
                # East verandah: the laundry rack outside Shinji's room, greenery at the parapet; the strip in front
                # of the living-room door (local 2..3) and the pass through the divider (local 0, map z 770.3..771.65)
                # stay clear.
                rack(g, x + 4.6, e - 1.0, h, seed)
                hanging(g, "pale mint", x + 5.2, e - 0.343, h + 0.93, 1.02, 0.83, seed * 0.12)
                for px, py, height in ((0.95, 0.75, 1.2), (3.55, 0.6, 0.95), (7.45, 0.75, 1.05)):
                    plant(g, x + px, e - py, h, height, seed + int(px * 10))
            elif (k, i) == (MISATO_FLOOR, MISATO_UNIT - 1) and not g.south:
                # West verandah: the summer bed outside Misato's room beside her door (local 1..2), the round table
                # and two chairs off the living-room door (local 5..6), plants at the parapet.
                lounger(g, x + 2.1, e - 1.78, h)
                terrace_table(g, x + 6.9, e - 1.62, h)
                patio_chair(g, x + 6.35, e - 1.62, h, 1)
                patio_chair(g, x + 7.45, e - 1.62, h, -1)
                hanging(g, "pink", x + 3.4, e - 0.343, h + 0.93, 1.02, 0.83, seed * 0.12)
                for px, py, height in ((0.55, 0.75, 1.0), (5.6, 0.75, 0.85)):
                    plant(g, x + px, e - py, h, height, seed + int(px * 10))
            else:
                if (seed + i) % 5 != 1:
                    rack(g, x + rng.uniform(0.90, min(4.2, X - x - 3)), e - 1.28, h, seed)
                if (k + i) % 4 == 1:
                    hanging(
                        g,
                        rng.choice(("pale mint", "pink", "linen")),
                        X - 2.40,
                        e - 0.343,
                        h + 0.93,
                        1.02,
                        0.83,
                        seed * 0.12,
                    )
                plant(g, X - 0.79, e - 1.38, h, rng.uniform(0.93, 1.35), seed)
                if X - x > 10:
                    plant(g, x + 1.15, e - 1.65, h, 1.22, seed + 88)


def walls_and_doors(g):
    b = g.box
    for k in range(FIRST_RESIDENTIAL, TOP_FLOOR + 1):
        h = floor_z(k)
        H = HEIGHTS[k - 1]
        face = glazing_line(k)
        jog = partition_jog(k)
        g.group = f"Flats | {k:02d} party walls"
        for x, inner in zip(EDGES[1:-1], INNER[1:-1]):
            if k == MISATO_FLOOR and not g.south and x == SPANS[MISATO_UNIT][0]:
                continue  # 11-A-2 and the empty flat beside it are one dwelling; misato_interior draws its walls
            b("cream", x - 0.075, jog, h + 0.035, x + 0.075, face + 0.02, h + H - 0.12)
            b(
                "cream",
                min(x, inner) - 0.075,
                jog - 0.07,
                h + 0.035,
                max(x, inner) + 0.075,
                jog + 0.07,
                h + H - 0.12,
            )
            b("cream", inner - 0.075, DOOR_N + 0.08, h + 0.035, inner + 0.075, jog + 0.07, h + H - 0.12)
        # The entire courtyard-facing wall is on this one line, including both end flats.
        # A northbound walker reaches the east end door with the courtyard on the left.
        # Openings are exactly the door block; the frame and lintel sit outside it.
        # The empty flat beside 11-A-2 is part of the Katsuragi flat: its doorway is walled up.
        sealed = MISATO_UNIT - 1 if k == MISATO_FLOOR and not g.south else None
        openings = [(x - 0.5, x + 0.5) for i, x in enumerate(ENTRY_CENTERS) if i != sealed]
        g.group = f"Gallery | {k:02d} door walls"
        for a, z in panels(-DOOR_X, DOOR_X, openings):
            b("gallery wall", a, DOOR_N - 0.08, h + 0.035, z, DOOR_N + 0.08, h + H - 0.12)
        for i, center in enumerate(ENTRY_CENTERS):
            if i == sealed:
                continue
            g.group = f"Gallery | {k:02d} door walls"
            b(
                "gallery wall",
                center - 0.5,
                DOOR_N - 0.08,
                h + 2.055,
                center + 0.5,
                DOOR_N + 0.08,
                h + H - 0.12,
            )
            door(g, k, i, center, DOOR_N)
        for sign in (-1, 1):
            outer = sign * DOOR_X
            # The lift's two landing doors are map z 785..787 (south of MID): open the south-east return to 787.
            lift = g.south and sign > 0
            start = MID + (2.0 if lift else 1.07)
            g.group = f"Gallery | {k:02d} door walls"
            b(
                "gallery wall",
                outer - 0.08,
                start,
                h + 0.035,
                outer + 0.08,
                DOOR_N - 0.08,
                h + H - 0.12,
            )
            a, z = sorted((outer, WEST if sign < 0 else EAST))
            b("gallery wall", a, start - 0.01, h + 0.035, z, start + 0.09, h + H - 0.12)
            # Flush inspection panels and a continuous dark skirting on the outer side of the passage.
            g.group = f"Gallery | {k:02d} service panels"
            x, X = sorted((outer - sign * 0.102, outer - sign * 0.084))
            b("anodized", x, start + 0.10, h + 0.042, X, DOOR_N - 0.08, h + 0.176)
            for yc in (start + 0.93, start + 1.96):
                b("gallery rim", x, yc - 0.41, h + 0.22, X, yc + 0.41, h + 1.36)
                a, z = sorted((outer - sign * 0.117, outer - sign * 0.101))
                b("gallery wall", a, yc - 0.38, h + 0.241, z, yc + 0.38, h + 1.33)
        # Shallow flush access cupboards share the colour of the inner walls.
        g.group = f"Gallery | {k:02d} common fittings"
        for x in (-4.4, 4.4):
            b("gallery rim", x - 0.62, DOOR_N - 0.096, h + 0.18, x + 0.62, DOOR_N - 0.079, h + 1.31)
            b("gallery wall", x - 0.584, DOOR_N - 0.107, h + 0.214, x + 0.584, DOOR_N - 0.096, h + 1.29)
        soffit = h + min(3.10, H - 0.21)
        g.group = f"Gallery | {k:02d} corridor ceiling"
        b("soffit", -DOOR_X, COURT_N + 0.025, soffit, DOOR_X, DOOR_N - 0.06, h + H - 0.16)
        b("gallery cap", -DOOR_X, COURT_N + 0.04, soffit - 0.095, DOOR_X, COURT_N + 0.16, soffit + 0.014)
        for a, A in ((-DOOR_X, -COURT_X), (COURT_X, DOOR_X)):
            b("soffit", a, MID, soffit, A, COURT_N + 0.025, h + H - 0.16)
        for x in (-11.6, -5.8, 0, 5.8, 11.6):
            b(
                "aluminium",
                x - 0.128,
                LONG_GALLERY_Y - 0.66,
                soffit - 0.050,
                x + 0.128,
                LONG_GALLERY_Y + 0.66,
                soffit,
            )
            for dx in (-0.059, 0.059):
                b(
                    "fluorescent",
                    x + dx - 0.031,
                    LONG_GALLERY_Y - 0.61,
                    soffit - 0.068,
                    x + dx + 0.031,
                    LONG_GALLERY_Y + 0.61,
                    soffit - 0.048,
                )
        for x in (-SIDE_AXIS, SIDE_AXIS):
            for yc in (MID + 1.28, DOOR_N - 1.28):
                b("aluminium", x - 0.67, yc - 0.117, soffit - 0.042, x + 0.67, yc + 0.117, soffit)
                for offset in (-0.051, 0.051):
                    b(
                        "fluorescent",
                        x - 0.62,
                        yc + offset - 0.028,
                        soffit - 0.057,
                        x + 0.62,
                        yc + offset + 0.028,
                        soffit - 0.040,
                    )
            # The reveal follows the courtyard edge around the turn, above the solid parapet.
            rim = x + (SIDE_AXIS - COURT_X - 0.105) * (1 if x < 0 else -1)
            b(
                "gallery cap",
                rim - 0.058,
                MID,
                soffit - 0.10,
                rim + 0.058,
                COURT_N + 0.045,
                soffit + 0.012,
            )


def door(g, k, i, x, y):
    h = floor_z(k)
    g.group = f"Entry | {k:02d} flat {i + 1}"

    def part(mat, u, U, n, N, z, Z):
        g.box(mat, x + u, y - N, h + z, x + U, y - n, h + Z)

    # The apartment door is inset in a continuous pale frame, with a flush call panel.
    entry_group = g.group
    is_katsuragi = not g.south and k == MISATO_FLOOR and i == MISATO_UNIT
    if is_katsuragi:
        g.group = "Katsuragi | hinged entry leaf"
    sill = 0.105 if is_katsuragi else 0.051
    part("gallery door", -0.5, 0.5, -0.059, -0.009, sill, 2.055)
    g.group = entry_group
    # The leaf is a map door block (x +-0.5, 2 m); the pale frame wraps it from outside the block.
    for a, z in ((-0.565, -0.5), (0.5, 0.565)):
        part("gallery rim", a, z, -0.11, 0.11, 0.045, 2.12)
    part("gallery rim", -0.565, 0.565, -0.11, 0.11, 2.055, 2.12)
    part("bronze trim", -0.565, 0.565, -0.11, 0.11, 0.039, 0.06)
    if is_katsuragi:
        g.group = "Katsuragi | hinged entry leaf"
    if is_katsuragi:
        part("brass", 0.432, 0.476, 0.001, 0.046, 1.0, 1.15)
        part("aluminium", 0.31, 0.465, 0.046, 0.074, 1.06, 1.09)
    else:
        part("brass", -0.476, -0.432, 0.001, 0.046, 1.0, 1.15)
        part("aluminium", -0.465, -0.31, 0.046, 0.074, 1.06, 1.09)
    part("brass", -0.012, 0.012, -0.007, 0.014, 1.58, 1.603)
    g.group = entry_group
    part("nameplate", -0.205, 0.205, 0.081, 0.101, 2.57, 2.634)
    part("anodized", -0.95, -0.78, 0.081, 0.103, 1.07, 1.42)
    part("marker", -0.905, -0.822, 0.103, 0.112, 1.255, 1.283)
    part("gallery rim", -0.978, -0.76, 0.080, 0.117, 2.35, 2.67)


def rail_run(g, x, y, X, Y, h):
    g.box("gallery rail", x, y, h - 0.23, X, Y, h + 1.24)
    g.box("gallery cap", x - 0.014, y - 0.014, h + 1.24, X + 0.014, Y + 0.014, h + 1.295)
    if X - x > Y - y:
        for j in range(1, int((X - x) / 3.22) + 1):
            v = x + j * 3.22
            if v < X - 0.02:
                g.box("gallery rim", v - 0.009, Y - 0.004, h - 0.21, v + 0.009, Y + 0.008, h + 1.23)
    else:
        for j in range(1, int((Y - y) / 2.8) + 1):
            v = y + j * 2.8
            if v < Y - 0.02:
                g.box("gallery rim", x - 0.008, v - 0.010, h - 0.21, x + 0.008, v + 0.010, h + 1.23)


def courtyard(g):
    for k in range(FIRST_RESIDENTIAL, TOP_FLOOR + 2):
        g.group = f"Gallery | {k:02d} court parapet"
        h = floor_z(k)
        rail_run(g, -COURT_X, COURT_N, COURT_X, COURT_N + 0.17, h)
        for x in (-COURT_X, COURT_X - 0.17):
            rail_run(g, x, MID, x + 0.17, COURT_N + 0.17, h)


def light_finishes(g):
    g.finish("bath tile", "cddbd6", 0.40)
    glass = g.finish("frosted bath glass", "d2dfd9", 0.48)
    glass.node_tree.nodes.get("Principled BSDF").inputs["Transmission Weight"].default_value = 0.16
    g.finish("kitchen doors", "ded3ad", 0.55)
    g.finish("tile grout", "bac0b0", 0.70)
    g.finish("carton", "b69e71", 0.84)
    g.finish("packing tape", "d8c291", 0.54)
    g.finish("table lacquer", "52463a", 0.34)
    for name, colour, power in [
        ("marker", "ef392e", 0.22),
        ("fluorescent", "f2f4ed", 1.4),
        ("entry light", "ffedc8", 1.7),
    ]:
        shader = g.finish(name, colour, 0.36).node_tree.nodes.get("Principled BSDF")
        shader.inputs["Emission Color"].default_value = srgb(colour)
        shader.inputs["Emission Strength"].default_value = power


def sidewalls(g):
    """A vertical end cut by both outer rakes. The private terraces face the two long sides."""
    for k, H in enumerate(HEIGHTS, 1):
        h = floor_z(k)
        e = front(k)
        crest = e - (RETREAT if k >= FIRST_TERRACE else 0)
        g.group = f"Ends | {k:02d} returns"
        for sign in (-1, 1):
            wall = sign * EAST

            def side(mat, along, end, n, N, z, Z):
                a, b = sorted((wall + sign * n, wall + sign * N))
                g.box(mat, a, along, h + z, b, end, h + Z)

            # Windows use real openings. The deep returns on the upper balconies are already built.
            openings = [(-13.60, -12.18), (-10.45, -9.02)]
            for a, b in panels(MID, -8.96, openings):
                side("side plaster", a, b, -0.15, 0.012, 0.035, H - 0.10)
            for a, b in openings:
                s, t = 1.06, min(2.52, H - 0.33)
                side("side plaster", a, b, -0.15, 0.012, 0.035, s)
                side("side plaster", a, b, -0.15, 0.012, t, H - 0.10)
                side("anodized", a, b, -0.14, -0.075, s, t)
                side("glass teal", a + 0.055, b - 0.055, -0.074, -0.065, s + 0.055, t - 0.055)
                side("anodized", (a + b) / 2 - 0.019, (a + b) / 2 + 0.019, -0.065, -0.043, s, t)
                side("rose edge", a - 0.08, b + 0.08, -0.05, 0.091, s - 0.047, s + 0.008)
            lo, hi = sorted((wall - sign * 0.15, wall + sign * 0.012))
            g.profile(
                "side plaster",
                lo,
                hi,
                [
                    (-8.96, h + 0.035),
                    (e - 0.19, h + 0.035),
                    (crest - 0.19, h + H - 0.10),
                    (-8.96, h + H - 0.10),
                ],
            )
            g.profile(
                "concrete",
                lo - 0.018,
                hi + 0.018,
                [
                    (MID, h + H - 0.105),
                    (crest - 0.16, h + H - 0.105),
                    (crest - 0.18, h + H + 0.04),
                    (MID, h + H + 0.04),
                ],
            )
    cap = front(TOP_FLOOR) - RETREAT - 0.10
    g.group = "Ends | roof lip"
    for x in (WEST, EAST - 0.19):
        g.box("side plaster", x, MID, ROOF + 0.025, x + 0.19, cap, ROOF + 0.34)
        g.box("rose edge", x - 0.027, MID, ROOF + 0.34, x + 0.217, cap + 0.025, ROOF + 0.40)
    g.group = "Roof | guard rail ends"
    for x in (WEST + 0.095, EAST - 0.095):
        guard_rail(g, "y", x, MID, cap - 0.06)


def guard_rail(g, axis, at, a, z):
    """1.1 m roof rail on a coping: posts every 1.5 m, a flat top rail and two intermediate bars."""
    b = g.box
    lo = ROOF + 0.40

    def bar(u, U, w, z0, z1, mat):
        if axis == "x":
            b(mat, u, at - w, z0, U, at + w, z1)
        else:
            b(mat, at - w, u, z0, at + w, U, z1)

    count = max(1, round((z - a) / 1.5))
    for n in range(count + 1):
        u = a + (z - a) * n / count
        bar(u - 0.025, u + 0.025, 0.025, lo, ROOF + 1.10, "anodized")
    bar(a - 0.025, z + 0.025, 0.035, ROOF + 1.10, ROOF + 1.15, "aluminium")
    for zz in (ROOF + 0.62, ROOF + 0.86):
        bar(a, z, 0.012, zz, zz + 0.03, "aluminium")


def public_core(g):
    """Opposing half-flights and an east lift share the cross-passages between the two wings."""
    b = g.box
    for k, H in enumerate(HEIGHTS, 1):
        h = floor_z(k)
        g.group = f"Stair | {k:02d} two flights"
        steps = round(H / 0.33)
        step = (H / 2) / steps
        stride = 3.32 / steps
        # Both half-flights sit inside the 2.1 m cross passage (MID +- 1.06) with a solid spine between them,
        # so neither the steps nor the stair well run into the end flats.
        for i in range(steps):
            x = -18.04 - (i + 1) * stride
            top = h + (i + 1) * step
            b("concrete", x, -19.06, h + i * step - 0.10, x + stride, -18.06, top)
            b("charcoal", x + stride - 0.05, -19.04, top, x + stride - 0.01, -18.08, top + 0.006)
            x = -21.36 + i * stride
            top = h + H / 2 + (i + 1) * step
            b("concrete", x, -17.94, h + H / 2 + i * step - 0.10, x + stride, -16.94, top)
            b("charcoal", x + 0.01, -17.92, top, x + 0.05, -16.96, top + 0.006)
        # The half landing runs to the end wall's inner face (map x -65.85); a shorter one left a 1.2 m slot beside it
        # that dropped to the floor below.
        b("concrete", -23.85, -19.06, h + H / 2 - 0.14, -21.36, -16.94, h + H / 2)
        b("gallery wall", -21.36, -18.06, h - 0.10, -18.04, -17.94, h + H)
        for y, z, zz in ((-18.10, h + 0.90, h + H / 2 + 0.90), (-17.90, h + H / 2 + 0.90, h + H + 0.90)):
            a, aa = (-18.10, -21.30) if z == h + 0.90 else (-21.30, -18.10)
            g.rod("rail", (a, y, z), (aa, y, zz), 0.024)
            for t in (0.08, 0.5, 0.92):
                xx = a + (aa - a) * t
                top = z + (zz - z) * t
                g.rod("anodized", (xx, y, top - 0.05), (xx, -18.0 + (y + 18.0) * 0.4, top - 0.05), 0.012)
        g.group = f"Lift | {k:02d} east landing"
        for x, X, y, Y in (
            (20.62, 20.78, -19.3, -16.70),
            (18.00, 20.78, -19.34, -19.20),
            (18.00, 20.78, -16.80, -16.66),
            (17.97, 18.12, -19.20, -18.67),
            (17.97, 18.12, -17.33, -16.80),
        ):
            b("gallery wall", x, y, h + 0.035, X, Y, h + H - 0.12)
        b("gallery wall", 17.97, -18.67, h + 2.33, 18.12, -17.33, h + H - 0.12)
        for y in (-18.66, -18.0):
            b("aluminium", 18.075, y + 0.008, h + 0.04, 18.115, y + 0.655, h + 2.32)
        b("anodized", 17.935, -18.97, h + 0.99, 17.96, -18.85, h + 1.25)
    g.group = "Roof | stair penthouse"
    # Hollow, 3 m tall, door to the roof in the east wall (map block -59, 175, 784; wall fills x 0..0.16).
    x0, x1, y0, y1, t, top = -22.95, -16.84, -19.68, -16.32, 0.16, ROOF + 3.1
    for a, A, c, C in ((x0, x0 + t, y0, y1), (x1 - t, x1, y0, y1), (x0, x1, y0, y0 + t), (x0, x1, y1 - t, y1)):
        b("concrete", a, c, ROOF + 0.035, A, C, top)
    b("roof", x0 - 0.11, y0 - 0.11, top, x1 + 0.11, y1 + 0.11, top + 0.2)
    b("concrete", x0, y0, top - 0.06, x1, y1, top)
    for yy in (-18.06, -17.0):
        b("gallery rim", x1, yy, ROOF + 0.04, x1 + 0.05, yy + 0.06, ROOF + 2.115)
    b("gallery rim", x1, -18.06, ROOF + 2.055, x1 + 0.05, -16.94, ROOF + 2.115)
    # The spine and a parapet guard the stair well where the upper flight arrives.
    b("gallery wall", -21.36, -18.06, ROOF, -18.04, -17.94, ROOF + 1.1)
    b("gallery wall", -17.98, -19.06, ROOF + 0.035, -17.86, -18.06, ROOF + 1.1)
    b("aluminium", -18.0, -19.08, ROOF + 1.1, -17.84, -17.94, ROOF + 1.14)
    for x, X in ((17.8, 20.9),):
        g.group = "Roof | service housings"
        b("concrete", x, -19.68, ROOF + 0.035, X, -16.32, ROOF + 1.99)
        b("roof", x - 0.11, -19.79, ROOF + 1.99, X + 0.11, -16.21, ROOF + 2.19)
        b("anodized", x + 0.32, -16.319, ROOF + 0.23, x + 1.18, -16.294, ROOF + 1.75)
        for j in range(7):
            b(
                "aluminium",
                x + 0.37,
                -16.29,
                ROOF + 0.34 + j * 0.18,
                x + 1.12,
                -16.25,
                ROOF + 0.37 + j * 0.18,
            )


def lobby_glass(g, x, X, y, z, Z):
    g.piece([(x, y, z), (x, y, Z), (X, y, Z), (X, y, z)], [(0, 1, 2, 3)], "clear glass")


def ground_lobby(g):
    b = g.box
    c = LOBBY_X
    g.group = "Lobby | ground level and courtyard paving"
    b("concrete", WEST, SOUTH, -0.24, EAST, 0.03, -0.014)
    b("lobby tiles", WEST + 0.05, SOUTH + 0.05, -0.013, EAST - 0.05, -0.02, 0.027)
    b("balcony paving", -COURT_X, mirror(COURT_N), 0.028, COURT_X, COURT_N, 0.045)
    for i in range(-21, 23, 3):
        b("stone joint", i, -34.9, 0.027, i + 0.016, -0.16, 0.032)
    for j in range(-33, 0, 3):
        b("stone joint", -23.9, j, 0.027, 23.9, j + 0.016, 0.032)
    g.group = "Lobby | street front and garden wall"
    for south in (False, True):
        g.south = south
        for i in range(6):
            x = WEST + i * 8
            X = x + 8
            for a, z in panels(
                x,
                X,
                [(max(x, c - 3.24), min(X, c + 3.24))]
                if not south and max(x, c - 3.24) < min(X, c + 3.24)
                else [],
            ):
                b("podium plaster", a, -0.32, 0.03, z, -0.07, 0.59)
                b("podium plaster", a, -0.32, 2.70, z, -0.07, 3.84)
                for n in range(max(1, round((z - a) / 1.7))):
                    num = max(1, round((z - a) / 1.7))
                    aa = a + (z - a) * n / num
                    bb = a + (z - a) * (n + 1) / num
                    b("anodized", aa, -0.22, 0.59, aa + 0.046, -0.13, 2.70)
                    lobby_glass(g, aa + 0.046, bb, -0.21, 0.60, 2.69)
                b("bronze trim", a, -0.20, 0.58, z, -0.08, 0.64)
        for x in PIERS:
            b("side plaster", x - 0.19, -0.34, 0.035, x + 0.19, 0.12, 3.91)
    g.south = False
    g.group = "Lobby | recessed entrance and canopy"
    b("terracotta", c - 3.78, -0.40, 2.90, c + 3.78, 3.43, 3.46)
    b("apron", c - 3.80, 3.38, 2.93, c + 3.80, 3.48, 3.45)
    b("rose edge", c - 3.83, -0.41, 3.45, c + 3.83, 3.52, 3.55)
    b("soffit", c - 3.68, -0.42, 2.86, c + 3.68, 3.39, 2.90)
    for side in (-1, 1):
        a, A = sorted((c + side * 3.13, c + side * 3.26))
        b("side plaster", a, -2.0, 0.031, A, -0.07, 2.87)
    # Storefront in the plane of the two closed glass leaves (map blocks -42 and -41, z 768; each leaf fills
    # z 0.81..1.0 of its block). The door bay is exactly those two blocks, with only a head rail and a transom.
    fy, fY = -2.0, -1.80
    for a, A in ((-3.14, -1.0), (1.0, 3.14)):
        for xx in (a, A - 0.040):
            b("anodized", c + xx, fy, 0.041, c + xx + 0.040, fY, 2.745)
        for zz in (0.055, 2.39, 2.70):
            b("anodized", c + a, fy, zz, c + A, fY, zz + 0.045)
        lobby_glass(g, c + a + 0.04, c + A - 0.04, (fy + fY) / 2, 0.11, 2.70)
    for zz in (2.055, 2.70):
        b("anodized", c - 1.0, fy, zz, c + 1.0, fY, zz + 0.045)
    lobby_glass(g, c - 1.0, c + 1.0, (fy + fY) / 2, 2.10, 2.70)
    b("anodized", c - 3.14, fy, 2.745, c + 3.14, fY, 2.86)
    b("soffit", c - 3.13, fY, 2.86, c + 3.13, -0.07, 2.90)
    b("brass", c - 2.71, fY, 2.74, c + 2.71, fY + 0.07, 2.80)
    b("mat floor", c - 1.60, -2.90, 0.038, c + 1.60, -2.05, 0.056)
    g.profile(
        "sidewalk", c - 3.30, c + 3.30, [(-0.07, -0.099), (3.83, -0.099), (3.83, -0.087), (-0.07, 0.037)]
    )
    for dx in (-2.1, 2.1):
        b("entry light", c + dx - 0.20, 1.18, 2.847, c + dx + 0.20, 1.51, 2.86)
    g.group = "Lobby | desks and letterboxes"
    for x in (-8.9, 6.7):
        b("foyer oak", x, -6.02, 0.03, x + 3.65, -5.58, 2.56)
        for row in range(11):
            for col in range(5):
                a = x + 0.14 + col * 0.68
                z = 0.22 + row * 0.20
                b("aluminium", a, -5.575, z, a + 0.65, -5.535, z + 0.18)
                b("charcoal", a + 0.09, -5.534, z + 0.084, a + 0.55, -5.528, z + 0.103)
    b("foyer oak", 9.40, -7.25, 0.03, 12.62, -6.42, 0.94)
    b("concrete", 9.30, -7.35, 0.94, 12.73, -6.32, 1.015)
    for side in (-1, 1):
        for y in (-1.15, -33.96):
            a = side * 18.2
            b("side plaster", a - 0.20, y, 0.03, a + 0.20, y + 0.40, 3.87)


# The kitchen fittings are authored against the old back wall (map z 783.84, end wall x -18.2) and mirrored onto the
# gallery wall behind Misato's room (z 778.02, the neighbour's west wall x -34.525).
KITCHEN_MIRROR, KITCHEN_SHIFT = -52.725, 5.82


def misato_interior(g):
    """Katsuragi 11-A-2 with the neighbouring flat, after the original plan turned a quarter left: genkan with getabako
    and pipe space, dining table and system kitchen, living room, Misato's Japanese room, Shinji's western room, the wet
    block off the hall, and Asuka's room across a short corridor from Shinji's.
    Coordinates below are map x/z; heights are above the finished floor (map y 167)."""
    h = floor_z(MISATO_FLOOR) + 0.055

    def P(x, z, up):
        return (x + 42.0, 767.0 - z, h + up)

    def mbox(mat, x0, x1, z0, z1, lo, hi):
        g.box(mat, x0 + 42.0, 767.0 - z1, h + lo, x1 + 42.0, 767.0 - z0, h + hi)

    def disk(mat, x, z, up, height, radius, top=None):
        g.rod(mat, P(x, z, up), P(x, z, up + height), radius, top, 24)

    def run(axis, c, a0, a1, lo, hi, mat, half):
        if axis == "s":
            mbox(mat, c - half, c + half, a0, a1, lo, hi)
        else:
            mbox(mat, a0, a1, c - half, c + half, lo, hi)

    g.group = "Katsuragi | apartment chambers"
    height = HEIGHTS[MISATO_FLOOR - 1] - 0.23
    for axis, at, start, end, openings in MISATO_WALLS:
        if axis == "s":
            c, span, ops = ms(at), (771.9 + start, 771.9 + end), [(771.9 + a, 771.9 + b) for a, b in openings]
        else:
            c, span, ops = 771.9 + at, (ms(end), ms(start)), sorted((ms(b), ms(a)) for a, b in openings)
        for a0, a1 in panels(span[0], span[1], ops):
            run(axis, c, a0, a1, 0, height, "cream", 0.08)
            run(axis, c, a0, a1, 0.01, 0.085, "foyer oak", 0.092)
        for a0, a1 in ops:
            # Lintel from the top of the door block; oak casing outside the block on both faces.
            run(axis, c, a0, a1, 2.0, height, "cream", 0.08)
            for j0, j1 in ((a0 - 0.065, a0), (a1, a1 + 0.065)):
                run(axis, c, j0, j1, 0.0, 2.065, "foyer oak", 0.105)
            run(axis, c, a0 - 0.065, a1 + 0.065, 2.0, 2.065, "foyer oak", 0.105)
    outline = katsuragi_outline()
    # Flush with the slab top (floor_z + 0.035): the later oak face wins the coplanar pair in the exporter.
    verts = [(x, yy, h - 0.020) for x, yy in outline]
    g.piece(verts, [tuple(range(len(verts)))], "foyer oak")
    # Genkan: stone paving and the oak step up into the hall.
    x0, x1, z0, z1 = GENKAN
    mbox("balcony paving", x0, x1, z0, min(z1, 778.0), -0.020, 0.026)
    for xx in (-26.65, -26.3):
        mbox("stone joint", xx, xx + 0.009, z0, 778.0, 0.026, 0.029)
    # The step up into the hall runs along the genkan's east side; the getabako stands on its north wall.
    mbox("foyer oak", x1, x1 + 0.06, z0, z1, 0.008, 0.07)
    for x0, x1, z0, z1 in TATAMI:
        mbox("sage", x0, x1, z0, z1, -0.020, 0.042)
        n = max(1, round((z1 - z0) / 0.9))
        for j in range(1, n):
            zz = z0 + (z1 - z0) * j / n
            mbox("umber", x0, x1, zz - 0.012, zz + 0.012, 0.043, 0.047)
        mbox("umber", (x0 + x1) / 2 - 0.012, (x0 + x1) / 2 + 0.012, z0, z1, 0.043, 0.047)
        for zz in (z0, z1 - 0.03):
            mbox("umber", x0, x1, zz, zz + 0.03, 0.043, 0.048)
    for x0, x1, z0, z1 in BATH_TILE:
        mbox("bath tile", x0, x1, z0, z1, -0.020, 0.018)
        xx = x0 + 0.5
        while xx < x1 - 0.1:
            mbox("stone joint", xx, xx + 0.009, z0, z1, 0.018, 0.021)
            xx += 0.5
        zz = z0 + 0.5
        while zz < z1 - 0.1:
            mbox("stone joint", x0, x1, zz, zz + 0.009, 0.018, 0.021)
            zz += 0.5
    # Living-room rug under the low table, a plain rug in Shinji's western room and a pink one in Asuka's.
    mbox("pale mint", -27.35, -24.65, 772.38, 774.6, -0.020, 0.022)
    mbox("indigo", -27.23, -24.77, 772.5, 774.48, 0.022, 0.024)
    mbox("dove", -21.15, -19.25, 772.3, 774.6, -0.020, 0.016)
    mbox("pink", -21.0, -18.7, 778.5, 781.6, -0.020, 0.016)

    for name, x0, x1, z0, z1 in MISATO_FITTINGS:
        g.group = "Katsuragi | " + name
        if name == "desk":
            for a in (x0 + 0.03, x1 - 0.08):
                for c in (z0 + 0.03, z1 - 0.08):
                    mbox("umber", a, a + 0.05, c, c + 0.05, 0.03, 0.72)
            mbox("foyer oak", x0, x1, z0, z1, 0.72, 0.76)
            mbox("cream", x0 + 0.05, x0 + 0.38, z0 + 0.04, z1 - 0.04, 0.45, 0.70)
            mbox("indigo", x0 + 0.48, x0 + 0.72, z0 + 0.12, z0 + 0.42, 0.76, 0.79)
            disk("anodized", x1 - 0.14, z0 + 0.14, 0.76, 0.02, 0.06)
            g.rod("anodized", P(x1 - 0.14, z0 + 0.14, 0.78), P(x1 - 0.2, z0 + 0.3, 1.12), 0.012)
            disk("linen", x1 - 0.2, z0 + 0.3, 1.06, 0.1, 0.07, 0.04)
        elif name == "washstand":
            mbox("cream", x0, x1, z0, z1, 0.06, 0.80)
            mbox("porcelain", x0 - 0.01, x1 + 0.01, z0, z1 + 0.01, 0.80, 0.86)
            mbox("aluminium", x0 + 0.14, x1 - 0.14, z0 + 0.1, z1 - 0.12, 0.861, 0.872)
            g.rod("aluminium", P((x0 + x1) / 2, z0 + 0.06, 0.86), P((x0 + x1) / 2, z0 + 0.06, 1.02), 0.016)
            g.rod("aluminium", P((x0 + x1) / 2, z0 + 0.06, 1.01), P((x0 + x1) / 2, z0 + 0.2, 1.0), 0.013)
            mbox("anodized", x0 - 0.02, x1 + 0.02, z0, z0 + 0.02, 1.02, 1.80)
            mbox("glass teal", x0 + 0.02, x1 - 0.02, z0 + 0.02, z0 + 0.03, 1.06, 1.76)
            for c in (z1 - 0.18,):
                mbox("kitchen doors", x0 + 0.03, x1 - 0.03, z1, z1 + 0.012, 0.1, 0.76)
        elif name == "washer":
            mbox("porcelain", x0, x1, z0, z1, 0.03, 0.86)
            mbox("aluminium", x0, x1, z0, z1, 0.86, 0.88)
            g.rod("charcoal", P((x0 + x1) / 2, z1, 0.45), P((x0 + x1) / 2, z1 + 0.025, 0.45), 0.2, sides=24)
            g.rod("glass teal", P((x0 + x1) / 2, z1 + 0.025, 0.45), P((x0 + x1) / 2, z1 + 0.03, 0.45), 0.15, sides=24)
            mbox("anodized", x0 + 0.06, x1 - 0.06, z1, z1 + 0.012, 0.74, 0.82)
        elif name == "tub":
            mbox("porcelain", x0, x1, z0, z1, 0.05, 0.19)
            for a in (x0, x1 - 0.09):
                mbox("porcelain", a, a + 0.09, z0, z1, 0.19, 0.55)
            for c in (z0, z1 - 0.09):
                mbox("porcelain", x0, x1, c, c + 0.09, 0.19, 0.55)
            mbox("glass teal", x0 + 0.09, x1 - 0.09, z0 + 0.09, z1 - 0.09, 0.40, 0.41)
            # Folding lid rolled at one end, and the wall-side shower.
            for j in range(4):
                mbox("aluminium", x1 - 0.42 + j * 0.1, x1 - 0.33 + j * 0.1, z0 + 0.05, z1 - 0.05, 0.55, 0.58)
            g.rod("aluminium", P(-25.08, 782.2, 0.70), P(-24.98, 782.2, 0.70), 0.03)
            g.rod("rail", P(-25.08, 782.45, 1.05), P(-25.08, 782.45, 1.85), 0.016)
            g.rod("aluminium", P(-25.08, 782.45, 1.82), P(-24.94, 782.45, 1.80), 0.04, 0.06)
            g.rod("rail", P(-25.06, 782.2, 0.72), P(-25.06, 782.45, 1.1), 0.01)
            disk("foyer oak", -23.55, 782.05, 0.0, 0.24, 0.14)
            disk("foyer oak", -23.75, 781.6, 0.0, 0.18, 0.12, 0.13)
            mbox("bath tile", -25.12, -25.1, 781.16, 783.84, 0.02, 1.25)
            mbox("bath tile", -25.12, -23.16, 783.82, 783.84, 0.02, 1.25)
        elif name == "wc":
            x = (x0 + x1) / 2
            g.rod("porcelain", P(x, 783.36, 0.05), P(x, 783.36, 0.40), 0.16, 0.22, 24)
            g.rod("linen", P(x, 783.36, 0.40), P(x, 783.36, 0.44), 0.226, sides=24)
            mbox("porcelain", x0 + 0.04, x1 - 0.04, z1 - 0.20, z1, 0.05, 0.78)
            mbox("aluminium", x0 + 0.12, x1 - 0.12, z1 - 0.20, z1 - 0.02, 0.78, 0.80)
            g.rod("aluminium", P(-22.82, 782.6, 0.72), P(-22.74, 782.6, 0.72), 0.018)
            g.rod("linen", P(-22.83, 782.52, 0.68), P(-22.83, 782.68, 0.68), 0.055, sides=14)
            mbox("cream", -22.84, -22.0, 783.5, 783.84, 1.55, 1.58)
    katsuragi_joinery(g, mbox, disk, P, height)
    # System kitchen behind Misato's room on the gallery wall (map z 778.02): the hob at the west wall with the utensil
    # rail, the fridge at the dining-room end. Authored in the old back-wall frame and mirrored into place.
    g.group = "Katsuragi | system kitchen"
    back = 783.84

    def KX(x):
        return KITCHEN_MIRROR - x

    def kbox(mat, x0, x1, z0, z1, lo, hi):
        mbox(mat, KX(x1), KX(x0), z0 - KITCHEN_SHIFT, z1 - KITCHEN_SHIFT, lo, hi)

    def kdisk(mat, x, z, up, height, radius, top=None):
        disk(mat, KX(x), z - KITCHEN_SHIFT, up, height, radius, top)

    def KP(x, z, up):
        return P(KX(x), z - KITCHEN_SHIFT, up)

    kbox("pale mint", -21.82, -21.08, back - 0.72, back - 0.02, 0.03, 1.72)
    kbox("cream", -21.82, -21.08, back - 0.735, back - 0.72, 1.16, 1.18)
    kbox("anodized", -21.2, -21.16, back - 0.76, back - 0.735, 0.9, 1.1)
    kbox("anodized", -21.2, -21.16, back - 0.76, back - 0.735, 1.3, 1.55)
    kbox("cream", -21.06, -18.16, back - 0.6, back, 0.06, 0.82)
    kbox("umber", -21.06, -18.16, back - 0.58, back - 0.5, 0.0, 0.06)
    for j in range(5):
        a = -21.04 + j * 0.576
        kbox("kitchen doors", a, a + 0.56, back - 0.62, back - 0.6, 0.1, 0.78)
        kbox("anodized", a + 0.2, a + 0.36, back - 0.64, back - 0.62, 0.68, 0.705)
    kbox("aluminium", -21.06, -18.16, back - 0.64, back, 0.82, 0.86)
    kbox("anodized", -20.55, -19.85, back - 0.52, back - 0.12, 0.861, 0.871)
    g.rod("aluminium", KP(-20.2, back - 0.08, 0.86), KP(-20.2, back - 0.08, 1.12), 0.018)
    g.rod("aluminium", KP(-20.2, back - 0.08, 1.11), KP(-20.2, back - 0.24, 1.1), 0.015)
    for x in (-19.05, -18.62):
        kdisk("charcoal", x, back - 0.32, 0.86, 0.022, 0.15)
        kdisk("anodized", x, back - 0.32, 0.882, 0.016, 0.085)
    kdisk("porcelain", -20.92, back - 0.3, 0.86, 0.2, 0.14, 0.15)
    kdisk("linen", -20.92, back - 0.3, 1.06, 0.035, 0.155, 0.1)
    for row in range(4):
        for col in range(18):
            x = -21.05 + col * 0.161
            if x + 0.153 > -18.16:
                break
            kbox("bath tile", x, x + 0.153, back - 0.012, back - 0.002, 0.88 + row * 0.16, 1.03 + row * 0.16)
    kbox("kitchen doors", -21.06, -19.32, back - 0.36, back, 1.52, 2.30)
    for j in range(3):
        a = -21.04 + j * 0.575
        kbox("cream", a, a + 0.56, back - 0.38, back - 0.36, 1.55, 2.27)
        kdisk("umber", a + 0.48, back - 0.385, 1.6, 0.0, 0.02)
    kbox("aluminium", -19.3, -18.16, back - 0.52, back, 1.62, 1.76)
    kbox("aluminium", -19.1, -18.36, back - 0.3, back, 1.76, 2.30)
    kbox("cream", -21.06, -19.32, back - 0.3, back, 1.30, 1.33)
    for j in range(4):
        kdisk("porcelain", -20.7 + j * 0.13, back - 0.15, 1.33, 0.09, 0.05, 0.06)
    g.group = "Katsuragi | dining light"
    disk("aluminium", -29.0, 775.5, 3.40, 0.045, 0.33)
    disk("entry light", -29.0, 775.5, 3.34, 0.06, 0.30, 0.327)
    g.rod("rail", P(-29.0, 775.5, 3.445), P(-29.0, 775.5, height), 0.008)


def katsuragi_joinery(g, mbox, disk, P, height):
    """Built-in furniture of the joined flat. Fronts stand clear of each other by at least 2 mm so that no two faces
    looking the same way share a plane."""

    def face_box(mat, origin, along, inward, u0, u1, v0, v1, lo, hi):
        # Box in a furniture frame: u along the front from origin, v from the front face into the piece.
        pts = [(origin[0] + along[0] * u + inward[0] * v, origin[1] + along[1] * u + inward[1] * v) for u in (u0, u1) for v in (v0, v1)]
        mbox(mat, min(q[0] for q in pts), max(q[0] for q in pts), min(q[1] for q in pts), max(q[1] for q in pts), lo, hi)

    def closet(origin, along, inward, width, depth, leaves):
        """Oshiire: a full-height carcass with fusuma below and the small upper (tenbukuro) doors above."""
        face_box("cream", origin, along, inward, 0, width, 0, depth, 0, height)
        for lo, hi, n in ((0.0, 1.84, leaves), (1.9, 2.33, leaves)):
            w = width / n
            for j in range(n):
                a, b = j * w + 0.008, (j + 1) * w - 0.008
                face_box("linen", origin, along, inward, a, b, -0.012, 0, lo + 0.02, hi - 0.02)
                for c0, c1 in ((a, a + 0.025), (b - 0.025, b)):
                    face_box("umber", origin, along, inward, c0, c1, -0.018, -0.012, lo + 0.02, hi - 0.02)
                for z in (lo + 0.02, hi - 0.045):
                    face_box("umber", origin, along, inward, a + 0.025, b - 0.025, -0.018, -0.012, z, z + 0.025)
                pull = b - 0.1 if j % 2 == 0 else a + 0.05
                mid = lo + (hi - lo) * 0.47
                face_box("charcoal", origin, along, inward, pull, pull + 0.05, -0.016, -0.012, mid, mid + 0.08)
        face_box("umber", origin, along, inward, 0, width, -0.02, 0, 1.84, 1.9)

    def bookcase(origin, along, inward, width, depth, top, shelves, seed):
        rng = Random(seed)
        for a, b in ((0, 0.02), (width - 0.02, width)):
            face_box("foyer oak", origin, along, inward, a, b, 0, depth, 0, top)
        face_box("foyer oak", origin, along, inward, 0.02, width - 0.02, depth - 0.02, depth, 0, top)
        levels = [top * j / shelves for j in range(shelves + 1)]
        for j, level in enumerate(levels):
            lo, hi = (0, 0.025) if j == 0 else ((top - 0.025, top) if j == shelves else (level - 0.012, level + 0.012))
            face_box("foyer oak", origin, along, inward, 0.02, width - 0.02, 0, depth - 0.02, lo, hi)
        books = ("indigo", "linen", "sage", "umber", "slate", "pale mint", "pink", "dove", "charcoal")
        for j in range(shelves):
            floor = 0.025 if j == 0 else levels[j] + 0.012
            gap = levels[j + 1] - 0.012 - floor
            u = 0.03
            while u < width - 0.09:
                w = rng.uniform(0.022, 0.05)
                if rng.random() < 0.1:
                    u += 0.06
                    continue
                face_box(rng.choice(books), origin, along, inward, u, u + w, 0.025, depth - 0.035, floor, floor + gap * rng.uniform(0.62, 0.86))
                u += w + 0.003

    # Shinji's western room, along the living-room wall from the corridor end: oshiire, cabinet, bookcase.
    g.group = "Katsuragi | shinji closet"
    closet((-21.245, 774.8), (0, -1), (-1, 0), 1.8, 0.595, 2)
    g.group = "Katsuragi | shinji cabinet"
    mbox("foyer oak", -21.835, -21.39, 772.55, 772.98, 0.0, 0.88)
    mbox("table lacquer", -21.835, -21.37, 772.54, 772.99, 0.88, 0.91)
    for z0, z1 in ((772.57, 772.755), (772.775, 772.96)):
        mbox("umber", -21.39, -21.378, z0, z1, 0.05, 0.84)
        mbox("brass", -21.378, -21.37, (z0 + z1) / 2 - 0.01, (z0 + z1) / 2 + 0.01, 0.62, 0.7)
    mbox("charcoal", -21.68, -21.48, 772.63, 772.79, 0.91, 0.955)
    mbox("anodized", -21.65, -21.51, 772.64, 772.66, 0.955, 0.96)
    g.group = "Katsuragi | shinji bookcase"
    bookcase((-21.485, 772.53), (0, -1), (-1, 0), 0.41, 0.355, 1.6, 4, 1101)

    # Misato's room: oshiire and tokonoma along the kitchen wall, with the alcove at the party-wall corner.
    g.group = "Katsuragi | misato closet"
    closet((-32.5, 775.1), (1, 0), (0, 1), 2.33, 0.895, 2)
    g.group = "Katsuragi | alcove"
    mbox("umber", -32.6, -32.5, 775.08, 775.995, 0.0, 2.35)
    mbox("table lacquer", -33.915, -32.6, 775.1, 775.14, 0.0, 0.125)
    mbox("foyer oak", -33.915, -32.6, 775.14, 775.995, 0.0, 0.12)
    mbox("foyer oak", -33.915, -32.6, 775.1, 775.16, 1.95, 2.1)
    mbox("cream", -33.915, -32.5, 775.1, 775.995, 2.1, height)
    # Plain hanging scroll with an ink-wash landscape, and a vase with a branch on the alcove floor.
    sc = -33.2575
    mbox("linen", sc - 0.265, sc + 0.265, 775.985, 775.995, 0.72, 1.96)
    mbox("sage", sc - 0.205, sc + 0.205, 775.982, 775.985, 0.98, 1.72)
    mbox("slate", sc - 0.205, sc + 0.205, 775.979, 775.982, 1.42, 1.6)
    for up in (0.72, 1.96):
        g.rod("umber", P(sc - 0.295, 775.982, up), P(sc + 0.295, 775.982, up), 0.011, sides=10)
    g.rod("rail", P(sc, 775.988, 1.97), P(sc, 775.988, 2.08), 0.003, sides=6)
    disk("porcelain", -33.62, 775.62, 0.12, 0.2, 0.055, 0.035)
    g.rod("bark", P(-33.62, 775.62, 0.32), P(-33.44, 775.56, 0.74), 0.008, sides=6)
    for t, (dx, dz) in enumerate(((0.05, 0.02), (-0.04, 0.03), (0.06, -0.03))):
        x, z, up = -33.54 + dx, 775.59 + dz, 0.5 + t * 0.09
        mbox("leaf middle", x - 0.035, x + 0.035, z - 0.012, z + 0.012, up, up + 0.05)
    # A few empty cans by her futon.
    g.group = "Katsuragi | misato cans"
    for x, z in ((-32.25, 772.3), (-32.16, 772.42), (-32.3, 772.5)):
        disk("aluminium", x, z, 0.0, 0.122, 0.033)

    # Genkan: the getabako on the north wall, a key tray on top; the pipe space in the hall corner beside the step,
    # its door facing the hall.
    g.group = "Katsuragi | getabako"
    mbox("foyer oak", -26.98, -26.0, 776.17, 776.56, 0.026, 0.95)
    mbox("table lacquer", -26.99, -25.995, 776.165, 776.575, 0.95, 0.98)
    for x0, x1 in ((-26.96, -26.5), (-26.48, -26.02)):
        mbox("kitchen doors", x0, x1, 776.56, 776.572, 0.07, 0.92)
        mbox("brass", (x0 + x1) / 2 - 0.015, (x0 + x1) / 2 + 0.015, 776.572, 776.58, 0.7, 0.78)
    mbox("charcoal", -26.6, -26.36, 776.3, 776.46, 0.98, 0.995)
    g.group = "Katsuragi | pipe space"
    mbox("gallery wall", -25.88, -25.3, 777.42, 778.015, 0.0, height)
    mbox("anodized", -25.82, -25.36, 777.408, 777.42, 0.08, 2.0)
    mbox("aluminium", -25.42, -25.38, 777.398, 777.408, 1.0, 1.12)

    # Asuka's room (the former storage room): desk and bookcase on the hall wall, a dresser with a mirror and a
    # stereo on the end wall, a wardrobe, and the luggage that did not fit piled at the back.
    g.group = "Katsuragi | asuka desk"
    for a in (-21.8, -21.17):
        for c in (776.42, 777.4):
            mbox("charcoal", a, a + 0.04, c, c + 0.04, 0.0, 0.72)
    mbox("cream", -21.835, -21.1, 776.4, 777.48, 0.72, 0.755)
    mbox("pink", -21.8, -21.45, 776.46, 776.86, 0.42, 0.70)
    mbox("book plum", -21.7, -21.36, 777.05, 777.3, 0.755, 0.79)
    mbox("linen", -21.66, -21.4, 777.08, 777.27, 0.79, 0.80)
    disk("anodized", -21.7, 776.55, 0.755, 0.02, 0.06)
    g.rod("anodized", P(-21.7, 776.55, 0.775), P(-21.55, 776.62, 1.12), 0.012)
    disk("pink", -21.55, 776.62, 1.06, 0.1, 0.075, 0.045)
    g.group = "Katsuragi | asuka chair"
    disk("charcoal", -20.8, 776.95, 0.0, 0.06, 0.24)
    g.rod("aluminium", P(-20.8, 776.95, 0.06), P(-20.8, 776.95, 0.44), 0.025)
    mbox("pink", -21.0, -20.6, 776.75, 777.15, 0.44, 0.50)
    mbox("pink", -20.66, -20.6, 776.78, 777.12, 0.50, 0.88)
    g.group = "Katsuragi | asuka bookcase"
    bookcase((-21.525, 778.1), (0, 1), (-1, 0), 1.2, 0.31, 1.8, 5, 1301)
    g.group = "Katsuragi | asuka wardrobe"
    mbox("cream", -21.835, -21.24, 779.9, 781.1, 0.0, 2.05)
    for z0, z1 in ((779.92, 780.49), (780.51, 781.08)):
        mbox("kitchen doors", -21.24, -21.228, z0, z1, 0.06, 1.98)
        mbox("brass", -21.228, -21.22, (z0 + z1) / 2 + (0.2 if z0 < 780.5 else -0.2) - 0.01,
             (z0 + z1) / 2 + (0.2 if z0 < 780.5 else -0.2) + 0.01, 0.9, 1.1)
    mbox("umber", -21.835, -21.22, 779.9, 781.1, 2.05, 2.08)
    g.group = "Katsuragi | asuka dresser"
    mbox("cream", -18.62, -18.205, 777.0, 778.1, 0.0, 0.78)
    mbox("table lacquer", -18.635, -18.205, 776.99, 778.11, 0.78, 0.81)
    for lo, hi in ((0.06, 0.36), (0.40, 0.74)):
        mbox("kitchen doors", -18.632, -18.62, 777.03, 778.07, lo, hi)
        mbox("brass", -18.64, -18.632, 777.5, 777.6, (lo + hi) / 2 - 0.01, (lo + hi) / 2 + 0.01)
    mbox("umber", -18.3, -18.22, 777.15, 777.95, 0.81, 1.75)
    mbox("glass teal", -18.312, -18.3, 777.2, 777.9, 0.86, 1.70)
    for j, mat in enumerate(("pink", "linen", "book plum")):
        disk(mat, -18.48, 777.25 + j * 0.1, 0.81, 0.07 + j * 0.02, 0.022)
    g.group = "Katsuragi | asuka stereo"
    mbox("charcoal", -18.6, -18.21, 778.4, 778.95, 0.0, 0.62)
    mbox("anodized", -18.612, -18.6, 778.46, 778.89, 0.38, 0.58)
    for z in (778.5, 778.78):
        disk("slate", -18.62, z + 0.06, 0.12, 0.0, 0.07)
    mbox("charcoal", -18.5, -18.25, 778.48, 778.62, 0.62, 0.95)
    mbox("charcoal", -18.5, -18.25, 778.73, 778.87, 0.62, 0.95)
    g.group = "Katsuragi | asuka luggage"
    for j, (x, z, w, d, hh, mat) in enumerate((
        (-21.8, 783.2, 0.6, 0.6, 0.48, "carton"),
        (-21.78, 783.22, 0.55, 0.55, 0.42, "carton"),
        (-21.15, 783.25, 0.5, 0.55, 0.45, "carton"),
        (-20.55, 783.4, 0.75, 0.42, 0.62, "pink"),
        (-19.7, 783.38, 0.62, 0.44, 0.58, "book plum"),
        (-18.9, 783.2, 0.65, 0.6, 0.5, "carton"),
        (-18.88, 783.22, 0.6, 0.55, 0.45, "carton"),
    )):
        lo = {1: 0.48, 6: 0.5}.get(j, 0.0)
        if j in (1, 6):
            x, z = x + 0.02, z + 0.02
        mbox(mat, x, x + w, z, z + d, lo, lo + hh)
        if mat == "carton":
            mbox("packing tape", x + w * 0.43, x + w * 0.57, z - 0.002, z + d + 0.002, lo + 0.004, lo + hh + 0.002)
        else:
            mbox("charcoal", x + w * 0.4, x + w * 0.6, z - 0.02, z, lo + hh - 0.08, lo + hh - 0.04)
    # A clothes rail with her dresses beside the luggage.
    g.rod("aluminium", P(-21.6, 781.6, 0.0), P(-21.6, 781.6, 1.62), 0.014, sides=8)
    g.rod("aluminium", P(-21.6, 782.85, 0.0), P(-21.6, 782.85, 1.62), 0.014, sides=8)
    g.rod("aluminium", P(-21.6, 781.6, 1.6), P(-21.6, 782.85, 1.6), 0.014, sides=8)
    for i, mat in enumerate(("pink", "linen", "book plum", "pale mint", "indigo")):
        z = 781.75 + i * 0.23
        mbox(mat, -21.74, -21.46, z, z + 0.08, 0.7 + (i % 2) * 0.25, 1.56)

    # Ceiling lights: round shades in the living room, Shinji's room, Asuka's room, the corridor, the kitchen and the
    # hall; a paper pendant in Misato's room.
    g.group = "Katsuragi | ceiling lights"
    for x, z in ((-27.4, 773.9), (-24.0, 774.0), (-20.1, 773.3), (-20.1, 779.0), (-20.1, 782.3), (-32.3, 777.1),
                 (-23.8, 777.1), (-20.6, 775.5)):
        disk("aluminium", x, z, height - 0.05, 0.045, 0.24)
        disk("entry light", x, z, height - 0.11, 0.06, 0.22, 0.235)
    g.rod("rail", P(-32.0, 773.6, 2.6), P(-32.0, 773.6, height), 0.006, sides=6)
    mbox("linen", -32.24, -31.76, 773.36, 773.84, 2.36, 2.6)
    mbox("entry light", -32.2, -31.8, 773.4, 773.8, 2.352, 2.36)
    g.group = "Katsuragi | living beam"
    mbox("cream", -25.95, -22.0, 776.0, 776.16, 2.3, height)


def entrance_lettering(g):
    from mathutils import Matrix
    from pathlib import Path

    font_path = Path("C:/Windows/Fonts/msgothic.ttc")
    font = bpy.data.fonts.load(str(font_path)) if font_path.is_file() else None

    def sign(label, body, position, normal, size, material):
        n = Vector(normal)
        up = Vector((0, 0, 1))
        right = up.cross(n)
        curve = bpy.data.curves.new(label, "FONT")
        curve.body = body
        curve.align_x = "CENTER"
        curve.align_y = "CENTER"
        curve.size = size
        curve.extrude = 0.0015
        if font:
            curve.font = font
        curve.materials.append(g.materials[material])
        obj = bpy.data.objects.new(label, curve)
        bpy.context.scene.collection.objects.link(obj)
        obj.location = position
        obj.rotation_euler = Matrix((right, up, n)).transposed().to_euler()
        # Mesh lettering travels with the scene, including to machines without Japanese fonts.
        deps = bpy.context.evaluated_depsgraph_get()
        mesh = bpy.data.meshes.new_from_object(obj.evaluated_get(deps), depsgraph=deps)
        placed = bpy.data.objects.new(label + " plaque", mesh)
        bpy.context.scene.collection.objects.link(placed)
        placed.matrix_world = obj.matrix_world.copy()
        bpy.data.objects.remove(obj, do_unlink=True)
        bpy.data.curves.remove(curve)

    sign("Mansion name", "コンフォート17", (LOBBY_X, 3.494, 3.19), (0, 1, 0), 0.265, "cream")
    sign("Street number", "COMFORT 17", (LOBBY_X - 2.3, -1.257, 1.48), (0, 1, 0), 0.11, "brass")
    sign(
        "Apartment 11-A-2",
        "11-A-2  葛城",
        (ENTRY_CENTERS[-1], DOOR_N - 0.105, floor_z(MISATO_FLOOR) + 2.604),
        (0, -1, 0),
        0.048,
        "umber",
    )
    if font:
        bpy.data.fonts.remove(font)
