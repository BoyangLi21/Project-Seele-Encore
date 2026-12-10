"""Step 1: exact list of GeoFront chunks whose blocks changed in R66 batches 763-782.

For every region with a pre-write backup, walk the backups in batch order and end with the current
(snapshotted) formal region; a chunk counts when its decoded block states differ between consecutive
versions. Timestamps, light, heightmaps and entities are ignored (the game re-saves loaded chunks).
"""
import json, sys, time
from pathlib import Path
from collections import defaultdict
sys.path.insert(0, str(Path(__file__).parent))
from rb_world import region_chunks, read_chunk, Palette

FW = Path('D:/eva-r66-test/formal_writes')
SNAP = Path('D:/eva-r66-test/rebake/input/region')
OUT = Path('D:/eva-r66-test/rebake/changed_chunks.json')

BATCH_DIRS = [(763, FW / '763'), (764, FW / 'backup764/dimensions/projectseele/geofront/region'), (765, FW / '765'),
              (766, FW / '766')]
for p in sorted(FW.glob('b[789][0-9][0-9]*_*')):  # b778 backed up the entity file; since 790 the writer's --out folder holds the backups
    if p.is_dir() and not p.name.startswith('b778'):  # from 811 the formal write's backups are in out_formal
        BATCH_DIRS.append((int(p.name[1:4]), p / 'out_formal' if (p / 'out_formal').is_dir() else p / 'out' if (p / 'out').is_dir() else p))
# --since N: only batches N and later (everything before was baked and installed by an earlier run)
SINCE = int(sys.argv[sys.argv.index('--since') + 1]) if '--since' in sys.argv else 0
BATCH_DIRS = [b for b in BATCH_DIRS if b[0] >= SINCE]


def main():
    t0 = time.time()
    versions = defaultdict(list)  # region name -> [(batch, path)] pre-write states
    for batch, d in sorted(BATCH_DIRS):
        for f in sorted(d.glob('r.*.mca')):
            versions[f.name].append((batch, f))
    pal = Palette()
    changed = {}  # (cx,cz) -> set(batches)
    per_region = {}
    for name, vers in sorted(versions.items()):
        cur = SNAP / name
        if not cur.exists():
            raise SystemExit(f'missing snapshot {cur}')
        seq = vers + [(None, cur)]
        datas = [region_chunks(p) for _, p in seq]
        rx, rz = map(int, name.split('.')[1:3])
        n = 0
        for i in range(len(seq) - 1):
            batch = seq[i][0]
            a, b = datas[i], datas[i + 1]
            for idx in set(a) | set(b):
                pa, pb = a.get(idx), b.get(idx)
                if pa is not None and pb is not None and pa[0] == pb[0]:
                    continue
                ha = read_chunk(a, idx, pal).block_hash() if pa else None
                hb = read_chunk(b, idx, pal).block_hash() if pb else None
                if ha != hb:
                    cx, cz = rx * 32 + (idx & 31), rz * 32 + (idx >> 5)
                    changed.setdefault((cx, cz), set()).add(batch)
                    n += 1
        per_region[name] = n
        print(name, [b for b, _ in vers], n, flush=True)
    chunks = sorted(changed)
    by_batch = defaultdict(int)
    for c in chunks:
        for b in changed[c]:
            by_batch[b] += 1
    xs = [c[0] for c in chunks]; zs = [c[1] for c in chunks]
    rep = dict(batch_dirs=sorted(p.name for p in FW.iterdir() if p.is_dir() and (list(p.glob('r.*.mca')) or list(p.glob('out/r.*.mca')) or list(p.glob('out_formal/r.*.mca')))), count=len(chunks), regions=sorted({f'r.{c[0] >> 5}.{c[1] >> 5}' for c in chunks}),
               chunk_bounds=[min(xs), min(zs), max(xs), max(zs)] if chunks else None,
               by_batch=dict(sorted(by_batch.items())),
               chunks=[[c[0], c[1], sorted(changed[c])] for c in chunks], seconds=round(time.time() - t0, 1))
    OUT.write_text(json.dumps(rep, indent=0))
    print(json.dumps({k: v for k, v in rep.items() if k != 'chunks'}))


if __name__ == '__main__':
    main()
