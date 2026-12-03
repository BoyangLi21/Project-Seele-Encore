"""gen_pyramid_panel_r66.py [assets/projectseele folder]

Owner 2026-12-03: in the GeoFront the pyramid read as a flat black hole in the picture. Its panel block drew the
vanilla black concrete with no directional shade, a matte near-zero albedo that no light or reflection can lift, so
all four faces came out the same black. The NERV logo cells painted by the client mod seele-pyramid-ink (Codex,
2026-11-25) were already a semi-gloss warm black with LabPBR normal and specular maps, so they caught the cavern's
light and the rest of the pyramid did not.

This writes the panel's own textures with the ink cells' measured background, so the whole pyramid is one material
and the shader pack's reflections give each face its own brightness:
  textures/block/nerv_pyramid_panel.png     albedo: warm black about (15, 4, 4), 2.5% pure-black speckle
  textures/block/nerv_pyramid_panel_n.png   LabPBR normal: x, y about 128 (sd 8), blue about 99 (sd 40)
  textures/block/nerv_pyramid_panel_s.png   LabPBR specular: smoothness about 116 (0.45), dielectric
128 x 128 like the ink cells, deterministic (fixed seed), all original.
"""
import random
import sys
from pathlib import Path

from PIL import Image

ROOT = Path(sys.argv[1] if len(sys.argv) > 1 else 'src/main/resources/assets/projectseele')
SIZE = 128


def clip(value):
    return max(0, min(255, int(round(value))))


def main():
    rng = random.Random(20261203)
    albedo = Image.new('RGBA', (SIZE, SIZE))
    normal = Image.new('RGBA', (SIZE, SIZE))
    specular = Image.new('RGBA', (SIZE, SIZE))
    for y in range(SIZE):
        for x in range(SIZE):
            if rng.random() < .025:
                albedo.putpixel((x, y), (0, 0, 0, 255))
            else:
                red = max(12, min(18, rng.gauss(15, 1.5)))
                green = clip(red * .27 + rng.gauss(0, .5))
                albedo.putpixel((x, y), (clip(red), green, green, 255))
            normal.putpixel((x, y), (clip(rng.gauss(128, 8)), clip(rng.gauss(128, 8)), clip(rng.gauss(99, 40)), 255))
            specular.putpixel((x, y), (clip(rng.gauss(116, 2.5)), 0, 0, 255))
    out = ROOT / 'textures' / 'block'
    out.mkdir(parents=True, exist_ok=True)
    albedo.save(out / 'nerv_pyramid_panel.png')
    normal.save(out / 'nerv_pyramid_panel_n.png')
    specular.save(out / 'nerv_pyramid_panel_s.png')
    print('wrote', out / 'nerv_pyramid_panel{,_n,_s}.png')


if __name__ == '__main__':
    main()
