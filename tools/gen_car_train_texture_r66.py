"""R66 car train deck texture (original, drawn from code; no source images).

Writes src/main/resources/assets/projectseele/textures/entity/car_train_r66.png, a 64x32 sheet read by
CarTrainRendererR66:
  x 0-31,  y 0-31   side panel: two red chevrons pointing +u (the renderer runs u downhill) on light grey
  x 32-47, y 0-15   steel tread plate, light grey (the renderer tints it dark)
  x 48-63, y 0-15   plain white, for vertex-coloured frame, edge lines and underside
  x 32-47, y 16-31  round lamp lens, transparent outside the rim (cutout)
  x 48-63, y 16-31  yellow and black hazard stripes for the deck ends

usage: gen_car_train_texture_r66.py [OUT.png]
"""
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / 'src/main/resources/assets/projectseele/textures/entity/car_train_r66.png'

PANEL = (226, 226, 220, 255)
PANEL_EDGE = (92, 92, 96, 255)
RED = (200, 28, 30, 255)
PLATE = (172, 172, 170, 255)
PLATE_HI = (206, 206, 204, 255)
PLATE_LO = (128, 128, 128, 255)
WHITE = (255, 255, 255, 255)
YELLOW = (236, 190, 24, 255)
BLACK = (28, 28, 30, 255)


def chevron_panel(img):
    for y in range(32):
        for x in range(32):
            c = PANEL
            if y < 2 or y > 29:
                c = PANEL_EDGE
            else:
                arm = abs(y - 15.5)
                if arm <= 11:
                    for tip in (12, 25):
                        d = x - (tip - arm)
                        if 0 <= d < 6:
                            c = RED
            img.putpixel((x, y), c)


def tread_plate(img, ox, oy):
    for y in range(16):
        for x in range(16):
            c = PLATE
            cx, cy = x % 8, y % 8
            # Two short raised bars per 8x8 cell, crossing directions in alternate cells.
            flip = ((x // 8) + (y // 8)) % 2
            v = cx - cy if flip else cx + cy - 7
            if 2 <= cx <= 5 and v == 0:
                c = PLATE_HI
            elif 2 <= cx <= 5 and v == 1:
                c = PLATE_LO
            img.putpixel((ox + x, oy + y), c)


def fill(img, ox, oy, w, h, c):
    for y in range(h):
        for x in range(w):
            img.putpixel((ox + x, oy + y), c)


def lamp(img, ox, oy):
    for y in range(16):
        for x in range(16):
            r = ((x - 7.5) ** 2 + (y - 7.5) ** 2) ** 0.5
            if r <= 5.5:
                c = WHITE
            elif r <= 7.4:
                c = (196, 196, 196, 255)
            else:
                c = (0, 0, 0, 0)
            img.putpixel((ox + x, oy + y), c)


def hazard(img, ox, oy):
    for y in range(16):
        for x in range(16):
            img.putpixel((ox + x, oy + y), YELLOW if ((x + y) // 4) % 2 == 0 else BLACK)


def main():
    out = Path(sys.argv[1]) if len(sys.argv) > 1 else OUT
    img = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    chevron_panel(img)
    tread_plate(img, 32, 0)
    fill(img, 48, 0, 16, 16, WHITE)
    lamp(img, 32, 16)
    hazard(img, 48, 16)
    out.parent.mkdir(parents=True, exist_ok=True)
    img.save(out)
    print(out)


if __name__ == '__main__':
    main()
