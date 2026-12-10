"""Offline check of the R66 launch exit street markings (launch_marking_r66_plan.py) against a stopped world, read only.

Checks every row: the before state equals what tokyo3_plates_r66.World reads now; no cell is listed twice; y is the
street layer 80 and nothing stands on the cell; no block entity; no street-pass, battlefield/fixture, other-batch,
MTR or car train cell; the block shape is kept (full for full, bottom slab for bottom slab). Then the writer's own
guards in the order write_deep_cells.apply runs them with --allow-launch-street-paint: city lift, personnel lifts,
street_paint_refusal for the rows inside the launch space, launch protection for the rest. Independently of the
writer it re-derives the opening, the plate slots and the guide rails from the Java constants
(LaunchSurfacingTimelineR66, LaunchSurfacingClientR66, LaunchStreetExitRendererR66) and measures the distance from
every row to the nearest machinery-owned cell. It also lists row files under D:/eva-r66-test that share a cell.

usage: launch_marking_r66_check.py [WORLD] [rows.json]
"""
import glob
import json
import re
import sys
from collections import Counter
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
sys.path.insert(0, str(HERE))

WORLD = 'F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025'
ROWS = 'D:/eva-r66-test/launch_marking/marking_rows.json'
SRC = HERE.parent.parent / 'src/main/java/com/projectseele'
AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}


def java_constant(path, name):
    text = (SRC / path).read_text('utf8')
    m = re.search(rf'\b{name}\s*=\s*(-?[\d.]+)', text)
    if not m:
        raise SystemExit(f'{name} not found in {path}')
    return float(m.group(1))


