"""Diff the formal world against its expected pre-battle state (2026-12-01 Sachiel fights). Reads only; never writes a world.

Expected state of a region = the most recent region snapshot taken before today's play (~10:00) with the rows of every
later batch applied on top (783, written at 10:36 between the two fights, included). Snapshots:
  formal_writes/<batch>/r.X.Z.mca  region as it was right before that batch wrote
  game/saves/R66BASE               full copy of the formal world at 2026-11-29 14:53 (before batch 763)
No region was saved by a game between 11-29 14:53 and 12-01 10:00 (every batch backup keeps the mtime of the batch
before it), so the gaps hold only batch writes.

Writes diff_raw.json: per region the snapshot used, the row files applied, chain checks, and every cell whose block state
differs: [x, y, z, expected, current, mid, expected_block_entity_id, current_block_entity_id]. "mid" is the cell in the
copy taken between the fights (10:36 / 10:46), or null where no such copy exists.
"""
import io, json, math, sys, time, zlib
from collections import defaultdict
from multiprocessing import Pool
from pathlib import Path

import nbtlib
import numpy as np

WORLD = Path('F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025')
REGION = 'dimensions/projectseele/geofront/region'
T = Path('D:/eva-r66-test')
FW = T / 'formal_writes'
BASE = T / 'game/saves/R66BASE' / REGION
MID_783 = FW / 'b783_ring_removal'          # 10:36, after fight 1, before the 783 rows
MID_REBAKE = T / 'rebake/input/region'      # 10:46, after fight 1 and after 783
OUT = T / 'blast_repair'

ROWS = {
    '770': T / 'shaft_black/rows_panel_to_black.json',
    '771': T / 'cartrain_rows_formal/rows_all.json',
    '780': T / 'cable_e/socket_rows_b780.json',
    '781': T / 'cable_e/yashima_cover_be_rows.json',
    '782': T / 'launch_marking/marking_rows.json',
    '783': T / 'ring_remove/write_rows.json',
}
# region -> (snapshot folder, batches applied after it, in order)
CHAIN = {
    (-1, -1): (FW / 'b782_danger_elevator', ['782', '783']),
    (0, -1): (FW / 'b782_danger_elevator', ['782', '783']),
    (-1, 0): (FW / 'b780_umbilical_sockets', ['780', '783']),
    (0, 0): (FW / 'b780_umbilical_sockets', ['780', '783']),
    (-1, 1): (FW / 'b771_car_train', ['771']),
    (0, 1): (FW / 'b771_car_train', ['771']),
    (-3, -3): (FW / 'b781_yashima_cover_socket', ['781']),
    (-3, -4): (FW / 'b770_shaft_walls_black', ['770']),
}
TODAY = time.mktime(time.strptime('2026-12-01 09:00', '%Y-%m-%d %H:%M'))


def state_name(entry):
    name = str(entry['Name'])
    props = entry.get('Properties')
    if not props:
        return name
    return name + '[' + ','.join(f'{k}={props[k]}' for k in sorted(props)) + ']'


def raw_chunk(buf, cx, cz):
    if buf is None:
        return None
    i = 4 * ((cx & 31) + (cz & 31) * 32)
    loc = int.from_bytes(buf[i:i + 3], 'big')
    if not loc:
        return None
    n = int.from_bytes(buf[loc * 4096:loc * 4096 + 4], 'big')
    return bytes(buf[loc * 4096 + 4:loc * 4096 + 4 + n])


def parse(raw):
    if raw is None:
        return None
    comp, data = raw[0], raw[1:]
    return nbtlib.File.parse(io.BytesIO(zlib.decompress(data) if comp == 2 else data))


def sections(root):
    out = {}
    if root is None:
        return out
    for s in root.get('sections', []):
        if 'block_states' in s:
            bs = s['block_states']
            out[int(s['Y'])] = ([state_name(p) for p in bs['palette']], bs.get('data'))
    return out


