"""Remove, restore or replace whole saved entities in a stopped world's entity region files. Dry run unless --apply.

Plan: JSON list of operations, each on one top-level entity (riders go with their vehicle):
  {"op": "remove",  "dimension": "dimensions/projectseele/geofront", "chunk": [cx, cz], "uuid": "...", "id": "...", "pos": [x, y, z]}
  {"op": "restore", ... , "snbt": "<the whole entity from the baseline>"}   the uuid must be absent from the dimension
  {"op": "replace", ... , "snbt": "<the whole entity from the baseline>"}   the entity with that uuid is swapped for it
Operations marked "optional": true run only with --include-optional.

Preflight (both modes, read only): every uuid is looked up in every entity region file of the dimension, riders
included. remove/replace: exactly one top-level entity with that uuid and id, in the given chunk, and no other copy.
restore: no entity with that uuid anywhere; the snbt parses, carries that uuid and id, and its Pos lies in the chunk.
--apply: needs the world stopped (session.lock taken as write_deep_cells does), copies each touched entity region file
to --out first (the folder must not exist), writes through a .swap file, then reads every touched chunk back: removed
uuids absent, restored/replaced entities equal to their snbt, every other entity of those chunks unchanged.
Batch 778 removed the city Lilith the same way (one entity, entity file r.-1.0.mca backed up first).

    entity_edits.py --world W --plan PLAN.json [--include-optional] [--apply --out DIR]
"""
import argparse, io, json, os, shutil, sys, zlib
from pathlib import Path

import nbtlib

sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools')
from install_r53_carrier_trays import stopped_world  # noqa: E402
from write_deep_cells import write_chunk  # noqa: E402


def uuid_of(e):
    u = e.get('UUID')
    if u is None:
        return None
    v = 0
    for part in u:
        v = (v << 32) | (int(part) & 0xFFFFFFFF)
    h = f'{v:032x}'
    return f'{h[:8]}-{h[8:12]}-{h[12:16]}-{h[16:20]}-{h[20:]}'


def read_entity_chunk(buf, cx, cz):
    """(index, loc, count, root or None) of an entity chunk; root None when the region holds no entry for it."""
    i = 4 * ((cx & 31) + (cz & 31) * 32)
    loc, count = int.from_bytes(buf[i:i + 3], 'big'), buf[i + 3]
    if not loc:
        return i, 0, 0, None
    n = int.from_bytes(buf[loc * 4096:loc * 4096 + 4], 'big')
    if buf[loc * 4096 + 4] != 2:
        raise SystemExit(f'entity chunk {cx},{cz} is not zlib compressed')
    return i, loc, count, nbtlib.File.parse(io.BytesIO(zlib.decompress(bytes(buf[loc * 4096 + 5:loc * 4096 + 4 + n]))))


def all_uuids(folder):
    """uuid -> list of (region file, chunk index, top-level uuid or None if it is the top level)"""
    seen = {}
    for path in sorted(Path(folder).glob('r.*.mca')):
        buf = path.read_bytes()
        if len(buf) < 8192:
            continue
        for i in range(1024):
            loc = int.from_bytes(buf[4 * i:4 * i + 3], 'big')
            if not loc:
                continue
            n = int.from_bytes(buf[loc * 4096:loc * 4096 + 4], 'big')
            root = nbtlib.File.parse(io.BytesIO(zlib.decompress(bytes(buf[loc * 4096 + 5:loc * 4096 + 4 + n]))))
            for e in root.get('Entities', []):
                top = uuid_of(e)
                stack = [(e, None)]
                while stack:
                    x, parent = stack.pop()
                    seen.setdefault(uuid_of(x), []).append((path.name, i, parent))
                    stack += [(p, top) for p in x.get('Passengers', [])]
    return seen


def region_path(world, op):
    cx, cz = op['chunk']
    return Path(world) / op['dimension'] / 'entities' / f'r.{cx >> 5}.{cz >> 5}.mca'


