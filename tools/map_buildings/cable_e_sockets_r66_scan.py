"""Read-only: list every projectseele:umbilical_pylon block and block entity in a stopped world's region files.

usage: scan_pylons.py WORLD OUT.json
Scans the geofront dimension and the overworld. A chunk is parsed only when its raw NBT mentions umbilical_pylon.
"""
import io, json, sys, zlib
from pathlib import Path

import nbtlib

sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools')
from write_deep_cells import decode  # noqa: E402

NEEDLE = b'umbilical_pylon'


def chunks(region):
    buf = region.read_bytes()
    if len(buf) < 8192:
        return
    rx, rz = (int(v) for v in region.name.split('.')[1:3])
    for i in range(1024):
        loc = int.from_bytes(buf[4 * i:4 * i + 3], 'big')
        if not loc:
            continue
        length = int.from_bytes(buf[loc * 4096:loc * 4096 + 4], 'big')
        if buf[loc * 4096 + 4] != 2:
            continue
        yield rx * 32 + (i & 31), rz * 32 + (i >> 5), zlib.decompress(buf[loc * 4096 + 5:loc * 4096 + 4 + length])


def scan(folder, label):
    found = []
    for region in sorted(Path(folder).glob('r.*.mca')):
        for cx, cz, raw in chunks(region):
            if NEEDLE not in raw:
                continue
            root = nbtlib.File.parse(io.BytesIO(raw))
            entities = {(int(e['x']), int(e['y']), int(e['z'])): str(e['id']) for e in root.get('block_entities', [])}
            blocks = set()
            for s in root['sections']:
                if 'block_states' not in s:
                    continue
                ids, palette = decode(s['block_states'])
                hit = [n for n, p in enumerate(palette) if p.startswith('projectseele:umbilical_pylon')]
                if not hit:
                    continue
                sy = int(s['Y'])
                for at in [int(a) for a in __import__('numpy').nonzero(__import__('numpy').isin(ids, hit))[0]]:
                    blocks.add((cx * 16 + (at & 15), sy * 16 + (at >> 8), cz * 16 + ((at >> 4) & 15)))
            bes = {p for p, i in entities.items() if 'umbilical_pylon' in i}
            for p in sorted(blocks | bes):
                found.append(dict(dim=label, pos=list(p), block=p in blocks, block_entity=p in bes,
                                  chunk_status=str(root.get('Status', ''))))
    return found


def main():
    world, out = Path(sys.argv[1]), Path(sys.argv[2])
    rows = scan(world / 'dimensions/projectseele/geofront/region', 'projectseele:geofront')
    rows += scan(world / 'region', 'minecraft:overworld')
    out.write_text(json.dumps(rows, indent=1), 'utf8')
    print(len(rows), 'pylon cells')
    for r in rows:
        print(r)


if __name__ == '__main__':
    main()
