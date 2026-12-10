"""Small authored details from the domestic scenes, in the apartment's plan coordinates."""

from math import cos, pi, sin
from comfort17_layout import EAST, MISATO_FLOOR, floor_z, glazing_line, ms, md


def furnish(g):
    base = floor_z(MISATO_FLOOR) + 0.055
    glass = glazing_line(MISATO_FLOOR)

    def at(s, d, z):
        return EAST - s, glass - d, base + z

    def box(mat, s, d, z, S, D, Z):
        x, y, h = at(S, D, z)
        X, Y, H = at(s, d, Z)
        g.box(mat, x, y, h, X, Y, H)

    def rod(mat, s, d, z, S, D, Z, r, R=None):
        g.rod(mat, at(s, d, z), at(S, D, Z), r, R, 12)

    def vessel(mat, s, d, z, profile):
        for (low, r), (high, R) in zip(profile, profile[1:]):
            rod(mat, s, d, z + low, s, d, z + high, r, R)

    def bottle(s, d, z, mat):
        vessel(mat, s, d, z, [(0, 0.043), (0.17, 0.045), (0.21, 0.022), (0.255, 0.020)])
        rod("cream", s, d, z + 0.055, s, d, z + 0.132, 0.0455)
        rod("bottle foil", s, d, z + 0.248, s, d, z + 0.264, 0.022)

    def book(s, d, z, w, h, mat):
        box(mat, s, d, z, s + w, d + h, z + 0.041)
        box("linen", s + 0.005, d + 0.005, z + 0.008, s + w - 0.004, d + h - 0.004, z + 0.033)

    for name, rgb in (
        ("amber glass", "75502e"),
        ("green glass", "57664a"),
        ("bottle foil", "b29a6b"),
        ("pen door", "b6be8e"),
        ("door gasket", "5e6656"),
        ("book plum", "885d65"),
        ("print", "404747"),
        ("slipper", "a78775"),
    ):
        g.finish(name, rgb)
    # Placements are written in map x/z (see comfort17_layout.ms/md) for the grid plan of 11-A-2.
    def mb(mat, x0, x1, z0, z1, lo, hi):
        box(mat, ms(x1), md(z0), lo, ms(x0), md(z1), hi)

    def mrod(mat, x, z, lo, X, Z, hi, r, R=None):
        rod(mat, ms(x), md(z), lo, ms(X), md(Z), hi, r, R)

    def mvessel(mat, x, z, lo, profile):
        vessel(mat, ms(x), md(z), lo, profile)

    # Utensil rail on the wall beside the hob, a towel, stacked bowls and a lid on the worktop. Authored against the
    # old back wall and mirrored onto the kitchen behind Misato's room (comfort17_mesh.KITCHEN_MIRROR/SHIFT).
    def kx(x):
        return -52.725 - x

    def kz(z):
        return z - 5.82

    g.group = "Katsuragi | kitchen utensils"
    mrod("rail", kx(-18.19), kz(782.75), 1.45, kx(-18.19), kz(783.45), 1.45, 0.018)
    for i in range(3):
        z = kz(782.86 + i * 0.21)
        mrod("aluminium", kx(-18.19), z, 1.44, kx(-18.26), z, 1.13, 0.011)
        if i == 0:
            mrod("aluminium", kx(-18.26), z, 1.09, kx(-18.28), z, 1.15, 0.061, 0.052)
        else:
            mb("rail", kx(-18.226), kx(-18.3), z - 0.047, z + 0.047, 1.01, 1.14)
    mb("linen", kx(-18.166), kx(-18.23), kz(782.3), kz(782.54), 0.95, 1.35)
    for i in range(4):
        mvessel("porcelain", kx(-19.62), kz(783.56), 0.863 + i * 0.035, [(0, 0.067), (0.048, 0.130), (0.058, 0.126)])
    mrod("charcoal", kx(-20.92), kz(783.54), 1.096, kx(-20.92), kz(783.54), 1.117, 0.045)
    # Sideboard with the bottle collection against Misato's wall, across the kitchen from the worktop.
    g.group = "Katsuragi | drinks sideboard"
    mb("foyer oak", -32.9, -31.7, 776.18, 776.5, 0.10, 0.84)
    mb("table lacquer", -32.92, -31.68, 776.16, 776.52, 0.84, 0.90)
    for i in range(5):
        bottle(
            ms(-32.77 + i * 0.208),
            md(776.31 + 0.07 * (i % 2)),
            0.90,
            ("amber glass", "green glass", "amber glass")[i % 3],
        )
    mb("cream", -32.8, -31.8, 776.5, 776.52, 0.31, 0.79)
    # The dining fixture already carries original bowls, drink cans, chopsticks and a condiment tray.
    # Misato's clothes rail on her room's end wall: a rail, hanging clothes of different lengths, two drawers.
    g.group = "Katsuragi | wardrobe and bedding"
    mb("umber", -33.915, -33.505, 772.6, 773.95, 0.10, 2.28)
    mb("foyer oak", -33.505, -33.395, 772.6, 773.95, 0.10, 0.50)
    mrod("brass", -33.455, 772.67, 2.11, -33.455, 773.88, 2.11, 0.016)
    for i, mat in enumerate(("indigo", "linen", "book plum", "cream", "charcoal")):
        z = 772.72 + i * 0.235
        mrod("aluminium", -33.455, z, 2.08, -33.455, z, 2.15, 0.015)
        mb(mat, -33.585, -33.315, z, z + 0.09, 1.05 + (i % 3) * 0.15, 2.03)
    # Shinji's room: stacked moving cartons against the end wall, exercise books and a tape player on the desk.
    g.group = "Katsuragi | moving boxes"
    for x, z, lo, size in ((-18.76, 773.3, 0.0, 0.54), (-18.71, 773.33, 0.54 * 0.84, 0.49)):
        mb("carton", x, x + size, z, z + size * 0.72, lo, lo + size * 0.84)
        mb("packing tape", x + size * 0.4, x + size * 0.55, z - 0.002, z + size * 0.72 + 0.002, lo + 0.005, lo + size * 0.84 + 0.008)
    book(ms(-18.56), md(772.27), 0.762, 0.34, 0.27, "book plum")
    book(ms(-18.5), md(772.31), 0.807, 0.25, 0.21, "indigo")
    mb("charcoal", -19.04, -18.83, 772.57, 772.75, 0.762, 0.82)
    # House slippers on the hall floor at the genkan step, toes into the flat.
    g.group = "Katsuragi | genkan"
    for z in (776.66, 776.83):
        mb("slipper", -25.86, -25.61, z, z + 0.1, -0.01, 0.04)
        mb("linen", -25.71, -25.61, z, z + 0.1, 0.04, 0.058)
