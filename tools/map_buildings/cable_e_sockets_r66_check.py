"""Phase E (umbilical R66): offline check of socket rows against a stopped world. Reads only; writes a report.

usage: check_socket_rows.py WORLD ROWS.json [ROWS.json ...] --out REPORT.json

For every row:
  * before-state equals the world now (what write_deep_cells.py's preflight compares), and whether a block entity
    already sits in the cell;
  * flags: lift-owned (inside a city lift hatch / raised / lowered volume of either building list), lift-shaft
    (Moving Elevators travel, doors, controllers), launch (installed launch/recovery space and mechanical cells),
    street-pass (street_pass_r64.json), fixture-table (battlefield_r21.json cells), anchor (a tower's fixed dome
    anchor or core), near-shelter (within 4 of an R66 permanent shelter), duplicate;
  * a block entity the row gives that write_deep_cells.py does not take yet.
For every socket row (after = projectseele:umbilical_pylon):
  * support below, nothing collidable above;
  * line of sight as EvaUmbilicalR66.seen() tests it (one ray from the chest, 0.55 x 60 above the feet, to the
    socket's centre; the socket's own cell may stop it), from every standable Unit position on a 2-block grid within
    the 24-block horizontal plug reach, in the lowered city (the world as it is) and the raised city (every tower's
    raised volume solid);
  * the nearest launch exit, other sockets within reach.
And for every launch exit of the installed route directory: the nearest socket (existing or planned) and whether the
release auto-plug (32 blocks horizontal, same operating region) reaches it.
"""
import argparse
import json
import math
import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools')
sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools/map_buildings')
sys.path.insert(0, str(Path(__file__).resolve().parent))
import nbtlib  # noqa: E402
import write_deep_cells as wdc  # noqa: E402
from map_pipeline.city_protection import load as city_load, unpack  # noqa: E402
from map_pipeline.lift_protection import load as lift_load  # noqa: E402
from map_pipeline.launch_protection import load as launch_load  # noqa: E402
from tokyo3_plates_r66 import World  # noqa: E402
from scan_pylons import scan  # noqa: E402

SOCKET = 'projectseele:umbilical_pylon'
REACH, LAUNCH_REACH = 24.0, 32.0
HEIGHT, CHEST, HALF = 60.0, 0.55 * 60.0, 8.5
PASSABLE = {'minecraft:' + n for n in ('air', 'cave_air', 'void_air', 'water', 'light', 'short_grass', 'grass',
                                       'tall_grass', 'fern', 'large_fern', 'dandelion', 'poppy', 'azure_bluet',
                                       'oxeye_daisy', 'cornflower', 'structure_void')}


def passable(state):
    return state.split('[', 1)[0] in PASSABLE


def real_state_and_entities(world, cells):
    """Exact states (write_deep_cells decoding) and block entity ids at the given cells."""
    folder = Path(world) / wdc.REGION
    out, chunks = {}, {}
    for x, y, z in cells:
        key = x >> 4, z >> 4
        if key not in chunks:
            buf = (folder / f'r.{x >> 9}.{z >> 9}.mca').read_bytes()
            root = wdc.read_chunk(buf, *key)[3]
            ents = {(int(e['x']), int(e['y']), int(e['z'])): str(e['id']) for e in root.get('block_entities', [])}
            chunks[key] = (root, ents)
        root, ents = chunks[key]
        out[x, y, z] = (wdc.block_at(root, x, y, z), ents.get((x, y, z)))
    return out


def tool_takes(entity, after):
    eid = str(entity.get('id', ''))
    if eid == 'trafficcraft:colored_block_entity':
        return True
    if not ((eid.startswith('mtr:') or eid in wdc.MOVING_ELEVATOR_ENTITIES or eid in wdc.PROJECT_ENTITIES
             or eid in wdc.FURNISHING_ENTITIES) and isinstance(entity.get('snbt'), str)):
        return False
    return after.split('[')[0] in wdc.FURNISHING_ENTITIES.get(eid, {wdc.MOVING_ELEVATOR_ENTITIES.get(eid, eid)})


def anchors(world):
    path = next(Path(world, 'dimensions/projectseele/geofront/data').glob('projectseele_city_rigid_topology_r45_*.dat'))
    data = nbtlib.load(path)['data']
    cells = set()
    for t in list(data['Towers']) + list(data['LowriseAddonR48']['Original96Towers']):
        for v in t.get('NegativeDomeAnchorMask', []):
            cells.add(unpack(int(v)))
        if 'FixedCorePos' in t:
            cells.add(unpack(int(t['FixedCorePos'])))
    return cells


