"""gen_pyramid_panel_r66.py [assets/projectseele folder]

Owner 2026-12-03: in the GeoFront the pyramid read as a flat black hole in the picture. Its panel block drew the
vanilla black concrete with no directional shade, a matte near-zero albedo that no light or reflection can lift, so
all four faces came out the same black. The NERV logo cells painted by the client mod seele-pyramid-ink (Codex,
2026-11-25) were already a semi-gloss warm black with LabPBR normal and specular maps, so they caught the cavern's
light and the rest of the pyramid did not.

This writes the panel's own textures. A first pass copied the ink cells' background (warm black about 15, 4, 4,
normal blue about 99) and stayed a flat black: the pack reads a LabPBR normal map's blue as ambient occlusion (or, in
older formats, as the normal's z), so 99 darkened or unlit every face, and an albedo that low leaves nothing for the
light to separate. So: a dark graphite that still reads black at a distance, faint seams at each block's edge (the
pyramid's courses), flat normals with blue 255, and a semi-gloss dielectric specular for the pack's reflections:
  textures/block/nerv_pyramid_panel.png     albedo about (44, 45, 50), seams about 32
  textures/block/nerv_pyramid_panel_n.png   LabPBR normal: x, y about 128 (sd 3), blue (AO) 255
  textures/block/nerv_pyramid_panel_s.png   LabPBR specular: smoothness about 150 (0.59), F0 10 (glass-like)
128 x 128, deterministic (fixed seed), all original.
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
            seam = x < 2 or y < 2 or x >= SIZE - 2 or y >= SIZE - 2
            base = 32 if seam else rng.gauss(45, 2.0)
            albedo.putpixel((x, y), (clip(base - 1), clip(base), clip(base + 5), 255))
            normal.putpixel((x, y), (clip(rng.gauss(128, 3)), clip(rng.gauss(128, 3)), 255, 255))
            specular.putpixel((x, y), (clip(rng.gauss(150, 3)), 10, 0, 255))
    out = ROOT / 'textures' / 'block'
    out.mkdir(parents=True, exist_ok=True)
    albedo.save(out / 'nerv_pyramid_panel.png')
    normal.save(out / 'nerv_pyramid_panel_n.png')
    specular.save(out / 'nerv_pyramid_panel_s.png')
    print('wrote', out / 'nerv_pyramid_panel{,_n,_s}.png')


if __name__ == '__main__':
    main()
