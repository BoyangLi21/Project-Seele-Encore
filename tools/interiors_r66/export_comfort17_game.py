"""Bake the approved Blender architecture into static Minecraft section meshes and matching collision cells.
Run with Blender in background, passing the checkout path after --. No external textures are used.
"""

import collections
import gzip
import itertools
import json
import math
from pathlib import Path
import struct
import sys
import zlib
import bpy
from mathutils import Vector
from mathutils.geometry import tessellate_polygon

ROOT = Path(sys.argv[sys.argv.index("--") + 1]).resolve()
sys.path.insert(0, str(ROOT / "tools/interiors_r66"))
import comfort17_mesh as architecture
from comfort17_game_layout import xyz, doors, fixtures, home_beds, ordinary_fixtures
from comfort17_layout import ROOF, mirror

ASSETS = ROOT / "src/main/resources/assets/projectseele"
MODELS = ASSETS / "models/block/comfort17"
DATA = ROOT / "src/main/resources/data/projectseele/geometry"
from comfort17_landing import SHAFT
import comfort17_coplanar

SIZE = 8
EPS = 1e-6
DOORS = {p for p, _, _ in doors()}
OPEN = {(x, y + dy, z) for x, y, z in DOORS for dy in (0, 1)}
# Axis of each doorway's leaf normal. A wall face lying on the cell boundary across that axis is coplanar with the
# closed leaf and stays visible once the door opens, so it is removed with the rest of the doorway.
LEAF_AXIS = {(x, y + dy, z): 0 if side in ("east", "west") else 2 for (x, y, z), side, _ in doors() for dy in (0, 1)}
SWAPPED = {"futon", "bed", "dining_table", "vanity", "tv", "low_table", "penpen", "shoes"}
# Door cells and the lift shaft lose their faces in trim_doors, so solids there no longer hide anything.
CLEARED = OPEN | set(
    itertools.product(*(range(math.floor(SHAFT[0][i]), math.ceil(SHAFT[1][i])) for i in range(3)))
)
RESERVED = OPEN | {p for p, _, _ in fixtures()}
for (x, y, z), kind, direction in ordinary_fixtures():
    RESERVED.add((x, y, z))
    if kind == "bed":
        RESERVED.add((x, y, z + (1 if direction == "north" else -1)))
for (x, y, z), _, direction in home_beds():
    RESERVED.add((x, y, z))
    RESERVED.add((x - (direction == "east"), y, z + (direction == "north")))


def bounds(verts):
    d = list(zip(*verts))
    return tuple(min(v) for v in d) + tuple(max(v) for v in d)


def grid(lo, hi, step):
    return range(math.floor(lo / step), max(math.floor(lo / step), math.ceil(hi / step) - 1) + 1)


def clip(poly, axis, edge, sign):
    """Convex polygon clipped against one plane."""
    result = []
    prev = poly[-1]
    a = (prev[axis] - edge) * sign
    for cur in poly:
        b = (cur[axis] - edge) * sign
        if (a < 0) != (b < 0):
            result.append(tuple(prev[i] + a / (a - b) * (cur[i] - prev[i]) for i in range(3)))
        if b >= 0:
            result.append(cur)
        prev, a = cur, b
    return result


def cut(poly, point, upper=None):
    upper = upper or tuple(v + 1 for v in point)
    # Return polygons outside the doorway cell. Coplanar jamb edges are allowed.
    keep = []
    for axis in range(3):
        for edge, sign in ((point[axis], 1), (upper[axis], -1)):
            if not poly:
                return keep
            ds = [(pt[axis] - edge) * sign for pt in poly]
            if max(ds) <= EPS:
                return keep + [poly]
            if min(ds) < -EPS:
                keep.append(clip(poly, axis, edge, -sign))
            poly = clip(poly, axis, edge, sign)
    return keep


def tile_of(p):
    return tuple(math.floor(q / SIZE) for q in p)


