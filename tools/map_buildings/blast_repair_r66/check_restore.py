"""Check the blast repair rows against the formal world before the main session writes them. Never writes the formal world.

For each rows file:
  1. no cell twice (within and across the files)
  2. writer preflight on the formal world (write_deep_cells.preflight, read only): every before equals the current
     block state and no block entity sits under a row
  3. every after equals the expected pre-battle state, rebuilt here independently from the region snapshot and the
     rows of every later batch (same chain as blast_diff.py)
  4. the writer guards (city lift, lifts, launch space) on the formal world's tables, and which switch a file needs
  5. block entities given on rows follow the writer's rules
  6. with --trial: a full write_deep_cells.apply into a D: copy of the touched region (guards read from the formal
     world), readback 0 wrong / 0 collateral, then the copy is compared cell by cell with the expected state

usage: check_restore.py [--trial]
"""
import argparse, io, json, shutil, sys, zlib
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools')
sys.path.insert(0, 'D:/eva-r66-test/ring_remove')
import write_deep_cells as W  # noqa: E402
from ringlib import Regions  # noqa: E402

WORLD = Path('F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025')
REGION = 'dimensions/projectseele/geofront/region'
T = Path('D:/eva-r66-test')
FW = T / 'formal_writes'
HERE = T / 'blast_repair'
ROWS = {
    '780': T / 'cable_e/socket_rows_b780.json',
    '783': T / 'ring_remove/write_rows.json',
    '782': T / 'launch_marking/marking_rows.json',
    '771': T / 'cartrain_rows_formal/rows_all.json',
}
CHAIN = {
    (-1, -1): (FW / 'b782_danger_elevator', ['782', '783']),
    (0, -1): (FW / 'b782_danger_elevator', ['782', '783']),
    (-1, 0): (FW / 'b780_umbilical_sockets', ['780', '783']),
    (0, 0): (FW / 'b780_umbilical_sockets', ['780', '783']),
    (-1, 1): (FW / 'b771_car_train', ['771']),
    (0, 1): (FW / 'b771_car_train', ['771']),
}
FILES = [
    ('restore_rows.json', dict(), 'none'),
    ('restore_rows_city_lift.json', dict(allow_city_lift=True), '--allow-city-lift'),
    ('restore_rows_chests.json', dict(), 'none (but the writer refuses a minecraft:chest entity)'),
]
AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}


def expected_fn():
    snaps, overlays = {}, {}

    def get(x, y, z):
        key = (x >> 9, z >> 9)
        if key not in CHAIN:
            raise SystemExit(f'{(x, y, z)}: region {key} has no pre-battle chain in this check')
        if key not in snaps:
            folder, batches = CHAIN[key]
            snaps[key] = Regions(folder)
            ov = {}
            for b in batches:
                for r in json.loads(ROWS[b].read_text('utf8')):
                    if (r[0] >> 9, r[2] >> 9) == key:
                        ov[r[0], r[1], r[2]] = r[4]
            overlays[key] = ov
        return overlays[key].get((x, y, z)) or snaps[key].state(x, y, z)
    return get


def guards(rows):
    from map_pipeline.city_protection import load as city_load
    from map_pipeline.lift_protection import load as lift_load
    from map_pipeline.launch_protection import load as launch_load
    pos = [tuple(r[:3]) for r in rows]
    return dict(city_lift=len(city_load(WORLD).inside(pos)), lift_shaft=len(lift_load(WORLD).inside(pos)),
                launch_space=len(launch_load(WORLD).inside(pos)))


def entity_problems(rows):
    out = []
    for r in rows:
        if len(r) < 6 or not r[5]:
            continue
        e = r[5]; eid = str(e.get('id', ''))
        if eid == 'trafficcraft:colored_block_entity':
            if not isinstance(e.get('color'), int) or not r[4].startswith('trafficcraft:'):
                out.append(f'{r[:3]}: paint entity on {r[4]}')
        elif not ((eid.startswith('mtr:') or eid in W.MOVING_ELEVATOR_ENTITIES or eid in W.PROJECT_ENTITIES or eid in W.FURNISHING_ENTITIES)
                  and isinstance(e.get('snbt'), str)):
            out.append(f'{r[:3]}: the writer cannot give a {eid} entity')
    return out


