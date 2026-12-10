"""Exterior approval geometry, in metres. +Y faces Tokyo-3 (map -Z), +X is east."""

WEST, EAST, SOUTH = -24.0, 24.0, -36.0
MID = SOUTH / 2
MODULE = 8.0
# Six modules, five dwellings on each outer face. The double unit shares one balcony.
EDGES = (-24.0, -16.0, -8.0, 8.0, 16.0, 24.0)
SPANS = tuple(zip(EDGES[:-1], EDGES[1:]))
PIERS = (-24.0, -8.0, 8.0, 24.0)
HEIGHTS = (4, 3, 3, 4, 3, 3, 4, 3, 3, 4, 4, 4)
FIRST_RESIDENTIAL, FIRST_TERRACE, TOP_FLOOR = 2, 10, 12
MISATO_FLOOR, MISATO_UNIT = 11, 4
BREAK, ROOF = sum(HEIGHTS[: FIRST_TERRACE - 1]), sum(HEIGHTS)
RETREAT, DECK = 2.0, 2.85
COURT_X, COURT_N = 14.4, -13.8
GALLERY = 2.40
DOOR_X, DOOR_N = COURT_X + GALLERY, COURT_N + GALLERY
PARTY_CORNER_X = 14.6
SIDE_AXIS = (COURT_X + DOOR_X) / 2
LONG_GALLERY_Y = (COURT_N + DOOR_N) / 2
# All five doorways sit on one wall. The two end doors face the side galleries head-on.
ENTRY_CENTERS = (-SIDE_AXIS, -9.8, 0.0, 9.8, SIDE_AXIS)
INNER = (WEST, -PARTY_CORNER_X, -7.4, 7.4, PARTY_CORNER_X, EAST)
JOG_DEPTH = 4.07
LOBBY_X = 1.0


def floor_z(k):
    return sum(HEIGHTS[: k - 1])


def front(k):
    return -max(0, k - FIRST_TERRACE) * RETREAT


def glazing_line(k):
    return front(k) - (DECK if k >= FIRST_TERRACE else 1.84)


def mirror(y):
    return SOUTH - y


def panels(start, end, openings):
    for lo, hi in openings:
        if start < lo:
            yield start, lo
        start = hi
    if start < end:
        yield start, end


def partition_jog(k):
    return max(glazing_line(k) - JOG_DEPTH, DOOR_N + 0.85)


def flat_outline(k, unit):
    """Private floor on the north wing, in plan order; mirror for the south wing."""
    face = glazing_line(k)
    jog = partition_jog(k)
    back = MID + 1.105 if unit in (0, len(SPANS) - 1) else DOOR_N

    def boundary(at, inside, faces_side_gallery):
        points = [(at, face), (at, jog)]
        if inside != at:
            points.append((inside, jog))
        if faces_side_gallery:
            outer = DOOR_X if inside > 0 else -DOOR_X
            points.extend([(inside, DOOR_N), (outer, DOOR_N), (outer, back)])
        else:
            points.append((inside, back))
        return points

    left, right = SPANS[unit]
    lo, hi = INNER[unit : unit + 2]
    return boundary(left, lo, unit == len(SPANS) - 1) + list(reversed(boundary(right, hi, unit == 0)))


# s runs west from the east end wall, d goes inward from the north balcony glass.
# The entry landing has room for an inward-opening leaf and a turn into the dining kitchen.
SHINJI_BACK = 5.02
BATH_WALL = 8.24
BATH_OPENING = (3.30, 4.48)
BATH_SLIDE = BATH_OPENING[1] - BATH_OPENING[0] + 0.045
BATH_WEST = 5.82
MISATO_WALLS = (
    ("s", 2.65, 0, 4.16, ((2.24, 3.36),)),
    ("d", 4.16, 0, 2.65, ()),
    ("s", 5.48, 0, 3.12, ((1.44, 2.60),)),
    ("d", 3.12, 5.28, 8.00, ()),
    ("s", 5.28, 3.12, SHINJI_BACK, ()),
    ("d", SHINJI_BACK, 5.28, 9.40, ((6.02, 7.03),)),
    ("s", 2.72, BATH_WALL, 12.03, ()),
    ("d", BATH_WALL, 2.72, BATH_WEST, (BATH_OPENING,)),
    ("s", BATH_WEST, BATH_WALL, 11.89, ((9.94, 10.79), (10.99, 11.84))),
    ("d", 9.82, 2.72, BATH_WEST, ()),
    ("d", 10.89, 2.72, BATH_WEST, ()),
    ("d", 11.89, 2.72, BATH_WEST, ()),
    ("d", 9.68, 0, 2.72, ((0.60, 1.75),)),
)
MISATO_FITTINGS = (
    ("futon", 0.25, 0.45, 1.53, 2.70),
    ("vanity", 0.22, 3.02, 1.34, 3.92),
    ("futon", 5.63, 0.35, 6.86, 2.46),
    ("desk", 6.94, 2.26, 7.80, 2.98),
    ("bed", 5.52, 3.25, 7.76, 4.40),
    ("wardrobe", 8.42, 4.18, 9.18, 4.84),
    ("low_table", 3.42, 1.61, 4.85, 2.53),
    ("tv", 4.85, 0.26, 5.36, 0.97),
    ("sink", 0.16, 4.50, 0.84, 6.90),
    ("counter", 0.84, 4.50, 2.24, 5.12),
    ("fridge", 0.13, 7.00, 0.89, 7.89),
    ("dining_table", 2.31, 5.83, 4.24, 6.74),
    ("penpen", 5.13, 7.33, 5.87, 8.13),
    ("tub", 4.62, 8.41, 5.65, 9.70),
    ("washstand", 2.91, 9.96, 3.86, 10.68),
    ("wc", 3.03, 11.01, 3.71, 11.73),
    ("shoes", 9.07, 5.14, 9.32, 6.37),
)