class GameGeometry(architecture.Geometry):
    def __init__(self):
        super().__init__()
        self.blocks = collections.defaultdict(set)
        # Closed convex pieces in map coordinates: they hide buried faces and close gaps when overlaps are resolved.
        self.solids = []
        # Drawing order of every face, per group: between wide coplanar faces the later one is the finish on top.
        self.sequence = collections.defaultdict(list)
        self.drawn = 0

    def point(self, p):
        x, y, z = p
        return xyz(x, mirror(y) if self.south else y, z)

    def swapped(self):
        return self.group.startswith("Katsuragi | ") and self.group.split(" | ", 1)[1] in SWAPPED

    def solid(self, lo, hi):
        # Floors finish at the player's nominal block Y. Contact is identical on both halves of a door.
        hi = list(hi)
        if abs(round(hi[1]) - hi[1]) < 0.075 and hi[1] - lo[1] > 0.07:
            hi[1] = round(hi[1])
        for cell in itertools.product(*(grid(lo[j], hi[j], 1) for j in range(3))):
            if cell in RESERVED or all(SHAFT[0][i] <= cell[i] < SHAFT[1][i] for i in range(3)):
                continue
            lower = tuple(max(0, min(32, round((lo[j] - cell[j]) * 32))) for j in range(3))
            upper = tuple(max(0, min(32, round((hi[j] - cell[j]) * 32))) for j in range(3))
            if all(a < b for a, b in zip(lower, upper)):
                self.blocks[cell].add(lower + upper)

    def piece(self, verts, faces, mat, smooth=False):
        self.draw(verts, faces, mat, smooth)
        group = ("South " + self.group) if self.south else self.group
        if group in self.parts:
            numbers = self.sequence[group]
            new = len(self.parts[group][1]) - len(numbers)
            numbers.extend(range(self.drawn, self.drawn + new))
            self.drawn += new

    def draw(self, verts, faces, mat, smooth):
        if self.swapped():
            return
        if mat == "clear glass":
            p = bounds([self.point(v) for v in verts])
            lo = list(p[:3])
            hi = list(p[3:])
            lo[2] -= 0.035
            hi[2] += 0.035
            self.solid(lo, hi)
            # A very light reflection along the glazing; the clear field shows the actual room.
            x0, x1 = min(v[0] for v in verts), max(v[0] for v in verts)
            z0, z1 = min(v[2] for v in verts), max(v[2] for v in verts)
            y = verts[0][1]
            width = x1 - x0
            if width > 0.15 and z1 - z0 > 0.35:
                span = min(0.20, width * 0.17)
                super().piece(
                    [
                        (x0 + 0.04, y, z1 - 0.045),
                        (x0 + 0.04 + span, y, z1 - 0.045),
                        (x0 + 0.04, y, z1 - 0.045 - span * 0.63),
                    ],
                    [(0, 1, 2), (2, 1, 0)],
                    "glass teal",
                )
            return
        super().piece(verts, faces, mat, smooth)
        solid = comfort17_coplanar.convex_solid([self.point(v) for v in verts], faces)
        if solid:
            self.solids.append(solid)

    def box(self, mat, x, y, z, X, Y, Z):
        if self.swapped():
            return
        super().box(mat, x, y, z, X, Y, Z)
        group = self.group
        structural = group.startswith(
            (
                "Floor plates",
                "Flats",
                "Gallery",
                "Balconies",
                "Dividers",
                "Sill",
                "Ends",
                "Roof",
                "Stair",
                "Lift",
                "Lobby",
                "Courtyard",
                "Coping",
                "Katsuragi",
            )
        )
        if structural and mat not in {
            "brass",
            "marker",
            "fluorescent",
            "stone joint",
            "packing tape",
            "nameplate",
            "paving joint",
        }:
            p = bounds([self.point((x, y, z)), self.point((X, Y, Z))])
            self.solid(p[:3], p[3:])

    def profile(self, mat, x, X, yz):
        super().profile(mat, x, X, yz)
        zs = [p[1] for p in yz]
        for n in range(math.floor(min(zs) * 4), math.ceil(max(zs) * 4)):
            low = max(n / 4, min(zs))
            high = min((n + 1) / 4, max(zs))
            mid = (low + high) / 2
            hits = []
            for (a, b), (c, d) in zip(yz, yz[1:] + yz[:1]):
                if min(b, d) <= mid < max(b, d):
                    hits.append(a + (mid - b) * (c - a) / (d - b))
            if len(hits) >= 2:
                p = bounds([self.point((x, min(hits), low)), self.point((X, max(hits), high))])
                self.solid(p[:3], p[3:])