def names(sec):
    pal, data = sec
    if data is None or len(pal) == 1:
        return np.array([pal[0]] * 4096, dtype=object)
    bits = max(4, math.ceil(math.log2(len(pal)))); per = 64 // bits
    words = np.array(data, dtype=np.int64).astype(np.uint64); at = np.arange(4096)
    ids = ((words[at // per] >> ((at % per) * bits).astype(np.uint64)) & np.uint64((1 << bits) - 1)).astype(np.int64)
    return np.array(pal, dtype=object)[ids]


AIRSEC = np.array(['minecraft:air'] * 4096, dtype=object)


def entities(root):
    if root is None:
        return {}
    return {(int(e['x']), int(e['y']), int(e['z'])): str(e['id']) for e in root.get('block_entities', [])}


def region_task(key):
    rx, rz = key
    name = f'r.{rx}.{rz}.mca'
    snap_dir, batches = CHAIN.get(key, (BASE, []))
    cur_buf = (WORLD / REGION / name).read_bytes()
    ref_buf = (snap_dir / name).read_bytes() if (snap_dir / name).exists() else None
    mid_dir = MID_783 if key in ((-1, -1), (0, -1), (-1, 0), (0, 0)) else MID_REBAKE
    mid_buf = (mid_dir / name).read_bytes() if (mid_dir / name).exists() else None
    # overlay: cell -> after; and the 'before' each batch expected, to check the chain
    overlay, befores, before783 = {}, [], {}
    for b in batches:
        for r in json.loads(ROWS[b].read_text('utf8')):
            x, y, z = r[0], r[1], r[2]
            if (x >> 9, z >> 9) != key:
                continue
            befores.append((b, x, y, z, r[3], overlay.get((x, y, z))))
            overlay[x, y, z] = r[4]
            if b == '783':
                before783[x, y, z] = r[3]
    by_chunk = defaultdict(dict)
    for (x, y, z), a in overlay.items():
        by_chunk[x >> 4, z >> 4][x, y, z] = a
    diffs, chain_bad, chain_checked, chunks_parsed, be_lost_same_block = [], [], 0, 0, []
    ref_cache = {}

    def ref_state_fn(cx, cz):
        return ref_cache[cx, cz]

    for lz in range(32):
        for lx in range(32):
            cx, cz = rx * 32 + lx, rz * 32 + lz
            cr, rr = raw_chunk(cur_buf, cx, cz), raw_chunk(ref_buf, cx, cz)
            ov = by_chunk.get((cx, cz), {})
            if cr == rr and not ov:
                continue
            chunks_parsed += 1
            croot, rroot = parse(cr), parse(rr)
            cs, rs = sections(croot), sections(rroot)
            rnames = {}
            ce, re_ = entities(croot), entities(rroot)
            mroot = None; mnames = {}
            changed = {}
            for sy in set(cs) | set(rs):
                c, r = cs.get(sy), rs.get(sy)
                if c is not None and r is not None and c[0] == r[0] and (
                        (c[1] is None and r[1] is None) or (c[1] is not None and r[1] is not None and np.array_equal(np.asarray(c[1]), np.asarray(r[1])))):
                    continue
                cn = names(c) if c is not None else AIRSEC
                rn = names(r) if r is not None else AIRSEC
                rnames[sy] = rn
                for at in np.nonzero(cn != rn)[0].tolist():
                    x, y, z = cx * 16 + (at & 15), sy * 16 + (at >> 8), cz * 16 + ((at >> 4) & 15)
                    changed[x, y, z] = (rn[at], cn[at])
            # overlay cells: expected = row after
            for (x, y, z), a in ov.items():
                sy = y >> 4; at = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)
                if sy not in rnames:
                    r = rs.get(sy); rnames[sy] = names(r) if r is not None else AIRSEC
                c = cs.get(sy)
                cur = (names(c) if c is not None else AIRSEC)[at] if (x, y, z) not in changed else changed[x, y, z][1]
                changed[x, y, z] = (a, cur)
            # chain check for this chunk's overlay rows (first row per cell must match the snapshot)
            for b, x, y, z, before, prev in [t for t in befores if (t[1] >> 4, t[3] >> 4) == (cx, cz)]:
                sy = y >> 4; at = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)
                if sy not in rnames:
                    r = rs.get(sy); rnames[sy] = names(r) if r is not None else AIRSEC
                expect_before = prev if prev is not None else rnames[sy][at]
                chain_checked += 1
                if expect_before != before:
                    chain_bad.append([b, x, y, z, before, expect_before])
            for (x, y, z), (exp, cur) in changed.items():
                if exp == cur:
                    continue
                mid = None
                if mid_buf is not None:
                    if mroot is None:
                        mroot = sections(parse(raw_chunk(mid_buf, cx, cz)))
                    sy = y >> 4
                    if sy not in mnames:
                        m = mroot.get(sy); mnames[sy] = names(m) if m is not None else AIRSEC
                    mid = mnames[sy][((y & 15) << 8) | ((z & 15) << 4) | (x & 15)]
                diffs.append([x, y, z, exp, cur, mid, re_.get((x, y, z)), ce.get((x, y, z)), before783.get((x, y, z))])
            # block entities lost where the block itself is unchanged
            for p, eid in re_.items():
                if p not in ce and p not in changed and p not in ov:
                    be_lost_same_block.append([*p, eid])
    return dict(region=list(key), snapshot=str(snap_dir), batches=batches, mid=str(mid_dir) if mid_buf else None,
                chunks_parsed=chunks_parsed, chain_checked=chain_checked, chain_bad=chain_bad[:50], chain_bad_count=len(chain_bad),
                diffs=diffs, be_lost_same_block=be_lost_same_block)


def main():
    if len(sys.argv) == 4 and sys.argv[1] == '--region':
        key = (int(sys.argv[2]), int(sys.argv[3]))
        (OUT / 'parts').mkdir(exist_ok=True)
        (OUT / 'parts' / f'diff_{key[0]}_{key[1]}.json').write_text(json.dumps(region_task(key)), 'utf8')
        return
    import subprocess
    from concurrent.futures import ThreadPoolExecutor
    folder = WORLD / REGION
    keys = []
    for p in sorted(folder.glob('r.*.mca')):
        if p.stat().st_mtime >= TODAY and p.stat().st_size:
            _, x, z, _ = p.name.split('.')
            keys.append((int(x), int(z)))
    print('regions saved today:', len(keys), keys, flush=True)
    t = time.time()

    def run(key):
        # multiprocessing cannot start this venv's interpreter; one process per region instead
        subprocess.run([sys.executable, __file__, '--region', str(key[0]), str(key[1])], check=True)
        return json.loads((OUT / 'parts' / f'diff_{key[0]}_{key[1]}.json').read_text('utf8'))

    with ThreadPoolExecutor(min(len(keys), 24)) as pool:
        results = list(pool.map(run, keys))
    print(f'{time.time() - t:.0f} s', flush=True)
    for r in results:
        print(r['region'], 'parsed', r['chunks_parsed'], 'diffs', len(r['diffs']), 'chain', r['chain_checked'], 'bad', r['chain_bad_count'],
              'be_lost_same_block', len(r['be_lost_same_block']), flush=True)
    (OUT / 'diff_raw.json').write_text(json.dumps(results), 'utf8')


if __name__ == '__main__':
    main()