def trial(files):
    """Write every file in turn into a D: copy of the touched regions with the real writer."""
    import map_pipeline.city_protection as C, map_pipeline.lift_protection as L, map_pipeline.launch_protection as P
    test = HERE / 'testworld'
    if test.exists():
        shutil.rmtree(test)
    regions = sorted({(r[0] >> 9, r[2] >> 9) for _, rows, _ in files for r in rows})
    (test / REGION).mkdir(parents=True)
    (test / 'session.lock').write_bytes(b'\xe2\x98\x83')
    for rx, rz in regions:
        shutil.copy2(WORLD / REGION / f'r.{rx}.{rz}.mca', test / REGION / f'r.{rx}.{rz}.mca')
    for mod in (C, L):
        orig = mod.load
        mod.load = (lambda o: lambda world: o(WORLD))(orig)
    orig_p = P.load
    P.load = lambda world, allow_air_shaft=False: orig_p(WORLD, allow_air_shaft=allow_air_shaft)
    results = {}
    try:
        for name, rows, switches in files:
            out = HERE / f'trial_out_{Path(name).stem}'
            if out.exists():
                shutil.rmtree(out)
            ns = argparse.Namespace(world=test, rows=HERE / name, out=out, allow_city_lift=False, signs=None, allow_lift_shaft=False,
                                    allow_air_shaft=False, allow_block_entities=False, campfire_entities=False,
                                    allow_launch_repaint=False, allow_launch_street_paint=False, bank2_exterior=False,
                                    dogma_hall_doorway=False, item42_city_lift_obstructions=False, refresh_heightmaps=True)
            for k, v in switches.items():
                setattr(ns, k, v)
            W.apply(ns)
            results[name] = json.loads((out / 'installation.json').read_text('utf8'))
            shutil.rmtree(out)                      # the copies of the test regions, not needed
        # every row cell in the test copy now holds its after state, and the paint entities exist
        test_regions = Regions(test / REGION)
        wrong, ent_wrong = 0, 0
        for name, rows, _ in files:
            for r in rows:
                if test_regions.state(*r[:3]) != r[4]:
                    wrong += 1
                if len(r) > 5 and r[5]:
                    e = test_regions.entity_at(*r[:3])
                    if e is None or str(e['id']) != r[5]['id'] or int(e['color']) != r[5]['color']:
                        ent_wrong += 1
        results['after_states_wrong'] = wrong
        results['given_entities_wrong'] = ent_wrong
    finally:
        shutil.rmtree(test, ignore_errors=True)
    return results


def main():
    ap = argparse.ArgumentParser(); ap.add_argument('--trial', action='store_true')
    a = ap.parse_args()
    expected = expected_fn()
    report, all_cells, writable = {}, Counter(), []
    for name, switches, switch_text in FILES:
        rows = json.loads((HERE / name).read_text('utf8'))
        cells = [tuple(r[:3]) for r in rows]
        all_cells.update(cells)
        grouped = defaultdict(lambda: defaultdict(list))
        for x, y, z, before, after, *_ in rows:
            grouped[x >> 9, z >> 9][x >> 4, z >> 4].append((x, y, z, before, after))
        try:
            W.preflight(WORLD / REGION, grouped, False)
            pre = 'pass'
        except SystemExit as refusal:
            pre = str(refusal)[:2000]
        after_bad = [r[:5] + [expected(*r[:3])] for r in rows if expected(*r[:3]) != r[4]]
        noop = [r[:5] for r in rows if r[3] == r[4]]
        to_air = [r[:5] for r in rows if r[4] in AIR]
        g = guards(rows)
        ents = entity_problems(rows)
        report[name] = dict(rows=len(rows), duplicate_cells=sum(1 for n in Counter(cells).values() if n > 1),
                            writer_preflight=pre, after_not_pre_battle=len(after_bad), after_mismatch_sample=after_bad[:10],
                            noop_rows=len(noop), rows_to_air=len(to_air), guard_hits=g, entity_problems=ents,
                            switch_needed=switch_text,
                            chunks=sorted({(x >> 4, z >> 4) for x, _, z in cells}))
        if name != 'restore_rows_chests.json':
            writable.append((name, rows, switches))
    report['cells_in_more_than_one_file'] = sum(1 for n in all_cells.values() if n > 1)
    main_file = report['restore_rows.json']
    city_file = report['restore_rows_city_lift.json']
    ok = (all(report[n]['writer_preflight'] == 'pass' and report[n]['after_not_pre_battle'] == 0 and report[n]['duplicate_cells'] == 0
              and report[n]['noop_rows'] == 0 and report[n]['rows_to_air'] == 0 for n, _, _ in FILES)
          and report['cells_in_more_than_one_file'] == 0
          and not any(main_file['guard_hits'].values()) and not main_file['entity_problems']
          and city_file['guard_hits']['lift_shaft'] == 0 and city_file['guard_hits']['launch_space'] == 0 and not city_file['entity_problems'])
    if a.trial:
        report['trial_write'] = trial(writable)
        tw = report['trial_write']
        ok = ok and tw['after_states_wrong'] == 0 and tw['given_entities_wrong'] == 0 and all(
            tw[n]['readback_wrong'] == 0 and tw[n]['collateral'] == 0 for n, _, _ in writable)
    report['verdict'] = 'PASS' if ok else 'FAIL'
    (HERE / 'check_result.json').write_text(json.dumps(report, indent=1), 'utf8')
    brief = {k: ({kk: vv for kk, vv in v.items() if kk not in ('chunks', 'after_mismatch_sample')} if isinstance(v, dict) and 'rows' in v else v)
             for k, v in report.items()}
    print(json.dumps(brief, indent=1))


if __name__ == '__main__':
    main()
