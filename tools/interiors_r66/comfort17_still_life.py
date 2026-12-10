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

    # Utensil rail on the end wall beside the hob, a towel, stacked bowls and a lid on the worktop.
    g.group = "Katsuragi | kitchen utensils"
    mrod("rail", -18.19, 782.75, 1.45, -18.19, 783.45, 1.45, 0.018)
    for i in range(3):
        z = 782.86 + i * 0.21
        mrod("aluminium", -18.19, z, 1.44, -18.26, z, 1.13, 0.011)
        if i == 0:
            mrod("aluminium", -18.26, z, 1.09, -18.28, z, 1.15, 0.061, 0.052)
        else:
            mb("rail", -18.3, -18.226, z - 0.047, z + 0.047, 1.01, 1.14)
    mb("linen", -18.23, -18.166, 782.3, 782.54, 0.95, 1.35)
    for i in range(4):
        mvessel("porcelain", -19.62, 783.56, 0.863 + i * 0.035, [(0, 0.067), (0.048, 0.130), (0.058, 0.126)])
    mrod("charcoal", -20.92, 783.54, 1.096, -20.92, 783.54, 1.117, 0.045)
    # Sideboard with the bottle collection against the bath-block wall, beside the dining table.
    g.group = "Katsuragi | drinks sideboard"
    mb("foyer oak", -21.82, -21.38, 779.24, 780.44, 0.10, 0.84)
    mb("table lacquer", -21.84, -21.36, 779.22, 780.46, 0.84, 0.90)
    for i in range(5):
        bottle(
            ms(-21.6 + 0.07 * (i % 2)),
            md(779.37 + i * 0.208),
            0.90,
            ("amber glass", "green glass", "amber glass")[i % 3],
        )
    mb("cream", -21.38, -21.36, 779.32, 780.34, 0.31, 0.79)
    # The dining fixture already carries original bowls, drink cans, chopsticks and a condiment tray.
    # Misato's open closet on her room's west wall: a rail, hanging clothes of different lengths, two drawers.
    g.group = "Katsuragi | wardrobe and bedding"
    mb("umber", -18.62, -18.21, 772.15, 773.7, 0.10, 2.28)
    mb("foyer oak", -18.73, -18.62, 772.15, 773.7, 0.10, 0.50)
    mrod("brass", -18.67, 772.22, 2.11, -18.67, 773.63, 2.11, 0.016)
    for i, mat in enumerate(("indigo", "linen", "book plum", "cream", "charcoal")):
        z = 772.3 + i * 0.255
        mrod("aluminium", -18.67, z, 2.08, -18.67, z, 2.15, 0.015)
        mb(mat, -18.81, -18.54, z, z + 0.09, 1.05 + (i % 3) * 0.15, 2.03)
    # Shinji's room: stacked moving cartons by the window, exercise books and a tape player on the desk.
    g.group = "Katsuragi | moving boxes"
    for x, z, lo, size in ((-24.62, 772.2, 0.05, 0.54), (-24.6, 772.23, 0.52, 0.49)):
        mb("carton", x, x + size, z, z + size * 0.72, lo, lo + size * 0.84)
        mb("packing tape", x + size * 0.4, x + size * 0.55, z - 0.002, z + size * 0.72 + 0.002, lo + 0.005, lo + size * 0.84 + 0.008)
    book(ms(-25.36), md(772.3), 0.762, 0.34, 0.27, "book plum")
    book(ms(-25.3), md(772.34), 0.807, 0.25, 0.21, "indigo")
    mb("charcoal", -25.86, -25.65, 772.6, 772.78, 0.762, 0.82)
    # Slippers at the genkan step, clear of the shoe cupboard.
    g.group = "Katsuragi | genkan"
    for x in (-25.9, -25.66):
        mb("slipper", x, x + 0.1, 776.72, 776.97, 0.045, 0.095)
        mb("linen", x, x + 0.1, 776.72, 776.82, 0.095, 0.114)
    # Small framed landscape above the vanity, on her room's hall-side wall.
    g.group = "Katsuragi | bedroom picture"
    mb("umber", -19.88, -19.12, 775.97, 776.0, 1.66, 2.16)
    mb("slate", -19.83, -19.17, 775.962, 775.97, 1.71, 2.10)
    mb("sage", -19.826, -19.174, 775.955, 775.962, 1.714, 1.83)
