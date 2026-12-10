"""Eleventh-floor architectural key, drawn from the same dimensions as the Blender scene."""

import argparse
from functools import lru_cache
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

from comfort17_layout import (
    WEST,
    EAST,
    MID,
    COURT_N,
    COURT_X,
    DOOR_N,
    DOOR_X,
    SIDE_AXIS,
    LONG_GALLERY_Y,
    PARTY_CORNER_X,
    BATH_WALL,
    BATH_WEST,
    BATH_OPENING,
    flat_outline,
    SPANS,
    SHINJI_BACK,
    partition_jog,
    ENTRY_CENTERS,
    MISATO_UNIT,
    MISATO_FLOOR,
    MISATO_WALLS,
    MISATO_FITTINGS,
    front,
    glazing_line,
    mirror,
    panels,
)

S = 2
PAPER = "#f8f6f0"
INK = "#293d3b"
GRAY = "#566c67"
LINE = "#73827b"
SALMON = "#9b4939"
GLASS = "#629395"
STONE = "#dce3dd"
BLUSH = "#f0d6c9"
WATER = "#e1eeeb"
FLOOR = "#f0eadb"
TERRACE = "#d7e2d8"


@lru_cache(maxsize=None)
def font(size, bold=False):
    family = "msyhbd.ttc" if bold else "msyh.ttc"
    return ImageFont.truetype(str(Path("C:/Windows/Fonts") / family), size * S)


