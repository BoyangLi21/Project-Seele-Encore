"""R66 command-room alert sheet: one original 512x1024 RGBA sheet drawn here, no outside image.

The two alert panels beside the main screen, the red light bands along the hall walls and the rotating beacons
(CommandAlarmClientR66). Each panel is drawn twice: a dim layer drawn as a lit screen, and a glow layer added on top
(black adds nothing), which is what blinks.

The large characters are set in Noto Serif SC Black and the English and the small Japanese line in Noto Sans SC /
Noto Serif SC Black (SIL Open Font License 1.1; only the rendered pixels are kept, no font file ships). Everything else
is drawn by this script.

Regions (pixels, origin top left), read by CommandAlarmR66:
  panel_back   0,0      216x810  dark panel: faint hexagon grid, frame, hazard bands, dim red lettering
  panel_glow   256,0    216x810  the same frame, bands and lettering, bright, on black
  white        0,848    16x16    flat white (tinted by vertex colour)
  housing      24,848   32x32    beacon bracket and base: dark painted steel
  lens_back    64,848   32x32    beacon dome glass, unlit
  band_cover   104,848  16x64    red filter over a wall light band (across the band: top to bottom)
  band_glow    128,848  16x64    glow of a band (brightest along its middle)
  lens_glow    152,848  32x32    dome glow (brightest at mid height)
  halo         192,848  64x64    round flare
  beam         264,848  128x32   beam: bright at the lamp (u 0), gone at the far end, soft across

usage: gen_command_alarm_texture_r66.py OUT.png [FONT_DIR]
"""
import math, os, random, sys
from PIL import Image, ImageDraw, ImageFont

W, H = 512, 1024
PANEL_W, PANEL_H = 216, 810
SERIF, SANS = 'NotoSerifSC-VF.ttf', 'NotoSansSC-VF.ttf'


def font(font_dir, name, size):
    f = ImageFont.truetype(os.path.join(font_dir, name), size)
    f.set_variation_by_name('Black')
    return f


