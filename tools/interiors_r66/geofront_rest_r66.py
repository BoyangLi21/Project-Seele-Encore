"""Staff rest area beside the first command room (GeoFront pyramid, owner 12-10: "36 -516 253 ... 30 -512 269 做成一个简单的休息区").

Two empty spaces off the lift concourse, both outside the walking lines:
  lower lounge  the tall hall north of the stair (floor y -517, feet -516), x 33..46 z 249..253. Two booths of
                station seats round cafe tables against the north wall, two vending machines and a bin in the
                north-east corner, a drinking fountain in the nook beside the stair foot, three ceiling lights.
  upper lounge  room B on the upper floor (floor y -513, feet -512), x 21..35 z 269..276, open to the concourse in the
                north and to the dead-end viewing corridor in the south. A booth on each side wall, vending
                machines on the west wall, fountain and coffee machine on the east wall, plants, bins.
Kept clear: the stair (x 41..43 z 254..257) and its foot (z 250..253), the lane x 33..40 z 252..258 from the low
zone to the stair, the hazard frame on the concourse (x 25..31 z 263..268), room B's middle lane x 24..32 to the
corridor, the concourse itself, and every command-room lamp cell (facility_lighting_r30.json).

Emits strict before/after rows plus the sign texts; never writes a world. Period fixtures carry their block entity
as the sixth item ({id: projectseele:period_fixture, snbt: {}}): write_deep_cells.py must list that id in
PROJECT_ENTITIES first. --no-period leaves them out (seats, plants, bins, lights and signs only).

usage: geofront_rest_r66.py WORLD OUT [--no-period] [--check]
"""
import argparse
import collections
import json
from pathlib import Path

from plan import World, REG, Plan, m

AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}
FIX = 'projectseele:period_fixture'
PART = 'projectseele:period_fixture_part'
SEAT = 'projectseele:station_seat'
LIGHT = 'projectseele:nerv_ceiling_light[hanging=true,lit=true]'
LOW, HIGH = -516, -512          # feet level of the two lounges
FRONT = {'north': (0, -1), 'south': (0, 1), 'west': (-1, 0), 'east': (1, 0)}


class Rest(Plan):
    def __init__(self, world, period=True):
        super().__init__(world)
        self.period = period
        self.items = []          # (kind, x, y, z, face) for the checks

    def seat(self, x, y, z, face):
        self.put(x, y, z, f'{SEAT}[facing={face}]')
        self.items.append(('seat', x, y, z, face))

    def fixture(self, x, y, z, kind, face, parts=0, lamp=False):
        if not self.period:
            return
        self.put(x, y, z, f'{FIX}[facing={face},kind={kind}]')
        self.tags[x, y, z] = {'id': FIX, 'snbt': '{}'}
        for k in range(1, parts + 1):
            self.put(x, y + k, z, f'{PART}[offset={k}]')
        if lamp and self.world.get(x, y + parts + 1, z) in AIR:
            # the lit machine also lights the floor round it, as on the street (ep1_details2_r66_street)
            self.put(x, y + parts + 1, z, 'minecraft:light[level=10,waterlogged=false]')
        self.items.append((kind, x, y, z, face))

    def table(self, x, y, z):
        self.fixture(x, y, z, 'cafe_table', 'south')

    def pot(self, x, y, z, plant='azalea_bush'):
        self.put(x, y, z, m('potted_' + plant))
        self.items.append(('pot', x, y, z, None))

    def bin(self, x, y, z):
        self.put(x, y, z, m('cauldron'))
        self.items.append(('bin', x, y, z, None))

    def lamp(self, x, y, z):
        self.put(x, y, z, LIGHT)
        self.items.append(('lamp', x, y, z, None))

    def wall_sign(self, x, y, z, face, lines):
        self.put(x, y, z, m(f'dark_oak_wall_sign[facing={face},waterlogged=false]'))
        self.signs.append(dict(pos=[x, y, z], front=lines, color='black'))
        self.items.append(('sign', x, y, z, face))


SIGN = ['休憩室', 'STAFF LOUNGE', 'NERV', '休息区']


def lower(p):
    y = LOW
    # Two booths against the north wall; the cells x 33, 36 and 39 at z 249 stay open as aisles to the wall seats.
    for x0 in (34, 37):
        for x in (x0, x0 + 1):
            p.seat(x, y, 249, 'south')
            p.table(x, y, 250)
            p.seat(x, y, 251, 'north')
    p.pot(40, y, 249)
    # North-east corner: drinks.
    p.bin(44, y, 249)
    p.fixture(45, y, 249, 'vending_machine', 'south', parts=1, lamp=True)
    p.fixture(46, y, 249, 'vending_machine', 'south', parts=1, lamp=True)
    # The nook beside the stair foot (x 41..43, z 249..251; the foot itself is z 252..253).
    p.fixture(42, y, 249, 'drinking_fountain', 'south')
    p.pot(41, y, 249)
    p.pot(43, y, 249, 'bamboo')
    # Ceiling lights under the hall ceiling (y -505), like the ones over the concourse at y -506.
    for x, z in ((35, 250), (38, 250), (45, 251)):
        p.lamp(x, -506, z)
    p.wall_sign(36, y + 1, 249, 'south', SIGN)