def box_hits(protection, cell):
    x, y, z = cell
    return [ident for ident, b in protection.by_chunk.get((x // 16, z // 16), ())
            if b[0] <= x <= b[3] and b[1] <= y <= b[4] and b[2] <= z <= b[5]]


class State:
    """Collision lookups for one city state: the world as it is, plus solid volumes (the raised towers)."""

    def __init__(self, world, solids, overrides):
        self.w, self.over = world, overrides
        self.solids = {}
        for b in solids:
            for cx in range(b[0] >> 4, (b[3] >> 4) + 1):
                for cz in range(b[2] >> 4, (b[5] >> 4) + 1):
                    self.solids.setdefault((cx, cz), []).append(b)
        self.cache = {}

    def solid(self, x, y, z):
        key = (x, y, z)
        if key in self.cache:
            return self.cache[key]
        if key in self.over:
            r = not passable(self.over[key])
        elif any(b[0] <= x <= b[3] and b[1] <= y <= b[4] and b[2] <= z <= b[5] for b in self.solids.get((x >> 4, z >> 4), ())):
            r = True
        else:
            r = not passable(self.w.state(x, y, z))
        self.cache[key] = r
        return r


def ray_clear(st, a, b, target):
    """Amanatides-Woo walk from a to b; True when no collidable cell other than the target lies on the way."""
    x, y, z = (math.floor(v) for v in a)
    d = [b[i] - a[i] for i in range(3)]
    step = [1 if v > 0 else -1 if v < 0 else 0 for v in d]
    tmax, tdelta = [], []
    for i, p in enumerate((x, y, z)):
        if d[i] == 0:
            tmax.append(math.inf); tdelta.append(math.inf)
        else:
            edge = p + (1 if d[i] > 0 else 0)
            tmax.append((edge - a[i]) / d[i]); tdelta.append(abs(1 / d[i]))
    cell = [x, y, z]
    for _ in range(4096):
        if tuple(cell) == target:
            return True
        if st.solid(*cell):
            return False
        i = tmax.index(min(tmax))
        if tmax[i] > 1:
            return True
        cell[i] += step[i]
        tmax[i] += tdelta[i]
    return False


def stance(st, ux, uz):
    """Feet y of a Unit centred at (ux, uz), or None when it cannot stand there."""
    cx, cz = math.floor(ux), math.floor(uz)
    top = None
    for y in range(100, 60, -1):
        if st.solid(cx, y, cz):
            top = y
            break
    if top is None:
        return None
    feet = top + 1
    for ox in (-8, 0, 8):
        for oz in (-8, 0, 8):
            for y in range(feet + 2, feet + int(HEIGHT) - 1, 4):
                if st.solid(cx + ox, y, cz + oz):
                    return None
    return feet


def sight(st, socket):
    sx, sy, sz = socket
    target = (sx + .5, sy + .5, sz + .5)
    stood = seen = 0
    best = None
    for gx in range(-24, 25, 2):
        for gz in range(-24, 25, 2):
            ux, uz = sx + .5 + gx, sz + .5 + gz
            if math.hypot(gx, gz) > REACH:
                continue
            feet = stance(st, ux, uz)
            if feet is None:
                continue
            stood += 1
            if ray_clear(st, (ux, feet + CHEST, uz), target, socket):
                seen += 1
                dist = math.hypot(gx, gz)
                if best is None or dist < best[0]:
                    best = (round(dist, 1), [round(ux, 1), feet, round(uz, 1)])
    return dict(standable=stood, line_of_sight=seen, share=round(seen / stood, 2) if stood else 0.0,
                nearest_seen=best and best[1], nearest_seen_distance=best and best[0])


def regions(world):
    ra = json.loads((Path(world) / 'ROOT_AIR_TRANSPORT.json').read_bytes())
    return [(a['region'], a['domain']) for a in ra['airports']]


def region_of(rs, p):
    hits = {r for r, d in rs if d[0] <= p[0] <= d[3] and d[1] <= p[1] <= d[4] and d[2] <= p[2] <= d[5]}
    return hits.pop() if len(hits) == 1 else None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('world', type=Path)
    ap.add_argument('rows', type=Path, nargs='+')
    ap.add_argument('--out', type=Path, required=True)
    a = ap.parse_args()
    world = a.world
    rows = []
    for f in a.rows:
        rows += [r + [None] * (6 - len(r)) + [f.name] for r in json.loads(f.read_text('utf8'))]
    cells = [(r[0], r[1], r[2]) for r in rows]
    real = real_state_and_entities(world, cells)
    city, lifts, launch = city_load(world), lift_load(world), launch_load(world)
    root = Path(world)
    flat = json.loads((root / 'street_pass_r64.json').read_text('utf8'))['cells']
    street_pass = {(flat[i], flat[i + 1], flat[i + 2]) for i in range(0, len(flat), 3)}
    bf = json.loads((root / 'battlefield_r21.json').read_text('utf8'))
    fixtures = {(c[0], c[1], c[2]) for c in bf['cells']}
    shelters = [tuple(s) for s in bf.get('permanent_shelters_r66', [])]
    fixed = anchors(world)
    repeats = {c for c, n in Counter(cells).items() if n > 1}
    report_rows, problems = [], Counter()
    for r, cell in zip(rows, cells):
        x, y, z, before, after, entity, source = r
        state, be = real[cell]
        flags = []
        if state != before:
            flags.append(f'before mismatch: world has {state}')
        if be and not entity:
            flags.append(f'replaces a {be} block entity')
        hits = box_hits(city, cell)
        if hits:
            flags.append('lift-owned: ' + ', '.join(hits[:3]))
        hits = box_hits(lifts, cell)
        if hits:
            flags.append('lift-shaft: ' + ', '.join(hits[:3]))
        hits = box_hits(launch, cell)
        if hits:
            flags.append('launch: ' + ', '.join(hits[:3]))
        if cell in street_pass:
            flags.append('street-pass')
        if cell in fixtures:
            flags.append('fixture-table')
        if cell in fixed:
            flags.append('anchor')
        if any(abs(x - s[0]) <= 4 and abs(z - s[2]) <= 4 for s in shelters):
            flags.append('near-shelter')
        if cell in repeats:
            flags.append('duplicate')
        notes = []
        if entity and not tool_takes(entity, after):
            notes.append(f'write_deep_cells.py does not take block entity {entity.get("id")} yet (add it to PROJECT_ENTITIES)')
        for f in flags:
            problems[f.split(':')[0]] += 1
        report_rows.append(dict(cell=list(cell), source=source, before=before, after=after, world=state,
                                world_block_entity=be, gives_entity=entity, flags=flags, notes=notes))
    # sockets: support, open top, sight in both states, exits
    over = {(r[0], r[1], r[2]): r[4] for r in rows}
    raised = [b for ident, b in city.boxes if ' raised ' in ident]
    lowered_state = State(World(world), [], over)
    raised_state = State(World(world), raised, over)
    directory = json.loads((root / 'ROOT_RUNTIME_DIRECTORY.json').read_bytes())
    exits = [(n['id'], n['foot_frame']['translation']) for n in directory['nodes'] if n['role'] == 'EXIT']
    existing = [tuple(p['pos']) for p in scan(root / wdc.REGION, 'projectseele:geofront') if p['block']]
    rs = regions(world)
    sockets = [(r[0], r[1], r[2]) for r in rows if r[4].split('[')[0] == SOCKET and r[3].split('[')[0] != SOCKET]
    socket_report = []
    for s in sockets:
        x, y, z = s
        below = over.get((x, y - 1, z)) or lowered_state.w.state(x, y - 1, z)
        above = over.get((x, y + 1, z)) or lowered_state.w.state(x, y + 1, z)
        near_exit = min(exits, key=lambda e: math.hypot(e[1][0] - x - .5, e[1][2] - z - .5))
        others = [list(p) for p in existing + sockets if p != s and math.hypot(p[0] - x, p[2] - z) <= REACH]
        socket_report.append(dict(socket=list(s), region=region_of(rs, (x + .5, y, z + .5)),
                                  support_below=below, open_above=above, top_clear=passable(above),
                                  supported=not passable(below),
                                  lowered_city=sight(lowered_state, s), raised_city=sight(raised_state, s),
                                  nearest_exit=near_exit[0],
                                  nearest_exit_distance=round(math.hypot(near_exit[1][0] - x - .5, near_exit[1][2] - z - .5), 1),
                                  other_sockets_in_reach=others))
    exit_report = []
    all_sockets = [(p, 'existing') for p in existing] + [(p, 'planned') for p in sockets]
    for name, (ex, ey, ez) in exits:
        er = region_of(rs, (ex, ey, ez))
        cands = [(math.hypot(p[0] + .5 - ex, p[2] + .5 - ez), p, kind) for p, kind in all_sockets
                 if region_of(rs, (p[0] + .5, p[1], p[2] + .5)) == er and er is not None]
        d, p, kind = min(cands) if cands else (None, None, None)
        exit_report.append(dict(exit=name, at=[round(ex, 2), ey, round(ez, 2)], region=er,
                                nearest_socket=p and list(p), kind=kind, horizontal=d and round(d, 1),
                                auto_plug_32=bool(d is not None and d <= LAUNCH_REACH)))
    summary = dict(rows=len(rows), files=[f.name for f in a.rows], before_mismatch=problems['before mismatch'],
                   flagged_rows=sum(1 for r in report_rows if r['flags']), flags=dict(problems),
                   rows_needing_tool_change=sum(1 for r in report_rows if r['notes']),
                   sockets=len(sockets), exits_without_auto_plug=[e['exit'] for e in exit_report if not e['auto_plug_32']])
    a.out.write_text(json.dumps(dict(summary=summary, sockets=socket_report, exits=exit_report, rows=report_rows),
                                indent=1), 'utf8')
    print(json.dumps(summary, indent=1))
    for s in socket_report:
        print(json.dumps({k: s[k] for k in ('socket', 'region', 'supported', 'top_clear', 'lowered_city', 'raised_city',
                                            'nearest_exit', 'nearest_exit_distance', 'other_sockets_in_reach')}))
    for e in exit_report:
        print(json.dumps(e))


if __name__ == '__main__':
    main()
