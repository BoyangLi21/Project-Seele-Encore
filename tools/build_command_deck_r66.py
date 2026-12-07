"""R66: the rebuilt bridge of the first command room (owner, 2026-12-07: "整个指挥台重做一下，符合一下原作，现在太简陋了，
按键也是原版MC的，没有控制台的机械感").

This one file is the whole source of the deck's blocks: it draws them and writes

  assets/projectseele/models/block/deck/*.json      block models (boxes of 1/16, one turn each, as the game bakes them)
  assets/projectseele/textures/block/deck/*.png     their texture sheets
  assets/projectseele/blockstates/deck_*.json       which model a state shows
  assets/projectseele/models/item/deck_*.json
  assets/projectseele/command/deck_parts_r66.json   outline, collision and the keys of each block (DeckPartsR66 reads it)
  data/projectseele/loot_tables/blocks/deck_*.json

and, with --rows, the cells of the bridge as rows for tools/write_deep_cells.py.

Everything is drawn here: the shapes, the 5x7 dot font, the plates, the small screens. No film, TV, game or other
people's model, font, picture or texture is read. Colours: grey-green housings, dark panels, off-white keys, amber for
lit, red only for the cancel key and warnings, green only for "ready"; the Units' own yellow, purple and red as bars.

A console module is authored with the operator at z < 0 looking towards +z; x runs along the desk; the outer side is
z = 16. A block's FACING is the side its outer side points to (south = as authored). The horseshoe is LOW on purpose:
BattleHologramR66 is laid out to be looked down at from this deck, over its rim; nothing wide on the rim may stand
higher than CAP_Y sixteenths (the old rail was 16).

Usage:
  python tools/build_command_deck_r66.py                    write the assets into this checkout
  python tools/build_command_deck_r66.py --rows rows.json   also the bridge's cells (save coordinates)
"""
import argparse
import hashlib
import zlib
import json
import math
import random
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

MOD = 'projectseele'

# ---- dot font and small pictures ----------------------------------------------------------------------------------------

G = {
    'A': '.###. #...# #...# ##### #...# #...# #...#', 'B': '####. #...# #...# ####. #...# #...# ####.',
    'C': '.###. #...# #.... #.... #.... #...# .###.', 'D': '####. #...# #...# #...# #...# #...# ####.',
    'E': '##### #.... #.... ####. #.... #.... #####', 'F': '##### #.... #.... ####. #.... #.... #....',
    'G': '.###. #...# #.... #.### #...# #...# .###.', 'H': '#...# #...# #...# ##### #...# #...# #...#',
    'I': '.###. ..#.. ..#.. ..#.. ..#.. ..#.. .###.', 'J': '..### ...#. ...#. ...#. ...#. #..#. .##..',
    'K': '#...# #..#. #.#.. ##... #.#.. #..#. #...#', 'L': '#.... #.... #.... #.... #.... #.... #####',
    'M': '#...# ##.## #.#.# #.#.# #...# #...# #...#', 'N': '#...# ##..# #.#.# #..## #...# #...# #...#',
    'O': '.###. #...# #...# #...# #...# #...# .###.', 'P': '####. #...# #...# ####. #.... #.... #....',
    'Q': '.###. #...# #...# #...# #.#.# #..#. .##.#', 'R': '####. #...# #...# ####. #.#.. #..#. #...#',
    'S': '.#### #.... #.... .###. ....# ....# ####.', 'T': '##### ..#.. ..#.. ..#.. ..#.. ..#.. ..#..',
    'U': '#...# #...# #...# #...# #...# #...# .###.', 'V': '#...# #...# #...# #...# #...# .#.#. ..#..',
    'W': '#...# #...# #...# #.#.# #.#.# ##.## #...#', 'X': '#...# #...# .#.#. ..#.. .#.#. #...# #...#',
    'Y': '#...# #...# .#.#. ..#.. ..#.. ..#.. ..#..', 'Z': '##### ....# ...#. ..#.. .#... #.... #####',
    '0': '.###. #...# #..## #.#.# ##..# #...# .###.', '1': '..#.. .##.. ..#.. ..#.. ..#.. ..#.. .###.',
    '2': '.###. #...# ....# ...#. ..#.. .#... #####', '3': '####. ....# ....# .###. ....# ....# ####.',
    '4': '...#. ..##. .#.#. #..#. ##### ...#. ...#.', '5': '##### #.... ####. ....# ....# #...# .###.',
    '6': '.###. #.... #.... ####. #...# #...# .###.', '7': '##### ....# ...#. ..#.. .#... .#... .#...',
    '8': '.###. #...# #...# .###. #...# #...# .###.', '9': '.###. #...# #...# .#### ....# ....# .###.',
    '-': '..... ..... ..... ##### ..... ..... .....', '/': '....# ....# ...#. ..#.. .#... #.... #....',
    '.': '..... ..... ..... ..... ..... .##.. .##..', ':': '..... .##.. .##.. ..... .##.. .##.. .....',
    ' ': '..... ..... ..... ..... ..... ..... .....', '>': '.#... ..#.. ...#. ....# ...#. ..#.. .#...',
    '<': '...#. ..#.. .#... #.... .#... ..#.. ...#.', '^': '..#.. .###. #.#.# ..#.. ..#.. ..#.. ..#..',
    'v': '..#.. ..#.. ..#.. ..#.. #.#.# .###. ..#..', '%': '##..# ##.#. ...#. ..#.. .#... .#.## #..##',
    '+': '..... ..#.. ..#.. ##### ..#.. ..#.. .....', '=': '..... ..... ##### ..... ##### ..... .....',
}


def text_width(text):
    return len(text) * 6 - 1


def draw_text(d, x, y, text, color, scale=1):
    for ch in text:
        for r, row in enumerate(G.get(ch, G[' ']).split()):
            for c, bit in enumerate(row):
                if bit == '#':
                    d.rectangle((x + c * scale, y + r * scale, x + (c + 1) * scale - 1, y + (r + 1) * scale - 1), fill=color)
        x += 6 * scale
    return x


def plate(text, fg=(20, 21, 24), bg=(196, 198, 190), pad=1):
    """An engraved plate: one texel a dot. Sized for the face it lies on when the model is written."""
    return ('plate', text, tuple(fg), tuple(bg), pad)


def crt(kind, title, color=(96, 255, 150), height=88, seed=1, accent=(255, 176, 40)):
    """A small console screen: dark glass, one phosphor colour, a title line and a simple figure."""
    return ('crt', kind, title, tuple(color), height, seed, tuple(accent))


