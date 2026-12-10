"""The MAGI screen's letters (R66): textures/gui/magi_glyphs_r66.png and magi_r66/glyphs.json.

Chinese characters and the central wordmark from Noto Serif SC, Latin capitals and figures from Noto Sans SC, narrowed to two thirds with its
upright strokes made a little heavier again;
both fonts are under the SIL Open Font License 1.1. Only the rendered pixels are kept, no font file is shipped.
Run with a Python that has Pillow: python tools/gen_magi_glyphs_r66.py [fonts folder]

Every letter is white with its shape in alpha. The JSON gives each one's box [x, y, width, height] in the picture; a
serif box is SERIF_EM wide and stands centred on the line's middle; a Latin box is cut to its advance and stands with
the middle of the capitals on the line's middle. Sizes are the em in the picture.
"""
import json, math, pathlib, sys, unicodedata
from PIL import Image, ImageChops, ImageDraw, ImageFont

FONTS = pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else 'C:/Windows/Fonts')
ASSETS = pathlib.Path(__file__).resolve().parent.parent / 'src/main/resources/assets/projectseele'
WORDS = ['定期自己診断', '零号機', '初号機', '弐号機', '発進', '陽電子砲', '発射', '戦闘形態', '通常形態', '移行', '目標', '識別',
         '承認', '否定', '審議', '可決', '否決', '審議中', '正常', '警戒', '使徒', 'ＭＡＧＩ']
LATIN = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789.·-/%+:'
WIDTH, HEIGHT = 2048, 1024
SERIF_EM, SERIF_HIGH = 150, 172
LATIN_EM, LATIN_HIGH, NARROW, HEAVIER, PAD = 140, 144, .66, 18, 4


def main():
    picture = Image.new('L', (WIDTH, HEIGHT), 0)
    serif = ImageFont.truetype(str(FONTS / 'NotoSerifSC-VF.ttf'), SERIF_EM)
    serif.set_variation_by_axes([720])
    wordmark = ImageFont.truetype(str(FONTS / 'NotoSerifSC-VF.ttf'), SERIF_EM)
    wordmark.set_variation_by_axes([900])
    glyphs, x, y = {}, 0, 0
    for char in sorted(set(''.join(WORDS))):
        # The fullwidth keys select proportional Roman serif capitals for the central MAGI wordmark.
        roman = char in 'ＭＡＧＩ'
        letter = unicodedata.normalize('NFKC', char) if roman else char
        font = wordmark if roman else serif
        width = math.ceil(font.getlength(letter)) if roman else SERIF_EM
        if x + width + PAD > WIDTH:
            x, y = 0, y + SERIF_HIGH + PAD
        cell = Image.new('L', (width, SERIF_HIGH), 0)
        _, top, _, bottom = font.getbbox('H' if roman else '承認', anchor='ls')
        ImageDraw.Draw(cell).text((0, (SERIF_HIGH - top - bottom) / 2), letter, font=font, fill=255, anchor='ls')
        picture.paste(cell, (x, y))
        glyphs[char] = [x, y, width, SERIF_HIGH]
        x += width + PAD
    serif_space = serif.getlength(' ')
    x, y = 0, y + SERIF_HIGH + PAD
    # Drawn four times as large, then narrowed, so the upright strokes stay clean.
    big = 4
    sans = ImageFont.truetype(str(FONTS / 'NotoSansSC-VF.ttf'), LATIN_EM * big)
    sans.set_variation_by_axes([900])
    cap = sans.getbbox('H', anchor='ls')
    middle = (cap[1] + cap[3]) / 2
    for char in LATIN:
        advance = sans.getlength(char)
        cell = Image.new('L', (round(advance), LATIN_HIGH * big), 0)
        for shift in range(-HEAVIER // 2, HEAVIER // 2 + 1, 3):
            stroke = Image.new('L', cell.size, 0)
            ImageDraw.Draw(stroke).text((shift, LATIN_HIGH * big / 2 - middle), char, font=sans, fill=255, anchor='ls')
            cell = ImageChops.lighter(cell, stroke)
        if char == '·':
            # The machine identifiers use a tight centre dot instead of a full CJK space.
            left, _, right, _ = cell.getbbox()
            pad = round(.055 * LATIN_EM * big)
            cell = cell.crop((left - pad, 0, right + pad, cell.height))
        wide = round(cell.width / big * NARROW)
        if x + wide + PAD > WIDTH:
            x, y = 0, y + LATIN_HIGH + PAD
        picture.paste(cell.resize((wide, LATIN_HIGH), Image.LANCZOS), (x, y))
        glyphs[char] = [x, y, wide, LATIN_HIGH]
        x += wide + PAD
    if y + LATIN_HIGH > HEIGHT:
        raise SystemExit('the letters do not fit')
    out = Image.new('RGBA', (WIDTH, HEIGHT), (255, 255, 255, 0))
    out.putalpha(picture)
    target = ASSETS / 'textures/gui/magi_glyphs_r66.png'
    target.parent.mkdir(parents=True, exist_ok=True)
    out.save(target, optimize=True)
    table = {'width': WIDTH, 'height': HEIGHT, 'serifEm': SERIF_EM, 'serifSpace': round(serif_space, 2), 'latinEm': LATIN_EM,
             'latinSpace': round(sans.getlength(' ') / big * NARROW, 2), 'glyphs': glyphs}
    target = ASSETS / 'magi_r66/glyphs.json'
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(table, ensure_ascii=False, separators=(',', ':')) + '\n', encoding='utf-8', newline='\n')
    print(len(glyphs), 'letters, foot at', y + LATIN_HIGH, 'cap height / em', (cap[3] - cap[1]) / big / LATIN_EM)


main()
