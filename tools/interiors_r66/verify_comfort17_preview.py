"""Check the actual saved meshes and door poses, in Blender.

blender -b Comfort17.blend --python-exit-code 1 --python verify_comfort17_preview.py
"""

from pathlib import Path
import sys

import bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

sys.path.insert(0, str(Path(__file__).resolve().parent))
from comfort17_layout import (
    BATH_OPENING,
    BATH_SLIDE,
    BATH_WALL,
    COURT_N,
    COURT_X,
    DOOR_N,
    DOOR_X,
    EAST,
    ENTRY_CENTERS,
    FIRST_RESIDENTIAL,
    MID,
    MISATO_FLOOR,
    TOP_FLOOR,
    floor_z,
    front,
    glazing_line,
    mirror,
)


def main():
    scene = bpy.context.scene
    scene.frame_set(1)
    graph = bpy.context.evaluated_depsgraph_get()

    def cast(position, direction, distance):
        hit, point, _, _, obj, _ = scene.ray_cast(
            graph, Vector(position), Vector(direction).normalized(), distance=distance
        )
        return (obj.name, point) if hit else (None, None)

    def clear(a, b):
        delta = Vector(b) - Vector(a)
        name, point = cast(a, delta, delta.length)
        assert name is None, ("blocked path", a, b, name, point)

    def support(x, y, z):
        name, point = cast((x, y, z + 0.58), (0, 0, -1), 0.76)
        assert name and abs(point.z - z) < 0.13, ("floor", x, y, z, name, point)

    def path(a, b, h):
        """Check the floor and a 0.64 m wide, 1.84 m tall walking envelope on a level segment."""
        direction = (Vector(b) - Vector(a)).normalized()
        side = Vector((-direction.y, direction.x))
        for offset in (-0.32, 0, 0.32):
            start, end = Vector(a) + offset * side, Vector(b) + offset * side
            steps = max(1, round((end - start).length / 0.6))
            for i in range(steps + 1):
                p = start.lerp(end, i / steps)
                support(p.x, p.y, h)
            for dz in (0.22, 0.90, 1.55, 1.84):
                clear((start.x, start.y, h + dz), (end.x, end.y, h + dz))

    # Walking axes come from the limits of the public circulation area.
    east = (COURT_X + DOOR_X) / 2
    north = (COURT_N + DOOR_N) / 2
    assert abs(2 * COURT_X - 28.8) < 1e-5 and abs(COURT_N - mirror(COURT_N) - 8.4) < 1e-5
    flats = 0
    for floor in range(FIRST_RESIDENTIAL, TOP_FLOOR + 1):
        h = floor_z(floor)
        for south in (False, True):
            face = mirror if south else (lambda v: v)
            forward = (0, -1 if south else 1, 0)
            prefix = "South " if south else ""
            for kind in ("Entry", "Balconies"):
                stem = f"{prefix}{kind} | {floor:02d} flat "
                actual = {obj.name for obj in scene.objects if obj.name.startswith(stem)}
                assert actual == {stem + str(i) for i in range(1, 6)}, (kind, floor, actual)
            for i, x in enumerate(ENTRY_CENTERS, 1):
                end = i in (1, 5)
                origin_y = MID if end else face(north)
                name, point = cast((x, origin_y, h + 1.52), forward, abs(DOOR_N - MID) + 0.2)
                expected = f"{prefix}Entry | {floor:02d} flat {i}"
                if floor == MISATO_FLOOR and i == 5 and not south:
                    expected = "Katsuragi | hinged entry leaf"
                assert name == expected and abs(point.y - face(DOOR_N)) < 0.07, (expected, name, point)
                flats += 1
            # Sample both sides of the former projecting return and the wall beyond the jamb.
            # Their actual exposed faces must be in the same plane at every residential corner.
            for sign in (-1, 1):
                for x in (13.65, 14.36, 14.53, 14.60, 14.69, 14.82, 16.38, 16.60):
                    name, p = cast((sign * x, face(north), h + 1.74), forward, 2.5)
                    assert (
                        name == f"{prefix}Gallery | {floor:02d} door walls"
                        and abs(p.y - face(DOOR_N - 0.08)) < 0.006
                    ), ("projecting or missing corner", floor, sign, x, name, p)
                clear(
                    (sign * 13.4, face(DOOR_N - 0.25), h + 1.62),
                    (sign * (DOOR_X - 0.2), face(DOOR_N - 0.25), h + 1.62),
                )
            path((-east, face(north)), (east, face(north)), h)
            for dz in (0.66, 1.61):
                clear(
                    (-0.47, face(front(floor) - 0.85), h + dz), (0.47, face(front(floor) - 0.85), h + dz)
                )
        for x in (-east, east):
            path((x, mirror(north)), (x, north), h)
        path((east, MID), (17.72, MID), h)

    assert flats == 110
    for x in (-14.02, -13.2, -11, 0, 11, 13.2, 14.02):
        for y in (-21.5, -18, -14.5):
            name, p = cast((x, y, 65), (0, 0, -1), 70)
            assert name == "Lobby | ground level and courtyard paving" and abs(p.z - 0.045) < 0.01, (
                x,
                y,
                name,
                p,
            )

    h = floor_z(MISATO_FLOOR)
    glass = glazing_line(MISATO_FLOOR)

    def room(s, depth, dz):
        return (EAST - s, glass - depth, h + dz)

    # East-side approach: solid parapet on the walker's left, apartment wall on the right.
    for sign, kind in ((-1, "court parapet"), (1, "door walls")):
        name, p = cast((east, COURT_N - 0.62, h + 0.82), (sign, 0, 0), 2)
        assert name == f"Gallery | {MISATO_FLOOR:02d} {kind}", (sign, name, p)

    bath_center = sum(BATH_OPENING) / 2
    name, p = cast(room(bath_center, BATH_WALL + 0.62, 1.52), (0, 1, 0), 1.3)
    assert name == "Katsuragi | bath sliding door", ("bath door should be shut", name, p)

    # The hinged leaf must clear the tiled genkan, the bedroom wall and the shoe cabinet
    # throughout its inward swing, including at intermediate animation frames.
    def world_bvh(name):
        obj = bpy.data.objects[name].evaluated_get(graph)
        mesh = obj.data
        return BVHTree.FromPolygons(
            [obj.matrix_world @ vertex.co for vertex in mesh.vertices],
            [tuple(face.vertices) for face in mesh.polygons],
        )

    obstacles = {name: world_bvh("Katsuragi | " + name) for name in ("apartment chambers", "shoes")}
    for frame in range(1, 26):
        scene.frame_set(frame)
        swing = world_bvh("Katsuragi | hinged entry leaf")
        for name, static in obstacles.items():
            assert not swing.overlap(static), ("entry leaf intersects", frame, name)

    # Look south from just inside the open genkan. The opposite end flat is on the same axis.
    for dx in (-0.32, 0, 0.32):
        for dz in (0.43, 1.55, 1.82):
            name, p = cast(
                (east + dx, DOOR_N + 0.82, h + dz), (0, -1, 0), abs(DOOR_N - mirror(DOOR_N)) + 1.2
            )
            assert (
                name == f"South Entry | {MISATO_FLOOR:02d} flat 5" and abs(p.y - mirror(DOOR_N)) < 0.07
            ), ("genkan line of sight", dx, dz, name, p)
    turn = DOOR_N + 0.79
    path((east, north), (east, turn), h)
    path((east, turn), (EAST - 4.73, turn), h)

    scene.frame_set(50)
    leaf = bpy.data.objects["Katsuragi | bath sliding door"]
    assert abs(leaf.location.x + BATH_SLIDE) < 0.001

    def bath_path(a, b):
        path(room(*a, 0)[:2], room(*b, 0)[:2], h)

    landing = BATH_WALL - 0.74
    bath_path((bath_center, BATH_WALL + 0.61), (bath_center, landing))
    bath_path((bath_center, landing), (4.72, landing))
    bath_path((4.72, landing), (4.72, 5.39))
    eye = room(bath_center, BATH_WALL + 0.60, 1.55)
    table = room(3.43, 6.52, 0.81)
    to_table = Vector(table) - Vector(eye)
    name, p = cast(eye, to_table, to_table.length + 0.20)
    assert name == "Katsuragi | dining_table", ("bath should face the dining table", name, p)
    # The old bath-to-washroom doorway is sealed; washing and WC each retain a distinct door.
    for s in (3.1, 4.11, 5.21):
        name, p = cast(room(s, 9.58, 1.49), (0, -1, 0), 0.58)
        assert name == "Katsuragi | apartment chambers" and abs(p.y - (glass - 9.82 + 0.052)) < 0.008, (
            s,
            name,
            p,
        )
    print(
        "PASS: 110 doors and balconies, 44 flush corners, all residential gallery loops, "
        "21 sky-to-courtyard probes, open genkan and kitchen walking paths, and the bath-to-table sightline."
    )


if __name__ == "__main__":
    main()
