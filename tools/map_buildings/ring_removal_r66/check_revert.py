"""Offline check of the ring road removal rows against the world as it is now. Reads only.

1. the rows are the planned ones (batch 765 source MD5, write_rows.json = revert + 766 landing + 771 link, merged);
2. every row's before-state equals the block in the world now, counted cell by cell, and then the writer's own
   preflight (write_deep_cells.preflight: prior state and no block entity under a row) runs on the same rows;
3. the writer's guards run on every position, as write_deep_cells.apply runs them without switches: city lift
   spaces, lift shafts and devices, launch spaces;
4. the 152 skipped 765 cells still hold what they held when planned (9 parapet cells opened by 772 = pre-765 air,
   143 landing cells = 766's paving, which the 766 landing rows take back);
5. the street-pass change still applies to the current list (all 55,652 ring cells present, nothing else lost).

Exit status 0 only with 0 mismatches and every guard passing.

usage: check_revert.py [--world W] [--rows write_rows.json]
"""
import argparse, json, sys, traceback
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from ringlib import OUT, WORLD, REGION, load_ring, Regions  # noqa: E402


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument('--world', type=Path, default=WORLD)
    ap.add_argument('--rows', type=Path, default=OUT / 'write_rows.json')
    a = ap.parse_args()
    problems, result = [], {}

    # 1. plan identity
    ring = load_ring()
    ring_at = {(x, y, z): (b, w) for x, y, z, b, w in ring}
    rows = json.loads(a.rows.read_text('utf8'))
    parts = {n: json.loads((OUT / n).read_text('utf8')) for n in ('revert_rows.json', 'revert_rows_766_landing.json', 'link_rows_771.json')}
    if a.rows.name == 'write_rows.json':
        merged = {(r[0], r[1], r[2]): list(r) for r in parts['revert_rows.json'] + parts['revert_rows_766_landing.json']}
        for x, y, z, b, w in parts['link_rows_771.json']:
            merged[x, y, z] = [x, y, z, merged[x, y, z][3], w] if (x, y, z) in merged else [x, y, z, b, w]
        expect = sorted(r for r in merged.values() if r[3] != r[4])
        if sorted(rows) != expect:
            problems.append('write_rows.json is not revert + landing + link merged')
    bad_shape = [r for r in rows if len(r) != 5 or not all(isinstance(v, int) for v in r[:3])]
    if bad_shape:
        problems.append(f'{len(bad_shape)} rows not [x, y, z, before, after]')
    repeated = [p for p, n in Counter((r[0], r[1], r[2]) for r in rows).items() if n > 1]
    if repeated:
        problems.append(f'{len(repeated)} cells listed twice')
    for r in parts['revert_rows.json']:
        b, w = ring_at[r[0], r[1], r[2]]
        if (r[3], r[4]) != (w, b):
            problems.append(f'revert row {r[:3]} is not 765 reversed'); break
    for r in parts['revert_rows_766_landing.json']:
        if r[4] != ring_at[r[0], r[1], r[2]][0]:
            problems.append(f'landing row {r[:3]} does not go back to the pre-765 state'); break

    # 2. before-states, cell by cell, then the writer's preflight on the same rows
    world = Regions(a.world / REGION)
    mismatch = []
    for x, y, z, before, after in rows:
        now = world.state(x, y, z)
        if now != before:
            mismatch.append([x, y, z, before, now])
    result['rows'] = len(rows)
    result['before_state_mismatches'] = len(mismatch)
    result['mismatch_sample'] = mismatch[:20]
    import write_deep_cells as W
    grouped = defaultdict(lambda: defaultdict(list))
    for x, y, z, before, after in rows:
        grouped[x >> 9, z >> 9][x >> 4, z >> 4].append((x, y, z, before, after))
    try:
        W.preflight(a.world / W.REGION, grouped, False)
        result['writer_preflight'] = 'pass'
    except SystemExit as refusal:
        result['writer_preflight'] = str(refusal)[:2000]
        problems.append('writer preflight refused')
    for r in rows:                       # the writer turns every after-state into a palette entry
        try:
            W.state_entry(r[4])
        except Exception as e:  # noqa: BLE001
            problems.append(f'{r[:3]}: after-state {r[4]!r} does not parse ({e})'); break

    # 3. the writer's guards, as apply() runs them with no switch given
    positions = [(x, y, z) for x, y, z, _, _ in rows]
    guards = {}
    for name, load in (('city_lift', lambda: __import__('map_pipeline.city_protection', fromlist=['load']).load(a.world)),
                       ('lift_shaft', lambda: __import__('map_pipeline.lift_protection', fromlist=['load']).load(a.world)),
                       ('launch_space', lambda: __import__('map_pipeline.launch_protection', fromlist=['load']).load(a.world))):
        try:
            load().assert_positions(positions)
            guards[name] = 'pass'
        except SystemExit as refusal:
            guards[name] = f'REFUSED: {str(refusal)[:600]}'
            problems.append(f'guard {name} refused')
        except Exception:  # noqa: BLE001
            guards[name] = 'ERROR: ' + traceback.format_exc()[-600:]
            problems.append(f'guard {name} failed to run')
    result['guards'] = guards

    # 4. the skipped 765 cells
    rowset = {(r[0], r[1], r[2]) for r in rows}
    skipped = [(p, bw) for p, bw in ring_at.items() if p not in rowset]
    opened = [p for p, (b, w) in skipped if world.state(*p) == b]
    other = [[*p, b, w, world.state(*p)] for p, (b, w) in skipped if world.state(*p) != b]
    result['ring_cells_not_in_rows'] = len(skipped)
    result['of_which_already_pre765'] = len(opened)
    result['of_which_otherwise'] = other[:20]
    if a.rows.name == 'write_rows.json' and (len(skipped) != 9 or other):
        problems.append('the cells left out of the rows are not the 9 parapet cells 772 opened')

    # 5. street pass
    import street_pass_remove_ring as S
    current = json.loads((a.world / S.FILE).read_text('utf8'))
    on_pass = set()
    try:
        new, before, after = S.build(current, False)
        result['street_pass'] = dict(current=before, after=after, removed=before - after)
        if before - after != 55652:
            problems.append('street pass removal would not remove exactly 55,652 cells')
        on_pass = set(S.triples(new['cells'])) & rowset
    except SystemExit as refusal:
        result['street_pass'] = str(refusal)
        problems.append('street pass change no longer applies')
    result['rows_on_remaining_pass_cells'] = len(on_pass)
    bf = json.loads((a.world / 'battlefield_r21.json').read_text('utf8'))
    on_bf = sum(1 for c in bf['cells'] if (c[0], c[1], c[2]) in rowset)
    result['rows_on_battlefield_cells'] = on_bf
    if on_pass or on_bf:
        problems.append('rows touch a remaining street-pass or battlefield cell')

    if mismatch:
        problems.append(f'{len(mismatch)} before-state mismatches')
    result['problems'] = problems
    result['verdict'] = 'PASS' if not problems else 'FAIL'
    print(json.dumps(result, indent=1, ensure_ascii=False))
    (OUT / 'check_result.json').write_text(json.dumps(result, indent=1, ensure_ascii=False), 'utf8')
    sys.exit(0 if not problems else 1)


if __name__ == '__main__':
    main()