def realise(spec, w_units, h_units):
    """The picture of a spec for a face w x h sixteenths: its dots stay square where the text allows."""
    if spec[0] == 'plate':
        _, text, fg, bg, pad = spec
        h = 7 + 2 * pad
        w = max(text_width(text) + 2, int(round(h * w_units / h_units)))
        im = Image.new('RGB', (w, h), bg)
        draw_text(ImageDraw.Draw(im), (w - text_width(text)) // 2, pad, text, fg)
        return im
    _, kind, title, color, h, seed, accent = spec
    w = max(60, min(256, int(round(h * w_units / h_units))))
    rnd = random.Random(seed)
    im = Image.new('RGB', (w, h), (5, 12, 9))
    d = ImageDraw.Draw(im)
    dim = tuple(int(c * 0.45) for c in color)
    draw_text(d, 5, 4, title, color, 2)
    d.line((4, 21, w - 5, 21), fill=dim)
    if kind == 'list':
        rows = max(2, (h - 30) // 12)
        for r in range(rows):
            y = 27 + r * 12
            draw_text(d, 6, y, '%02d' % (r + 1), dim, 1)
            n = rnd.randint(8, max(9, (w - 60) // 5))
            d.rectangle((22, y + 1, 22 + n * 5, y + 5), fill=color if r != 2 else accent)
            d.rectangle((w - 22, y + 1, w - 8, y + 5), outline=dim)
    elif kind == 'graph':
        d.line((10, 26, 10, h - 8), fill=dim)
        d.line((10, h - 8, w - 6, h - 8), fill=dim)
        mid, swing = (h - 8 + 26) // 2, (h - 40) // 3
        pts = [(10 + i * 6, mid - int(swing * math.sin(i * 0.55 + seed) + rnd.randint(-5, 5))) for i in range((w - 18) // 6)]
        d.line(pts, fill=color, width=2)
        for gy in range(36, h - 12, 16):
            for gx in range(12, w - 6, 8):
                d.point((gx, gy), fill=dim)
    elif kind == 'scope':
        cx, cy, r = w // 2, (h + 20) // 2, min(w - 12, h - 30) // 2
        for k in (1.0, 0.66, 0.33):
            d.ellipse((cx - r * k, cy - r * k, cx + r * k, cy + r * k), outline=dim)
        d.line((cx - r, cy, cx + r, cy), fill=dim)
        d.line((cx, cy - r, cx, cy + r), fill=dim)
        a = seed * 1.3
        d.line((cx, cy, cx + r * math.cos(a), cy - r * math.sin(a)), fill=color, width=2)
        for _ in range(4):
            bx, by = cx + rnd.randint(-r + 6, r - 6), cy + rnd.randint(-r + 6, r - 6)
            d.rectangle((bx, by, bx + 2, by + 2), fill=accent)
    elif kind == 'bars':
        n = max(4, (w - 20) // 16)
        for i in range(n):
            x = 10 + i * ((w - 20) // n)
            v = rnd.randint(12, h - 36)
            d.rectangle((x, h - 8 - v, x + 9, h - 8), fill=color if i != n * 5 // 8 else accent)
            d.rectangle((x, 26, x + 9, h - 8), outline=dim)
    elif kind == 'route':
        pts = [(12, h - 14), (w * 0.28, h - 14), (w * 0.4, h - 34), (w * 0.66, h - 34), (w * 0.78, h - 56), (w - 12, h - 56)]
        d.line(pts, fill=color, width=2)
        for i, p in enumerate(pts[::2]):
            d.rectangle((p[0] - 3, p[1] - 3, p[0] + 3, p[1] + 3), outline=accent if i == 0 else color)
        draw_text(d, 8, 26, 'ROUTE', dim, 1)
    elif kind == 'grid':
        for gx in range(8, w - 6, 12):
            d.line((gx, 26, gx, h - 8), fill=dim)
        for gy in range(26, h - 6, 12):
            d.line((8, gy, w - 8, gy), fill=dim)
        for _ in range(7):
            bx, by = 8 + 12 * rnd.randint(0, max(0, (w - 20) // 12 - 1)), 26 + 12 * rnd.randint(0, max(0, (h - 36) // 12 - 1))
            d.rectangle((bx + 2, by + 2, bx + 10, by + 10), fill=color if rnd.random() > 0.3 else accent)
    for y in range(0, h, 3):
        d.line((0, y, w, y), fill=(0, 0, 0))
    return im


# ---- materials ------------------------------------------------------------------------------------------------------------

# colour, glow (0..1: at 0.5 and over the face is drawn at full light), alpha, how it is painted
MAT = {
    'housing': ((146, 154, 146), 0, 1, 'paint'), 'housing_dark': ((84, 92, 88), 0, 1, 'paint'), 'surface': ((40, 42, 46), 0, 1, 'flat'),
    'black': ((20, 21, 24), 0, 1, 'flat'), 'rubber': ((28, 29, 32), 0, 1, 'flat'), 'steel': ((170, 174, 176), 0, 1, 'brushed'),
    'steel_dark': ((96, 100, 104), 0, 1, 'brushed'), 'conduit': ((58, 62, 66), 0, 1, 'ribbed'), 'key': ((198, 200, 192), 0, 1, 'cap'),
    'key_dark': ((70, 73, 78), 0, 1, 'cap'), 'key_amber': ((255, 178, 44), 0.75, 1, 'cap'), 'key_red': ((200, 46, 40), 0, 1, 'cap'),
    'guard': ((230, 70, 56), 0, 0.36, 'guard'), 'lamp_green': ((90, 235, 120), 0.9, 1, 'lens'),
    'lamp_amber': ((255, 182, 50), 0.9, 1, 'lens'), 'lamp_red': ((245, 62, 50), 0.9, 1, 'lens'), 'lamp_off': ((70, 52, 40), 0, 1, 'lens'),
    'glass': ((8, 16, 12), 0, 1, 'flat'), 'hazard': ((228, 182, 40), 0, 1, 'hazard'), 'seat': ((30, 31, 36), 0, 1, 'fabric'),
    'seat_trim': ((96, 52, 40), 0, 1, 'fabric'), 'plate': ((196, 198, 190), 0, 1, 'paint'),
    'unit00': ((236, 170, 40), 0, 1, 'paint'), 'unit01': ((126, 72, 196), 0, 1, 'paint'), 'unit02': ((200, 48, 44), 0, 1, 'paint'),
    'handset': ((34, 35, 40), 0, 1, 'flat'),
}
UNIT = {0: ('EVA-00', 'unit00'), 1: ('EVA-01', 'unit01'), 2: ('EVA-02', 'unit02')}
BANK_DEG = -22.5           # the sloped panel rises away from the operator
BANK_PIVOT = (8.0, 1.4)    # y, z of the hinge line of the sloped panel
BANK_TOP = 9.2             # the panel's face before it is turned
BANK_LEN = 10.4
BANK_TURN = ('x', BANK_DEG, (8.0, BANK_PIVOT[0], BANK_PIVOT[1]))
CAP_Y = 13.2               # top of the horseshoe's far edge: nothing wide on it stands higher (the old rail was 16)
CORNER_SHIFT = 6.0         # a 45 degree unit stands this far out of its cell's centre line, to meet the straight runs' edges
KEYPAD_X = {'neg': 15.5, 'pos': -2.8}   # the scope units' keypad, 3.3 wide, at the end where the two corner units meet
KEYPAD_TOP = 1.5           # its keys' tops above the key shelf


class Model:
    """Boxes ('box', lo, hi, material, turn, group) and pictures ('pic', kind, rect, plane, spec, glow, turn, group).
    turn = None or (axis, degrees, pivot). A group is the part of the block that one state property swaps."""

    def __init__(self, name):
        self.name = name
        self.parts = []
        self.controls = []
        self.group = 'body'

    def box(self, lo, hi, mat, turn=None, group=None):
        self.parts.append(('box', tuple(map(float, lo)), tuple(map(float, hi)), mat, turn, group or self.group))

    def flat_pic(self, x0, x1, z0, z1, y, spec, glow=0.0, turn=None, group=None):
        """A picture lying on a level face, read from the operator's side (left at the larger x, top at the larger z)."""
        self.parts.append(('pic', 'flat', (min(x0, x1), max(x0, x1), min(z0, z1), max(z0, z1)), float(y), spec, glow, turn, group or self.group))

    def wall_pic(self, x0, x1, y0, y1, z, spec, glow=0.0, turn=None, group=None):
        """A picture on an upright face that looks at the operator (towards -z)."""
        self.parts.append(('pic', 'wall', (min(x0, x1), max(x0, x1), min(y0, y1), max(y0, y1)), float(z), spec, glow, turn, group or self.group))

    # -- the sloped bank: t along the slope from its foot, h above its face ---------------------------------------
    def bank(self, x0, x1, t0, t1, h0, h1, mat, group=None):
        self.box((x0, BANK_TOP + h0, BANK_PIVOT[1] + t0), (x1, BANK_TOP + h1, BANK_PIVOT[1] + t1), mat, BANK_TURN, group)

    def bank_pic(self, x0, x1, t0, t1, spec, glow=0.0, h=0.05, group=None):
        self.flat_pic(x0, x1, BANK_PIVOT[1] + t0, BANK_PIVOT[1] + t1, BANK_TOP + h, spec, glow, BANK_TURN, group)

    def screen(self, x0, x1, t0, t1, spec, group=None):
        """A screen let into the bank. Without a picture the glass is dark."""
        for a, b, c, d in ((x0 - 0.6, x1 + 0.6, t0 - 0.6, t0), (x0 - 0.6, x1 + 0.6, t1, t1 + 0.6), (x0 - 0.6, x0, t0, t1), (x1, x1 + 0.6, t0, t1)):
            self.bank(a, b, c, d, 0.0, 0.7, 'black')
        self.bank(x0, x1, t0, t1, 0.0, 0.3, 'glass', group)
        if spec:
            self.bank_pic(x0, x1, t0, t1, spec, glow=0.9, h=0.32, group=group)
        for x in (x0 - 0.3, x1 + 0.3):
            for t in (t0 - 0.3, t1 + 0.3):
                self.bank(x - 0.12, x + 0.12, t - 0.12, t + 0.12, 0.7, 0.8, 'steel')

    def lamp(self, x, t, mat, r=0.55, group=None):
        self.bank(x - r - 0.2, x + r + 0.2, t - r - 0.2, t + r + 0.2, 0.0, 0.25, 'black')
        self.bank(x - r, x + r, t - r, t + r, 0.25, 0.6, mat, group)

    # -- fittings ------------------------------------------------------------------------------------------------
    def key(self, cx, cz, w, d, mat, y=12.0, down=False, guard=False, guard_open=False, cid=None, value=0, turn=None, legend=None):
        """A key: its bezel belongs to the body, its cap to 'keys', its cover to 'guard'. value: what PRESSED becomes."""
        self.box((cx - w / 2 - 0.45, y, cz - d / 2 - 0.45), (cx + w / 2 + 0.45, y + 0.35, cz + d / 2 + 0.45), 'black', turn)
        top = y + (0.65 if down else 1.25)
        self.box((cx - w / 2, y + 0.35, cz - d / 2), (cx + w / 2, top, cz + d / 2), mat, turn, 'keys')
        if legend:
            col = MAT[mat][0]
            half = min(d - 0.8, (w - 0.5) * 9.0 / (text_width(legend) + 2)) / 2      # as high as keeps the dots square
            self.flat_pic(cx + w / 2 - 0.25, cx - w / 2 + 0.25, cz - half, cz + half, top + 0.02,
                          plate(legend, fg=(24, 24, 26) if sum(col) > 380 else (240, 236, 224), bg=col), glow=MAT[mat][1], turn=turn, group='keys')
        if guard:
            if guard_open:
                self.box((cx - w / 2 - 0.3, y + 0.35, cz + d / 2 + 0.45), (cx + w / 2 + 0.3, y + 0.35 + d + 0.6, cz + d / 2 + 0.75), 'guard', turn, 'guard')
            else:
                self.box((cx - w / 2 - 0.3, y + 0.35, cz - d / 2 - 0.3), (cx + w / 2 + 0.3, y + 2.3, cz + d / 2 + 0.3), 'guard', turn, 'guard')
            self.box((cx - w / 2 - 0.45, y + 0.35, cz + d / 2 + 0.3), (cx + w / 2 + 0.45, y + 0.8, cz + d / 2 + 0.75), 'steel', turn)
        if cid:
            self.controls.append({'id': cid, 'pressed': value, 'box': [cx - w / 2, y, cz - d / 2, cx + w / 2, y + 2.4, cz + d / 2], 'turn': turn})

    def lever(self, cx, cz, y=12.0, tilt=0.0, slide=0.0, cid_up=None, cid_down=None, turn=None, height=5.2):
        """A two-way lever that springs back to the middle: pushed away = the first key, pulled back = the second."""
        self.box((cx - 2.2, y, cz - 3.4), (cx + 2.2, y + 0.5, cz + 3.4), 'steel_dark', turn)
        self.box((cx - 0.5, y + 0.5, cz - 2.6), (cx + 0.5, y + 0.62, cz + 2.6), 'black', turn)
        for sz in (-3.0, 3.0):
            self.box((cx - 1.9, y + 0.5, cz + sz - 0.2), (cx + 1.9, y + 0.7, cz + sz + 0.2), 'hazard', turn)
        stick = ('x', tilt, (cx, y + 0.5, cz)) if tilt else turn
        self.box((cx - 0.45, y + 0.5, cz + slide - 0.45), (cx + 0.45, y + height, cz + slide + 0.45), 'steel', stick, 'lever')
        self.box((cx - 1.6, y + height, cz + slide - 0.9), (cx + 1.6, y + height + 1.4, cz + slide + 0.9), 'key_red', stick, 'lever')
        if cid_up:
            self.controls.append({'id': cid_up, 'pressed': 1, 'box': [cx - 2.2, y, cz, cx + 2.2, y + height + 1.4, cz + 3.4], 'turn': turn})
            self.controls.append({'id': cid_down, 'pressed': 2, 'box': [cx - 2.2, y, cz - 3.4, cx + 2.2, y + height + 1.4, cz], 'turn': turn})

    def toggle(self, cx, cz, y=12.0, on=False, turn=None, group=None):
        self.box((cx - 0.9, y, cz - 1.3), (cx + 0.9, y + 0.3, cz + 1.3), 'steel_dark', turn)
        self.box((cx - 0.3, y + 0.3, cz - 0.3 + (0.5 if on else -0.5)), (cx + 0.3, y + 1.9, cz + 0.3 + (0.5 if on else -0.5)), 'steel', turn, group)

    def knob(self, cx, cz, y=12.0, r=1.2, turn=None):
        self.box((cx - r, y, cz - r), (cx + r, y + 1.3, cz + r), 'key_dark', turn)
        self.box((cx - r * 0.72, y + 1.3, cz - r * 0.72), (cx + r * 0.72, y + 1.7, cz + r * 0.72), 'black', turn)
        self.box((cx - 0.15, y + 1.7, cz), (cx + 0.15, y + 1.8, cz + r * 0.7), 'key', turn)

    def bkey(self, cx, t, w, d, mat, h=0.1, **kw):
        self.key(cx, BANK_PIVOT[1] + t, w, d, mat, y=BANK_TOP + h, turn=BANK_TURN, **kw)


# ---- console modules ------------------------------------------------------------------------------------------------

def shell(m, end=None, post=None):
    """The body every straight module shares: a low desk whose panel rises 22.5 degrees away from the operator and ends
    in a cap CAP_Y sixteenths over the floor. end: 'left' or 'right' closes that end with a cheek; post: with the end
    plate a 45 degree run joins at, which swallows the wedges the corner unit's square ends leave."""
    m.box((0, 0, 5.5), (16, 1.5, 11.6), 'black')
    m.box((0.12, 1.5, 4.4), (15.88, 8.6, 12.0), 'housing')
    m.box((2, 2.6, 4.15), (14, 7.6, 4.4), 'housing_dark')
    for y in (4.6, 5.5, 6.4):
        m.box((3, y, 4.0), (10.5, y + 0.4, 4.15), 'black')
    m.box((12.1, 4.0, 3.9), (13, 5.2, 4.15), 'steel')
    m.bank(0.08, 15.92, 0, BANK_LEN, -1.2, 0.0, 'housing')
    m.bank(0, 16, -0.55, 0.0, -1.0, 0.25, 'rubber')
    m.bank(0.5, 15.5, 0.25, 4.1, 0.0, 0.1, 'surface')
    m.box((0.12, 8.6, 7.0), (15.88, 11.2, 12.0), 'housing')
    m.box((0.12, 11.2, 9.8), (15.88, 12.2, 12.0), 'housing')
    m.box((0, 1.5, 12.0), (16, 12.6, 12.6), 'housing_dark')
    m.box((0, 12.2, 10.2), (16, CAP_Y, 12.8), 'black')
    for x in (2, 6, 10, 14):
        m.box((x - 0.4, 2.5, 12.6), (x + 0.4, 11.6, 13.0), 'housing')
    m.box((0, 4.4, 13.0), (16, 5.8, 14.2), 'conduit')
    m.box((0, 7.4, 13.0), (16, 8.3, 13.8), 'conduit')
    m.box((6.6, 3.6, 12.8), (9.4, 9.0, 14.5), 'steel_dark')
    if end:
        if post == end:
            x0, x1 = (16.0, 21.5) if end == 'left' else (-5.5, 0.0)
            m.box((x0, 0, -2.6), (x1, 10.4, 5.0), 'housing_dark')
            m.box((x0, 10.4, -2.6), (x1, 10.7, 5.0), 'black')
            m.box((x0, 0, 4.6), (x1, 13.6, 15.4), 'housing_dark')
            m.box((x0, 13.6, 4.6), (x1, 13.9, 15.4), 'black')
        else:
            x0, x1 = (16.0, 16.9) if end == 'left' else (-0.9, 0.0)
            m.box((x0, 0, 4.0), (x1, 9.2, 12.8), 'housing_dark')
            m.box((x0, 9.2, 7.6), (x1, 11.0, 12.8), 'housing_dark')
            m.box((x0, BANK_TOP - 2.4, BANK_PIVOT[1] - 0.8), (x1, BANK_TOP + 0.5, BANK_PIVOT[1] + BANK_LEN + 0.4), 'housing_dark', BANK_TURN)
            m.box((x0, 11.0, 10.4), (x1, CAP_Y + 0.3, 12.8), 'housing_dark')


def unit_head(m, variant, art, title):
    """Name plate and unit colour bar on the cap; status screen on the upper half of the panel."""
    name, colour = UNIT[variant]
    m.box((13.2, CAP_Y, 10.5), (15.0, CAP_Y + 0.25, 12.5), colour)
    m.box((3.4, CAP_Y, 10.5), (12.8, CAP_Y + 0.2, 12.5), 'plate')
    m.flat_pic(12.7, 3.5, 10.6, 12.4, CAP_Y + 0.22, plate(name, pad=2))
    m.box((1.0, CAP_Y, 10.5), (3.0, CAP_Y + 0.25, 12.5), 'steel_dark')
    m.screen(6.4, 14.6, 5.9, 9.5, crt(art, title, seed=variant + 2))


def status_lamps(m, words, colours, status):
    """Three lamps down the left of the panel; status 1..3 lights one of them (DeckLampsR66 sets it from the real state)."""
    for i in range(3):
        m.lamp(2.0, 6.5 + i * 1.4, colours[i] if status == i + 1 else 'lamp_off', r=0.45, group='lamps')
        m.bank(3.0, 5.2, 6.1 + i * 1.4, 6.9 + i * 1.4, 0.0, 0.12, 'plate')
        m.bank_pic(5.15, 3.05, 6.15 + i * 1.4, 6.85 + i * 1.4, plate(words[i]), h=0.13)


LAUNCH_KEYS = (('geofront', 'GEO', 'GEO'), ('surface', 'TOKYO-3', 'TK-3'), ('hakone', 'HAKONE', 'HAKO'))


def launch_strip(variant, end=None, post=None, pressed=0, status=0):
    """East station, one per Unit: three destination keys, their lamps (ready, launching, out), route screen."""
    m = Model('launch_%02d' % variant)
    shell(m, end, post)
    unit_head(m, variant, 'route', 'LAUNCH')
    for i, (cid, text, cap) in enumerate(LAUNCH_KEYS):
        cx = 13.1 - i * 5.1
        m.bkey(cx, 2.1, 3.8, 3.0, 'key_amber' if pressed == i + 1 else 'key', down=pressed == i + 1, cid='unit%02d_%s' % (variant, cid), value=i + 1, legend=cap)
        m.bank(cx - 2.3, cx + 2.3, 4.3, 5.3, 0.0, 0.12, 'plate')
        m.bank_pic(cx + 2.25, cx - 2.25, 4.35, 5.25, plate(text), h=0.14)
    status_lamps(m, ('RDY', 'LCH', 'OUT'), ('lamp_green', 'lamp_amber', 'lamp_green'), status)
    return m


def recover_strip(variant, end=None, post=None, pressed=0, status=0):
    """West station, one per Unit: cancel sortie under a guard, recover, lamps (in bay, returning, hold), list screen."""
    m = Model('recover_%02d' % variant)
    shell(m, end, post)
    unit_head(m, variant, 'list', 'RETURN')
    # The words lie between the operator and the keys: behind the cancel key its red cover stood before them.
    m.bkey(11.6, 3.05, 4.8, 2.6, 'key_red', down=pressed == 1, guard=True, guard_open=pressed == 1, cid='unit%02d_cancel_launch' % variant, value=1, legend='ABORT')
    m.bkey(4.4, 3.05, 4.8, 2.6, 'key_amber' if pressed == 2 else 'key', down=pressed == 2, cid='unit%02d_recover' % variant, value=2, legend='RTN')
    for cx, text in ((11.6, 'CANCEL SORTIE'), (4.4, 'RECOVER')):
        m.bank(cx - 3.3, cx + 3.3, 0.3, 1.3, 0.0, 0.2, 'plate')
        m.bank_pic(cx + 3.25, cx - 3.25, 0.35, 1.25, plate(text), h=0.22)
    status_lamps(m, ('BAY', 'RTN', 'HLD'), ('lamp_green', 'lamp_amber', 'lamp_red'), status)
    return m


# engraved word, screen art, the screen it switches
DISPLAYS = (('PILOT', 'bars', 'screen_tactical'), ('CAPTION', 'list', 'screen_unit02'), ('CITY', 'grid', 'screen_city'),
            ('HOLO', 'scope', 'screen_unit01'), ('LIVE', 'graph', 'screen_unit00'))


def display_strip(index, end=None, post=None, pressed=0, on=True):
    """Centre station, five side by side: one large lit key each, a preview screen, an ON lamp, a trim knob."""
    word, art, cid = DISPLAYS[index]
    m = Model('display_%d' % (index + 1))
    shell(m, end, post)
    amber, green = (255, 176, 40), (96, 255, 150)
    m.screen(3.4, 12.6, 5.9, 9.5, crt(art, word, seed=index + 5, color=amber if index % 2 else green, accent=green if index % 2 else amber) if on else None, group='screen')
    m.lamp(14.4, 8.6, 'lamp_green' if on else 'lamp_off', r=0.5, group='screen')
    m.lamp(14.4, 6.8, 'lamp_off', r=0.5)
    m.bank(1.0, 2.0, 5.9, 9.5, 0.0, 0.3, 'black')
    m.bank(4.2, 11.8, 4.3, 5.3, 0.0, 0.2, 'plate')
    m.bank_pic(11.7, 4.3, 4.35, 5.25, plate('DISP %d  %s' % (index + 1, word)), h=0.22)
    m.bkey(8.6, 2.1, 6.8, 3.0, 'key_amber' if on else 'key', down=pressed == 1, cid=cid, value=1, legend=word)
    m.knob(2.4, BANK_PIVOT[1] + 2.1, y=BANK_TOP + 0.1, turn=BANK_TURN)
    m.toggle(14.2, BANK_PIVOT[1] + 1.3, y=BANK_TOP + 0.1, on=on, turn=BANK_TURN, group='screen')
    m.toggle(14.2, BANK_PIVOT[1] + 3.2, y=BANK_TOP + 0.1, turn=BANK_TURN)
    m.box((4.0, CAP_Y, 10.6), (12.0, CAP_Y + 0.15, 12.4), 'steel_dark')
    return m


def corner(kind, long_end='neg', pressed=0, on=True):
    """A corner unit on the 45 degree run. Authored along x like a straight module; every element is then turned 45
    degrees about the cell's centre, so nothing on it can slope: its top is two level terraces that follow the straight
    runs' slope, a low key shelf and an instrument shelf under the same cap. Two cells make a corner; towards the
    straight run it joins (long_end) each depth band stops where its near corner meets that run's end plane.
    kind: 'scope', 'comm' or 'armament'. The 'neg' scope unit has the launch-route screen's key (owner, 2026-12-07:
    "按钮可以加在24 -502 288这里"), at the end by the straight run, lit while that screen is on."""
    m = Model('corner_' + kind + ('' if kind in ('comm', 'armament') else '_a' if long_end == 'neg' else '_b'))
    s = CORNER_SHIFT

    def span(z_near):
        return (4.69 - z_near, 19.31) if long_end == 'neg' else (-3.31, 11.31 + z_near)

    def band(z0, z1, y0, y1, mat, limit=None):
        x0, x1 = span(z0 if limit is None else limit)
        m.box((x0, y0, z0), (x1, y1, z1), mat)
        return x0, x1

    lo, up = 9.6, 12.0
    band(5.5 + s, 11.6 + s, 0, 1.5, 'black')
    bx0, bx1 = band(4.4 + s, 12.0 + s, 1.5, 11.0, 'housing')
    band(0.4 + s, 5.6 + s, lo - 1.0, lo, 'surface')
    band(-0.2 + s, 0.4 + s, lo - 0.9, lo - 0.2, 'rubber')
    band(5.4 + s, 5.8 + s, lo, up, 'housing_dark')
    band(5.4 + s, 12.6 + s, up - 1.0, up, 'surface')
    band(12.0 + s, 12.6 + s, 1.5, 12.6, 'housing_dark')
    band(11.6 + s, 12.8 + s, up, CAP_Y, 'black')
    band(13.0 + s, 14.2 + s, 4.4, 5.8, 'conduit')
    band(13.0 + s, 13.8 + s, 7.4, 8.3, 'conduit', limit=13.0 + s)
    rx0, rx1 = span(12.6 + s)
    x = rx0 + 1.5
    while x < rx1 - 1:
        m.box((x - 0.4, 2.5, 12.6 + s), (x + 0.4, 11.6, 13.0 + s), 'housing')
        x += 4.0
    x = bx0 + 2.0
    while x < bx1 - 1:
        m.box((x - 0.2, 2.6, 4.25 + s), (x + 0.2, 8.2, 4.4 + s), 'housing_dark')
        x += 4.0
    k0, k1 = 0.9 + s, 4.3 + s          # the key shelf, front to back (from 4.4 + s the housing stands above it)
    u0, u1 = 6.2 + s, 11.4 + s         # the instrument shelf between the step and the cap

    def flat_screen(x0, x1, spec):
        m.box((x0 - 0.4, up, u0), (x1 + 0.4, up + 0.4, u1), 'black')
        m.flat_pic(x1, x0, u0 + 0.3, u1 - 0.3, up + 0.44, spec, glow=0.85)

    def name(x0, x1, z0, z1, y, text):
        m.box((x0, y, z0), (x1, y + 0.12, z1), 'plate')
        m.flat_pic(x1 - 0.1, x0 + 0.1, z0 + 0.1, z1 - 0.1, y + 0.14, plate(text))

    if kind == 'scope':
        flat_screen(13.0, 18.0, crt('scope', '', height=100, seed=3))
        flat_screen(5.5, 10.5, crt('bars', 'PWR', height=100, seed=9, color=(255, 176, 40)))
        flat_screen(-2.0, 3.0, crt('graph', 'SIG', height=100, seed=6))
        for cx, mats in ((11.75, ('lamp_green', 'lamp_amber')), (4.25, ('lamp_off', 'lamp_off'))):
            for i, mat in enumerate(mats):
                m.box((cx - 0.45, up, u0 + 1.0 + i * 2.4), (cx + 0.45, up + 0.5, u0 + 1.9 + i * 2.4), mat)
        if long_end == 'neg':
            m.key(5.0, k0 + 0.95, 7.6, 1.7, 'key_amber' if on else 'key', y=lo, down=pressed == 1, cid='screen_routes', value=1, legend='ROUTES')
            name(0.6, 9.4, k0 + 2.35, k1, lo, 'LAUNCH ROUTES')
        for cx, word in ((14.0, 'RANGE'),) if long_end == 'neg' else ((14.0, 'RANGE'), (8.0, 'GAIN'), (2.0, 'SWEEP')):
            m.knob(cx, k0 + 1.2, y=lo, r=1.0)
            name(cx - 2.2, cx + 2.2, k0 + 2.35, k1, lo, word)
        # a raised data keypad at the end that meets the other corner unit: the corner's seat looks straight at it
        kx = KEYPAD_X[long_end]
        m.box((kx, lo, k0 + 0.3), (kx + 3.3, lo + KEYPAD_TOP - 0.3, k0 + 2.6), 'housing_dark')
        for i in range(3):
            for j in range(2):
                m.box((kx + 0.35 + i * 0.95, lo + KEYPAD_TOP - 0.3, k0 + 0.55 + j * 1.0), (kx + 1.05 + i * 0.95, lo + KEYPAD_TOP, k0 + 1.25 + j * 1.0), 'key')
    elif kind == 'comm':
        m.box((12.0, up, u0), (18.4, up + 0.5, u1), 'steel_dark')
        m.box((12.6, up + 0.5, u0 + 0.3), (14.4, up + 1.4, u0 + 1.7), 'handset')
        m.box((12.6, up + 0.5, u1 - 1.7), (14.4, up + 1.4, u1 - 0.3), 'handset')
        m.box((12.9, up + 1.1, u0 + 0.5), (14.1, up + 1.9, u1 - 0.5), 'handset')
        for r in range(4):
            for c in range(3):
                m.box((15.4 + c * 0.9, up + 0.5, u0 + 0.4 + r * 1.15), (16.0 + c * 0.9, up + 0.9, u0 + 1.2 + r * 1.15), 'key')
        flat_screen(6.4, 10.6, crt('graph', 'COM', height=100, seed=4))
        m.box((-2.2, up, u0), (5.2, up + 0.3, u1), 'black')
        for i in range(5):
            m.box((-1.7 + i * 1.4, up + 0.3, u0 + 0.5), (-1.0 + i * 1.4, up + 0.5, u1 - 0.5), 'steel_dark')
        for i, mat in enumerate(('lamp_green', 'lamp_green', 'lamp_amber', 'lamp_off', 'lamp_off', 'lamp_off')):
            m.box((1.0 + i * 1.6 - 0.45, lo, k0 + 2.3), (1.0 + i * 1.6 + 0.45, lo + 0.5, k0 + 3.2), mat)
        name(0.2, 9.8, k0, k0 + 1.5, lo, 'LINE 1 2 3 4 5 6')
        for i, cx in enumerate((12.0, 14.0, 16.0)):
            m.toggle(cx, k0 + 2.2, y=lo, on=i == 1)
    else:
        m.lever(8.0, (u0 + u1) / 2 + 0.2, y=up, slide={0: 0.0, 1: 2.0, 2: -2.0}[pressed], height=3.8, cid_up='armament_deploy', cid_down='armament_recall')
        flat_screen(12.8, 18.2, crt('grid', 'BLDG', height=100, seed=11, color=(255, 176, 40)))
        m.box((-2.2, up, u0), (3.6, up + 0.3, u1), 'black')
        for i in range(4):
            m.box((-1.7 + i * 1.35, up + 0.3, u0 + 0.5), (-1.0 + i * 1.35, up + 0.45, u1 - 0.5), 'steel_dark')
        m.box((4.3, up, u1 - 1.2), (5.3, up + 0.5, u1 - 0.2), 'lamp_amber' if pressed == 1 else 'lamp_off', group='lever')
        m.box((4.3, up, u0 + 0.2), (5.3, up + 0.5, u0 + 1.2), 'lamp_amber' if pressed == 2 else 'lamp_off', group='lever')
        name(3.5, 12.5, k0 + 2.2, k1, lo, 'ARMAMENT BLDG')
        name(8.4, 16.0, k0, k0 + 1.6, lo, 'PUSH  DEPLOY')
        name(0.0, 7.6, k0, k0 + 1.6, lo, 'PULL  RECALL')
    return m


# ---- the commander's desk ---------------------------------------------------------------------------------------------

DESK_TOP = 15.0    # the desk's working face; its far edge is a coaming up to 16, the height of the wall it replaces


def commander(kind, pressed=0, on=False):
    """One of the three cells of the commander's desk on the tower (the commander at z < 0, the room beyond z = 16):
    'city' the city block's lever (pushed away = rise, pulled back = lower), 'mid' a situation screen and the desk's
    plate, 'lights' the room's light switch (ON stays: the block's POWERED) and the direct line's handset."""
    m = Model('commander_' + kind)
    m.box((0.5, 0, 2.5), (15.5, 1.2, 15.0), 'black')
    m.box((0, 1.2, 1.5), (16, 13.6, 16), 'housing')
    m.box((0, 13.6, 0.4), (16, DESK_TOP, 16), 'surface')
    m.box((0, 13.2, 0), (16, DESK_TOP + 0.2, 0.6), 'rubber')
    m.box((0, DESK_TOP, 13.6), (16, 16, 16), 'black')
    for x in (2, 6, 10, 14):
        m.box((x - 0.4, 3.0, 1.25), (x + 0.4, 12.0, 1.5), 'housing_dark')
    y = DESK_TOP

    def name(x0, x1, z0, z1, text, pad=1):
        m.box((x0, y, z0), (x1, y + 0.12, z1), 'plate')
        m.flat_pic(x1 - 0.1, x0 + 0.1, z0 + 0.1, z1 - 0.1, y + 0.14, plate(text, pad=pad))

    if kind == 'city':
        cx, cz = 4.6, 7.2
        m.lever(cx, cz, y=y, tilt={0: 0.0, 1: 22.5, 2: -22.5}[pressed], height=4.6, cid_up='city_rise', cid_down='city_lower')
        m.box((cx + 2.7, y, cz + 2.1), (cx + 3.6, y + 0.5, cz + 3.0), 'lamp_amber' if pressed == 1 else 'lamp_off', group='lever')
        m.box((cx + 2.7, y, cz - 3.0), (cx + 3.6, y + 0.5, cz - 2.1), 'lamp_amber' if pressed == 2 else 'lamp_off', group='lever')
        name(1.0, 15.0, 11.4, 12.7, 'TOKYO-3 CITY BLOCK')
        name(9.0, 14.6, 8.9, 10.1, '^ RISE')
        name(9.0, 15.0, 4.0, 5.2, 'v LOWER')
        m.box((9.4, y, 6.0), (14.6, y + 0.3, 8.0), 'black')
        for i in range(4):
            m.box((9.9 + i * 1.2, y + 0.3, 6.4), (10.5 + i * 1.2, y + 0.45, 7.6), 'steel_dark')
    elif kind == 'mid':
        m.box((2.6, y, 4.6), (13.4, y + 0.4, 12.4), 'black')
        m.flat_pic(13.0, 3.0, 5.0, 12.0, y + 0.44, crt('grid', 'NERV HQ', height=92, seed=31, color=(255, 176, 40), accent=(96, 255, 150)), glow=0.85)
        name(3.4, 12.6, 1.3, 3.3, 'COMMANDER', pad=2)
        for x in (1.2, 14.0):
            m.box((x, y, 6.0), (x + 0.8, y + 0.4, 6.8), 'lamp_green')
            m.box((x, y, 8.0), (x + 0.8, y + 0.4, 8.8), 'lamp_off')
    else:
        cx, cz = 11.0, 7.0
        m.box((cx - 1.8, y, cz - 1.8), (cx + 1.8, y + 0.4, cz + 1.8), 'steel_dark')
        m.box((cx - 0.8, y + 0.4, cz - 1.0), (cx + 0.8, y + 2.7, cz + 1.0), 'key', ('x', 22.5 if on else -22.5, (cx, y + 0.4, cz)), 'switch')
        m.box((cx + 2.4, y, cz - 0.5), (cx + 3.4, y + 0.5, cz + 0.5), 'lamp_green' if on else 'lamp_off', group='switch')
        name(8.0, 14.0, 9.6, 10.9, 'LIGHTS')
        m.box((2.0, y, 4.0), (7.0, y + 0.5, 11.6), 'steel_dark')
        m.box((2.6, y + 0.5, 4.4), (6.4, y + 1.6, 6.2), 'handset')
        m.box((2.6, y + 0.5, 9.4), (6.4, y + 1.6, 11.2), 'handset')
        m.box((3.2, y + 1.2, 4.8), (5.8, y + 2.0, 10.8), 'handset')
        m.controls.append({'id': 'command_lights', 'pressed': 1, 'box': [cx - 1.8, y, cz - 1.8, cx + 1.8, y + 3.0, cz + 1.8], 'turn': None})
    return m


# ---- other fittings -------------------------------------------------------------------------------------------------

SEAT_TOP = 4.0     # the cushion: a seated figure's soles are 4 under it (thigh 6 forward, shin 6 down), so flat on the floor
SEAT_PULL = 1.0    # a corner unit's seat stands this far from its cell's middle towards the unit


def seat(diagonal=False):
    """Operator seat: the sitter faces +z (towards the desk), hips over the cell's middle. Low, so that a figure of the
    game's proportions sits with its feet on the floor and its knees stop short of the desk's edge; no arm rests, the
    arms hang where they would be. diagonal: the seat of a 45 degree corner unit; the whole model is turned as those
    are (so no element of it has a turn of its own: its foot is one plate, not the two crossed ones)."""
    m = Model('seat_diag' if diagonal else 'seat')
    # (a corner unit's working shelf lies further from its cell's middle than a straight desk's: its seat is pulled in)
    d = SEAT_PULL if diagonal else 0.0
    m.box((4.0, 0, 4.4 + d), (12.0, 0.6, 12.4 + d), 'steel_dark')
    if not diagonal:
        m.box((4.0, 0, 4.4), (12.0, 0.6, 12.4), 'steel_dark', ('y', 45.0, (8.0, 0.0, 8.4)))
    m.box((7.0, 0.6, 7.4 + d), (9.0, 2.2, 9.4 + d), 'steel')
    m.box((3.2, 2.2, 5.2 + d), (12.8, SEAT_TOP, 12.0 + d), 'seat')
    m.box((3.2, SEAT_TOP - 0.2, 11.5 + d), (12.8, SEAT_TOP + 0.05, 12.0 + d), 'seat_trim')
    m.box((3.6, SEAT_TOP, 3.4 + d), (12.4, 14.0, 5.2 + d), 'seat')
    m.box((4.4, 14.0, 3.5 + d), (11.6, 14.7, 5.1 + d), 'seat_trim')
    m.box((7.2, 1.4, 2.8 + d), (8.8, 10.0, 3.4 + d), 'steel')
    m.box((7.2, 1.4, 3.4 + d), (8.8, 2.2, 7.4 + d), 'steel')
    return m


def rail():
    """Deck guard rail along x on the outer edge of its cell: the bars as the body, a post at each end as a group."""
    m = Model('rail')
    for group, x in (('post_a', 0.0), ('post_b', 14.4)):
        m.box((x, 0, 13.4), (x + 1.6, 16.5, 15.0), 'steel_dark', group=group)
        m.box((x - 0.2, 16.5, 13.2), (x + 1.8, 17.1, 15.2), 'black', group=group)
    m.box((0, 14.6, 13.7), (16, 15.8, 14.7), 'steel')
    m.box((0, 7.6, 13.8), (16, 8.6, 14.6), 'steel')
    m.box((0, 0, 14.0), (16, 2.6, 14.5), 'steel_dark')
    for x in range(0, 16, 4):
        m.box((x, 0.6, 13.9), (x + 2, 2.0, 14.0), 'hazard')
    return m


def gate(opened=False):
    """The rail's gate at a ladder head: hung on a post at the x = 0 end; open, it stands out over the ladder head."""
    m = Model('gate')
    m.box((0.0, 0, 13.4), (1.6, 16.5, 15.0), 'steel_dark')
    m.box((-0.2, 16.5, 13.2), (1.8, 17.1, 15.2), 'black')
    for y0, y1, mat in ((14.6, 15.8, 'steel'), (7.6, 8.6, 'steel'), (0.4, 2.6, 'hazard')):
        if opened:
            m.box((0.3, y0, 15.0), (1.3, y1, 29.0), mat)      # swung out over the ladder head, clear of the walkway
        else:
            m.box((1.6, y0, 13.7), (16, y1, 14.7), mat)
    if not opened:
        m.box((14.6, 7.0, 13.5), (16, 16.2, 14.9), 'steel_dark')
    return m


def hatch(opened=False):
    """Service hatch over a ladder head. Shut it lies on the floor; open it stands against the +z side of its cell
    (authored for the trapdoor's facing = north, as the game's own trapdoor models are)."""
    m = Model('hatch')

    def box(lo, hi, mat):
        if opened:      # the plate turned up about its +z edge: what was height becomes depth from that side
            lo, hi = (lo[0], 16 - hi[2], 16 - hi[1]), (hi[0], 16 - lo[2], 16 - lo[1])
        m.box(lo, hi, mat)

    box((0.4, 0, 0.4), (15.6, 1.4, 15.6), 'steel_dark')
    for a, b in (((0.4, 0.4), (15.6, 1.6)), ((0.4, 14.4), (15.6, 15.6)), ((0.4, 1.6), (1.6, 14.4)), ((14.4, 1.6), (15.6, 14.4))):
        box((a[0], 1.4, a[1]), (b[0], 1.55, b[1]), 'hazard')
    for x in range(3, 13, 3):
        for z in range(3, 13, 3):
            box((x, 1.4, z), (x + 1.4, 1.6, z + 0.5), 'steel')
    box((6.2, 1.4, 11.2), (9.8, 2.1, 12.0), 'black')
    box((1.0, 1.4, 2.0), (2.2, 2.0, 5.0), 'steel')
    box((1.0, 1.4, 11.0), (2.2, 2.0, 14.0), 'steel')
    return m


def rack(kind, seed=0):
    """Rear wall equipment (a full cell). The face looks at the operator (towards -z), as the consoles' insides do."""
    m = Model('rack_' + kind + ('_%d' % seed if kind == 'annunciator' else ''))
    m.box((0, 0, 1.6), (16, 16, 16), 'housing_dark')
    for lo, hi in (((0, 0, 0.6), (16, 1, 1.6)), ((0, 15, 0.6), (16, 16, 1.6)), ((0, 1, 0.6), (1, 15, 1.6)), ((15, 1, 0.6), (16, 15, 1.6))):
        m.box(lo, hi, 'housing')
    if kind == 'annunciator':
        rnd = random.Random(seed)
        for r in range(3):
            for c in range(4):
                x, y = 1.9 + c * 3.2, 2.2 + r * 4.3
                state = rnd.choice(('lamp_off', 'lamp_off', 'lamp_amber', 'lamp_green', 'lamp_off', 'lamp_green'))
                if (seed, r, c) == (1, 2, 1):
                    state = 'lamp_red'
                m.box((x - 0.2, y - 0.2, 1.1), (x + 2.8, y + 3.4, 1.6), 'black')
                m.box((x, y + 1.3, 0.9), (x + 2.6, y + 3.2, 1.3), state)
                m.box((x, y, 1.0), (x + 2.6, y + 1.1, 1.3), 'plate')
    elif kind == 'breaker':
        for r in range(2):
            for c in range(4):
                x, y = 2.4 + c * 3.1, 3.0 + r * 6.2
                m.box((x - 0.3, y - 0.3, 1.2), (x + 2.2, y + 4.3, 1.6), 'steel_dark')
                up = (r + c + seed) % 3 != 0
                m.box((x + 0.55, y + (2.2 if up else 0.6), 0.2), (x + 1.35, y + (3.4 if up else 1.8), 1.2), 'key' if up else 'key_red')
                m.box((x, y + 4.5, 1.2), (x + 1.9, y + 5.3, 1.5), 'plate')
        m.box((6.6, 0, 0.0), (9.4, 2.0, 1.6), 'conduit')
    elif kind == 'magi':
        for c, name in enumerate(('MAGI-1', 'MAGI-2', 'MAGI-3')):
            x = 1.7 + c * 4.4
            m.box((x - 0.25, 5.8, 1.1), (x + 4.05, 14.2, 1.6), 'black')
            m.wall_pic(x + 3.8, x, 6.0, 13.9, 1.05, crt('list', name[-1], height=124, seed=c + 20, color=(255, 176, 40)), glow=0.85)
            m.box((x, 3.3, 1.2), (x + 3.8, 5.6, 1.6), 'plate')
            m.wall_pic(x + 3.75, x + 0.05, 3.4, 5.5, 1.16, plate(name, pad=2))
            m.box((x + 1.4, 1.5, 0.9), (x + 2.4, 2.5, 1.6), ('lamp_green', 'lamp_green', 'lamp_amber')[c])
    elif kind == 'trunk':
        for x, w, mat in ((2.2, 3.0, 'conduit'), (6.4, 2.2, 'steel_dark'), (9.6, 1.6, 'conduit'), (12.0, 2.4, 'conduit')):
            m.box((x, 0, -0.6 - w * 0.3), (x + w, 16, 1.6), mat)
        for y in (2.4, 12.4):
            m.box((1.4, y, -1.8), (15.0, y + 1.2, 1.6), 'steel')
        m.box((5.6, 6.6, -1.4), (10.2, 9.6, 1.6), 'hazard')
    elif kind == 'comm':
        m.box((1.8, 8.4, 1.1), (9.4, 14.2, 1.6), 'black')
        for i in range(5):
            m.box((2.3, 9.0 + i * 1.05, 0.95), (8.9, 9.5 + i * 1.05, 1.2), 'steel_dark')
        m.box((10.6, 3.0, 0.9), (14.2, 14.0, 1.6), 'steel_dark')
        m.box((11.2, 3.6, 0.0), (13.6, 5.8, 0.9), 'handset')
        m.box((11.2, 11.2, 0.0), (13.6, 13.4, 0.9), 'handset')
        m.box((11.7, 4.2, -0.6), (13.1, 12.8, 0.3), 'handset')
        for r in range(4):
            for c in range(3):
                m.box((2.4 + c * 2.2, 2.0 + r * 1.5, 0.8), (4.0 + c * 2.2, 3.0 + r * 1.5, 1.6), 'key')
    return m


# ---- textures: one unique patch a face, packed into sheets ------------------------------------------------------------------

DENSITY = 4          # texels a sixteenth on a plain face (64 a block); a face under a picture takes the picture's
PAD, GRID = 2, 4     # every patch has its edge repeated PAD texels round it and sits on a GRID, so mip levels 1-2 stay clean


def tone(col, k, add=0):
    return tuple(int(max(0, min(255, round(c * k + add)))) for c in col)


def paint(mat, w, h, seed):
    """The patch of one face: the material's colour with a little grain and an edge, so boxes read as made parts."""
    col, glow, alpha, style = MAT[mat]
    rng = np.random.default_rng(seed)
    a = np.empty((h, w, 3), np.float32)
    a[:] = col
    if style == 'paint':
        a += rng.normal(0, 2.2, (h, w, 1))
    elif style == 'brushed':
        a += rng.normal(0, 4.0, (h, 1, 1)) + rng.normal(0, 1.5, (h, w, 1))
    elif style == 'ribbed':
        if w >= h:
            a *= (0.82 + 0.3 * (np.arange(h) % 4 < 2))[:, None, None]
        else:
            a *= (0.82 + 0.3 * (np.arange(w) % 4 < 2))[None, :, None]
    elif style == 'fabric':
        a += rng.normal(0, 3.5, (h, w, 1))
    elif style == 'cap':
        a += rng.normal(0, 1.2, (h, w, 1))
    elif style == 'lens':
        yy, xx = np.mgrid[0:h, 0:w]
        r = np.hypot((xx - (w - 1) / 2) / max(1, w / 2), (yy - (h - 1) / 2) / max(1, h / 2))
        a *= (1.12 - 0.34 * np.clip(r, 0, 1) ** 2)[:, :, None]
    elif style == 'hazard':
        yy, xx = np.mgrid[0:h, 0:w]
        a[((xx + yy) // 3) % 2 == 1] = (26, 26, 28)
    elif style == 'flat':
        a += rng.normal(0, 1.0, (h, w, 1))
    if style in ('paint', 'cap', 'brushed', 'fabric', 'flat', 'guard') and w >= 6 and h >= 6:
        lift, drop = ((1.16, 10), (0.74, 0)) if style != 'flat' else ((1.0, 13), (0.8, -2))
        a[0, :] = a[0, :] * lift[0] + lift[1]
        a[:, 0] = a[:, 0] * lift[0] + lift[1]
        a[-1, :] = a[-1, :] * drop[0] + drop[1]
        a[:, -1] = a[:, -1] * drop[0] + drop[1]
    elif w >= 3 and h >= 3 and style in ('paint', 'cap', 'brushed'):
        a[-1, :] *= 0.84
        a[:, -1] *= 0.84
    if style == 'paint' and mat.startswith('housing') and w >= 36 and h >= 36:
        # a pressed panel: a dark line three texels in, a light one inside it below and to the right, a screw a corner
        for (y0, y1, x0, x1), k in (((3, 4, 3, w - 3), 0.8), ((h - 4, h - 3, 3, w - 3), 0.8), ((3, h - 3, 3, 4), 0.8), ((3, h - 3, w - 4, w - 3), 0.8),
                                     ((h - 5, h - 4, 4, w - 4), 1.08), ((4, h - 4, w - 5, w - 4), 1.08)):
            a[y0:y1, x0:x1] *= k
        for y, x in ((6, 6), (6, w - 8), (h - 8, 6), (h - 8, w - 8)):
            a[y:y + 2, x:x + 2] *= 0.6
            a[y, x] *= 2.0
    im = Image.fromarray(np.clip(a, 0, 255).astype(np.uint8), 'RGB').convert('RGBA')
    if style == 'guard':
        al = np.full((h, w), int(alpha * 255), np.uint8)
        al[0, :] = al[-1, :] = al[:, 0] = al[:, -1] = 215
        im.putalpha(Image.fromarray(al, 'L'))
    return im


class Sheets:
    """Patches packed on shelves into square power-of-two sheets (a sprite of any other size would cost the whole block
    atlas its mip levels). One kind of sheet for opaque faces, one for the translucent guard."""

    def __init__(self, size=1024):
        self.size = size
        self.sheets = {}       # kind -> [(image, cursor state)]
        self.seen = {}         # patch digest -> (kind, sheet index, x, y, w, h)

    def add(self, kind, im):
        digest = hashlib.sha1(kind.encode() + im.tobytes() + bytes(im.size)).hexdigest()
        if digest in self.seen:
            return self.seen[digest]
        w, h = im.size
        aw, ah = -(-(w + 2 * PAD) // GRID) * GRID, -(-(h + 2 * PAD) // GRID) * GRID
        pages = self.sheets.setdefault(kind, [])
        for index, page in enumerate(pages):
            spot = self.fit(page, aw, ah)
            if spot:
                break
        else:
            pages.append({'image': Image.new('RGBA', (self.size, self.size), (60, 64, 62, 255 if kind == 'sheet' else 0)), 'shelves': []})
            index, page = len(pages) - 1, pages[-1]
            spot = self.fit(page, aw, ah)
        x, y = spot[0] + PAD, spot[1] + PAD
        big = np.pad(np.asarray(im), ((PAD, PAD), (PAD, PAD), (0, 0)), mode='edge')      # the edges repeated outwards
        page['image'].paste(Image.fromarray(big, 'RGBA'), (x - PAD, y - PAD))
        self.seen[digest] = (kind, index, x, y, w, h)
        return self.seen[digest]

    def fit(self, page, aw, ah):
        for shelf in page['shelves']:
            if shelf['h'] >= ah and shelf['h'] <= ah * 1.4 + 4 and shelf['x'] + aw <= self.size:
                shelf['x'] += aw
                return shelf['x'] - aw, shelf['y']
        top = sum(s['h'] for s in page['shelves'])
        if top + ah > self.size or aw > self.size:
            return None
        page['shelves'].append({'y': top, 'h': ah, 'x': aw})
        return 0, top

    def name(self, kind, index):
        return '%s%d' % (kind, index)

    def save(self, folder):
        folder.mkdir(parents=True, exist_ok=True)
        out = []
        for kind, pages in self.sheets.items():
            for index, page in enumerate(pages):
                used = sum(s['h'] for s in page['shelves'])
                size = self.size
                while size // 2 >= 16 and used <= size // 2 and all(s['x'] <= size // 2 for s in page['shelves']):
                    size //= 2
                page['final'] = size
                page['image'].crop((0, 0, size, size)).save(folder / (self.name(kind, index) + '.png'), optimize=True)
                out.append((self.name(kind, index), size, used))
        return out


# ---- writing a block model ---------------------------------------------------------------------------------------------------

FACES = ('down', 'up', 'north', 'south', 'west', 'east')
# face -> (axis of its plane, +1 if on the high side, the axes its texture's u and v run along and their signs)
FACE_FRAME = {'up': (1, 1, (0, 1), (2, 1)), 'down': (1, 0, (0, 1), (2, -1)), 'north': (2, 0, (0, -1), (1, -1)),
              'south': (2, 1, (0, 1), (1, -1)), 'west': (0, 0, (2, 1), (1, -1)), 'east': (0, 1, (2, -1), (1, -1))}


def covered(box, face, others):
    """True when another opaque box with the same turn lies flat against the whole of this face."""
    _, lo, hi, _, turn, _ = box
    axis, high, _, _ = FACE_FRAME[face]
    plane = hi[axis] if high else lo[axis]
    rest = [i for i in range(3) if i != axis]
    for other in others:
        if other is box or other[4] != turn or MAT[other[3]][2] < 1:
            continue
        olo, ohi = other[1], other[2]
        beyond = (olo[axis] <= plane + 1e-6 and ohi[axis] > plane + 1e-6) if high else (ohi[axis] >= plane - 1e-6 and olo[axis] < plane - 1e-6)
        if beyond:
            if all(olo[i] <= lo[i] + 1e-6 and ohi[i] >= hi[i] - 1e-6 for i in rest):
                return True
    return False


def host_face(pic, boxes):
    """The box face a picture lies on: the same turn, its plane just under (or behind) the picture, round the picture."""
    _, kind, rect, plane, _, _, turn, group = pic
    best = None
    for box in boxes:
        _, lo, hi, _, bturn, bgroup = box
        if bturn != turn or bgroup != group:
            continue
        if kind == 'flat':
            gap = plane - hi[1]
            inside = lo[0] - 0.06 <= rect[0] and rect[1] <= hi[0] + 0.06 and lo[2] - 0.06 <= rect[2] and rect[3] <= hi[2] + 0.06
        else:
            gap = lo[2] - plane
            inside = lo[0] - 0.06 <= rect[0] and rect[1] <= hi[0] + 0.06 and lo[1] - 0.06 <= rect[2] and rect[3] <= hi[1] + 0.06
        if inside and -0.01 <= gap <= 0.6 and (best is None or gap < best[0]):
            best = (gap, box)
    return best[1] if best else None


def r4(v):
    v = round(float(v), 4)
    return int(v) if v == int(v) else v


def model_json(model, groups, sheets, occluders=(), whole=None, cull=True):
    """One model file: the parts of the given groups. occluders: the body's boxes, for a state model, so that faces the
    body hides are left out. whole: every element takes this turn about the cell's centre (the 45 degree units)."""
    boxes = [p for p in model.parts if p[0] == 'box' and p[5] in groups]
    pics = [p for p in model.parts if p[0] == 'pic' and p[7] in groups]
    hosts = {}
    for pic in pics:
        box = host_face(pic, boxes)
        if box is None:
            raise SystemExit('%s: a picture has no face to lie on: %r' % (model.name, pic[:4]))
        hosts.setdefault((id(box), 'up' if pic[1] == 'flat' else 'north'), []).append(pic)
    others = list(boxes) + [p for p in occluders if p not in boxes]
    elements, textures = [], {}
    for box in boxes:
        _, lo, hi, mat, turn, _ = box
        if min(hi[i] - lo[i] for i in range(3)) < 0.01:
            continue
        colour, glow, alpha, style = MAT[mat]
        kind = 'guard' if alpha < 1 else 'sheet'
        faces, lit = {}, False
        for face in FACES:
            axis, high, (ua, us), (va, vs) = FACE_FRAME[face]
            on = hosts.get((id(box), face), [])
            if not on and covered(box, face, others):
                continue
            wu, hu = hi[ua] - lo[ua], hi[va] - lo[va]
            if on:
                # the patch takes the first picture's texel size; the picture's left is at the larger x and its top
                # at the larger z (flat, drawn turned half round below) or the larger y (wall, as the north face has it)
                first = on[0]
                image = realise(first[4], first[2][1] - first[2][0], first[2][3] - first[2][2])
                dx, dy = image.size[0] / (first[2][1] - first[2][0]), image.size[1] / (first[2][3] - first[2][2])
                w, h = max(2, int(round(wu * dx))), max(2, int(round(hu * dy)))
                patch = paint(mat, w, h, seed=zlib.crc32(('%s %d %d' % (mat, w, h)).encode()))
                for pic in on:
                    im = image if pic is first else realise(pic[4], pic[2][1] - pic[2][0], pic[2][3] - pic[2][2])
                    pw, ph = max(1, int(round((pic[2][1] - pic[2][0]) * dx))), max(1, int(round((pic[2][3] - pic[2][2]) * dy)))
                    if im.size != (pw, ph):
                        im = im.resize((pw, ph), Image.LANCZOS)
                    top = hi[2] if pic[1] == 'flat' else hi[1]
                    patch.paste(im, (int(round((hi[0] - pic[2][1]) * dx)), int(round((top - pic[2][3]) * dy))))
                emit = glow >= 0.5 or max(p[5] for p in on) >= 0.5
            else:
                w, h = max(2, int(round(wu * DENSITY))), max(2, int(round(hu * DENSITY)))
                patch = paint(mat, w, h, seed=zlib.crc32(('%s %d %d' % (mat, w, h)).encode()))
                emit = glow >= 0.5
            _, page, x, y, w, h = sheets.add(kind, patch)
            ref = sheets.name(kind, page)
            textures[ref] = True
            entry = {'uv': (ref, x, y, x + w, y + h), 'texture': '#' + ref}
            if face == 'up':
                entry['rotation'] = 180
            if emit:
                entry['forge_data'] = {'block_light': 15, 'sky_light': 15}
                lit = True
            if cull and turn is None and whole is None:
                plane = hi[axis] if high else lo[axis]
                rest = [i for i in range(3) if i != axis]
                if abs(plane - (16 if high else 0)) < 1e-6 and all(lo[i] >= -1e-6 and hi[i] <= 16 + 1e-6 for i in rest):
                    entry['cullface'] = face
            faces[face] = entry
        if not faces:
            continue
        element = {'from': [r4(v) for v in lo], 'to': [r4(v) for v in hi]}
        if turn is not None:
            element['rotation'] = {'origin': [r4(v) for v in turn[2]], 'axis': turn[0], 'angle': turn[1]}
        elif whole is not None:
            element['rotation'] = {'origin': [8, 8, 8], 'axis': 'y', 'angle': whole}
        if lit:
            element['shade'] = False
        element['faces'] = faces
        elements.append(element)
    return {'elements': elements, 'sheets': sorted(textures), 'translucent': any(MAT[b[3]][2] < 1 for b in boxes)}


def finish(models, sheets, pages):
    """Turns the patches' texel places into the 0..16 numbers a model file holds, once the sheets' sizes are known."""
    size = {name: s for name, s, _ in pages}
    out = {}
    for name, m in models.items():
        elements = []
        for e in m['elements']:
            faces = {}
            for face, f in e['faces'].items():
                ref, x0, y0, x1, y1 = f['uv']
                k = 16.0 / size[ref]
                g = dict(f)
                g['uv'] = [r4(x0 * k), r4(y0 * k), r4(x1 * k), r4(y1 * k)]
                faces[face] = g
            elements.append(dict(e, faces=faces))
        textures = {'particle': '%s:block/deck/particle' % MOD}
        textures.update({ref: '%s:block/deck/%s' % (MOD, ref) for ref in m['sheets']})
        out[name] = {'parent': 'minecraft:block/block', 'ambientocclusion': False,
                     'render_type': 'minecraft:translucent' if m['translucent'] else 'minecraft:solid', 'textures': textures, 'elements': elements}
    return out


# ---- the blocks ------------------------------------------------------------------------------------------------------------------

FACINGS = (('south', 0), ('west', 90), ('north', 180), ('east', 270))
# straight console: what the crosshair takes hold of follows the visible desk; what bodies meet is a wall as high as a
# fence, since a desk of 0.58 could be stepped onto and the far side is a fall
CONSOLE_OUTLINE = [[0, 0, 0.6, 16, 9.6, 4.6], [0, 0, 4.6, 16, 11.4, 8.6], [0, 0, 8.6, 16, 13.2, 13], [0, 2.5, 13, 16, 11.6, 14.5]]
CONSOLE_COLLISION = [[0, 0, 0.6, 16, 24, 13]]
# a 45 degree unit as authored (outer side south-east): steps along the diagonal x + z = 13.7
CORNER_OUTLINE = [[x0, 0, max(0.0, 11.7 - x0), x0 + 4, 13.2, 16] for x0 in (0, 4, 8, 12)]
CORNER_COLLISION = [[x0, 0, max(0.0, 11.7 - x0), x0 + 4, 24, 16] for x0 in (0, 4, 8, 12)]


def multipart(parts):
    """parts: [(model name, {property: value} or None)] -> a multipart block state with the four facings."""
    rows = []
    for name, when in parts:
        for facing, y in FACINGS:
            cond = {'facing': facing}
            cond.update(when or {})
            apply = {'model': '%s:block/deck/%s' % (MOD, name)}
            if y:
                apply['y'] = y
            rows.append({'when': cond, 'apply': apply})
    return {'multipart': rows}


def build():
    sheets = Sheets()
    models, states, parts, items = {}, {}, {}, {}

    def emit(name, model, groups, body=None, whole=None):
        occluders = [p for p in body.parts if p[0] == 'box' and p[5] == 'body'] if body else ()
        models[name] = model_json(model, groups, sheets, occluders, whole)

    def controls_of(model, whole=None):
        out = []
        for c in model.controls:
            row = {'id': c['id'], 'pressed': c['pressed'], 'box': [r4(v) for v in c['box']]}
            if c['turn']:
                row['turn'] = [c['turn'][0], c['turn'][1], [r4(v) for v in c['turn'][2]]]
            if whole:
                row['whole'] = whole
            out.append(row)
        return out

    ends = {'recover': {2: ('right', None), 1: (None, None), 0: ('left', 'left')}, 'launch': {2: ('left', None), 1: (None, None), 0: ('right', 'right')}}
    for kind, make, key_count in (('recover', recover_strip, 2), ('launch', launch_strip, 3)):
        base = make(1)
        for p in range(key_count + 1):
            emit('%s_keys_%d' % (kind, p), make(1, pressed=p), ('keys',), base)
        for s in range(4):
            emit('%s_lamps_%d' % (kind, s), make(1, status=s), ('lamps',), base)
        if kind == 'recover':
            emit('recover_guard_shut', make(1), ('guard',))
            emit('recover_guard_open', make(1, pressed=1), ('guard',))
        for v in (0, 1, 2):
            end, post = ends[kind][v]
            body = make(v, end=end, post=post)
            name = '%s_%02d' % (kind, v)
            emit(name + '_body', body, ('body',))
            rows = [(name + '_body', None)]
            idle = '|'.join(str(p) for p in range(4) if p == 0 or p > key_count)
            rows += [('%s_keys_%d' % (kind, p), {'pressed': idle if p == 0 else str(p)}) for p in range(key_count + 1)]
            rows += [('%s_lamps_%d' % (kind, s), {'status': str(s)}) for s in range(4)]
            if kind == 'recover':
                rows += [('recover_guard_open', {'pressed': '1'}), ('recover_guard_shut', {'pressed': '0|2|3'})]
            states['deck_' + name] = multipart(rows)
            items['deck_' + name] = name + '_body'
            parts['deck_' + name] = {'kind': 'console', 'role': kind, 'unit': v, 'outline': CONSOLE_OUTLINE, 'collision': CONSOLE_COLLISION, 'controls': controls_of(body)}
    for i in range(5):
        end = {0: 'right', 4: 'left'}.get(i)
        body = display_strip(i, end=end, post=end)
        name = 'display_%d' % (i + 1)
        emit(name + '_body', body, ('body',))
        rows = [(name + '_body', None)]
        for on in (0, 1):
            emit('%s_screen_%d' % (name, on), display_strip(i, on=bool(on)), ('screen',), body)
            rows.append(('%s_screen_%d' % (name, on), {'status': '1|2|3' if on else '0'}))
            for p in (0, 1):
                emit('%s_key_%d_%d' % (name, on, p), display_strip(i, on=bool(on), pressed=p), ('keys',), body)
                rows.append(('%s_key_%d_%d' % (name, on, p), {'status': '1|2|3' if on else '0', 'pressed': '1' if p else '0|2|3'}))
        states['deck_' + name] = multipart(rows)
        items['deck_' + name] = name + '_body'
        parts['deck_' + name] = {'kind': 'console', 'role': 'display', 'unit': i, 'outline': CONSOLE_OUTLINE, 'collision': CONSOLE_COLLISION, 'controls': controls_of(body)}
    for kind, long_end in (('scope', 'neg'), ('scope', 'pos'), ('comm', 'pos'), ('armament', 'neg')):
        body = corner(kind, long_end)
        name = body.name
        keyed = bool(body.controls)
        emit(name + ('_body' if keyed else ''), body, ('body',), whole=45)
        entry = {'kind': 'console' if keyed else 'part', 'role': kind, 'outline': CORNER_OUTLINE, 'collision': CORNER_COLLISION, 'controls': controls_of(body, 45)}
        if kind == 'scope':
            # (no key of the game's: where the corner's operator puts his hands. The box of its keys, turned 45 as the unit is)
            kx, k0 = KEYPAD_X[long_end], 0.9 + CORNER_SHIFT
            entry['keypad'] = [r4(v) for v in (kx + 0.35, 9.6 + KEYPAD_TOP - 0.3, k0 + 0.55, kx + 2.95, 9.6 + KEYPAD_TOP, k0 + 2.25)]
        if kind == 'armament':
            # The lever stands above the desk: without a box of its own a look at its knob passes over the block.
            entry['outline'] = CORNER_OUTLINE + [[9.0, 12, 9.0, 16, 17.4, 16]]
            rows = [(name + '_body', None)]
            for p in (0, 1, 2):
                emit('%s_lever_%d' % (name, p), corner(kind, long_end, pressed=p), ('lever',), body, whole=45)
                rows.append(('%s_lever_%d' % (name, p), {'pressed': '0|3' if p == 0 else str(p)}))
            states['deck_' + name] = multipart(rows)
            items['deck_' + name] = name + '_body'
        elif keyed:
            rows = [(name + '_body', None)]
            for on in (0, 1):
                for p in (0, 1):
                    emit('%s_key_%d_%d' % (name, on, p), corner(kind, long_end, pressed=p, on=bool(on)), ('keys',), body, whole=45)
                    rows.append(('%s_key_%d_%d' % (name, on, p), {'status': '1|2|3' if on else '0', 'pressed': '1' if p else '0|2|3'}))
            states['deck_' + name] = multipart(rows)
            items['deck_' + name] = name + '_body'
        else:
            states['deck_' + name] = multipart([(name, None)])
            items['deck_' + name] = name
        parts['deck_' + name] = entry
    # the commander's desk: what stands above its top needs a box of its own to be looked at
    desk = [[0, 0, 0, 16, 16, 16]]
    body = commander('city')
    emit('commander_city_body', body, ('body',))
    rows = [('commander_city_body', None)]
    for p in (0, 1, 2):
        emit('commander_city_lever_%d' % p, commander('city', pressed=p), ('lever',), body)
        rows.append(('commander_city_lever_%d' % p, {'pressed': '0|3' if p == 0 else str(p)}))
    states['deck_commander_city'] = multipart(rows)
    items['deck_commander_city'] = 'commander_city_body'
    parts['deck_commander_city'] = {'kind': 'console', 'role': 'city', 'outline': desk + [[2.2, 16, 3.6, 7.0, 21.2, 10.8]], 'collision': desk, 'controls': controls_of(body)}
    body = commander('lights')
    emit('commander_lights_body', body, ('body',))
    rows = [('commander_lights_body', None)]
    for on in (0, 1):
        emit('commander_lights_switch_%d' % on, commander('lights', on=bool(on)), ('switch',), body)
        rows.append(('commander_lights_switch_%d' % on, {'powered': 'true' if on else 'false'}))
    states['deck_commander_lights'] = multipart(rows)
    items['deck_commander_lights'] = 'commander_lights_body'
    parts['deck_commander_lights'] = {'kind': 'console', 'role': 'lights', 'outline': desk + [[9.0, 16, 5.0, 13.0, 18.4, 9.0]], 'collision': desk, 'controls': controls_of(body)}
    emit('commander_mid', commander('mid'), ('body',))
    states['deck_commander_mid'] = multipart([('commander_mid', None)])
    items['deck_commander_mid'] = 'commander_mid'
    parts['deck_commander_mid'] = {'kind': 'part', 'outline': desk, 'collision': desk, 'controls': []}
    # seat, rail, gate, hatch, racks
    emit('seat', seat(), ('body',))
    states['deck_seat'] = multipart([('seat', None)])
    items['deck_seat'] = 'seat'
    seat_boxes = [[3, 0, 4.2, 13, SEAT_TOP, 12.4], [3.4, SEAT_TOP, 2.8, 12.6, 14.7, 5.4]]
    parts['deck_seat'] = {'kind': 'seat', 'outline': seat_boxes, 'collision': seat_boxes, 'controls': []}
    # The corner units' seat faces along the diagonal (FACING turned 45 degrees, as those units are): its cushion is
    # the same square turned, its back a stair of three boxes across the corner behind the sitter.
    emit('seat_diag', seat(True), ('body',), whole=45)
    states['deck_seat_diag'] = multipart([('seat_diag', None)])
    items['deck_seat_diag'] = 'seat_diag'
    pull = r4(SEAT_PULL * 0.70711)
    diag_boxes = [[r4(a + pull), b, r4(c + pull), r4(d + pull), e, r4(f + pull)] for a, b, c, d, e, f in (
        (3.4, 0, 3.4, 13.4, SEAT_TOP, 13.4), (1.2, SEAT_TOP, 5.6, 4.2, 14.7, 8.9), (3.4, SEAT_TOP, 3.4, 6.5, 14.7, 6.5), (5.6, SEAT_TOP, 1.2, 8.9, 14.7, 4.2))]
    parts['deck_seat_diag'] = {'kind': 'seat', 'outline': diag_boxes, 'collision': diag_boxes, 'controls': [], 'pull': SEAT_PULL}
    r = rail()
    emit('rail', r, ('body',))
    emit('rail_post_a', r, ('post_a',))
    emit('rail_post_b', r, ('post_b',))
    states['deck_rail'] = multipart([('rail', None), ('rail_post_a', {'post': '1|3'}), ('rail_post_b', {'post': '2|3'})])
    items['deck_rail'] = 'rail'
    parts['deck_rail'] = {'kind': 'rail', 'outline': [[0, 0, 13.2, 16, 17.1, 15.2]], 'collision': [[0, 0, 13.2, 16, 24, 15.2]], 'controls': []}
    emit('gate_shut', gate(False), ('body',))
    emit('gate_open', gate(True), ('body',))
    states['deck_gate'] = multipart([('gate_shut', {'open': 'false'}), ('gate_open', {'open': 'true'})])
    items['deck_gate'] = 'gate_shut'
    parts['deck_gate'] = {'kind': 'gate', 'outline': [[0, 0, 13.2, 16, 17.1, 15.2]], 'collision': [[0, 0, 13.2, 16, 24, 15.2]],
                          'outline_open': [[0, 0, 13.2, 1.8, 17.1, 16]], 'collision_open': [[0, 0, 13.2, 1.8, 24, 15.2]], 'controls': []}
    emit('hatch_shut', hatch(False), ('body',))
    emit('hatch_open', hatch(True), ('body',))
    rows = []
    for facing, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
        for opened in (False, True):
            apply = {'model': '%s:block/deck/hatch_%s' % (MOD, 'open' if opened else 'shut')}
            if y:
                apply['y'] = y
            rows.append({'when': {'facing': facing, 'open': str(opened).lower()}, 'apply': apply})
    states['deck_hatch'] = {'multipart': rows}
    items['deck_hatch'] = 'hatch_shut'
    for kind in ('breaker', 'magi', 'comm', 'trunk'):
        emit('rack_' + kind, rack(kind), ('body',))
        states['deck_rack_' + kind] = multipart([('rack_' + kind, None)])
        items['deck_rack_' + kind] = 'rack_' + kind
        parts['deck_rack_' + kind] = {'kind': 'part', 'outline': [[0, 0, 0.6, 16, 16, 16]], 'collision': [[0, 0, 0.6, 16, 16, 16]], 'controls': []}
    for seed in range(3):
        emit('rack_annunciator_%d' % seed, rack('annunciator', seed), ('body',))
    states['deck_rack_annunciator'] = {'variants': {'facing=%s' % facing: [dict({'model': '%s:block/deck/rack_annunciator_%d' % (MOD, seed)}, **({'y': y} if y else {})) for seed in range(3)]
                                                    for facing, y in FACINGS}}
    items['deck_rack_annunciator'] = 'rack_annunciator_0'
    parts['deck_rack_annunciator'] = {'kind': 'part', 'outline': [[0, 0, 0.6, 16, 16, 16]], 'collision': [[0, 0, 0.6, 16, 16, 16]], 'controls': []}
    return sheets, models, states, parts, items


# ---- plain textures ------------------------------------------------------------------------------------------------------------

def grating_texture(size=64, seed=4):
    """Grating bars over a trench of cables."""
    rnd = random.Random(seed)
    im = Image.new('RGB', (size, size), (22, 24, 26))
    d = ImageDraw.Draw(im)
    for x, w, col in ((6, 5, (70, 34, 32)), (17, 4, (40, 44, 50)), (27, 6, (50, 54, 58)), (40, 3, (64, 60, 44)), (48, 5, (40, 44, 50)), (57, 3, (56, 60, 66))):
        d.rectangle((x, 0, x + w - 1, size), fill=col)
        d.line((x, 0, x, size), fill=tuple(int(c * 1.25) for c in col))
        for y in range(rnd.randint(0, 9), size, 16):
            d.line((x, y, x + w - 1, y), fill=tuple(int(c * 0.6) for c in col))
    for y in range(0, size, 8):
        d.rectangle((0, y, size, y + 4), fill=(70, 76, 76))
        d.line((0, y, size, y), fill=(92, 98, 96))
        d.line((0, y + 4, size, y + 4), fill=(40, 44, 46))
    for x in (0, 31, 32, 63):
        d.line((x, 0, x, size), fill=(86, 92, 92))
    d.rectangle((0, 0, size - 1, size - 1), outline=(50, 54, 56))
    return im


def slab_texture(size=64):
    """The grating's frame as seen from the side and from below: a steel channel with a seam and bolts."""
    im = paint('steel_dark', size, size, 77).convert('RGB')
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, size - 1, 5), fill=(60, 64, 66))
    d.line((0, 6, size, 6), fill=(126, 130, 132))
    d.rectangle((0, size - 8, size - 1, size - 1), fill=(52, 56, 58))
    d.line((0, size - 9, size, size - 9), fill=(34, 36, 38))
    for x in (8, 40):
        d.rectangle((x, 26, x + 15, 37), outline=(60, 64, 66))
        for bx, by in ((x + 2, 28), (x + 12, 28), (x + 2, 34), (x + 12, 34)):
            d.point((bx, by), fill=(150, 154, 156))
    return im


# ---- the bridge: what stands where (save coordinates of the formal world) ------------------------------------------------------

Y = -502          # the level one stands on (the floor blocks are at Y - 1)
TONGUE = [(x, z) for z in range(279, 291) for x in range(23, 34)
          if not (z == 288 and x in (23, 33)) and not (z == 289 and x in (23, 24, 32, 33)) and not (z == 290 and x in (23, 24, 25, 31, 32, 33))]
HOLES = {(23, 279), (33, 279), (26, 281), (30, 281)}


# the light lever and the two city buttons on the tower's side walls, which the commander's desk takes over
OLD_COMMANDER_CONTROLS = {(26, -498, 275), (26, -498, 277), (30, -498, 277)}
OLD_LIGHT_LEVER = (26, -498, 275)
# What the game itself changes on a placed block: a key going down, a lamp, the light switch, a gate or hatch left open.
RUNTIME = {'pressed', 'status', 'powered', 'open'}
COMMAND_LIGHT_SWITCH = (29, -499, 278)


def bridge_cells():
    """cell -> block state, for everything the new bridge puts down (the level's other cells become air)."""
    idle = 'pressed=0,status=0'
    cells = {}
    for v in (0, 1, 2):
        cells[(23, Y, 287 - v)] = 'deck_recover_%02d[facing=west,%s]' % (v, idle)
        cells[(33, Y, 287 - v)] = 'deck_launch_%02d[facing=east,%s]' % (v, idle)
    for i in range(5):
        cells[(26 + i, Y, 290)] = 'deck_display_%d[facing=south,pressed=0,status=1]' % (i + 1)
    cells[(24, Y, 288)] = 'deck_corner_scope_a[facing=west,pressed=0,status=1]'
    cells[(25, Y, 289)] = 'deck_corner_comm[facing=west]'
    cells[(31, Y, 289)] = 'deck_corner_armament[facing=south,%s]' % idle
    cells[(32, Y, 288)] = 'deck_corner_scope_b[facing=south]'
    cells[(24, Y, 286)] = 'deck_seat[facing=west]'
    cells[(32, Y, 286)] = 'deck_seat[facing=east]'
    cells[(28, Y, 289)] = 'deck_seat[facing=south]'
    # the two corner units' seats: west + 45 degrees faces south-west, south + 45 degrees south-east
    cells[(25, Y, 288)] = 'deck_seat_diag[facing=west]'
    cells[(31, Y, 288)] = 'deck_seat_diag[facing=south]'
    for z in range(280, 285):
        # post bits: 1 = the end at the authored x = 0 (for a west rail the north end), 2 = the other end
        cells[(23, Y, z)] = 'deck_rail[facing=west,post=%d]' % ((1 if z % 2 == 0 else 0) | (2 if z == 284 else 0))
        cells[(33, Y, z)] = 'deck_rail[facing=east,post=%d]' % ((1 if z == 284 else 0) | (2 if z % 2 == 0 else 0))
    cells[(24, Y, 279)] = 'deck_gate[facing=west,open=false]'
    cells[(32, Y, 279)] = 'deck_gate[facing=east,open=false]'
    # a trapdoor that faces as the ladder under it does can be climbed through when open
    cells[(26, Y, 281)] = 'deck_hatch[facing=east,half=bottom,open=false,powered=false,waterlogged=false]'
    cells[(30, Y, 281)] = 'deck_hatch[facing=west,half=bottom,open=false,powered=false,waterlogged=false]'
    for x, kind in ((27, 'breaker'), (28, 'magi'), (29, 'comm')):
        cells[(x, Y, 278)] = 'deck_rack_%s[facing=north]' % kind
        cells[(x, Y + 1, 278)] = 'deck_rack_annunciator[facing=north]'
    for x in (26, 30):
        for dy in (0, 1):
            cells[(x, Y + dy, 278)] = 'deck_rack_trunk[facing=north]'
    # the commander's desk on the tower, three levels up: the city lever to his right, the lights to his left
    cells[(27, Y + 3, 278)] = 'deck_commander_city[facing=south,%s]' % idle
    cells[(28, Y + 3, 278)] = 'deck_commander_mid[facing=south]'
    cells[(29, Y + 3, 278)] = 'deck_commander_lights[facing=south,powered=false,%s]' % idle
    for x, z in TONGUE:
        if (x, z) not in HOLES:
            cells[(x, Y - 1, z)] = 'nerv_floor_panel' if 26 <= x <= 30 and z <= 288 else 'deck_grating'
    return {cell: MOD + ':' + state for cell, state in cells.items()}


def cleared(x, y, z, name):
    """Cells of the old bridge the new one takes away (the floor is re-laid; ladders, walls, tower and wings stay)."""
    if (x, z) in set(TONGUE) | HOLES and -503 <= y <= -498:
        return name != 'minecraft:ladder'
    if z == 278 and 26 <= x <= 30 and y in (-502, -501):
        return True
    if (x, y, z) in OLD_COMMANDER_CONTROLS:
        return True
    return (x, y, z) in {(24, -502, 278), (25, -502, 278), (31, -502, 278), (32, -502, 278)}     # the wing doorways' shutters


def world_rows(current):
    """Rows for tools/write_deep_cells.py, [x, y, z, before, after]: the old bridge's cells that go become air, then the
    new bridge's cells. current: cell -> block state as the world has it now (air cells left out)."""
    cells = bridge_cells()
    # The room's lights stay as they are: the switch on the desk starts where the old lever on the wall stands.
    lever = current.get(OLD_LIGHT_LEVER, '')
    if lever.startswith('minecraft:lever') and 'powered=true' in lever:
        cells[COMMAND_LIGHT_SWITCH] = cells[COMMAND_LIGHT_SWITCH].replace('powered=false', 'powered=true')
    rows = [[x, y, z, state, 'minecraft:air'] for (x, y, z), state in sorted(current.items())
            if (x, y, z) not in cells and state != 'minecraft:air' and cleared(x, y, z, state.split('[')[0])]
    # A block of the bridge that already stands is left alone, whatever the game has done to its keys and lamps since.
    rows += [[x, y, z, current.get((x, y, z), 'minecraft:air'), state] for (x, y, z), state in sorted(cells.items())
             if not placed(current.get((x, y, z), 'minecraft:air'), state)]
    return rows


def placed(now, wanted):
    """The world's block is the wanted one, set aside what the game changes on it by itself (RUNTIME)."""
    def fixed(state):
        name, _, rest = state.partition('[')
        return name, sorted(kv for kv in rest.rstrip(']').split(',') if kv and kv.split('=')[0] not in RUNTIME)
    return fixed(now) == fixed(wanted)


def main():
    parser = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    parser.add_argument('--out', default=str(Path(__file__).resolve().parents[1]), help='the checkout to write into')
    parser.add_argument('--rows', help='write the bridge cells here: {"cells": [[x, y, z, state], ...]}')
    parser.add_argument('--world-rows', nargs=2, metavar=('ROOM', 'OUT'),
                        help='ROOM: {"blocks": [[x, y, z, state], ...]} read from the stopped world round the bridge; writes the rows for tools/write_deep_cells.py to OUT')
    args = parser.parse_args()
    root = Path(args.out) / 'src/main/resources'
    assets = root / 'assets' / MOD
    sheets, models, states, parts, items = build()
    tex = assets / 'textures/block/deck'
    pages = sheets.save(tex)
    grating_texture().save(tex / 'grating.png')
    slab_texture().save(tex / 'grating_side.png')
    paint('housing', 16, 16, 5).convert('RGB').save(tex / 'particle.png')
    for stale in (assets / 'models/block/deck').glob('*.json') if (assets / 'models/block/deck').exists() else ():
        stale.unlink()
    (assets / 'models/block/deck').mkdir(parents=True, exist_ok=True)
    quads = 0
    for name, m in finish(models, sheets, pages).items():
        quads += sum(len(e['faces']) for e in m['elements'])
        (assets / 'models/block/deck' / (name + '.json')).write_text(json.dumps(m, separators=(',', ':')) + '\n', encoding='utf-8')
    (assets / 'models/block/deck/grating.json').write_text(json.dumps({
        'parent': 'minecraft:block/cube_bottom_top',
        'textures': {'top': MOD + ':block/deck/grating', 'side': MOD + ':block/deck/grating_side', 'bottom': MOD + ':block/deck/grating_side'}}) + '\n', encoding='utf-8')
    states['deck_grating'] = {'variants': {'': {'model': MOD + ':block/deck/grating'}}}
    items['deck_grating'] = 'grating'
    for name, state in states.items():
        (assets / 'blockstates' / (name + '.json')).write_text(json.dumps(state, separators=(',', ':')) + '\n', encoding='utf-8')
        (assets / 'models/item' / (name + '.json')).write_text(json.dumps({'parent': '%s:block/deck/%s' % (MOD, items[name])}) + '\n', encoding='utf-8')
        loot = root / 'data' / MOD / 'loot_tables/blocks' / (name + '.json')
        loot.write_text(json.dumps({'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': '%s:%s' % (MOD, name)}],
                                                                           'conditions': [{'condition': 'minecraft:survives_explosion'}]}]}, indent=2) + '\n', encoding='utf-8')
    (assets / 'command').mkdir(exist_ok=True)
    (assets / 'command/deck_parts_r66.json').write_text(json.dumps({'schema': 'projectseele.r66.deck-parts.v1', 'parts': parts}, separators=(',', ':')) + '\n', encoding='utf-8')
    for name, size, used in pages:
        if size & (size - 1):
            raise SystemExit('sheet %s is not a power of two' % name)
        print('sheet %-8s %4d x %-4d rows used %d' % (name, size, size, used))
    print('blocks %d, models %d, faces %d (every state model counted once), patches %d' % (len(states), len(models), quads, len(sheets.seen)))
    if args.rows:
        cells = bridge_cells()
        Path(args.rows).write_text(json.dumps({'cells': [[x, y, z, s] for (x, y, z), s in sorted(cells.items())]}, indent=0) + '\n', encoding='utf-8')
        print('bridge cells', len(cells))
    if args.world_rows:
        room = json.loads(Path(args.world_rows[0]).read_text('utf-8'))
        rows = world_rows({(x, y, z): state for x, y, z, state in room['blocks']})
        Path(args.world_rows[1]).write_text('[\n' + ',\n'.join(json.dumps(row, ensure_ascii=False) for row in rows) + '\n]\n', encoding='utf-8')
        print('world rows %d: %d cells cleared, %d placed' % (len(rows), sum(r[4] == 'minecraft:air' for r in rows), sum(r[4] != 'minecraft:air' for r in rows)))


if __name__ == '__main__':
    main()
