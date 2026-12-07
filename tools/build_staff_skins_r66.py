"""R66: the two operators of the command bridge's corner desks, our own people: Saegusa Haruka (comms and scopes)
and Kuga Shin (armament). Original pixel work; no figure of the series is the model for either face or head of hair.

The body is the operator's uniform of tools/build_staff_skins_r15.py, drawn by that tool, so the two wear what the
other operators wear. Where an installation gives its operators other skins (staff/skins.json), NervStaffSkins
puts these heads on that uniform. This tool paints the two heads; their hair above the skin is a mesh of
NervStaffAccessoryLayer ("ponytail", "crop") in the hair colour named here.

    python tools/build_staff_skins_r66.py [output folder]"""
import importlib.util
import sys
from pathlib import Path
from PIL import Image

HERE = Path(__file__).resolve().parent
OUT = HERE.parent / 'src/main/resources/assets/projectseele/textures/entity'
spec = importlib.util.spec_from_file_location('r15', HERE / 'build_staff_skins_r15.py')
r15 = importlib.util.module_from_spec(spec)
spec.loader.exec_module(r15)

COAT, TROUSERS = (87, 112, 105), (38, 44, 45)       # build('operator', ...) of the R15 tool
# the head's faces on the sheet: x0, y0 of each 8 x 8 (the hat layer lies 32 to the right and stays empty)
TOP, UNDER, RIGHT, FRONT, LEFT, BACK = (8, 0), (16, 0), (0, 8), (8, 8), (16, 8), (24, 8)


def tone(c, k):
    return tuple(max(0, min(255, v + k)) for v in c)


def head(name, slim, skin, key, front, right, left, back, top, under):
    """Each face is eight rows of eight letters of `key`. Front as seen from the front; the right side has the face's
    edge last, the left side has it first; the back as seen from behind; the top's last row meets the forehead;
    the underside's last row is the chin's front edge."""
    r15.OUT = OUT
    r15.build(name, COAT, key['h'], skin=skin, trousers=TROUSERS, slim=slim)
    im = Image.open(OUT / ('staff_%s.png' % name)).convert('RGBA')
    px = im.load()
    for x in range(0, 64):                      # the head's two rows of the sheet are this tool's alone
        for y in range(0, 16):
            px[x, y] = (0, 0, 0, 0)
    for at, rows in ((FRONT, front), (RIGHT, right), (LEFT, left), (BACK, back), (TOP, top), (UNDER, under)):
        assert len(rows) == 8 and all(len(row) == 8 for row in rows), (name, at)
        for y, row in enumerate(rows):
            for x, letter in enumerate(row):
                px[at[0] + x, at[1] + y] = key[letter] + (255,)
    if slim:
        # The narrow arm's faces are 4, 3, 4 and 3 wide: the R15 tool lays the hands out for the wide arm.
        for x0, y0 in ((40, 20), (32, 52)):
            for x in range(x0, x0 + 14):
                for y in range(y0, y0 + 12):
                    px[x, y] = (skin if y >= y0 + 8 else tone(COAT, -22) if x in (x0, x0 + 7) else COAT) + (255,)
            for x in range(x0 + 14, x0 + 16):
                for y in range(y0, y0 + 12):
                    px[x, y] = (0, 0, 0, 0)
    im.save(OUT / ('staff_%s.png' % name))


# Saegusa Haruka: blue-black hair drawn back into a high tail, the fringe swept to her right, grey-blue eyes.
SAEGUSA_SKIN = (247, 219, 201)
SAEGUSA = {'h': (40, 44, 66), 'H': (60, 68, 100), 'd': (27, 29, 44),
           's': SAEGUSA_SKIN, 'S': (236, 202, 182), 'b': (246, 200, 192), 'u': (226, 190, 170),
           'w': (240, 240, 244), 'E': (44, 62, 92), 'e': (98, 142, 178), 'm': (226, 158, 152)}
# Kuga Shin: ash-brown hair cut short and brushed up at the front, straight brows, grey-green eyes, clean-shaven.
KUGA_SKIN = (233, 197, 167)
KUGA = {'h': (112, 84, 62), 'H': (140, 108, 82), 'd': (84, 62, 46),
        's': KUGA_SKIN, 'S': (219, 180, 150), 'u': (204, 166, 138), 'n': (222, 182, 151),
        'k': (168, 130, 102), 'w': (238, 236, 228), 'e': (66, 96, 84), 'm': (198, 142, 124)}


def main():
    global OUT
    if len(sys.argv) > 1:
        OUT = Path(sys.argv[1])
        OUT.mkdir(parents=True, exist_ok=True)
    head('saegusa', True, SAEGUSA_SKIN, SAEGUSA,
         front=['dhhHHhhd',
                'hhHHhhhh',
                'hhhhhhSh',
                'hhhSSSSh',
                'hwEssEwh',
                'swessews',
                'sbssssbs',
                'SssmmssS'],
         right=['dhhhhhhh',
                'hhHHhhhh',
                'dhhhhhhh',
                'dhhhhhhh',
                'ddhhhhhS',
                'sdhhhhss',
                'ssddhsss',
                'SSssssss'],
         left=['hhhhhhhd',
               'hhhhHHhh',
               'hhhhhhhd',
               'Shhhhhhd',
               'shhhhhdd',
               'sshhhhds',
               'ssshddss',
               'ssssssSS'],
         back=['dhhhhhhd',
               'hhHHHHhh',
               'hhhddhhh',
               'hhhddhhh',
               'dhhhhhhd',
               'sdhhhhds',
               'ssddddss',
               'ssssssss'],
         top=['dhhhhhhd',
              'hhhddhhh',
              'hhHddHhh',
              'hHHhhHHh',
              'hHhhhhHh',
              'hhhhhhhh',
              'hhHHhhhh',
              'dhhHHhhd'],
         under=['uuuuuuuu'] * 8)
    head('kuga', False, KUGA_SKIN, KUGA,
         front=['dhhHHHhd',
                'hhHHhHhh',
                'dhhhhshd',
                'dkksskkd',
                'swessews',
                'sssnnsss',
                'sssmmsss',
                'SssssssS'],
         right=['dhhhhhhh',
                'hhhHHhhh',
                'dhhhhhhh',
                'ddhhhhhs',
                'sddhhhss',
                'ssssssss',
                'ssssssss',
                'SSssssss'],
         left=['hhhhhhhd',
               'hhhHHhhh',
               'hhhhhhhd',
               'shhhhhdd',
               'sshhhdds',
               'ssssssss',
               'ssssssss',
               'ssssssSS'],
         back=['dhhhhhhd',
               'hhHHHHhh',
               'hhhhhhhh',
               'dhhhhhhd',
               'ddhhhhdd',
               'ssddddss',
               'ssssssss',
               'ssssssss'],
         top=['dhhhhhhd',
              'hhhhhhhh',
              'hhHHHHhh',
              'hHHhhHHh',
              'hHhhhhHh',
              'hhHHHHhh',
              'hhhHHhhh',
              'dhhhhhhd'],
         under=['uuuuuuuu'] * 8)
    print('Two original operator skins authored: staff_saegusa.png, staff_kuga.png')


if __name__ == '__main__':
    main()