def trim_doors(g, ranked=False):
    # Replace authored closed leaves with operable blocks on the grid. Expand frames up to that grid
    # only where two adjoining small rooms would otherwise share an opening wider than a single door.
    bytile = collections.defaultdict(list)
    for p in OPEN:
        for offset in itertools.product((-0.002, 1.002), repeat=3):
            tile = tile_of(tuple(p[j] + offset[j] for j in range(3)))
            if p not in bytile[tile]:
                bytile[tile].append(p)
    tiles = collections.defaultdict(list)
    for group, (vs, fs, ms, _) in g.parts.items():
        pts = [xyz(*p) for p in vs]
        sequence = g.sequence.get(group, ())
        for number, (face, mat) in enumerate(zip(fs, ms)):
            poly = [pts[n] for n in face]
            order = (comfort17_coplanar.width(poly), sequence[number] if number < len(sequence) else g.drawn + number)
            polys = (
                [poly]
                if len(poly) <= 4
                else [[poly[n] for n in t] for t in tessellate_polygon([[Vector(p) for p in poly]])]
            )
            for poly in polys:
                p = bounds(poly)
                for tile in itertools.product(*(grid(p[j], p[j + 3], SIZE) for j in range(3))):
                    fragment = poly
                    for axis in range(3):
                        if p[axis] < tile[axis] * SIZE and fragment:
                            fragment = clip(fragment, axis, tile[axis] * SIZE, 1)
                        if p[axis + 3] > (tile[axis] + 1) * SIZE and fragment:
                            fragment = clip(fragment, axis, (tile[axis] + 1) * SIZE, -1)
                    fragments = [fragment] if len(fragment) >= 3 else []
                    if all(p[a] < SHAFT[1][a] - EPS and p[a + 3] > SHAFT[0][a] + EPS for a in range(3)):
                        fragments = [v for f in fragments for v in cut(f, *SHAFT) if len(v) >= 3]
                    for door in bytile[tile]:
                        if all(p[a] < door[a] + 1 - EPS and p[a + 3] > door[a] + EPS for a in range(3)):
                            fragments = [v for f in fragments for v in cut(f, door) if len(v) >= 3]
                            continue
                        n = LEAF_AXIS[door]
                        if (
                            p[n + 3] - p[n] < EPS
                            and min(abs(p[n] - door[n]), abs(p[n] - door[n] - 1)) < EPS
                            and all(p[a] < door[a] + 1 - EPS and p[a + 3] > door[a] + EPS for a in range(3) if a != n)
                        ):
                            lo = tuple(door[a] - (1e-3 if a == n else 0) for a in range(3))
                            hi = tuple(door[a] + 1 + (1e-3 if a == n else 0) for a in range(3))
                            fragments = [v for f in fragments for v in cut(f, lo, hi) if len(v) >= 3]
                    for f in fragments:
                        clean = []
                        for q in f:
                            if not clean or max(abs(a - b) for a, b in zip(clean[-1], q)) > EPS:
                                clean.append(q)
                        if len(clean) > 2:
                            tiles[tile].append((mat, clean, order) if ranked else (mat, clean))
    return {k: v for k, v in tiles.items() if v}


def resolve_overlaps(tiles, g):
    """Remove z-fighting: where two same-facing faces lie on one plane or within 5 cm of it, drop the covered part
    of the one behind; see comfort17_coplanar."""
    items = [(poly, (tile, mat), order) for tile, faces in tiles.items() for mat, poly, order in faces]
    out, stats = comfort17_coplanar.resolve(items, g.solids, CLEARED, [(p, side) for p, side, _ in doors()])
    print("COMFORT17 OVERLAPS", dict(stats), flush=True)
    result = collections.defaultdict(list)
    for poly, (tile, mat) in out:
        result[tile].append((mat, poly))
    return dict(result)


