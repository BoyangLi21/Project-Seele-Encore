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


# Katsuragi 11-A-2 now takes the empty neighbouring flat as well (SPANS 3 and 4), laid out after the original plan turned
# a quarter left so that its public corridor meets the gallery and its verandah the balcony: Misato's 7-mat Japanese
# room (alcove and closet on the far side) | living room | Shinji's 6-mat western room along the verandah; the dining
# table behind the living room with the system kitchen behind Misato's room on the gallery wall; the genkan in the
# original's storage-and-corridor slot, which is 11-A-2's own entry door; the wet block and Pen Pen beyond the hall; a
# short corridor between Shinji's door and Asuka's, whose room is the former storage room.
# s runs west from the east end wall (map x = -18 - s), d runs inward from the balcony glass (map z = 771.9 + d).
# Every partition fills 0.16 of a block row or column on one side of a block edge, and every opening is exactly one
# door block whose own wall is the only geometry in it (the leaf closes on the wall's face; doors() picks the facing
# from the side of the edge the wall is on).
def ms(x):
    return -18.0 - x


def md(z):
    return z - 771.9


def _wall_x(x0, z0, z1, openings=()):
    """Partition in the map column x0..x0+0.16, from z0 to z1; openings are door block z values."""
    return ("s", ms(x0 + 0.08), md(z0), md(z1), tuple((md(z), md(z + 1)) for z in openings))


def _wall_z(z0, x0, x1, openings=()):
    """Partition in the map row z0..z0+0.16, from x0 to x1 (x0 < x1); openings are door block x values."""
    return ("d", md(z0 + 0.08), ms(x1), ms(x0), tuple(sorted((ms(x + 1), ms(x)) for x in openings)))


MISATO_WALLS = (
    _wall_x(-30.16, 771.9, 776.16, (773,)),  # Misato's room | living room; the dining chairs stand clear east of it
    _wall_z(776.0, -33.925, -30.16),  # Misato's room | kitchen: her alcove and closet back onto it
    _wall_z(776.0, -27.0, -25.95),  # living room | genkan: the getabako stands against it
    _wall_x(-27.16, 776.0, 778.02),  # dining room | genkan, flush with the entry door's west jamb
    _wall_x(-22.0, 771.9, 775.0),  # living room | Shinji's room: the television backs onto it
    _wall_z(774.84, -22.0, -18.0, (-20,)),  # Shinji's room | corridor
    _wall_z(776.0, -21.84, -18.0, (-20,)),  # corridor | Asuka's room, the two doors face each other
    _wall_x(-22.0, 776.0, 783.84),  # hall and bath block | Asuka's room
    _wall_z(779.0, -25.2, -22.0, (-24,)),  # washroom, hall side
    _wall_z(781.0, -25.2, -22.0, (-25, -23)),  # bath and WC doors from the washroom
    _wall_x(-23.16, 781.16, 783.84),  # bath | WC
)
# The balcony windows of the two spans split at the room partitions (Blender x), so no glazing runs past a wall.
WINDOW_SPLITS = {MISATO_UNIT - 1: 11.84, MISATO_UNIT: 20.0}
# Balcony doors (Blender x of the leaf centres): Misato's room, then the living room on both sides of the divider.
BALCONY_DOORS = {MISATO_UNIT - 1: (9.5, 13.5), MISATO_UNIT: (18.5,)}
# The divider between the two verandahs is pierced so that the verandah runs the full width (map z 770.3..771.65).
VERANDAH_PASS = (-4.65, -3.3, 2.25)
BATH_DOOR = (-25, 781)
BATH_TILE = ((-25.12, -22.0, 779.16, 783.84),)
TATAMI = ((-33.915, -30.17, 772.12, 775.08),)
GENKAN = (-27.0, -25.95, 776.16, 778.02)
# Authored (non-interactive) fittings in map coordinates: kind, x0, x1, z0, z1.
MISATO_FITTINGS = (
    ("desk", -19.08, -18.23, 772.15, 772.89),
    ("washstand", -25.1, -24.3, 779.18, 779.76),
    ("washer", -22.74, -22.06, 779.2, 779.9),
    ("tub", -25.02, -23.24, 782.62, 783.82),
    ("wc", -22.84, -22.16, 783.08, 783.82),
)


def katsuragi_outline():
    """Floor outline of the joined flat: the neighbour's west boundary, then 11-A-2's from the side gallery on."""
    return flat_outline(MISATO_FLOOR, MISATO_UNIT - 1)[:4] + flat_outline(MISATO_FLOOR, MISATO_UNIT)[4:]
