"""Exterior approval geometry, in metres. +Y faces Tokyo-3 (map -Z), +X is east."""

WEST, EAST, SOUTH = -24.0, 24.0, -36.0
MID = SOUTH / 2
MODULE = 8.0
# Six modules, five dwellings on each outer face; no wall at the middle of the double unit.
EDGES = (-24.0, -16.0, -8.0, 8.0, 16.0, 24.0)
SPANS = tuple(zip(EDGES[:-1], EDGES[1:]))
PIERS = (-24.0, -8.0, 8.0, 24.0)
HEIGHTS = (4, 3, 3, 4, 3, 3, 4, 3, 3, 4, 4, 4)
FIRST_RESIDENTIAL, FIRST_TERRACE, TOP_FLOOR = 2, 10, 12
MISATO_FLOOR, MISATO_UNIT = 11, 4
BREAK, ROOF = sum(HEIGHTS[: FIRST_TERRACE - 1]), sum(HEIGHTS)
RETREAT, DECK = 2.0, 2.85
COURT_X, COURT_N = 12.2, -13.8
GALLERY = 2.40
DOOR_X, DOOR_N = COURT_X + GALLERY, COURT_N + GALLERY
# End doors face one another along the centreline of the clear, roofed long gallery.
CORNER_DOOR = (COURT_N + DOOR_N) / 2
LONG_DOORS = (-9.8, 0.0, 9.8)
INNER = (-24.0, -DOOR_X, -7.4, 7.4, DOOR_X, 24.0)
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


# s runs west from the east end wall, d goes inward from the north balcony glass.
# The terminal entry aligns with the long gallery. The washroom leads into the bath.
MISATO_WALLS = (
    ("s", 2.65, 0, 4.16, ((2.24, 3.36),)),
    ("d", 4.16, 0, 2.65, ()),
    ("s", 5.48, 0, 4.16, ((2.30, 3.46),)),
    ("d", 4.16, 5.48, 9.40, ()),
    ("s", 6.18, 4.16, 6.94, ((5.56, 6.57),)),
    ("d", 6.94, 6.18, 9.40, ()),
    ("s", 2.98, 8.24, 11.80, ()),
    ("d", 8.24, 2.98, 6.65, ()),
    ("s", 6.65, 8.24, 11.80, ((9.70, 10.51), (10.86, 11.67))),
    ("d", 9.60, 2.98, 6.65, ((3.62, 4.55),)),
    ("d", 10.65, 2.98, 6.65, ()),
    ("d", 11.80, 2.98, 6.65, ()),
    ("d", 9.68, 0, 2.98, ((0.64, 1.76),)),
    ("s", 2.98, 11.80, 12.12, ()),
)
MISATO_FITTINGS = (
    ("futon", 0.25, 0.45, 1.53, 2.70),
    ("vanity", 0.22, 3.02, 1.34, 3.92),
    ("futon", 6.20, 0.52, 7.52, 2.65),
    ("desk", 6.13, 3.34, 7.69, 4.00),
    ("bed", 7.49, 4.44, 8.78, 6.68),
    ("wardrobe", 6.42, 4.34, 7.08, 5.27),
    ("low_table", 3.42, 1.61, 4.85, 2.53),
    ("tv", 4.85, 0.26, 5.36, 0.97),
    ("sink", 0.16, 4.50, 0.84, 6.90),
    ("counter", 0.84, 4.50, 2.24, 5.12),
    ("fridge", 0.13, 7.00, 0.89, 7.89),
    ("dining_table", 2.49, 6.24, 4.21, 7.11),
    ("penpen", 5.35, 7.38, 6.10, 8.17),
    ("tub", 3.18, 8.40, 4.99, 9.39),
    ("washstand", 3.18, 9.79, 4.09, 10.51),
    ("wc", 3.29, 10.86, 3.89, 11.59),
    ("shoes", 8.93, 8.59, 9.29, 9.68),
)
