"""R66 Tokyo-3 option C, part (a): octagonal ground plates with corner reservoirs.

Each lot's lawn ring (31 x 31 around a tower or an empty lot of the cross) is cut to a chamfered octagon:
the four corners beyond |dx|+|dz| = 22 become shallow water (y79-80, flush with the plate), and the
diagonal edge gets a two-block light grey kerb. Around a road crossing the four corner pools of the
neighbouring lots read as one diamond reservoir split by the streets, as in the TV series' lowered city.

Only ground blocks of the lawn ring change, and only where the column above is clear: nothing inside a
tower footprint or its shaft-wall ring, the core plinth, trees, poles, shelters, battlefield or
street-pass cells. Reads a stopped copy of the world and writes rows for write_deep_cells.py plus a
preview image; it never writes the world.

usage: tokyo3_plates_r66.py WORLD OUT_DIR [--park-strip-skip]
"""
import argparse, io, json, math, struct, sys, zlib
from collections import Counter
from pathlib import Path

import nbtlib

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from map_pipeline.city_protection import unpack  # noqa: E402

REGION = 'dimensions/projectseele/geofront/region'
GROUND = {'minecraft:grass_block', 'minecraft:dirt', 'minecraft:coarse_dirt', 'minecraft:podzol', 'minecraft:moss_block',
          'minecraft:rooted_dirt'}
UNDER = GROUND | {'minecraft:stone', 'minecraft:andesite', 'minecraft:diorite', 'minecraft:granite', 'minecraft:gravel',
                  'minecraft:deepslate', 'minecraft:tuff', 'minecraft:cobblestone'}
PLANTS = {'minecraft:short_grass', 'minecraft:grass', 'minecraft:tall_grass', 'minecraft:fern', 'minecraft:large_fern',
          'minecraft:dandelion', 'minecraft:poppy', 'minecraft:azure_bluet', 'minecraft:oxeye_daisy', 'minecraft:cornflower',
          'minecraft:snow'}
WATER = 'minecraft:water[level=0]'
KERB = 'minecraft:light_gray_concrete'
HALF, CUT = 15, 8           # lot ring half width; corners cut 8 blocks deep (6 read as specks from above)
# Empty lots of the cross (survey 11-29); the central strip x 30, z 220..300 becomes the park instead.
EMPTY_LOTS = [(70, 220), (110, 300), (-90, 140), (150, 140), (-210, 340), (230, 340), (30, 460), (30, 500), (70, 500), (-10, 540)]
PARK_STRIP = {(30, 220), (30, 260), (30, 300)}


