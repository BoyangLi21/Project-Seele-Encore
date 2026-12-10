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
DOOR_X = COURT_X + GALLERY
# Map blocks are whole metres from ORIGIN. Door leaves are grid blocks, so every wall that carries one is
# placed flush with the closed leaf: the gallery wall fills z 0..0.16 of the door block (map z 778.02..778.18).
DOOR_N = -11.1
PARTY_CORNER_X = 14.6
SIDE_AXIS = (COURT_X + DOOR_X) / 2
LONG_GALLERY_Y = (COURT_N + DOOR_N) / 2
# All five doorways sit on one wall. The two end doors face the side galleries head-on.
# Block centres (x.5) so that a one-block opening is exactly one door block.
ENTRY_CENTERS = (-15.5, -9.5, 0.5, 9.5, 15.5)
INNER = (WEST, -PARTY_CORNER_X, -7.4, 7.4, PARTY_CORNER_X, EAST)
JOG_DEPTH = 4.07
LOBBY_X = 1.0


def floor_z(k):
    return sum(HEIGHTS[: k - 1])


def front(k):
    return -max(0, k - FIRST_TERRACE) * RETREAT


def glazing_line(k):
    # The balcony door leaf closes against the room side of its block (z 0.81..1.0); the glass sits in it.
    return front(k) - (DECK + 0.05 if k >= FIRST_TERRACE else 1.9)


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
    return max(glazing_line(k) - JOG_DEPTH, DOOR_N + 1.0)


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


# Katsuragi 11-A-2. s runs west from the east end wall (map x = -18 - s), d runs inward from the balcony glass
# (map z = 771.9 + d). Every partition fills the first 0.16 of a block row or column, and every opening is exactly
# one door block whose own wall is the only geometry in it (the leaf closes on the wall's face).
def ms(x):
    return -18.0 - x


def md(z):
    return z - 771.9


def _wall_x(x0, z0, z1, openings=()):
    """Partition in the map column x0..x0+0.16, from z0 to z1; openings are door block x values."""
    return ("s", ms(x0 + 0.08), md(z0), md(z1), tuple((ms(x + 1), ms(x)) for x in openings))


def _wall_z(z0, x0, x1, openings=()):
    """Partition in the map row z0..z0+0.16, from x0 to x1 (x0 < x1); openings are door block x values."""
    return ("d", md(z0 + 0.08), ms(x1), ms(x0), tuple(sorted((ms(x + 1), ms(x)) for x in openings)))


MISATO_WALLS = (
    _wall_x(-24.0, 771.9, 776.16),  # Shinji's room, east
    _wall_z(776.0, -25.95, -23.84, (-25,)),  # Shinji's room, hall side
    # The end wall and its pier take the x -19 column down to 0.8 m, so her door is in the west corner and the
    # futon, vanity and chair use the full x -20 column.
    _wall_x(-21.0, 771.9, 776.0),  # Misato's room, west
    _wall_z(776.0, -21.0, -18.0, (-21,)),  # Misato's room, hall side
    _wall_z(779.0, -25.2, -21.84, (-24,)),  # washroom, hall side
    _wall_x(-22.0, 779.0, 783.84),  # bath block, kitchen side
    _wall_z(781.0, -25.2, -21.84, (-25, -23)),  # bath and WC doors from the washroom
    _wall_x(-23.16, 781.16, 783.84),  # bath | WC
)
BATH_DOOR = (-25, 781)
BATH_TILE = ((-25.12, -21.84, 779.16, 783.84),)
TATAMI = ((-25.92, -24.0, 771.95, 776.0), (-20.84, -18.16, 771.95, 776.0))
GENKAN = (-27.32, -25.95, 777.0, 778.02)
# Authored (non-interactive) fittings in map coordinates: kind, x0, x1, z0, z1.
MISATO_FITTINGS = (
    ("desk", -25.9, -25.05, 772.18, 772.92),
    ("wardrobe", -18.96, -18.22, 774.55, 775.92),
    ("washstand", -25.1, -24.3, 779.18, 779.76),
    ("washer", -22.74, -22.06, 779.2, 779.9),
    ("tub", -25.02, -23.24, 782.62, 783.82),
    ("wc", -22.84, -22.16, 783.08, 783.82),
)
