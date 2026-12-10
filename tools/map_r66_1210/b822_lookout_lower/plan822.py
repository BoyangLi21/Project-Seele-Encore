"""Batch 822: lower the Ep2 lookout deck (batches 800-802) by 4, from walking surface 207 to 203.

Reads the formal world only. Writes rows.json / signs.json / entities.json next to this script.
- deck x -304..-290, z -324..-311 and landing x -292..-290, z -328..-325: every column's content from y 206 up
  moves down 4 (floor 206 -> 202, rails/benches/telescope 207 -> 203, lanterns/observer 208 -> 204); the base
  rows 202..205 under the old floor go (202 becomes the floor, the rest air or the moved props).
- stair x -307..-293 (treads z -327..-325, rail z -328): the top tread is now x -297 (y 202, walking 203);
  x -296..-293 become a level walkway at the landing's level: polished andesite floor at 202, the north rail
  stone bricks at 202 with a wall at 203, everything above air.
- the car park sign stays where it is (it is on the car park kerb, not on the deck): no signs.
"""
import json
from pathlib import Path

from plan import REG, World

FORMAL = 'F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025'
HERE = Path(__file__).resolve().parent
DROP = 4
OLD_FLOOR, NEW_FLOOR = 206, 202
SCAN_TOP = 220                      # everything from NEW_FLOOR to here is planned explicitly in the touched columns
DECK = dict(x0=-304, x1=-290, z0=-324, z1=-311)
LANDING = dict(x0=-292, x1=-290, z0=-328, z1=-325)
STAIR = dict(x0=-307, x1=-293, z0=-327, z1=-325, base=192)
TOP_TREAD_X = STAIR['x0'] + (NEW_FLOOR - STAIR['base'])   # -297: its tread at 202 is the new top step
WALK_X = range(TOP_TREAD_X + 1, STAIR['x1'] + 1)  # -296..-293
RAIL_Z = STAIR['z0'] - 1
AIR = 'minecraft:air'
AIRS = {AIR, 'minecraft:cave_air', 'minecraft:void_air'}
WALL = 'minecraft:stone_brick_wall'
BRICKS = {'minecraft:stone_bricks', 'minecraft:mossy_stone_bricks', 'minecraft:cracked_stone_bricks'}
# the batch-800 builder's wall rule (build.py step 10): connect to walls and to these full blocks
FULLSET = {'minecraft:stone_bricks', 'minecraft:mossy_stone_bricks', 'minecraft:cracked_stone_bricks', 'minecraft:stone', 'minecraft:dirt',
           'minecraft:grass_block', 'minecraft:polished_andesite', 'minecraft:smooth_stone', 'trafficcraft:concrete', 'trafficcraft:asphalt',
           'minecraft:polished_deepslate', 'minecraft:chiseled_stone_bricks'}


def base(s):
    return s.split('[')[0]


def in_rect(x, z, r):
    return r['x0'] <= x <= r['x1'] and r['z0'] <= z <= r['z1']


GROUND_REACH = 6
NATURAL = {'minecraft:grass_block', 'minecraft:dirt', 'minecraft:coarse_dirt', 'minecraft:stone', 'minecraft:andesite',
           'minecraft:granite', 'minecraft:diorite', 'minecraft:gravel'}
PLANTS = {'minecraft:grass', 'minecraft:tall_grass', 'minecraft:fern', 'minecraft:large_fern', 'minecraft:dandelion',
          'minecraft:poppy', 'minecraft:snow'}


def in_complex(x, z):
    """deck, landing, stair with both rails"""
    return in_rect(x, z, DECK) or in_rect(x, z, LANDING) or (STAIR['x0'] <= x <= STAIR['x1'] and STAIR['z0'] - 1 <= z <= STAIR['z1'] + 1)


def shift_columns():
    return [(x, z) for x in range(DECK['x0'], DECK['x1'] + 1) for z in range(LANDING['z0'], DECK['z1'] + 1)
            if in_rect(x, z, DECK) or in_rect(x, z, LANDING)]