class World:
    """Block states of a stopped world, read chunk by chunk."""
    def __init__(self, root):
        self.root = Path(root); self.cache = {}

    def _chunk(self, cx, cz):
        key = (cx, cz)
        if key in self.cache: return self.cache[key]
        p = self.root / REGION / f'r.{cx >> 5}.{cz >> 5}.mca'; sections = {}
        if p.exists():
            with open(p, 'rb') as f:
                f.seek(((cz & 31) * 32 + (cx & 31)) * 4); loc = struct.unpack('>I', f.read(4))[0]
                if loc >> 8:
                    f.seek((loc >> 8) * 4096); ln, comp = struct.unpack('>IB', f.read(5)); data = f.read(ln - 1)
                    root = nbtlib.File.parse(io.BytesIO(zlib.decompress(data) if comp == 2 else data))
                    for s in root.get('sections', []):
                        if 'block_states' in s: sections[int(s['Y'])] = s['block_states']
        self.cache[key] = sections; return sections

    def state(self, x, y, z):
        bs = self._chunk(x >> 4, z >> 4).get(y >> 4)
        if bs is None: return 'minecraft:air'
        pal = bs['palette']
        if 'data' in bs:
            bits = max(4, math.ceil(math.log2(len(pal)))); per = 64 // bits
            i = ((y & 15) * 16 + (z & 15)) * 16 + (x & 15)
            v = (int(bs['data'][i // per]) & 0xFFFFFFFFFFFFFFFF) >> ((i % per) * bits) & ((1 << bits) - 1)
        else:
            v = 0
        e = pal[v]; name = str(e['Name'])
        if 'Properties' in e and len(e['Properties']):
            name += '[' + ','.join(f'{k}={e["Properties"][k]}' for k in sorted(e['Properties'])) + ']'
        return name


def base(state): return state.split('[', 1)[0]


def lots(world):
    """(centre x, centre z, footprint half width or None) for every lot that gets a plate."""
    path = next((Path(world) / 'dimensions/projectseele/geofront/data').glob('projectseele_city_rigid_topology_r45_*.dat'))
    towers = nbtlib.load(path)['data']['Towers']
    result = []
    for i, t in enumerate(towers):
        x, y, z = unpack(int(t['Centre'])); fp = t['Footprint']
        w = int(fp['MaxX']) - int(fp['MinX']) + 1; dz = int(fp['MaxZ']) - int(fp['MinZ']) + 1
        if w != dz or (x - 30) % 40 or (z - 20) % 40: continue          # private imported towers 93-95 keep their lots
        result.append((x, z, (w - 1) // 2, i))
    for x, z in EMPTY_LOTS: result.append((x, z, None, None))
    return [l for l in result if (l[0], l[1]) not in PARK_STRIP]


def protected_cells(world):
    root = Path(world); cells = set()
    bf = json.loads((root / 'battlefield_r21.json').read_text('utf8'))
    for c in bf['cells']: cells.add((c[0], c[1], c[2]))
    shelters = [tuple(s) for s in bf.get('permanent_shelters_r66', [])]
    flat = json.loads((root / 'street_pass_r64.json').read_text('utf8'))['cells']   # x, y, z triples, flattened
    for i in range(0, len(flat), 3): cells.add((flat[i], flat[i + 1], flat[i + 2]))
    return cells, shelters


def plan(world_root):
    w = World(world_root); prot, shelters = protected_cells(world_root); rows = []; skipped = Counter(); per_lot = {}
    # Ground-level fixtures only: overhead wires (y 85+) span lots without touching the ground.
    prot_cols = {(x, z) for x, y, z in prot if 78 <= y <= 83}
    near_shelter = {(sx + dx, sz + dz) for sx, _, sz in shelters for dx in range(-4, 5) for dz in range(-4, 5)}
    for cx, cz, half, tid in lots(world_root):
        n = 0
        for dx in range(-HALF, HALF + 1):
            for dz in range(-HALF, HALF + 1):
                d = abs(dx) + abs(dz)
                if d < 2 * HALF - CUT - 1: continue                       # only the kerb band and the corners
                x, z = cx + dx, cz + dz
                if half is not None and abs(dx) <= half + 2 and abs(dz) <= half + 2: skipped['footprint'] += 1; continue
                if half is not None and abs(dz) <= 2 and half + 1 <= dx <= half + 5: skipped['core plinth'] += 1; continue
                if (x, z) in near_shelter: skipped['shelter'] += 1; continue
                if any((x + a, z + b) in prot_cols for a in (-1, 0, 1) for b in (-1, 0, 1)): skipped['battlefield/pass'] += 1; continue
                ground, above, above2, under = w.state(x, 80, z), w.state(x, 81, z), w.state(x, 82, z), w.state(x, 79, z)
                if base(ground) not in GROUND: skipped['not lawn'] += 1; continue
                if base(above) != 'minecraft:air' and base(above) not in PLANTS: skipped['column taken'] += 1; continue
                if base(above2) not in ('minecraft:air',) and base(above2) not in PLANTS and not base(above2).endswith('leaves'): skipped['column taken'] += 1; continue
                if d >= 2 * HALF - CUT + 1:                                 # corner: reservoir
                    if base(under) not in UNDER: skipped['no floor'] += 1; continue
                    rows.append([x, 80, z, ground, WATER]); rows.append([x, 79, z, under, WATER])
                else:                                                       # the octagon's diagonal edge
                    rows.append([x, 80, z, ground, KERB])
                if base(above) in PLANTS: rows.append([x, 81, z, above, 'minecraft:air'])
                n += 1
        per_lot[f'{cx},{cz}'] = n
    # A reservoir column must not touch open air at y79-80 that is not water itself; drop leaking columns
    # (and the kerb or plant rows that came with them) until none is left.
    open_air = ('minecraft:air', 'minecraft:cave_air')
    while True:
        water = {(r[0], r[1], r[2]) for r in rows if r[4] == WATER}
        leaking = {(x, z) for x, y, z in water for nx, nz in ((1, 0), (-1, 0), (0, 1), (0, -1))
                   if (x + nx, y, z + nz) not in water and base(w.state(x + nx, y, z + nz)) in open_air}
        if not leaking: break
        skipped['would leak'] += len(leaking)
        rows = [r for r in rows if (r[0], r[2]) not in leaking]
    return rows, skipped, per_lot, []


def preview(rows, out, x0=-340, z0=-20, x1=320, z1=600):
    from PIL import Image, ImageDraw
    img = Image.new('RGB', (x1 - x0 + 1, z1 - z0 + 1), (30, 30, 30)); px = img.load()
    for x, y, z, before, after in rows:
        if x0 <= x <= x1 and z0 <= z <= z1 and y == 80:
            px[x - x0, z - z0] = (40, 110, 230) if after == WATER else (190, 190, 190)
    img.resize((img.width * 2, img.height * 2), Image.NEAREST).save(out)


def main():
    ap = argparse.ArgumentParser(); ap.add_argument('world'); ap.add_argument('out')
    a = ap.parse_args(); out = Path(a.out); out.mkdir(parents=True, exist_ok=True)
    rows, skipped, per_lot, leaks = plan(a.world)
    seen = Counter((r[0], r[1], r[2]) for r in rows); dup = [k for k, v in seen.items() if v > 1]
    (out / 'plates_rows.json').write_text(json.dumps(rows, ensure_ascii=False), 'utf8')
    preview(rows, out / 'plates_preview.png')
    summary = dict(rows=len(rows), water=sum(r[4] == WATER for r in rows), kerb=sum(r[4] == KERB for r in rows),
                   lots=len(per_lot), skipped=dict(skipped), duplicates=len(dup), leaks=len(leaks), leak_sample=leaks[:10])
    (out / 'plates_summary.json').write_text(json.dumps(summary, ensure_ascii=False, indent=1), 'utf8')
    print(json.dumps(summary, ensure_ascii=False))


if __name__ == '__main__':
    main()
