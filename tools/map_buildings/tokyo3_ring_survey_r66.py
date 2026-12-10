"""RETIRED 2026-12-01: the owner had the ring road removed (batch 783). Batch 765 is gone from the formal world; do not run this again.

Survey the ground and obstacles along a proposed Tokyo-3 ring-road centre line (R66 option C, part d).

For samples every 2 blocks along the polyline and offsets across the deck, reports the ground height (first solid
block from above that is not foliage) and any built block standing above the planned deck bottom. Reads only.

usage: tokyo3_ring_survey_r66.py WORLD OUT.json
"""
import json, math, sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from tokyo3_plates_r66 import World, base  # noqa: E402

RING = [(-90, -85), (200, -85), (300, 60), (288, 200), (288, 470), (195, 575), (-125, 575), (-335, 470), (-335, 200), (-90, -85)]
HALF = 6
SOFT = ('leaves', 'log', 'grass', 'fern', 'flower', 'snow', 'vine', 'bush', 'sapling', 'dandelion', 'poppy', 'air', 'water')


def soft(name):
    return any(k in name for k in SOFT)


def samples(poly, step=2.0):
    for (ax, az), (bx, bz) in zip(poly, poly[1:]):
        n = max(1, int(math.hypot(bx - ax, bz - az) / step))
        dx, dz = (bx - ax) / math.hypot(bx - ax, bz - az), (bz - az) / math.hypot(bx - ax, bz - az)
        for i in range(n):
            t = i / n
            yield ax + (bx - ax) * t, az + (bz - az) * t, -dz, dx


def main():
    w = World(sys.argv[1]); out = []
    for k, (x, z, px, pz) in enumerate(samples(RING)):
        ground, built = [], []
        for o in range(-HALF, HALF + 1):
            cx, cz = int(math.floor(x + px * o)), int(math.floor(z + pz * o))
            g = None
            for y in range(200, 40, -1):
                s = base(w.state(cx, y, cz))
                if s in ('minecraft:air', 'minecraft:cave_air'): continue
                if soft(s): continue
                if g is None: g = y
                break
            ground.append(g if g is not None else 40)
            for y in range(140, (g or 40), -1):
                s = base(w.state(cx, y, cz))
                if not soft(s) and s not in ('minecraft:air',):
                    built.append((cx, y, cz, s)); break
        out.append(dict(i=k, x=round(x, 1), z=round(z, 1), ground_min=min(ground), ground_max=max(ground),
                        top_built=max([b[1] for b in built], default=None), sample=[b[3] for b in built][:2]))
    Path(sys.argv[2]).write_text(json.dumps(out), 'utf8')
    for s in out[::10]:
        print(s['i'], s['x'], s['z'], 'ground', s['ground_min'], s['ground_max'], 'built top', s['top_built'], s['sample'])


if __name__ == '__main__':
    main()
