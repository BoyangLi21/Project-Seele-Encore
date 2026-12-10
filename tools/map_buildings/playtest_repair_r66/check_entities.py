"""Trial of the entity-edit plans on a D: copy of the formal world's GeoFront entity files (never writes the formal world).
Copies every entity region file, runs entity_edits.py --apply on the copy (both plans, the optional one with
--include-optional), then rescans the copy with scan_entities.py logic and checks on its own: removed uuids gone,
restored/replaced entities at their baseline position with the baseline NBT, every other entity in the dimension
identical to the formal world's. Writes check_entities_result.json."""
import json, shutil, subprocess, sys
from pathlib import Path

HERE = Path('D:/eva-r66-test/playtest_repair_20261202')
WORLD = Path('F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025')
DIM = 'dimensions/projectseele/geofront'
TEST = HERE / 'entity_testworld'
PY = sys.executable


def scan(folder, tag):
    out = HERE / f'_scan_{tag}.json'; sn = HERE / f'_scan_{tag}_snbt.json'
    subprocess.run([PY, str(HERE / 'scan_entities.py'), str(folder), str(out), '--snbt', str(sn)], check=True, capture_output=True)
    rows = json.loads(out.read_text('utf8')); snbt = json.loads(sn.read_text('utf8'))
    out.unlink(); sn.unlink()
    return rows, snbt


def main():
    if TEST.exists():
        shutil.rmtree(TEST)
    (TEST / DIM / 'entities').mkdir(parents=True)
    (TEST / 'session.lock').write_bytes(b'\xe2\x98\x83')
    for p in (WORLD / DIM / 'entities').glob('r.*.mca'):
        shutil.copy2(p, TEST / DIM / 'entities' / p.name)
    results = {}
    try:
        for plan, extra in (('entity_edits.json', []), ('entity_edits_items_optional.json', ['--include-optional'])):
            out = HERE / f'_trial_backup_{Path(plan).stem}'
            if out.exists():
                shutil.rmtree(out)
            r = subprocess.run([PY, str(HERE / 'entity_edits.py'), '--world', str(TEST), '--plan', str(HERE / plan), '--apply', '--out', str(out)] + extra,
                               capture_output=True, text=True)
            results[plan] = dict(returncode=r.returncode, stdout=r.stdout[-1500:], stderr=r.stderr[-1500:])
            shutil.rmtree(out, ignore_errors=True)
        before, before_snbt = scan(WORLD / DIM / 'entities', 'formal')
        after, after_snbt = scan(TEST / DIM / 'entities', 'trial')
        plan = json.loads((HERE / 'entity_edits.json').read_text('utf8')) + json.loads((HERE / 'entity_edits_items_optional.json').read_text('utf8'))
        ops = {op['uuid']: op for op in plan}
        A = {e['uuid']: e for e in after if e['rider_of'] is None}
        Bf = {e['uuid']: e for e in before if e['rider_of'] is None}
        wrong = []
        for u, op in ops.items():
            if op['op'] == 'remove' and u in A:
                wrong.append(f'{u} still present')
            if op['op'] in ('restore', 'replace'):
                if u not in A:
                    wrong.append(f'{u} missing after {op["op"]}')
                elif after_snbt[u] != op['snbt'] or [round(v, 3) for v in A[u]['pos']] != [round(v, 3) for v in op['pos']]:
                    wrong.append(f'{u} differs from the baseline after {op["op"]}')
        collateral = [u for u in set(A) | set(Bf) if u not in ops and after_snbt.get(u) != before_snbt.get(u)]
        results.update(entities_formal=len(before), entities_trial=len(after), wrong=wrong, collateral=collateral[:20],
                       collateral_count=len(collateral),
                       verdict='PASS' if not wrong and not collateral and all(v['returncode'] == 0 for k, v in results.items() if k.endswith('.json')) else 'FAIL')
    finally:
        shutil.rmtree(TEST, ignore_errors=True)
    (HERE / 'check_entities_result.json').write_text(json.dumps(results, indent=1), 'utf8')
    print(json.dumps(results, indent=1))


if __name__ == '__main__':
    main()
