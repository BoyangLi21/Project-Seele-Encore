"""Check the saved review model with Blender, including the line of sight from the genkan.

blender -b /path/to/Comfort17.blend --python-exit-code 1 --python verify_comfort17_preview.py
"""

from pathlib import Path
import sys

import bpy
from mathutils import Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from comfort17_layout import (
    COURT_N,
    COURT_X,
    DOOR_N,
    DOOR_X,
    MISATO_FLOOR,
    FIRST_RESIDENTIAL,
    TOP_FLOOR,
    floor_z,
    front,
    mirror,
)


def main():
    scene = bpy.context.scene
    graph = bpy.context.evaluated_depsgraph_get()

    def cast(position, direction, distance):
        hit, point, _, _, obj, _ = scene.ray_cast(
            graph, Vector(position), Vector(direction), distance=distance
        )
        return (obj.name, point) if hit else (None, None)

    def support(x, y, z):
        name, point = cast((x, y, z + 0.64), (0, 0, -1), 1)
        assert name and abs(point.z - z) < 0.075, (x, y, z, name, point)

    # Derive the walking axis from physical corridor limits, independently of the door constant.
    line = (COURT_N + DOOR_N) / 2
    support_tests = 0
    for floor in range(FIRST_RESIDENTIAL, TOP_FLOOR + 1):
        h = floor_z(floor)
        for reflected in (False, True):
            face = mirror if reflected else (lambda v: v)
            prefix = "South " if reflected else ""
            for kind in ("Entry", "Balconies"):
                names = [
                    obj.name
                    for obj in scene.objects
                    if obj.name.startswith(f"{prefix}{kind} | {floor:02d} flat ")
                ]
                assert set(names) == {f"{prefix}{kind} | {floor:02d} flat {i}" for i in range(1, 6)}, (
                    names
                )
            for x in range(-14, 15):
                for dy in (-0.37, 0.0, 0.37):
                    support(x, face(line + dy), h)
                    support_tests += 1
            for x in (-COURT_X - 1.15, COURT_X + 1.15):
                for d in range(5):
                    support(x, face(COURT_N - d), h)
                    support_tests += 1
            for xsign in (-1, 1):
                expected = f"{prefix}Entry | {floor:02d} flat {5 if xsign == 1 else 1}"
                if floor == MISATO_FLOOR and not reflected and xsign == 1:
                    expected = "Katsuragi | hinged entry leaf"
                name, point = cast((0, face(line), h + 1.55), (xsign, 0, 0), DOOR_X + 1)
                assert name == expected and abs(point.x - xsign * DOOR_X) < 0.09, (
                    floor,
                    expected,
                    name,
                    point,
                )
            for z in (0.66, 1.61):
                name, _ = cast((-0.47, face(front(floor) - 0.85), h + z), (1, 0, 0), 0.94)
                assert name is None, ("partition in the double-width loggia", floor, name)
    assert sum(o.name.startswith(("Entry |", "South Entry |")) for o in scene.objects) == 110
    for x in (-11.0, -5.0, 0.0, 5.0, 11.0):
        for y in (-21.5, -18.0, -14.5):
            name, point = cast((x, y, 65.0), (0, 0, -1), 70.0)
            assert name == "Lobby | ground level and courtyard paving" and abs(point.z - 0.045) < 0.01, (
                x,
                y,
                name,
                point,
            )

    # Open the model's own animated leaf. Trace from inside the flat, through the opening,
    # to the door at the opposite end, across a shoulder-width envelope.
    scene.frame_set(25)
    h = floor_z(MISATO_FLOOR)
    for offset in (-0.30, 0, 0.30):
        for height in (0.40, 1.55, 1.82):
            name, point = cast((DOOR_X + 1.60, line + offset, h + height), (-1, 0, 0), 32.0)
            assert name == f"Entry | {MISATO_FLOOR:02d} flat 1" and abs(point.x + DOOR_X) < 0.09, (
                offset,
                height,
                name,
                point,
            )
    print(
        f"PASS: 110 dwellings and private balconies, 15 open-to-ground courtyard rays, "
        f"{support_tests} supported gallery positions, and 9 clear rays through the open genkan. "
        f"The terminal door planes are {2 * DOOR_X:.1f} m apart."
    )


if __name__ == "__main__":
    main()
