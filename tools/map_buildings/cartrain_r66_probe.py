"""R66 car train, route A: read-only probes of the ground around the stations, the trunk road crossing and the
ceiling breakout, used to settle the build geometry (cartrain_r66_build.py). Never writes the world.

usage: cartrain_r66_probe.py WORLD [what...]   what: floor | road | surface | ceiling | junction
"""
import math, sys
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from tokyo3_plates_r66 import World, base  # noqa: E402

PHI = math.radians(49.5); UX, UZ = math.cos(PHI), math.sin(PHI)
EX, EZ = -376.5, 336.5
AIR = ('minecraft:air', 'minecraft:cave_air', 'minecraft:void_air')


def P(s, b): return EX + UX * s - UZ * b, EZ + UZ * s + UX * b
def SB(x, z): dx, dz = x - EX, z - EZ; return dx * UX + dz * UZ, -dx * UZ + dz * UX


def top(w, x, z, y0, y1):
    """First non-air block going down from y0 to y1: (y, state)."""
    for y in range(y0, y1, -1):
        s = w.state(x, y, z)
        if base(s) not in AIR: return y, s
    return None, None


def floor(w):
    print('floor station area: top block below y -380 (y name) per s,b')
    for s in range(640, 800, 6):
        row = []
        for b in (-16, -10, -7, 0, 7, 10, 16):
            x, z = P(s, b); y, st = top(w, math.floor(x), math.floor(z), -380, -520)
            row.append(f'{b:+d}:{y}{base(st or "?").split(":")[1][:10]:>11}')
        print(f's{s:4d}', ' '.join(row))


def road(w):
    from geofront_roads_r66 import ROUTES, line
    print('trunk road near the crossing: s, b, centre top, edge tops')
    for x, z, px, pz in line(ROUTES['trunk']):
        s, b = SB(x, z)
        if 640 < s < 760 and abs(b) < 60:
            ys = []
            for o in (-5, -4, 0, 4, 5):
                cx, cz = math.floor(x + px * o), math.floor(z + pz * o)
                y, st = top(w, cx, cz, -380, -520); ys.append(f'{y}{base(st or "?").split(":")[1][:8]}')
            if int(z) % 3 == 0: print(f'({x:.0f},{z:.0f}) s{s:.1f} b{b:+.1f}', ys)


def surface(w):
    print('surface station area: top block below y 130 per s,b')
    for s in range(-40, 80, 5):
        row = []
        for b in (-16, -12, -10, -7, 0, 7, 10, 12, 16):
            x, z = P(s, b); y, st = top(w, math.floor(x), math.floor(z), 130, 40)
            row.append(f'{b:+d}:{y}{base(st or "?").split(":")[1][:9]:>10}')
        print(f's{s:4d}', ' '.join(row))


def junction(w):
    print('ring junction area (-313,330): top below y 130')
    for z in range(300, 372, 4):
        row = []
        for x in range(-340, -280, 4):
            y, st = top(w, x, z, 130, 40); row.append(f'{y}{base(st or "?").split(":")[1][:3]}')
        print(f'z{z}', ' '.join(row))


def ceiling(w):
    print('ceiling column at the breakout: s, b, first non-air above the cavern void, natural rock above')
    for s in range(110, 190, 4):
        row = []
        for b in (-10, -7, 0, 7, 10):
            x, z = P(s, b); cx, cz = math.floor(x), math.floor(z)
            yy = None
            for y in range(-100, 90):
                st = w.state(cx, y, cz)
                if base(st) not in AIR and y > -60:
                    yy = (y, base(st).split(':')[1][:14]); break
            row.append(f'{b:+d}:{yy}')
        print(f's{s}', ' '.join(row))


if __name__ == '__main__':
    w = World(sys.argv[1])
    for what in sys.argv[2:] or ['floor', 'road', 'surface', 'junction', 'ceiling']:
        globals()[what](w)
