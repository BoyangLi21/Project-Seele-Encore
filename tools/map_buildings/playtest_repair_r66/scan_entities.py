"""List every saved entity of a world folder's entity region files (reads only).

usage: scan_entities.py <entities folder> <out.json> [--snbt <out_snbt.json>]
Each entity: uuid, id, pos, rot, region, chunk (from the chunk's Position), tags, name, passengers (nested, flattened
with the uuid of the vehicle they ride), and a few fields used to tell vehicles and Units apart. With --snbt the full
SNBT of every top-level entity is written keyed by uuid (for restoring from a baseline).
"""
import io, json, sys, zlib
from pathlib import Path

import nbtlib


def uuid_of(e):
    u = e.get('UUID')
    if u is None:
        return None
    v = 0
    for part in u:
        v = (v << 32) | (int(part) & 0xFFFFFFFF)
    h = f'{v:032x}'
    return f'{h[:8]}-{h[8:12]}-{h[12:16]}-{h[16:20]}-{h[20:]}'


def chunks(path):
    buf = path.read_bytes()
    if len(buf) < 8192:
        return
    for i in range(1024):
        loc = int.from_bytes(buf[4 * i:4 * i + 3], 'big')
        if not loc:
            continue
        n = int.from_bytes(buf[loc * 4096:loc * 4096 + 4], 'big')
        comp = buf[loc * 4096 + 4]
        data = bytes(buf[loc * 4096 + 5:loc * 4096 + 4 + n])
        if comp & 128:
            continue  # external .mcc, none expected
        raw = zlib.decompress(data) if comp == 2 else data
        yield i, nbtlib.File.parse(io.BytesIO(raw))


KEYS = ('Health', 'CustomName', 'Owner', 'OwnerUUID', 'NoAI', 'Invulnerable')


def describe(e, region, chunk, idx, rider_of=None):
    pos = [round(float(v), 3) for v in e.get('Pos', [0, 0, 0])]
    rot = [round(float(v), 2) for v in e.get('Rotation', [0, 0])]
    out = dict(uuid=uuid_of(e), id=str(e.get('id')), pos=pos, rot=rot, region=region, chunk=chunk, index=idx,
               tags=[str(t) for t in e.get('Tags', [])], rider_of=rider_of)
    for k in KEYS:
        if k in e:
            out[k] = str(e[k]) if not isinstance(e[k], (nbtlib.Float, nbtlib.Double, nbtlib.Int, nbtlib.Byte, nbtlib.Short)) else float(e[k])
    fd = e.get('ForgeData')
    if fd is not None:
        out['forge_keys'] = sorted(str(k) for k in fd.keys())[:40]
    # project entities keep their state in top-level fields; list the names so Units can be read later
    out['keys'] = sorted(str(k) for k in e.keys())
    out['passengers'] = [uuid_of(p) for p in e.get('Passengers', [])]
    return out


def main():
    folder, out = Path(sys.argv[1]), Path(sys.argv[2])
    snbt_out = Path(sys.argv[sys.argv.index('--snbt') + 1]) if '--snbt' in sys.argv else None
    rows, snbt = [], {}
    for path in sorted(folder.glob('r.*.mca')):
        for i, root in chunks(path):
            pos = root.get('Position')
            chunk = [int(pos[0]), int(pos[1])] if pos is not None else None
            for idx, e in enumerate(root.get('Entities', [])):
                d = describe(e, path.name, chunk, idx)
                rows.append(d)
                if snbt_out is not None:
                    snbt[d['uuid']] = e.snbt()
                stack = [(p, d['uuid']) for p in e.get('Passengers', [])]
                while stack:
                    p, parent = stack.pop()
                    pd = describe(p, path.name, chunk, idx, rider_of=parent)
                    rows.append(pd)
                    stack += [(q, pd['uuid']) for q in p.get('Passengers', [])]
    out.write_text(json.dumps(rows), 'utf8')
    if snbt_out is not None:
        snbt_out.write_text(json.dumps(snbt), 'utf8')
    from collections import Counter
    c = Counter(r['id'] for r in rows)
    print(len(rows), 'entities in', folder)
    print(json.dumps(c.most_common(80)))


if __name__ == '__main__':
    main()
