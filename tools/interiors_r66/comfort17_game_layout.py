"""Map coordinates and interactive furniture shared by the geometry exporter and save installer."""

from math import floor
from comfort17_layout import (
    SPANS,
    ENTRY_CENTERS,
    DOOR_N,
    HEIGHTS,
    TOP_FLOOR,
    MISATO_FLOOR,
    MISATO_UNIT,
    MISATO_WALLS,
    BATH_WALL,
    LOBBY_X,
    floor_z,
    glazing_line,
    mirror,
)

ORIGIN = (-42, 133, 767)


def xyz(x, y, z):
    # Blender Z is elevation, Blender +Y faces map north. Finish the slab just below the feet.
    return ORIGIN[0] + x, ORIGIN[1] + z - 0.055, ORIGIN[2] - y


def cell(x, y, floor_num):
    X, _, Z = xyz(x, y, 0)
    return floor(X), ORIGIN[1] + floor_z(floor_num), floor(Z)


def dwelling_entries():
    for k in range(2, TOP_FLOOR + 1):
        for rear in (False, True):
            wall = mirror(DOOR_N) if rear else DOOR_N
            for i, x in enumerate(ENTRY_CENTERS):
                yield k, rear, i, cell(x, wall, k)


def doors():
    for k, rear, i, pos in dwelling_entries():
        side = "north" if rear else "south"
        yield pos, side, "projectseele:c17_entry_door"
        a, b = SPANS[i]
        glass = glazing_line(k)
        # The sitting area rather than a bedroom opens onto the Katsuragi terrace.
        cx = 19.9 if (k, rear, i) == (MISATO_FLOOR, False, MISATO_UNIT) else (a + b) / 2 + 0.4
        yield cell(cx, mirror(glass) if rear else glass, k), side, "projectseele:c17_glass_door"
    for offset in (-0.55, 0.55):
        yield cell(LOBBY_X + offset, -1.34, 1), "north", "projectseele:c17_glass_door"
    for axis, at, _, _, openings in MISATO_WALLS:
        for start, end in openings:
            s, d = (at, (start + end) / 2) if axis == "s" else ((start + end) / 2, at)
            yield (
                cell(24 - s, glazing_line(11) - d, 11),
                "east" if axis == "s" else "south",
                ("projectseele:ward_door" if at == BATH_WALL else "minecraft:birch_door"),
            )


def fixtures():
    # Real furniture retains its block interaction in the test world.
    level = ORIGIN[1] + floor_z(11)
    for x, z, k, d in (
        (-22, 778, "dining_left", "north"),
        (-21, 778, "dining_right", "north"),
        (-22, 777, "dining_chair", "south"),
        (-21, 777, "dining_chair", "south"),
        (-22, 779, "dining_chair", "north"),
        (-21, 779, "dining_chair", "north"),
        (-19, 775, "vanity", "north"),
        (-20, 775, "vanity_chair", "east"),
        (-22, 773, "low_table", "north"),
        (-23, 772, "tv", "south"),
        (-24, 779, "pen_cabin", "east"),
        (-26, 777, "shoes", "east"),
    ):
        yield (x, level, z), k, d


def ordinary_fixtures():
    for k, rear, i, _ in dwelling_entries():
        if (k, rear, i) == (MISATO_FLOOR, False, MISATO_UNIT):
            continue
        a, b = SPANS[i]
        face = glazing_line(k)

        def place(x, depth):
            y = face - depth
            return cell(x, mirror(y) if rear else y, k)

        yield place(a + 2.1, 1.20), "bed", "south" if rear else "north"
        yield place(b - 1.8, 1.35), "desk", "north" if rear else "south"
        yield place(b - 1.8, 2.55), "dining_chair", "south" if rear else "north"


def home_beds():
    y = ORIGIN[1] + floor_z(MISATO_FLOOR)
    return [
        ((-19, y, 772), "apartment_futon", "north"),
        ((-25, y, 772), "apartment_futon", "north"),
        ((-24, y, 775), "apartment_bed", "east"),
    ]


def light_cells():
    for k in range(1, 13):
        y = ORIGIN[1] + floor_z(k) + HEIGHTS[k - 1] - 2
        for z in (779, 790):
            for x in (-54, -47, -36, -29):
                yield x, y, z
        for z in (776, 794):
            for a, b in SPANS:
                yield ORIGIN[0] + floor((a + b) / 2), y, z
    yield -21, 169, 778
