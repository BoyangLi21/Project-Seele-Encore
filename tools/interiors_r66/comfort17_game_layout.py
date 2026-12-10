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
    BATH_DOOR,
    BALCONY_DOORS,
    LOBBY_X,
    ROOF,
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


def sealed_entry(k, rear, i):
    """The empty neighbour of 11-A-2 is part of the Katsuragi flat; its gallery door is walled up."""
    return (k, rear, i) == (MISATO_FLOOR, False, MISATO_UNIT - 1)


def dwelling_entries():
    for k in range(2, TOP_FLOOR + 1):
        for rear in (False, True):
            wall = mirror(DOOR_N) if rear else DOOR_N
            for i, x in enumerate(ENTRY_CENTERS):
                yield k, rear, i, cell(x, wall, k)


def doors():
    for k, rear, i, pos in dwelling_entries():
        side = "north" if rear else "south"
        if not sealed_entry(k, rear, i):
            yield pos, side, "projectseele:c17_entry_door"
        a, b = SPANS[i]
        glass = glazing_line(k)
        # The balcony leaf closes on the room side of its block, where the glazing line runs. The double unit's
        # door sits inside its east window rather than across the pier between its two windows.
        centres = ((a + b) / 2 + (2.5 if b - a > 10 else 0.5),)
        if (k, rear) == (MISATO_FLOOR, False) and i in BALCONY_DOORS:
            centres = BALCONY_DOORS[i]  # Katsuragi: Misato's room and the living room
        for cx in centres:
            yield cell(cx, mirror(glass) if rear else glass, k), "south" if rear else "north", "projectseele:c17_glass_door"
    for offset in (-0.55, 0.55):
        yield cell(LOBBY_X + offset, -1.34, 1), "north", "projectseele:c17_glass_door"
    for axis, at, _, _, openings in MISATO_WALLS:
        for start, end in openings:
            s, d = (at, (start + end) / 2) if axis == "s" else ((start + end) / 2, at)
            pos = cell(24 - s, glazing_line(11) - d, 11)
            # A wall on the near side of its block edge carries a leaf closing on the far side of the block.
            mx, _, mz = xyz(24 - s, glazing_line(11) - d, 0)
            far = (mx if axis == "s" else mz) % 1.0 > 0.5
            yield (
                pos,
                ("west" if far else "east") if axis == "s" else ("north" if far else "south"),
                ("projectseele:ward_door" if (pos[0], pos[2]) == BATH_DOOR else "minecraft:birch_door"),
            )
    # Roof access from the west stair, through the penthouse's east wall.
    yield (-59, ORIGIN[1] + ROOF, 784), "east", "projectseele:c17_entry_door"


def fixtures():
    # Real furniture retains its block interaction in the test world.
    level = ORIGIN[1] + floor_z(11)
    # Dining table behind the living room, chairs on its long sides; the x -28 column and the z 777 row behind it
    # stay clear as the way into the kitchen. Fixture backs sit on their block edge, so each backs onto a wall on the far side of that edge.
    for x, z, k, d in (
        (-30, 775, "dining_left", "north"),
        (-29, 775, "dining_right", "north"),
        (-30, 774, "dining_chair", "south"),
        (-29, 774, "dining_chair", "south"),
        (-30, 776, "dining_chair", "north"),
        (-29, 776, "dining_chair", "north"),
        # Misato's room: dresser on the party wall beside her closet.
        (-34, 774, "vanity", "east"),
        (-33, 774, "vanity_chair", "west"),
        # Living room: the side board and television on Shinji's wall, the television at the verandah end.
        (-23, 772, "tv", "west"),
        (-23, 773, "sideboard", "west"),
        (-26, 773, "low_table", "north"),
        (-26, 774, "floor_cushions", "north"),
        (-25, 773, "floor_cushions", "west"),
        (-23, 778, "pen_cabin", "north"),  # Pen Pen's room, by the washroom door
        (-27, 777, "shoes", "west"),  # on the genkan stone
    ):
        yield (x, level, z), k, d


def ordinary_fixtures():
    for k, rear, i, _ in dwelling_entries():
        if (k, rear) == (MISATO_FLOOR, False) and i in (MISATO_UNIT - 1, MISATO_UNIT):
            continue  # the Katsuragi flat is furnished by fixtures() and home_beds()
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
        ((-32, y, 772), "apartment_futon", "north"),  # Misato
        ((-21, y, 772), "apartment_futon", "north"),  # Shinji
        ((-20, y, 779), "apartment_futon", "north"),  # Asuka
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
    katsuragi = (
        (-29, 169, 775),  # dining table
        (-32, 169, 777),  # kitchen
        (-23, 169, 780),  # washroom
        (-24, 169, 782),  # bath
        (-24, 169, 777),  # hall
        (-26, 169, 777),  # genkan
        (-27, 169, 774),  # living room
        (-24, 169, 774),
        (-32, 169, 773),  # Misato
        (-20, 169, 773),  # Shinji
        (-21, 169, 775),  # corridor
        (-20, 169, 777),  # Asuka
        (-20, 169, 782),
    )
    for cell_ in katsuragi + ((-61, 177, 785),):
        yield cell_
