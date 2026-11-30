"""R66 street-exit surfacing texture: one original 128x256 sheet drawn here, no outside source.

Regions (pixels, origin top left), read by LaunchStreetExitRendererR66:
  asphalt          0,0    64x64   road plates of the split street hatch
  hazard           64,0   64x64   red/black diagonal stripes (tiles)
  steel            0,64   64x64   guide rail faces, panel seams and rivets
  white            64,64  64x64   glow and lamps (tinted by vertex colour)
  caution_vertical 0,128  32x128  "CAUTION" reading bottom to top on dark plate
  caution_band     32,128 96x32   "CAUTION" across, hazard bands above and below
  lamp             32,160 32x32   round red lamp lens

usage: gen_launch_surfacing_texture_r66.py OUT.png
"""
import random, sys
from PIL import Image

FONT = {
    'C': ['.###.', '#...#', '#....', '#....', '#....', '#...#', '.###.'],
    'A': ['.###.', '#...#', '#...#', '#####', '#...#', '#...#', '#...#'],
    'U': ['#...#', '#...#', '#...#', '#...#', '#...#', '#...#', '.###.'],
    'T': ['#####', '..#..', '..#..', '..#..', '..#..', '..#..', '..#..'],
    'I': ['.###.', '..#..', '..#..', '..#..', '..#..', '..#..', '.###.'],
    'O': ['.###.', '#...#', '#...#', '#...#', '#...#', '#...#', '.###.'],
    'N': ['#...#', '##..#', '#.#.#', '#..##', '#...#', '#...#', '#...#'],
}
RED, BLACK, YELLOW, WHITE = (196, 30, 28), (24, 24, 26), (236, 188, 32), (236, 236, 230)


def word(text, scale):
    """The word as a bitmap: list of rows of booleans."""
    w = len(text) * 6 - 1
    rows = [[False] * (w * scale) for _ in range(7 * scale)]
    for i, ch in enumerate(text):
        for y, line in enumerate(FONT[ch]):
            for x, c in enumerate(line):
                if c != '#': continue
                for dy in range(scale):
                    for dx in range(scale):
                        rows[y * scale + dy][(i * 6 + x) * scale + dx] = True
    return rows


def stripes(px, x0, y0, w, h, period=16):
    for y in range(h):
        for x in range(w):
            px[x0 + x, y0 + y] = RED if ((x + y) % period) < period // 2 else BLACK


def main(out):
    rnd = random.Random(66)
    img = Image.new('RGB', (128, 256), (0, 0, 0)); px = img.load()
    # asphalt: dark grey grain with a few pale chips
    for y in range(64):
        for x in range(64):
            g = 50 + rnd.randint(-7, 7)
            if rnd.random() < .025: g += 30
            px[x, y] = (g, g + 1, g + 4)
    stripes(px, 64, 0, 64, 64)
    # steel: brushed vertically, a seam every 32 px, rivets beside it
    for x in range(64):
        streak = rnd.randint(-6, 6)
        for y in range(64):
            g = 118 + streak + rnd.randint(-3, 3)
            px[x, 64 + y] = (g, g + 3, g + 8)
    for y in (0, 31, 32, 63):
        for x in range(64): px[x, 64 + y] = (70, 72, 78)
    for y in (4, 27, 36, 59):
        for x in (5, 58):
            for dx in (0, 1):
                for dy in (0, 1): px[x + dx, 64 + y + dy] = (170, 172, 176)
    for y in range(64, 128):
        for x in range(64, 128): px[x, y] = (255, 255, 255)
    # vertical CAUTION plate: dark plate, yellow rim, white letters bottom to top
    for y in range(128, 256):
        for x in range(32):
            px[x, y] = YELLOW if x < 2 or x > 29 or y < 130 or y > 253 else (34, 34, 38)
    bits = word('CAUTION', 3)                                # 21 high, 123 wide
    for r, row in enumerate(bits):
        for c, on in enumerate(row):
            if on: px[5 + r, 254 - 3 - c] = WHITE   # rotated: reads upward
    # band: hazard top and bottom, black middle with yellow letters
    stripes(px, 32, 128, 96, 7, 8); stripes(px, 32, 153, 96, 7, 8)
    for y in range(135, 153):
        for x in range(32, 128): px[x, y] = BLACK
    bits = word('CAUTION', 2)                                # 14 high, 82 wide
    for r, row in enumerate(bits):
        for c, on in enumerate(row):
            if on: px[32 + 7 + c, 137 + r] = YELLOW
    # lamp lens: bright core, red rim, dark housing
    for y in range(32):
        for x in range(32):
            d = ((x - 15.5) ** 2 + (y - 15.5) ** 2) ** .5
            if d < 6: c = (255, 210, 190)
            elif d < 13: k = (d - 6) / 7; c = (255, int(120 - 90 * k), int(100 - 80 * k))
            elif d < 15.5: c = (60, 20, 20)
            else: c = (30, 30, 32)
            px[32 + x, 160 + y] = c
    img.save(out)


if __name__ == '__main__':
    main(sys.argv[1])
