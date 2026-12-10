"""R66 car train: offline check of the rows from cartrain_r66_build.py against the world they were planned on.

  * every rows file: before states equal the world now, no cell twice across files, no block entity, no protected cell
  * the platform envelope (14 wide, 20 / 9 tall, see cartrain_r66_geom.env_h) is air in the world after the rows
  * ASCII cross-sections (b across, y up) at the given s values, world after the rows

usage: cartrain_r66_check.py WORLD ROWS_DIR [s ...]
"""
import json, math, sys
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE)); sys.path.insert(0, str(HERE.parent))
import cartrain_r66_build  # noqa: E402,F401  (sets the route geometry)
import cartrain_r66_geom as G  # noqa: E402
from tokyo3_plates_r66 import protected_cells  # noqa: E402

CH = {'minecraft:air': ' ', 'minecraft:cave_air': ' ', 'minecraft:stone': '#', 'minecraft:dirt': 'd', 'minecraft:grass_block': 'g',
      'minecraft:gray_concrete': 'G', 'minecraft:light_gray_concrete': 'L', 'minecraft:iron_block': 'I', 'minecraft:iron_bars': '|',
      'minecraft:chain': ':', 'minecraft:polished_deepslate': 'D', 'minecraft:sea_lantern': '*', 'minecraft:light_gray_stained_glass': 'o',
      'trafficcraft:asphalt': 'a', 'projectseele:nerv_shaft_panel': 'P', 'projectseele:nerv_strip_light': '+',
      'projectseele:nerv_hazard_paving': 'h', 'projectseele:nerv_wall_panel': 'W', 'minecraft:stone_button': 'B',
      'minecraft:red_concrete': 'r', 'minecraft:white_concrete': 'w', 'minecraft:yellow_concrete': 'y', 'minecraft:water': '~'}


def ch(st):
    n = st.split('[', 1)[0]
    if n in CH: return CH[n]
    if 'leaves' in n: return 'T'
    if '_log' in n: return 'T'
    if 'asphalt' in n or 'trafficcraft' in n: return 'A'
    return '?'


def main():
    world, d = Path(sys.argv[1]), Path(sys.argv[2]); svals = [float(v) for v in sys.argv[3:]]
    R = G.Reader(world); prot, _ = protected_cells(world)
    after, n_files, problems = {}, 0, Counter(); seen = Counter()
    for f in sorted(d.glob('rows_[0-9]*.json')):
        n_files += 1
        for x, y, z, before, aft in json.loads(f.read_text('utf8')):
            seen[(x, y, z)] += 1; after[(x, y, z)] = aft
            if R.get(x, y, z) != before: problems['before differs'] += 1
            if R.has_be(x, y, z): problems['block entity'] += 1
            if (x, y, z) in prot: problems['protected'] += 1
            if not R.has_section(x, y, z): problems['section missing'] += 1
    problems['cell in two files'] = sum(1 for v in seen.values() if v > 1)
    allrows = json.loads((d / 'rows_all.json').read_text('utf8'))
    problems['rows_all differs from parts'] = int(len(allrows) != sum(seen.values()))
    st = lambda x, y, z: after.get((x, y, z)) or R.get(x, y, z)
    # envelope read-back
    bad = Counter(); where = []; cells = 0
    for x, z, s, b in G.columns(G.PIT0 - 0.3 + 0.31, G.S_END + 0.3, G.ENV_HALF):
        lo, hi = G.env_cells(s)
        for y in range(lo, hi + 1):
            cells += 1; n = st(x, y, z).split('[', 1)[0]
            if n not in ('minecraft:air', 'minecraft:cave_air', 'minecraft:light'):
                bad[n] += 1
                if len(where) < 20: where.append([x, y, z, round(s, 1), round(b, 1), n])
    print(json.dumps(dict(files=n_files, rows=sum(seen.values()), problems=dict(problems), envelope_cells=cells,
                          envelope_not_air=dict(bad), first=where), indent=1))
    for s0 in svals:
        r0 = G.rail(s0)
        ys = range(int(r0) + 24, int(r0) - 8, -1)
        byb = {}
        for bb in range(-14, 15):                    # a true perpendicular slice: the cell under each point
            px, pz = G.xz(s0, bb); byb[bb] = (int(math.floor(px)), int(math.floor(pz)))
        bs = sorted(byb)
        print(f'\ns = {s0}  rail {r0:.1f}  (b from {bs[0]} to {bs[-1]}, left = -b)')
        for y in ys:
            print(f'{y:5d} ' + ''.join(ch(st(byb[b][0], y, byb[b][1])) for b in bs))


if __name__ == '__main__':
    main()