def glyph_mask(text, fnt, box_w, box_h):
    """The text's ink scaled to exactly box_w x box_h (stretched, the EVA way), as an L image."""
    probe = Image.new('L', (fnt.size * (len(text) + 1), fnt.size * 2), 0)
    ImageDraw.Draw(probe).text((fnt.size // 2, fnt.size // 2), text, font=fnt, fill=255)
    bbox = probe.getbbox()
    return probe.crop(bbox).resize((box_w, box_h), Image.LANCZOS)


def hexagon(cx, cy, r):
    return [(cx + r * math.cos(math.radians(60 * k)), cy + r * math.sin(math.radians(60 * k))) for k in range(6)]


def panel_layers(font_dir):
    """(back, glow) RGB images of one panel and the shared ink masks."""
    big = font(font_dir, SERIF, 220)
    small_serif = font(font_dir, SERIF, 60)
    sans = font(font_dir, SANS, 60)
    lettering = Image.new('L', (PANEL_W, PANEL_H), 0)
    margin = 16
    inner = PANEL_W - 2 * margin
    lettering.paste(glyph_mask('EMERGENCY', sans, inner, 30), (margin, 66))
    lettering.paste(glyph_mask('\u8b66', big, inner, 290), (margin, 116))
    lettering.paste(glyph_mask('\u5831', big, inner, 290), (margin, 418))
    lettering.paste(glyph_mask('\u7b2c\u4e00\u7a2e\u6226\u95d8\u914d\u7f6e', small_serif, inner, 34), (margin, 724))

    frame = Image.new('L', (PANEL_W, PANEL_H), 0)
    d = ImageDraw.Draw(frame)
    d.rectangle([0, 0, PANEL_W - 1, PANEL_H - 1], outline=255, width=5)
    d.rectangle([9, 9, PANEL_W - 10, PANEL_H - 10], outline=150, width=2)
    d.line([(margin, 108), (PANEL_W - margin, 108)], fill=200, width=3)
    d.line([(margin, 714), (PANEL_W - margin, 714)], fill=200, width=3)

    stripes = Image.new('L', (PANEL_W, PANEL_H), 0)
    sp = stripes.load()
    for y0, y1 in ((16, 56), (766, 794)):
        for y in range(y0, y1):
            for x in range(12, PANEL_W - 12):
                if (x + y) % 24 < 12:
                    sp[x, y] = 255

    grid = Image.new('L', (PANEL_W, PANEL_H), 0)
    g = ImageDraw.Draw(grid)
    r = 18
    for row in range(-1, PANEL_H // int(r * 1.5) + 2):
        for col in range(-1, PANEL_W // int(r * math.sqrt(3)) + 2):
            cx = col * r * math.sqrt(3) + (r * math.sqrt(3) / 2 if row % 2 else 0)
            cy = row * r * 1.5
            g.polygon(hexagon(cx, cy, r - 1), outline=255)

    back = Image.new('RGB', (PANEL_W, PANEL_H), (11, 6, 7))
    glow = Image.new('RGB', (PANEL_W, PANEL_H), (0, 0, 0))
    bp, gp = back.load(), glow.load()
    lp, fp, spx, gr = lettering.load(), frame.load(), stripes.load(), grid.load()
    for y in range(PANEL_H):
        for x in range(PANEL_W):
            ink = lp[x, y] / 255
            edge = fp[x, y] / 255
            stripe = spx[x, y] / 255
            hexl = gr[x, y] / 255 * 0.5
            dim = max(ink, edge * 0.8, stripe * 0.75)
            br, bg, bb = bp[x, y]
            # Dim layer: the hex grid barely there, lettering and frame a deep red that reads when the glow is down.
            br = int(br + hexl * 22 + dim * (118 - br))
            bg = int(bg + hexl * 6 + dim * (16 - bg))
            bb = int(bb + hexl * 6 + dim * (14 - bb))
            bp[x, y] = (br, bg, bb)
            # Glow layer: the lettering hottest (a touch of orange in the core), the frame and bands a pure red.
            lit = max(ink, edge * 0.85, stripe * 0.7, hexl * 0.12)
            core = ink * ink
            gp[x, y] = (int(255 * lit), int((34 + 40 * core) * lit), int((22 + 10 * core) * lit))
    return back, glow


def radial(size, power, colour):
    img = Image.new('RGB', (size, size), (0, 0, 0))
    px = img.load()
    c = (size - 1) / 2
    for y in range(size):
        for x in range(size):
            d = min(1.0, math.hypot(x - c, y - c) / c)
            k = (1 - d) ** power
            px[x, y] = tuple(int(v * k) for v in colour)
    return img


def main(out, font_dir):
    rnd = random.Random(6612)
    sheet = Image.new('RGBA', (W, H), (0, 0, 0, 255))
    back, glow = panel_layers(font_dir)
    sheet.paste(back, (0, 0))
    sheet.paste(glow, (256, 0))
    px = sheet.load()

    def fill(x0, y0, w, h, f):
        for y in range(h):
            for x in range(w):
                px[x0 + x, y0 + y] = f(x, y, w, h) + (255,)

    fill(0, 848, 16, 16, lambda x, y, w, h: (255, 255, 255))
    # Bracket steel: dark grey paint with a faint vertical brush and a little grain.
    fill(24, 848, 32, 32, lambda x, y, w, h: tuple([max(0, min(255, 46 + (x % 4 == 0) * 4 + rnd.randint(-3, 3)))] * 2
                                                   + [max(0, min(255, 50 + rnd.randint(-3, 3)))]))
    # Dome glass: deep red, a little lighter towards the top where the reflector sits behind it.
    fill(64, 848, 32, 32, lambda x, y, w, h: (int(70 + 30 * (1 - y / h)), 8, 9))
    # Red filter slats over the light bands: a slat every 16 px across the band, darker seams between.
    fill(104, 848, 16, 64, lambda x, y, w, h: (60, 6, 6) if y % 16 in (0, 15) else (96, 10, 9))
    fill(128, 848, 16, 64, lambda x, y, w, h: (int(255 * (0.35 + 0.65 * math.sin(math.pi * (y + .5) / h) ** 2)),
                                               int(30 * math.sin(math.pi * (y + .5) / h) ** 2), 14))
    fill(152, 848, 32, 32, lambda x, y, w, h: (int(255 * (0.45 + 0.55 * math.sin(math.pi * (y + .5) / h))),
                                               int(44 * math.sin(math.pi * (y + .5) / h)), 20))
    sheet.paste(radial(64, 2.2, (255, 70, 46)), (192, 848))

    def beam(x, y, w, h):
        along = (1 - x / (w - 1)) ** 1.6
        across = math.exp(-((y + .5 - h / 2) / (h * 0.24)) ** 2)
        k = along * across
        return (int(255 * k), int(40 * k), int(26 * k))
    fill(264, 848, 128, 32, beam)
    sheet.save(out)


if __name__ == '__main__':
    if len(sys.argv) < 2:
        print(__doc__)
        sys.exit(1)
    main(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.environ.get('WINDIR', 'C:/Windows'), 'Fonts'))