def main():
    assert list(WALK_X) == [-296, -295, -294, -293], list(WALK_X)
    w = World(Path(FORMAL) / REG)
    get = lambda x, y, z: w.get(x, y, z)
    after = {}
    # deck + landing: content from OLD_FLOOR up moves down DROP
    for x, z in shift_columns():
        assert base(get(x, OLD_FLOOR, z)) in BRICKS | {'minecraft:polished_andesite', 'minecraft:smooth_stone'}, (x, z, get(x, OLD_FLOOR, z))
        for y in range(SCAN_TOP - DROP + 1, SCAN_TOP + DROP + 1):
            assert get(x, y, z) in AIRS, ('not clear above the deck', x, y, z, get(x, y, z))
        for y in range(NEW_FLOOR, SCAN_TOP + 1):
            after[x, y, z] = get(x, y + DROP, z)
    # stair top: treads above the new floor go, a level walkway at the landing's level instead
    top_tread_x = TOP_TREAD_X
    assert base(get(top_tread_x, NEW_FLOOR, -326)) == 'minecraft:stone_brick_stairs'
    for x in WALK_X:
        tread_y = STAIR['base'] + (x - STAIR['x0'])
        for z in range(STAIR['z0'], STAIR['z1'] + 1):
            assert base(get(x, tread_y, z)) == 'minecraft:stone_brick_stairs', (x, tread_y, z, get(x, tread_y, z))
            after[x, NEW_FLOOR, z] = 'minecraft:polished_andesite'
            for y in range(NEW_FLOOR + 1, SCAN_TOP + 1):
                after[x, y, z] = AIR
        assert base(get(x, tread_y + 1, RAIL_Z)) == WALL, (x, get(x, tread_y + 1, RAIL_Z))
        old = get(x, NEW_FLOOR, RAIL_Z)
        after[x, NEW_FLOOR, RAIL_Z] = old if base(old) in BRICKS else 'minecraft:stone_bricks'
        after[x, NEW_FLOOR + 1, RAIL_Z] = WALL          # connections below
        for y in range(NEW_FLOOR + 2, SCAN_TOP + 1):
            after[x, y, RAIL_Z] = AIR

    # natural ground within GROUND_REACH of the complex standing above the new floor: cut back to the floor level
    # (found: a 1-high grass strip at z -330, x -292..-288, two north of the landing rail)
    trimmed = []
    for x in range(STAIR['x0'] - GROUND_REACH, DECK['x1'] + GROUND_REACH + 1):
        for z in range(LANDING['z0'] - GROUND_REACH, DECK['z1'] + GROUND_REACH + 1):
            if in_complex(x, z):
                continue
            top = None
            for y in range(SCAN_TOP, NEW_FLOOR, -1):
                s = get(x, y, z)
                if s not in AIRS and base(s) not in PLANTS and not base(s).endswith(('_leaves', '_log')):
                    top = y
                    break
            if top is None:
                continue
            col = [get(x, y, z) for y in range(NEW_FLOOR, top + 1)]
            assert all(base(s) in NATURAL for s in col), (x, z, col)
            assert not any(base(get(x, y, z)).endswith('_log') for y in range(top + 1, SCAN_TOP + 1)), ('trunk on cut ground', x, z)
            grass = next((s for s in reversed(col) if base(s) == 'minecraft:grass_block'), 'minecraft:grass_block[snowy=false]')
            after[x, NEW_FLOOR, z] = grass
            for y in range(NEW_FLOOR + 1, top + 1):
                after[x, y, z] = AIR
            if base(get(x, top + 1, z)) in PLANTS:
                after[x, top + 1, z] = AIR
            trimmed.append([x, z, top])

    cur = lambda x, y, z: after.get((x, y, z)) or get(x, y, z)
    # walls: recompute the new rail walls and check every other wall in or next to the touched cells
    def wall_state(x, y, z):
        con = {}
        for nm, dx, dz in (('east', 1, 0), ('north', 0, -1), ('south', 0, 1), ('west', -1, 0)):
            n = cur(x + dx, y, z + dz)
            con[nm] = 'low' if ('_wall' in base(n) or base(n) in FULLSET) else 'none'
        straight = (con['north'] != 'none' and con['south'] != 'none' and con['east'] == 'none' and con['west'] == 'none') or \
                   (con['east'] != 'none' and con['west'] != 'none' and con['north'] == 'none' and con['south'] == 'none')
        up = 'false' if straight and cur(x, y + 1, z) in AIRS else 'true'
        return '%s[east=%s,north=%s,south=%s,up=%s,waterlogged=false,west=%s]' % (base(cur(x, y, z)), con['east'], con['north'], con['south'], up, con['west'])

    for x in WALK_X:
        after[x, NEW_FLOOR + 1, RAIL_Z] = wall_state(x, NEW_FLOOR + 1, RAIL_Z)
    near = set()
    for (x, y, z) in list(after):
        for dx, dy, dz in ((0, 0, 0), (1, 0, 0), (-1, 0, 0), (0, 0, 1), (0, 0, -1), (0, -1, 0)):
            near.add((x + dx, y + dy, z + dz))
    wall_fixes = []
    for p in sorted(near):
        s = cur(*p)
        if base(s) == WALL:
            want = wall_state(*p)
            if want != s:
                wall_fixes.append((p, s, want))
                after[p] = want
    rows = []
    for (x, y, z), s in sorted(after.items()):
        old = get(x, y, z)
        if old is None:
            raise SystemExit(('unsaved chunk', x, y, z))
        if old != s:
            rows.append([x, y, z, old, s])
    (HERE / 'rows.json').write_text(json.dumps(rows, ensure_ascii=False), 'utf8')
    (HERE / 'signs.json').write_text('[]', 'utf8')
    (HERE / 'entities.json').write_text('[]', 'utf8')
    xs, ys, zs = zip(*[(r[0], r[1], r[2]) for r in rows])
    info = dict(rows=len(rows), bbox=[[min(xs), min(ys), min(zs)], [max(xs), max(ys), max(zs)]],
                wall_fixes=[[list(p), a, b] for p, a, b in wall_fixes], top_tread_x=top_tread_x, ground_trimmed=trimmed)
    (HERE / 'plan_info.json').write_text(json.dumps(info, indent=1, ensure_ascii=False), 'utf8')
    print(json.dumps(info, indent=1, ensure_ascii=False))


if __name__ == '__main__':
    main()