def upper(p):
    y = HIGH
    for wall, inner, face_in in ((21, 23, 'east'), (35, 33, 'west')):
        table = (wall + inner) // 2
        face_out = 'west' if face_in == 'east' else 'east'
        for z in (271, 272):
            p.seat(wall, y, z, face_in)          # against the wall, facing the table
            p.table(table, y, z)
            p.seat(inner, y, z, face_out)        # aisle side, facing the table
        p.pot(wall, y, 269)
        p.pot(wall, y, 276, 'fern')              # the corner under the stepped south wall
        p.bin(table, y, 276)
    p.fixture(21, y, 274, 'vending_machine', 'east', parts=1, lamp=True)
    p.fixture(21, y, 275, 'vending_machine', 'east', parts=1, lamp=True)
    p.fixture(35, y, 274, 'drinking_fountain', 'west')
    p.fixture(35, y, 275, 'coffee_machine', 'west', parts=1)
    p.wall_sign(21, y + 1, 270, 'east', SIGN)


# ---- guards and checks -------------------------------------------------------------------------------------------

def lamp_cells(world_root):
    d = json.loads((world_root / 'facility_lighting_r30.json').read_text('utf8'))
    return {tuple(c) for k in ('command_lamps', 'constant_lamps') for c in d.get(k, [])}


KEEP_CLEAR = (
    # (x0, x1, y0, y1, z0, z1, why)
    (41, 43, -516, -513, 250, 257, 'stair and its foot'),
    (33, 40, -516, -515, 252, 258, 'lane from the low zone to the stair'),
    (25, 31, -513, -505, 263, 268, 'hazard frame on the concourse'),
    (24, 32, -512, -510, 268, 285, 'room B middle lane and the viewing corridor'),
    (8, 46, -512, -510, 257, 267, 'upper concourse'),
)


def guard(p, world_root):
    lamps = lamp_cells(world_root)
    problems = []
    for (x, y, z), s in p.cells.items():
        old = p.world.get(x, y, z)
        if old not in AIR:
            problems.append(f'{x},{y},{z}: replaces {old}, only air is used')
        if (x, y, z) in lamps:
            problems.append(f'{x},{y},{z}: a facility lamp cell')
        for x0, x1, y0, y1, z0, z1, why in KEEP_CLEAR:
            if x0 <= x <= x1 and y0 <= y <= y1 and z0 <= z <= z1 and not s.startswith('minecraft:light'):
                problems.append(f'{x},{y},{z}: inside the {why}')
    for kind, x, y, z, face in p.items:
        if kind == 'lamp':
            if p.world.get(x, y + 1, z) in AIR:
                problems.append(f'lamp {x},{y},{z}: no ceiling above')
        elif kind == 'sign':
            dx, dz = FRONT[face]
            if p.world.get(x - dx, y, z - dz) in AIR:
                problems.append(f'sign {x},{y},{z}: nothing behind it')
        else:
            below = p.cells.get((x, y - 1, z)) or p.world.get(x, y - 1, z)
            if below in AIR:
                problems.append(f'{kind} {x},{y},{z}: floats')
    if problems:
        raise SystemExit('refused:\n' + '\n'.join(problems))


def passable(s):
    if s is None:
        return False
    b = s.split('[')[0].split(':')[1]
    if b in ('air', 'cave_air', 'void_air', 'light'):
        return True
    return any(t in b for t in ('button', 'wall_sign', 'ladder', 'torch', 'pressure_plate', 'lever', 'banner')) \
        or b == 'nerv_ceiling_light' and 'hanging=true' in s


class Grid:
    def __init__(self, world, overlay=None):
        self.w, self.over, self.c = world, overlay or {}, {}

    def get(self, x, y, z):
        k = (x, y, z)
        if k in self.over:
            return self.over[k]
        if k not in self.c:
            self.c[k] = self.w.get(x, y, z)
        return self.c[k]

    def stand(self, x, y, z):
        return passable(self.get(x, y, z)) and passable(self.get(x, y + 1, z)) and not passable(self.get(x, y - 1, z))


BOX = (-5, 70, -522, -500, 235, 305)


def flood(grid, starts):
    x0, x1, y0, y1, z0, z1 = BOX
    seen = set(s for s in starts if grid.stand(*s))
    q = collections.deque(seen)
    while q:
        x, y, z = q.popleft()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            nx, nz = x + dx, z + dz
            if not (x0 <= nx <= x1 and z0 <= nz <= z1):
                continue
            for dy in (0, 1, -1):
                ny = y + dy
                if dy == 1 and not passable(grid.get(x, y + 2, z)):
                    continue
                if dy == -1 and not passable(grid.get(nx, y + 1, nz)):
                    continue
                if y0 <= ny <= y1 and grid.stand(nx, ny, nz):
                    if (nx, ny, nz) not in seen:
                        seen.add((nx, ny, nz))
                        q.append((nx, ny, nz))
                    break
    return seen