def sheet(destination):
    width, height = 1720, 1040
    im = Image.new("RGB", (width * S, height * S), PAPER)
    d = ImageDraw.Draw(im)

    def pixel(*v):
        return tuple(round(n * S) for n in v)

    def ln(x, y, X, Y, col=LINE, w=1):
        d.line(pixel(x, y, X, Y), fill=col, width=max(1, round(w * S)))

    def rect(x, y, X, Y, fill, stroke=None, w=1):
        d.rectangle(
            pixel(min(x, X), min(y, Y), max(x, X), max(y, Y)),
            fill=fill,
            outline=stroke,
            width=max(1, round(w * S)),
        )

    def txt(x, y, title, size=17, col=INK, bold=False, anchor="lm"):
        d.text(pixel(x, y), title, font=font(size, bold), fill=col, anchor=anchor)

    def poly(points, col, outline=None, w=1):
        pts = [pixel(x, y) for x, y in points]
        d.polygon(pts, fill=col)
        if outline:
            d.line(pts + [pts[0]], fill=outline, width=max(1, round(w * S)), joint="curve")

    def tip(x, y, dx, dy, col=SALMON, length=10):
        ln(x - dx * length, y - dy * length, x, y, col, 1.7)
        poly(
            [
                (x, y),
                (x - dx * 5 - dy * 3, y - dy * 5 + dx * 3),
                (x - dx * 5 + dy * 3, y - dy * 5 - dx * 3),
            ],
            col,
        )

    k = MISATO_FLOOR
    e = front(k)
    face = glazing_line(k)
    jog = partition_jog(k)
    txt(58, 56, "Comfort 17", 42, INK, True)
    txt(334, 58, "十一层住宅平面", 32, INK)
    txt(60, 113, "12 层  /  首层公共门厅  /  2 至 12 层各 10 户  /  第 10、11、12 层前后退台", 20, GRAY)
    ln(58, 149, 1662, 149, "#bac1b5")
    txt(62, 191, "住宅、回廊与天井", 24, INK, True)
    txt(62, 226, "天井向东、西各拓宽 2.2 格，虚线标出上一版的天井边界。", 17, GRAY)
    txt(1048, 191, "美里家  ·  11-A-2", 25, INK, True)
    txt(1048, 226, "门墙与北侧回廊齐平，沿东廊向北进门。浴室开向餐厨。", 17, GRAY)
    ln(1012, 178, 1012, 945, "#cbd0c3")

    scale = 18.7
    X = lambda v: 66 + (v - WEST) * scale
    Y = lambda v: 304 + (e - v) * scale
    txt(X(WEST), 268, "西", 14, GRAY)
    txt(X(EAST), 268, "东", 14, GRAY, False, "rm")
    txt(X(0), 268, "北　↑　Tokyo-3", 17, GRAY, True, "mm")
    rect(X(WEST), Y(e), X(EAST), Y(mirror(e)), STONE, INK, 2)
    for south in (False, True):
        real = mirror if south else (lambda y: y)
        y = lambda v: Y(real(v))
        for i, (a, b) in enumerate(SPANS):
            home = not south and i == MISATO_UNIT
            shape = flat_outline(k, i)
            poly([(X(u), y(v)) for u, v in shape], BLUSH if home else FLOOR, INK, 1.5)
            rect(X(a), y(e), X(b), y(face), "#d9ac97" if home else TERRACE, INK, 1.45)
            ln(X(a + 0.63), y(face), X(b - 0.64), y(face), GLASS, 2.8)
            label = "美里家" if home else "合户住宅" if i == 2 else "住宅"
            px = (a + b) * 0.50
            txt(X(px), y((face + jog) * 0.5), label, 17, SALMON if home else GRAY, home or i == 2, "mm")
            if home:
                txt(X(px), y(jog) - 4, "11-A-2", 13, SALMON, False, "mm")
            txt(X(px), y((e + face) * 0.5), "双开间长阳台" if i == 2 else "阳台", 13, GRAY, False, "mm")
        for x in ENTRY_CENTERS[1:-1]:
            ln(X(x - 0.59), y(DOOR_N), X(x + 0.59), y(DOOR_N), "#b59a75", 3)
            tip(X(x), y(DOOR_N), 0, 1 if south else -1, "#7a8578", 8)
        for sign in (-1, 1):
            x = sign * SIDE_AXIS
            tone = SALMON if sign == 1 and not south else "#7a8578"
            ln(X(x - 0.58), y(DOOR_N), X(x + 0.58), y(DOOR_N), tone, 3)
            tip(X(x), y(DOOR_N), 0, 1 if south else -1, tone, 14)
    rect(X(-COURT_X), Y(COURT_N), X(COURT_X), Y(mirror(COURT_N)), PAPER, INK, 2.1)
    for old_edge in (-12.2, 12.2):
        top = Y(COURT_N) + 3
        while top < Y(mirror(COURT_N)) - 3:
            ln(X(old_edge), top, X(old_edge), min(top + 5, Y(mirror(COURT_N)) - 3), "#b6b9ac", 1.1)
            top += 11
    txt(X(0), Y(MID) - 15, "露天天井", 24, INK, True, "mm")
    txt(
        X(0),
        Y(MID) + 20,
        f"{2 * COURT_X:.1f} × {COURT_N - mirror(COURT_N):.1f} 格　通至首层",
        16,
        GRAY,
        False,
        "mm",
    )
    plane_x = X(SIDE_AXIS)
    for dot in range(9):
        yy = Y(DOOR_N) - 3 + (dot + 1) * 15
        ln(plane_x, yy, plane_x, yy + 8, "#b2735c", 1.7)
    for yy in (Y(DOOR_N) + 10, Y(MID) + 4):
        tip(plane_x, yy, 0, -1, SALMON, 15)
    txt(X(0), Y(LONG_GALLERY_Y), "北侧回廊", 15, GRAY, False, "mm")
    txt(X(0), Y(mirror(LONG_GALLERY_Y)), "南侧回廊", 15, GRAY, False, "mm")
    for a, b, label in ((-22.72, -17.98, "楼梯"), (18.10, 20.63, "电梯")):
        rect(X(a), Y(MID + 1.35), X(b), Y(MID - 1.35), "#c8d4cc", LINE, 1)
        txt(X((a + b) / 2), Y(MID), label, 13, GRAY, False, "mm")
    txt(X(0), Y(mirror(e)) + 35, "南　·　背街面", 15, GRAY, False, "mm")

    # Same north-up orientation as the floor plan. Local s grows west from the end wall.
    factor = 43.4
    tx = lambda s: 1510 - s * factor
    ty = lambda v: 408 + v * factor
    outer = -(e - 0.40 - face)
    corner = face - DOOR_N
    outline = flat_outline(k, MISATO_UNIT)
    poly([(tx(EAST - x), ty(face - v)) for x, v in outline], FLOOR, INK, 2.5)
    rect(tx(0), ty(outer), tx(8), ty(0), TERRACE, INK, 2.3)
    rect(tx(0.10), ty(0.12), tx(2.58), ty(4.09), "#e0e4ce")
    rect(tx(2.78), ty(BATH_WALL + 0.07), tx(BATH_WEST - 0.06), ty(11.81), WATER)
    rect(
        tx(EAST - DOOR_X + 0.055),
        ty(SHINJI_BACK + 0.072),
        tx(EAST - PARTY_CORNER_X - 0.074),
        ty(corner - 0.066),
        "#e6decb",
    )
    for name, s, v, a, b in MISATO_FITTINGS:
        fill = "#e2d8c3"
        stroke = "#b8a789"
        if name in ("washstand", "sink", "tub", "wc"):
            fill = "#f3f5ec"
            stroke = "#98aca5"
        if name in ("futon", "bed"):
            fill = "#faf5e9"
            stroke = "#bcb7a7"
        rect(tx(s), ty(v), tx(a), ty(b), fill, stroke, 0.8)
        if name == "futon":
            rect(tx(s + 0.12), ty(v + 0.13), tx(a - 0.12), ty(v + 0.50), "#fffaf3", stroke, 0.6)
        elif name == "bed":
            rect(tx(s + 0.10), ty(v + 0.12), tx(s + 0.47), ty(b - 0.12), "#fffaf3", stroke, 0.6)
        if name == "dining_table":
            for xx in (s + 0.42, a - 0.42):
                for vv in (v - 0.25, b + 0.25):
                    rect(tx(xx - 0.19), ty(vv - 0.18), tx(xx + 0.19), ty(vv + 0.18), fill, stroke, 0.7)

    def line_in_room(axis, at, lo, hi, color, w):
        if axis == "s":
            ln(tx(at), ty(lo), tx(at), ty(hi), color, w)
        else:
            ln(tx(lo), ty(at), tx(hi), ty(at), color, w)

    for axis, at, lo, hi, openings in MISATO_WALLS:
        for a, b in panels(lo, hi, openings):
            line_in_room(axis, at, a, b, INK, 1.9)
        for a, b in openings:
            if axis == "d" and at == BATH_WALL and (a, b) == BATH_OPENING:
                line_in_room(axis, at, a, b, GLASS, 2.4)
                ln(tx(b + 0.08), ty(at + 0.09), tx(b + (b - a)), ty(at + 0.09), GLASS, 2)
                continue
            line_in_room(axis, at, a, b, "#b29d7e", 1)
            if axis == "s":
                ln(tx(at), ty(a), tx(at - 0.42), ty(b - 0.17), "#ac967a", 0.85)
            else:
                ln(tx(a), ty(at), tx(b - 0.17), ty(at - 0.42), "#ac967a", 0.85)
    ln(tx(0.63), ty(0), tx(7.33), ty(0), GLASS, 3.0)
    for s in (0.63, 2.31, 3.98, 5.65, 7.33):
        ln(tx(s), ty(-0.08), tx(s), ty(0.08), INK, 1.2)

    def label(s, v, t, sz=13):
        txt(tx(s), ty(v), t, sz, INK, False, "mm")

    label(4.0, outer * 0.17, "独立阳台", 14)
    # Furniture identifiers use the same coordinates and orientation as the 3D loggia.
    cx, cy = tx(8 - 5.01), ty((face - (e - 1.40)))
    d.ellipse(pixel(cx - 9, cy - 9, cx + 9, cy + 9), fill="#faf7eb", outline=LINE, width=S)
    cx, cy = tx(8 - 3.36), ty((face - (e - 1.59)))
    poly(
        [(cx - 19, cy - 16), (cx - 10, cy - 25), (cx + 29, cy + 4), (cx + 19, cy + 15)],
        "#b9cbbe",
        LINE,
        1,
    )
    label(1.28, 2.63, "美里卧室")
    label(4.00, 3.4, "客厅")
    label(6.65, 2.71, "明日香房间")
    label(7.50, 4.68, "真嗣房间")
    label(2.91, 5.46, "餐厨", 15)
    label(5.50, 7.76, "Pen Pen", 10)
    label(3.82, 9.31, "浴室")
    label(4.64, 10.33, "洗面")
    label(4.73, 11.39, "厕所")
    label(1.45, 10.95, "储物间")
    label(8.42, corner - 0.70, "玄关")
    entry_s = EAST - SIDE_AXIS
    ln(tx(entry_s - 0.58), ty(corner), tx(entry_s + 0.58), ty(corner), SALMON, 3.2)
    tip(tx(entry_s), ty(corner) - 2, 0, -1, SALMON, 39)
    txt(tx(entry_s), ty(corner) + 54, "东侧回廊", 13, SALMON, False, "mm")
    bath_s = sum(BATH_OPENING) / 2
    tip(tx(bath_s), ty(BATH_WALL) - 23, 0, -1, GLASS, 47)
    txt(1528, ty(BATH_WALL) - 12, "浴室推拉门", 13, GRAY)
    txt(1528, ty(outer * 0.50), "阳台", 13, GRAY)
    txt(1528, ty(1.7), "东侧山墙", 13, GRAY)
    ln(58, 973, 1662, 973, "#bac1b5")
    txt(60, 1006, "每侧住宅的开间数", 16, GRAY)
    txt(211, 1006, "1 + 1 + 2 + 1 + 1", 17, INK, True)
    txt(1037, 1006, "朱红箭头为入户方向，青色箭头为走出浴室的方向。", 16, GRAY)
    destination.parent.mkdir(parents=True, exist_ok=True)
    im.resize((width, height), Image.Resampling.LANCZOS).save(destination)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("destination", type=Path)
    sheet(parser.parse_args().destination)