def chunk(tag, payload):
    return (
        struct.pack(">I", len(payload))
        + tag
        + payload
        + struct.pack(">I", zlib.crc32(tag + payload) & 0xFFFFFFFF)
    )


def palette(materials, names):
    # Every swatch is 16 texels wide so neighbouring pigments stay separate across mip levels.
    size = 256
    rows = []
    for y in range(size):
        row = bytearray([0])
        for x in range(size):
            i = (y // 16) * 16 + x // 16
            linear = materials[names[i]].diffuse_color if i < len(names) else (1, 1, 1)
            for value in list(linear)[:3]:
                srgb = 12.92 * value if value <= 0.0031308 else 1.055 * value ** (1 / 2.4) - 0.055
                row.append(min(255, max(0, round(255 * srgb))))
        rows.append(row)
    (ASSETS / "textures/block/comfort17_palette.png").write_bytes(
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(b"".join(rows), 9))
        + chunk(b"IEND", b"")
    )


def export_mesh(mesh, anchor, names, number):
    key = f"tile_{number:03}"
    pts = {}
    lines = []
    used = {}
    for mat, face in mesh:
        indices = []
        for v in face:
            point = tuple(round(v[i] - anchor[i], 4) for i in range(3))
            if point not in pts:
                pts[point] = len(pts) + 1
            idx = pts[point]
            if not indices or idx != indices[-1]:
                indices.append(idx)
        if indices[0] == indices[-1]:
            indices.pop()
        if len(set(indices)) < 3:
            continue
        col = names.index(mat)
        if col not in used:
            used[col] = len(used) * 4 + 1
        uv = used[col]
        fragments = (
            [indices]
            if len(indices) <= 4
            else [[indices[0], indices[j], indices[j + 1]] for j in range(1, len(indices) - 1)]
        )
        for f in fragments:
            lines.append("f " + " ".join(f"{q}/{uv + k}" for k, q in enumerate(f)) + "\n")
    with (MODELS / (key + ".obj")).open("w", encoding="ascii", newline="\n") as out:
        out.write("mtllib palette.mtl\nusemtl surface\n")
        for pt in pts:
            out.write("v %g %g %g\n" % pt)
        for col in used:
            for u, v in ((0.3, 0.3), (0.7, 0.3), (0.7, 0.7), (0.3, 0.7)):
                out.write("vt %.5f %.5f\n" % (((col % 16 + u) / 16), (col // 16 + v) / 16))
        out.writelines(lines)
    model = {
        "loader": "forge:obj",
        "model": "projectseele:models/block/comfort17/" + key + ".obj",
        "ambientocclusion": False,
        "automatic_culling": False,
        "shade_quads": True,
        "flip_v": False,
        "textures": {"particle": "projectseele:block/comfort17_palette"},
    }
    (MODELS / (key + ".json")).write_text(json.dumps(model, separators=(",", ":")) + "\n", "ascii")
    return "projectseele:block/comfort17/" + key


def collision_file(cells):
    shapes = {(): 0}
    entries = []
    for pt, boxes in sorted(cells.items()):
        # Eliminate boxes enclosed by a larger wall, floor or landing in the same cell.
        clean = tuple(
            sorted(
                a
                for a in boxes
                if not any(
                    a != b and all(b[k] <= a[k] and b[k + 3] >= a[k + 3] for k in range(3))
                    for b in boxes
                )
            )
        )
        if clean not in shapes:
            shapes[clean] = len(shapes)
        if clean:
            entries.append((pt, shapes[clean]))
    points = [p for p, _ in entries]
    p = bounds(points)
    lo = p[:3]
    size = [p[k + 3] - lo[k] + 1 for k in range(3)]
    buf = bytearray(struct.pack(">I3i3BH", 0x43313701, *lo, *size, len(shapes)))
    for shape in shapes:
        buf.extend(struct.pack(">H", len(shape)))
        for box in shape:
            buf.extend(bytes(box))
    buf.extend(struct.pack(">I", len(entries)))
    for pt, idx in entries:
        buf.extend(struct.pack(">3BH", *(pt[k] - lo[k] for k in range(3)), idx))
    (DATA / "comfort17.bin.gz").write_bytes(gzip.compress(buf, mtime=0))
    return points


def run():
    MODELS.mkdir(parents=True, exist_ok=True)
    DATA.mkdir(parents=True, exist_ok=True)
    g = GameGeometry()
    architecture.finishes(g)
    architecture.light_finishes(g)
    for rear in (False, True):
        g.south = rear
        for fn in (
            architecture.facade,
            architecture.outdoor_fittings,
            architecture.walls_and_doors,
            architecture.courtyard,
            architecture.sidewalls,
        ):
            fn(g)
    g.south = False
    architecture.ground_lobby(g)
    architecture.public_core(g)
    # The installed five-block car projects beyond the small lift in the reviewed scene.
    # Close its rear face outside the swept volume, including the upper residential landings.
    g.group = "Lift | rear enclosure"
    g.box("gallery wall", 17.0, -22.125, 0.04, 23.0, -22.0, ROOF)
    architecture.misato_interior(g)
    from comfort17_still_life import furnish

    furnish(g)
    architecture.entrance_lettering(g)
    g.group = "Entrance and apartment signs"
    for obj in bpy.context.scene.objects:
        if obj.type == "MESH" and obj.name.endswith("plaque"):
            mesh = obj.data
            mesh.calc_loop_triangles()
            pts = [tuple(obj.matrix_world @ v.co) for v in mesh.vertices]
            for tri in mesh.loop_triangles:
                g.piece(
                    [pts[n] for n in tri.vertices], [(0, 1, 2)], mesh.materials[tri.material_index].name
                )
    names = sorted(g.materials)
    palette(g.materials, names)
    (MODELS / "palette.mtl").write_text(
        "newmtl surface\nKa 0 0 0\nKd 1 1 1\nmap_Kd projectseele:block/comfort17_palette\n", "ascii"
    )
    tiles = resolve_overlaps(trim_doors(g, ranked=True), g)
    assert len(tiles) <= 511, len(tiles)
    models = {}
    anchors = {}
    for number, (tile, mesh) in enumerate(sorted(tiles.items()), 1):
        center = tuple(t * SIZE + SIZE // 2 for t in tile)
        options = itertools.product(*(range(t * SIZE, (t + 1) * SIZE) for t in tile))
        anchor = min(
            (
                p
                for p in options
                if p not in RESERVED
                and not all(SHAFT[0][i] - 1 <= p[i] <= SHAFT[1][i] for i in range(3))
            ),
            key=lambda p: (p not in g.blocks, sum((p[a] - center[a]) ** 2 for a in range(3))),
        )
        anchors[anchor] = number
        models[number] = export_mesh(mesh, anchor, names, number)
    blank = "projectseele:block/comfort17/empty"
    (MODELS / "empty.json").write_text(
        '{"textures":{"particle":"projectseele:block/comfort17_palette"},"elements":[]}\n', "ascii"
    )
    states = {"variants": {f"tile={n}": {"model": models.get(n, blank)} for n in range(512)}}
    (ASSETS / "blockstates/comfort17_structure.json").write_text(
        json.dumps(states, indent=1) + "\n", "ascii"
    )
    blocks = set(collision_file(g.blocks)) | set(anchors)
    placement = [[*p, anchors.get(p, 0)] for p in sorted(blocks)]
    (ROOT / "tools/interiors_r66/comfort17_placement.json.gz").write_bytes(
        gzip.compress(json.dumps(placement, separators=(",", ":")).encode(), mtime=0)
    )
    print("COMFORT17 EXPORT", len(tiles), "render tiles", len(blocks), "structural cells", flush=True)


if __name__ == "__main__":
    run()
