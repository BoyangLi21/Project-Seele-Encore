"""Check the playtest repair rows against the formal world before the main session writes them. Never writes the formal world.

For each rows file:
  1. no cell twice (within and across the files), no row on a batch 785 cell
  2. writer preflight on the formal world (write_deep_cells.preflight, read only): every before equals the live block
     state and no block entity sits under a row
  3. every after equals the expected state, rebuilt here on its own from the region snapshots, the rows of every
     batch since, yesterday's diff (the morning play) and the 784/785 rows - not through pt_diff.py
  4. the writer guards (city lift, lifts, launch space) on the formal world's tables, and which switch the file needs
  5. block entities given on rows follow the writer's rules
  6. with --trial: a full write_deep_cells.apply into a D: copy of the touched regions (guards read from the formal
     world), readback 0 wrong / 0 collateral, then every row cell of the copy is compared with its after
usage: check_restore.py [--trial]
"""
import argparse, json, shutil, sys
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
Y = T / 'blast_repair'
HERE = T / 'playtest_repair_20261202'
BASE = T / 'game/saves/R66BASE' / REGION
R = {
    '766': FW / 'rows766/rows766.json', '770': T / 'shaft_black/rows_panel_to_black.json', '771': T / 'cartrain_rows_formal/rows_all.json',
    '774': T / 'ep1_details2/coast_rows.json', '780': T / 'cable_e/socket_rows_b780.json', '781': T / 'cable_e/yashima_cover_be_rows.json',
    '782': T / 'launch_marking/marking_rows.json', '783': T / 'ring_remove/write_rows.json', '784c': Y / 'restore_rows_chests.json',
    '785': T / 'pyramid_revert/revert_rows.json',
}
# region -> (snapshot, batches before the morning play, use yesterday's diff, batches after it)
MORNING = {(-1, -1), (-1, -2), (-1, 0), (-1, 1), (-2, -1), (-2, -2), (-2, -3), (-3, -1), (-3, -2), (-3, -3), (-3, -4), (0, -1), (0, 1),
           (1, -1), (1, 0), (1, 1), (2, -1), (2, 0), (6, 2), (8, -1), (8, -2), (8, -3), (8, 0), (9, -1), (9, -2), (9, -3), (9, 0)}
CHAIN = {
    (0, 0): (FW / 'b784c_blast_repair_chests', [], False, ['784c']),
    (-1, -1): (FW / 'b782_danger_elevator', ['782', '783'], True, []),
    (0, -1): (FW / 'b782_danger_elevator', ['782', '783'], True, []),
    (-1, 0): (FW / 'b780_umbilical_sockets', ['780', '783'], True, []),
    (-1, 1): (FW / 'b771_car_train', ['771'], True, []),
    (0, 1): (FW / 'b771_car_train', ['771'], True, []),
    (-3, -3): (FW / 'b781_yashima_cover_socket', ['781'], True, []),
    (-3, -4): (FW / 'b770_shaft_walls_black', ['770'], True, []),
    (-2, 1): (FW / '766', ['766'], False, []),
    (6, 1): (FW / 'b774_coastal_ruins', ['774'], False, []),
    (7, 1): (FW / 'b774_coastal_ruins', ['774'], False, []),
}
FILES = [('restore_rows.json', dict(), 'none (--refresh-heightmaps recommended: a surface cell; the trial runs with it)')]
AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}


def expected_fn():
    snaps, overlays = {}, {}
    morning = None

    def get(x, y, z):
        nonlocal morning
        key = (x >> 9, z >> 9)
        if key not in snaps:
            snap, before, use_morning, after = CHAIN.get(key, (BASE, [], key in MORNING, []))
            snaps[key] = Regions(snap)
            ov = {}
            for b in before:
                for r in json.loads(R[b].read_text('utf8')):
                    if (r[0] >> 9, r[2] >> 9) == key:
                        ov[r[0], r[1], r[2]] = r[4]
            if use_morning:
                if morning is None:
                    morning = {tuple(r['region']): r['diffs'] for r in json.loads((Y / 'diff_raw.json').read_text('utf8'))}
                for c in morning.get(key, []):
                    ov[c[0], c[1], c[2]] = c[4]
            for b in after + ['785']:
                for r in json.loads(R[b].read_text('utf8')):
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
            shutil.rmtree(out)
        test_regions = Regions(test / REGION)
        results['after_states_wrong'] = sum(1 for _, rows, _ in files for r in rows if test_regions.state(*r[:3]) != r[4])
    finally:
        shutil.rmtree(test, ignore_errors=True)
    return results


def main():
    ap = argparse.ArgumentParser(); ap.add_argument('--trial', action='store_true')
    a = ap.parse_args()
    expected = expected_fn()
    excluded = {tuple(r[:3]) for r in json.loads(R['785'].read_text('utf8'))}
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
        report[name] = dict(rows=len(rows), duplicate_cells=sum(1 for n in Counter(cells).values() if n > 1),
                            on_batch_785_cells=sum(1 for c in cells if c in excluded),
                            writer_preflight_before_equals_live=pre, after_not_expected=len(after_bad), after_mismatch_sample=after_bad[:10],
                            noop_rows=sum(1 for r in rows if r[3] == r[4]), rows_to_air=sum(1 for r in rows if r[4] in AIR),
                            guard_hits=guards(rows), entity_problems=entity_problems(rows), switch_needed=switch_text,
                            chunks=sorted({(x >> 4, z >> 4) for x, _, z in cells}))
        writable.append((name, rows, switches))
    report['cells_in_more_than_one_file'] = sum(1 for n in all_cells.values() if n > 1)
    ok = all(report[n]['writer_preflight_before_equals_live'] == 'pass' and report[n]['after_not_expected'] == 0
             and report[n]['duplicate_cells'] == 0 and report[n]['noop_rows'] == 0 and report[n]['rows_to_air'] == 0
             and report[n]['on_batch_785_cells'] == 0 and not any(report[n]['guard_hits'].values()) and not report[n]['entity_problems']
             for n, _, _ in FILES) and report['cells_in_more_than_one_file'] == 0
    if a.trial:
        report['trial_write'] = tw = trial(writable)
        ok = ok and tw['after_states_wrong'] == 0 and all(tw[n]['readback_wrong'] == 0 and tw[n]['collateral'] == 0 for n, _, _ in writable)
    report['verdict'] = 'PASS' if ok else 'FAIL'
    (HERE / 'check_result.json').write_text(json.dumps(report, indent=1), 'utf8')
    print(json.dumps(report, indent=1))


if __name__ == '__main__':
    main()