STARTS = [(37, LOW, 258), (42, HIGH, 259), (28, HIGH, 266), (20, LOW, 260)]


def check(p, world_root):
    before = flood(Grid(p.world), STARTS)
    after = flood(Grid(p.world, p.cells), STARTS)
    taken = {(x, y, z) for (x, y, z) in p.cells}
    lost = sorted(c for c in before - after if c not in taken and (c[0], c[1] - 1, c[2]) not in taken)
    report = dict(reach_before=len(before), reach_after=len(after), cells_cut_off=lost[:40], n_cut_off=len(lost))
    unreachable = []
    for kind, x, y, z, face in p.items:
        if kind in ('lamp', 'sign', 'cafe_table', 'pot'):
            continue                                                 # a table is used from its seats; pots are decor
        sides = [(x + dx, y, z + dz) for dx, dz in FRONT.values()]
        if kind != 'seat' and face:
            sides = [(x + FRONT[face][0], y, z + FRONT[face][1])]    # a machine is used from its front
        if not any(s in after for s in sides):
            unreachable.append(f'{kind} {x},{y},{z}')
    report['unreachable'] = unreachable
    # Every planned cell must stand on something solid after the write (no floating blocks).
    floating = [f'{x},{y},{z}' for (x, y, z), s in p.cells.items()
                if not s.startswith(('minecraft:light', LIGHT.split('[')[0], 'minecraft:dark_oak_wall_sign'))
                and (p.cells.get((x, y - 1, z)) or p.world.get(x, y - 1, z)) in AIR]
    report['floating'] = floating
    return report


def plan_view(p):
    out = []
    marks = {'seat': 'S', 'cafe_table': 'T', 'vending_machine': 'V', 'drinking_fountain': 'F', 'coffee_machine': 'C',
             'pot': 'P', 'bin': 'B', 'sign': '"', 'lamp': '*'}
    for title, y, xs, zs in (('lower lounge, feet y -516 (floor -517)', LOW, range(31, 49), range(247, 262)),
                             ('upper lounge, feet y -512 (floor -513)', HIGH, range(18, 39), range(266, 287))):
        out.append(title + '   x ' + f'{xs.start}..{xs.stop - 1}' + ' across, z down')
        out.append('      ' + ''.join(str(abs(x) % 10) for x in xs))
        items = {(x, z): marks.get(k, '?') for k, x, yy, z, f in p.items if yy == y}
        for z in zs:
            row = ''
            for x in xs:
                if (x, z) in items:
                    row += items[x, z]
                    continue
                s = p.world.get(x, y, z)
                below = p.world.get(x, y - 1, z)
                if s in AIR and below not in AIR:
                    row += '.'
                elif s in AIR:
                    row += ' '
                else:
                    row += '#'
            out.append(f'{z:5d} ' + row)
        out.append('')
    out.append('S station seat (letter shows the cell; facing in rows.json)  T cafe table  V vending machine')
    out.append('F drinking fountain  C coffee machine  P potted plant  B bin (cauldron)  " wall sign  # wall/solid')
    out.append('. floor  (blank) open drop / void. Ceiling lights hang at y -506: (35,250) (38,250) (45,251).')
    return '\n'.join(out)


def generate(world_root, period=True):
    p = Rest(World(world_root / REG), period)
    lower(p)
    upper(p)
    guard(p, world_root)
    return p


if __name__ == '__main__':
    cli = argparse.ArgumentParser()
    cli.add_argument('world', type=Path)
    cli.add_argument('out', type=Path)
    cli.add_argument('--no-period', action='store_true')
    cli.add_argument('--check', action='store_true')
    a = cli.parse_args()
    p = generate(a.world, not a.no_period)
    a.out.mkdir(parents=True, exist_ok=True)
    rows = p.rows()
    name = 'rows_no_period.json' if a.no_period else 'rows.json'
    (a.out / name).write_text('[\n' + ',\n'.join(json.dumps(r, ensure_ascii=False) for r in rows) + '\n]\n', 'utf8')
    (a.out / 'signs.json').write_text(json.dumps(p.signs, indent=2, ensure_ascii=False), 'utf8')
    (a.out / 'entities.json').write_text('[]\n', 'utf8')
    (a.out / ('plan_view_no_period.txt' if a.no_period else 'plan_view.txt')).write_text(plan_view(p), 'utf8')
    print(name, len(rows), 'rows,', sum(len(r) > 5 for r in rows), 'with a block entity,', len(p.signs), 'signs')
    if a.check:
        r = check(p, a.world)
        (a.out / ('check_no_period.json' if a.no_period else 'check.json')).write_text(json.dumps(r, indent=2), 'utf8')
        print(json.dumps(r, indent=1, ensure_ascii=False))