def preflight(world, plan):
    problems, index = [], {}
    for op in plan:
        folder = Path(world) / op['dimension'] / 'entities'
        if folder not in index:
            index[folder] = all_uuids(folder)
        hits = index[folder].get(op['uuid'], [])
        path = region_path(world, op)
        cx, cz = op['chunk']
        want_i = (cx & 31) + (cz & 31) * 32
        if op['op'] in ('remove', 'replace'):
            here = [h for h in hits if h[0] == path.name and h[1] == want_i and h[2] is None]
            if len(hits) != 1 or len(here) != 1:
                problems.append(f"{op['op']} {op['id']} {op['uuid']}: {len(hits)} copies in the dimension, {len(here)} top level in chunk {op['chunk']}")
                continue
            root = read_entity_chunk(path.read_bytes(), cx, cz)[3]
            e = [x for x in root['Entities'] if uuid_of(x) == op['uuid']][0]
            if str(e['id']) != op['id']:
                problems.append(f"{op['uuid']} is {e['id']}, plan says {op['id']}")
        if op['op'] in ('restore', 'replace'):
            if op['op'] == 'restore' and hits:
                problems.append(f"restore {op['id']} {op['uuid']}: already present {hits}")
            try:
                e = nbtlib.parse_nbt(op['snbt'])
            except Exception as err:  # noqa: BLE001
                problems.append(f"{op['uuid']}: snbt does not parse ({err})")
                continue
            if uuid_of(e) != op['uuid'] or str(e['id']) != op['id']:
                problems.append(f"{op['uuid']}: snbt carries {uuid_of(e)} {e.get('id')}")
            pos = [float(v) for v in e['Pos']]
            if (int(pos[0] // 16), int(pos[2] // 16)) != (cx, cz):
                problems.append(f"{op['uuid']}: snbt Pos {pos} is not in chunk {op['chunk']}")
            if not path.exists():
                problems.append(f"{op['uuid']}: entity region file {path.name} missing")
    return problems


def apply(world, plan, out):
    out.mkdir(parents=True, exist_ok=False)
    bufs, wanted = {}, {}
    with stopped_world(Path(world)):
        for op in plan:
            path = region_path(world, op)
            if path not in bufs:
                shutil.copy2(path, out / path.name)
                bufs[path] = bytearray(path.read_bytes())
            buf = bufs[path]
            cx, cz = op['chunk']
            i, loc, count, root = read_entity_chunk(buf, cx, cz)
            if root is None:
                root = nbtlib.File({'DataVersion': nbtlib.Int(3465), 'Position': nbtlib.IntArray([cx, cz]),
                                    'Entities': nbtlib.List[nbtlib.Compound]([])})
            ents = [e for e in root.get('Entities', []) if not (op['op'] in ('remove', 'replace') and uuid_of(e) == op['uuid'])]
            if op['op'] in ('restore', 'replace'):
                ents.append(nbtlib.parse_nbt(op['snbt']))
            root['Entities'] = nbtlib.List[nbtlib.Compound](ents)
            write_chunk(buf, i, loc, count, root)
            wanted.setdefault((path, cx, cz), {})[op['uuid']] = op
        for path, buf in bufs.items():
            swap = path.with_name(path.name + '.swap')
            swap.write_bytes(buf)
            os.replace(swap, path)
    wrong = collateral = 0
    for (path, cx, cz), ops in wanted.items():
        new = read_entity_chunk(path.read_bytes(), cx, cz)[3]
        old = read_entity_chunk((out / path.name).read_bytes(), cx, cz)[3]
        new_e = {uuid_of(e): e for e in (new.get('Entities', []) if new is not None else [])}
        old_e = {uuid_of(e): e for e in (old.get('Entities', []) if old is not None else [])}
        for u, op in ops.items():
            if op['op'] == 'remove' and u in new_e:
                wrong += 1
            if op['op'] in ('restore', 'replace') and (u not in new_e or new_e[u] != nbtlib.parse_nbt(op['snbt'])):
                wrong += 1
        for u in set(new_e) | set(old_e):
            if u not in ops and new_e.get(u) != old_e.get(u):
                collateral += 1
    if wrong or collateral:
        raise SystemExit(f'Readback: {wrong} operations wrong, {collateral} other entities changed (backups in {out})')
    return dict(operations=len(plan), files=len(bufs), readback_wrong=0, collateral=0)


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument('--world', type=Path, required=True)
    ap.add_argument('--plan', type=Path, required=True)
    ap.add_argument('--include-optional', action='store_true')
    ap.add_argument('--apply', action='store_true')
    ap.add_argument('--out', type=Path)
    a = ap.parse_args()
    plan = [op for op in json.loads(a.plan.read_text('utf8')) if a.include_optional or not op.get('optional')]
    problems = preflight(a.world, plan)
    print(json.dumps(dict(mode='apply' if a.apply else 'dry-run', operations=len(plan),
                          by_op={k: sum(1 for op in plan if op['op'] == k) for k in ('remove', 'restore', 'replace')},
                          preflight='pass' if not problems else problems), indent=1))
    if problems:
        raise SystemExit('Preflight refused, nothing written')
    if a.apply:
        if a.out is None:
            raise SystemExit('--apply needs --out (backup folder for the touched entity region files)')
        print(json.dumps(apply(a.world, plan, a.out)))


if __name__ == '__main__':
    main()
