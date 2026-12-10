"""Small authored details from the domestic scenes, in the apartment's plan coordinates."""

from math import cos, pi, sin
from comfort17_layout import EAST, MISATO_FLOOR, floor_z, glazing_line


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
    # Kitchen rail, hanging ladle, turner, towels, rice-cooker lid and stacked bowls.
    g.group = "Katsuragi | kitchen utensils"
    rod("rail", 0.19, 5.32, 1.60, 0.19, 6.03, 1.60, 0.018)
    for i in range(3):
        d = 5.44 + i * 0.21
        rod("aluminium", 0.19, d, 1.59, 0.26, d, 1.28, 0.011)
        if i == 0:
            rod("aluminium", 0.26, d, 1.24, 0.28, d, 1.30, 0.061, 0.052)
        else:
            box("rail", 0.226, d - 0.047, 1.16, 0.25, d + 0.047, 1.29)
    box("linen", 0.166, 5.02, 1.0, 0.23, 5.26, 1.40)
    for i in range(4):
        vessel("porcelain", 1.98, 4.36, 1.403 + i * 0.035, [(0, 0.067), (0.048, 0.130), (0.058, 0.126)])
    rod("charcoal", 1.83, 4.79, 1.092, 1.83, 4.79, 1.113, 0.045)
    for i in range(2):
        box("rail", 0.280, 6.00 + i * 0.42, 0.904, 0.68, 6.035 + i * 0.42, 0.916)
    # Sideboard with the bottle collection; it sits against the short wall and leaves the bath entry clear.
    g.group = "Katsuragi | drinks sideboard"
    box("foyer oak", 0.12, 8.22, 0.10, 0.58, 9.42, 0.84)
    box("table lacquer", 0.10, 8.20, 0.84, 0.62, 9.44, 0.90)
    for i in range(5):
        bottle(
            0.34 + 0.07 * (i % 2),
            8.35 + i * 0.208,
            0.90,
            ("amber glass", "green glass", "amber glass")[i % 3],
        )
    box("cream", 0.63, 8.30, 0.31, 0.65, 9.31, 0.79)
    # The dining fixture already carries original bowls, drink cans, chopsticks and a condiment tray.
    # Misato's closet has an open rail, different lengths of hanging clothes, and two drawers.
    g.group = "Katsuragi | wardrobe and bedding"
    box("umber", 0.08, 0.20, 0.10, 0.49, 1.75, 2.28)
    box("foyer oak", 0.49, 0.20, 0.10, 0.60, 1.75, 0.50)
    rod("brass", 0.54, 0.27, 2.11, 0.54, 1.66, 2.11, 0.016)
    for i, mat in enumerate(("indigo", "linen", "book plum", "cream", "charcoal")):
        d = 0.35 + i * 0.255
        rod("aluminium", 0.54, d, 2.08, 0.54, d, 2.15, 0.015)
        box(mat, 0.39, d, 1.05 + (i % 3) * 0.15, 0.66, d + 0.09, 2.03)
    # Shinji's room: stacked moving cartons, a tape player and exercise books near the desk.
    g.group = "Katsuragi | moving boxes"
    for s, d, z, size in ((8.57, 4.27, 0.05, 0.54), (8.61, 4.30, 0.52, 0.49), (8.09, 4.22, 0.05, 0.40)):
        box("carton", s, d, z, s + size, d + size * 0.72, z + size * 0.84)
        box(
            "packing tape",
            s + size * 0.4,
            d - 0.002,
            z + 0.005,
            s + size * 0.55,
            d + size * 0.72 + 0.002,
            z + size * 0.84 + 0.008,
        )
    book(7.02, 2.32, 0.828, 0.34, 0.27, "book plum")
    book(7.08, 2.36, 0.873, 0.25, 0.21, "indigo")
    box("charcoal", 7.44, 2.44, 0.83, 7.65, 2.62, 0.89)
    # Slippers at the step, towel on a rail, and the narrow footwear cupboard.
    g.group = "Katsuragi | genkan"
    for d in (5.52, 5.77):
        box("slipper", 8.04, d, 0.045, 8.29, d + 0.10, 0.095)
        box("linen", 8.17, d, 0.095, 8.27, d + 0.10, 0.114)
    # Small framed landscape above the vanity.
    g.group = "Katsuragi | bedroom picture"
    box("umber", 0.08, 2.01, 1.66, 0.11, 2.77, 2.16)
    box("slate", 0.113, 2.06, 1.71, 0.122, 2.72, 2.10)
    box("sage", 0.123, 2.061, 1.714, 0.130, 2.718, 1.83)