def main():
    world = sys.argv[1] if len(sys.argv) > 1 else WORLD
    rows_path = Path(sys.argv[2] if len(sys.argv) > 2 else ROWS)
    rows = json.loads(rows_path.read_text('utf8'))
    from tokyo3_plates_r66 import World
    from ep1_details_r66_common import chunks_in
    from ep1_details2_r66_common import KeepOut
    import write_deep_cells as wdc
    w = World(world)
    ko = KeepOut(world)
    pos = [tuple(r[:3]) for r in rows]
    xs, zs = [p[0] for p in pos], [p[2] for p in pos]
    failures = {}

    def fail(key, items):
        if items:
            failures[key] = dict(count=len(items), sample=items[:5])

    fail('before_mismatch', [[*r[:3], r[3], w.state(*r[:3])] for r in rows if w.state(*r[:3]) != r[3]])
    fail('duplicates', [p for p, n in Counter(pos).items() if n > 1])
    fail('not_street_layer', [p for p in pos if p[1] != wdc.STREET_PAINT_Y])
    fail('covered', [[*p, w.state(p[0], p[1] + 1, p[2])] for p in pos if w.state(p[0], p[1] + 1, p[2]).split('[')[0] not in AIR])
    fail('bad_row', [r for r in rows if len(r) != 5 or r[3] == r[4]])
    slab = lambda s: s.split('[')[0].endswith('_slab')
    fail('shape_changed', [r for r in rows if slab(r[3]) != slab(r[4]) or (slab(r[3]) and not ('type=bottom' in r[3] and 'type=bottom' in r[4]))])
    fail('palette', [r for r in rows if r[3].split('[')[0] not in wdc.STREET_PAINT_FROM or r[4].split('[')[0] not in wdc.STREET_PAINT_TO])
    entities = {}
    for _, _, root in chunks_in(world, min(xs), max(xs), min(zs), max(zs)):
        for e in root.get('block_entities', []):
            entities[(int(e['x']), int(e['y']), int(e['z']))] = str(e['id'])
    fail('block_entity', [[*p, entities[p]] for p in pos if p in entities])
    keep = []
    for p in pos:
        why = ko.reason(*p)
        if why:
            keep.append([*p, why])
        elif p in ko.field or any((p[0], y, p[2]) in ko.field or (p[0], y, p[2]) in ko.street for y in range(p[1] + 1, p[1] + 4)):
            keep.append([*p, 'fixture-table / street-pass column'])
    fail('keep_out', keep)

    # The writer's guards, in apply()'s order, with --allow-launch-street-paint.
    guard = {}
    try:
        ko.city.assert_positions(pos)
        guard['city_lift'] = 'pass'
    except Exception as e:
        guard['city_lift'] = f'REFUSED {e}'
    try:
        ko.lift.assert_positions(pos)
        guard['personnel_lift'] = 'pass'
    except Exception as e:
        guard['personnel_lift'] = f'REFUSED {e}'
    inside = ko.launch.inside(pos)
    mechanical = {tuple(b[:3]) for name, b in ko.launch.boxes if name == 'mechanical-cell'}
    hatches = sorted(wdc.street_hatches(world))
    refusal = wdc.street_paint_refusal(rows, inside, mechanical, hatches)
    guard['launch_street_paint'] = 'pass' if refusal is None else f'REFUSED {refusal}'
    try:
        ko.launch.assert_positions([p for p in pos if p not in inside])
        guard['launch_protection_rest'] = 'pass'
    except Exception as e:
        guard['launch_protection_rest'] = f'REFUSED {e}'
    try:
        ko.launch.assert_positions(pos)
        guard['without_flag'] = 'pass (flag not needed)'
    except Exception as e:
        guard['without_flag'] = f'refused as expected: {e}'
    for k in ('city_lift', 'personnel_lift', 'launch_street_paint', 'launch_protection_rest'):
        if guard[k] != 'pass':
            failures['guard_' + k] = guard[k]

    # Independent geometry from the Java sources: opening, plate slots, guide rails; machinery distance.
    timeline = 'world/LaunchSurfacingTimelineR66.java'
    half = java_constant(timeline, 'HALF_OPENING')
    pocket = java_constant(timeline, 'POCKET')
    strips = java_constant(timeline, 'STRIPS')
    reach = pocket + half / strips
    rail_x = java_constant('client/LaunchSurfacingClientR66.java', 'RAIL_X')
    rail_half_x = 1.3                                    # LaunchStreetExitRendererR66.rail: x0 = cx - 1.3
    if abs(reach - wdc.STREET_PLATE_REACH) > 1e-9:
        failures['writer_reach_differs'] = [reach, wdc.STREET_PLATE_REACH]
    exits = [tuple(e) for e in json.loads(re.search(r'STREET_EXITS\s*=\s*(\{.*?\}\s*\})\s*;',
             (SRC / timeline).read_text('utf8'), re.S).group(1).replace('{', '[').replace('}', ']'))]
    on_slot = []
    for x, y, z in pos:
        for ex, _, ez in exits:
            if x + 1 > ex - reach and x < ex + reach and z + 1 > ez - half and z < ez + half:
                on_slot.append([x, y, z, ex])
    fail('on_opening_or_plate_slot', on_slot)
    nearest = 99
    for x, y, z in pos:
        for d in range(1, 4):
            if any((x + dx, y + dy, z + dz) in mechanical for dx in range(-d, d + 1) for dy in range(-d, d + 1) for dz in range(-d, d + 1)):
                nearest = min(nearest, d)
                break
    if nearest <= 1:
        failures['next_to_machinery'] = nearest

    # Rows from other planned batches that share a cell (written batches are covered by the before-state check).
    shared = {}
    mine = set(pos)
    for f in glob.glob('D:/eva-r66-test/**/*.json', recursive=True):
        if Path(f).resolve() == rows_path.resolve() or Path(f).stat().st_size > 60_000_000:
            continue
        try:
            data = json.loads(Path(f).read_text('utf8'))
        except Exception:
            continue
        if not isinstance(data, list) or not data or not isinstance(data[0], list):
            continue
        hit = sum(1 for r in data if isinstance(r, list) and len(r) >= 5 and tuple(r[:3]) in mine)
        if hit:
            shared[f] = hit

    report = dict(
        rows=len(rows), cells_by_block=dict(Counter(r[4] for r in rows)), from_block=dict(Counter(r[3].split('[')[0] for r in rows)),
        before_mismatch=len(failures.get('before_mismatch', {}).get('sample', [])) and failures['before_mismatch']['count'],
        inside_launch_space=len(inside), outside_launch_space=len(rows) - len(inside), guards=guard,
        geometry=dict(half_opening=half, plate_reach=reach, rail_outer_x=rail_x + rail_half_x,
                      rails_inside_opening=rail_x + rail_half_x < half, exits=exits,
                      nearest_machinery_cell_chebyshev=nearest if nearest < 99 else '>3'),
        other_row_files_sharing_cells=shared, failures=failures, result='PASS' if not failures else 'FAIL')
    out = rows_path.with_name('check_report.json')
    out.write_text(json.dumps(report, indent=1), 'utf8')
    print(json.dumps(report, indent=1))
    sys.exit(0 if not failures else 1)


if __name__ == '__main__':
    main()
