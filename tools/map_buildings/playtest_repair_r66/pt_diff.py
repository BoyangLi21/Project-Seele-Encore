"""Diff the formal world against its expected state before the 12-01 afternoon/evening play. Reads only; never writes a world.

Play since the last batch write: sessions 13:31-14:22, 20:19-20:47, 21:22-21:59 and 23:15-00:02 (Sachiel, Yashima,
city lowered and raised, Unit-02 sortie, car train). Batch 784 (blast repair, 12:37) was the last write before them;
batch 785 (pyramid edges revert, 00:09) the first after; its 749 cells are left out of this diff.

Expected state of a region (= the world at 12:37 on 12-01, after batch 784c):
  r.0.0                         formal_writes/b784c_blast_repair_chests/r.0.0.mca (taken right before 784c) + the 784c rows
  the 27 other regions the morning play saved (yesterday's blast_diff.py list)
                                yesterday's chain (snapshot + rows of later batches) + yesterday's diff, whose "current"
                                column is the cell at 12:22 (the morning client closed at 11:55 and nothing wrote after)
  r.-2.1                        formal_writes/766/r.-2.1.mca + rows766.json
  r.6.1, r.7.1                  formal_writes/b774_coastal_ruins/* + ep1_details2/coast_rows.json
  any other region              game/saves/R66BASE (11-29 14:53; no batch from 763 on touched it, no game saved it before 12-01)
A cross-check runs the morning method on r.0.0 too (yesterday's chain + yesterday's diff + the three 784 row files)
and compares it with the b784c snapshot cell by cell.

Writes parts/diff_<rx>_<rz>.json and diff_raw.json: per region the source used, chain checks, and every cell whose block
state differs: [x, y, z, expected, current, expected_block_entity_id, current_block_entity_id].
"""
import io, json, math, sys, time, zlib
from collections import defaultdict
from pathlib import Path

import nbtlib
import numpy as np

WORLD = Path('F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025')
REGION = 'dimensions/projectseele/geofront/region'
T = Path('D:/eva-r66-test')
FW = T / 'formal_writes'
BASE = T / 'game/saves/R66BASE' / REGION
Y = T / 'blast_repair'                      # yesterday's (12-01 morning) blast repair
OUT = T / 'playtest_repair_20261202'
PARTS = OUT / 'parts'

sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools/map_buildings/blast_repair_r66')
import blast_diff as YD  # noqa: E402  (yesterday's CHAIN and ROWS)

ROWS = dict(YD.ROWS)
ROWS.update({
    '766': FW / 'rows766/rows766.json',                         # MD5 7f2f096083731bc4fb7ad792c5417a76
    '774': T / 'ep1_details2/coast_rows.json',                  # MD5 1147755daa8e035925f1526af3aa9480
    '784': Y / 'restore_rows.json',
    '784b': Y / 'restore_rows_city_lift.json',
    '784c': Y / 'restore_rows_chests.json',
    '785': T / 'pyramid_revert/revert_rows.json',
})
MORNING = [tuple(r) for r in [(-1, -1), (-1, -2), (-1, 0), (-1, 1), (-2, -1), (-2, -2), (-2, -3), (-3, -1), (-3, -2), (-3, -3),
                              (-3, -4), (0, -1), (0, 0), (0, 1), (1, -1), (1, 0), (1, 1), (2, -1), (2, 0), (6, 2), (8, -1),
                              (8, -2), (8, -3), (8, 0), (9, -1), (9, -2), (9, -3), (9, 0)]]
SINCE = time.mktime(time.strptime('2026-12-01 12:40', '%Y-%m-%d %H:%M'))


def source_of(key, method=None):
    """(snapshot folder, batches whose rows go on top, use yesterday's diff overlay)"""
    if key == (0, 0) and method != 'morning':
        return FW / 'b784c_blast_repair_chests', ['784c'], False
    if key in MORNING:
        snap, batches = YD.CHAIN.get(key, (BASE, []))
        extra = ['784', '784b', '784c'] if key == (0, 0) else []
        return snap, list(batches), True, extra
    if key == (-2, 1):
        return FW / '766', ['766'], False
    if key in ((6, 1), (7, 1)):
        return FW / 'b774_coastal_ruins', ['774'], False
    return BASE, [], False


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


MIN_SECTION, MAX_SECTION = -84, 19            # projectseele:geofront spans y -1344..319
AIRSEC = np.array(['minecraft:air'] * 4096, dtype=object)


def entities(root):
    if root is None:
        return {}
    return {(int(e['x']), int(e['y']), int(e['z'])): str(e['id']) for e in root.get('block_entities', [])}


def morning_overlay(key):
    """yesterday's diff for this region: cell -> (state at 12:22, block entity id at 12:22)"""
    p = PARTS / f'morning_{key[0]}_{key[1]}.json'
    if not p.exists():
        return {}
    return {(c[0], c[1], c[2]): (c[3], c[4]) for c in json.loads(p.read_text('utf8'))}


def build_overlay(key, batches, use_morning):
    """cell -> expected state on top of the snapshot, in order; plus the chain check list"""
    overlay, be_over, befores = {}, {}, []
    order = []
    if use_morning:
        snap_batches = batches[0]
        order = [(b, None) for b in snap_batches] + [('morning', None)] + [(b, None) for b in batches[1]]
    else:
        order = [(b, None) for b in batches]
    for b, _ in order:
        if b == 'morning':
            for p, (state, be) in morning_overlay(key).items():
                overlay[p] = state
                be_over[p] = be
            continue
        for r in json.loads(ROWS[b].read_text('utf8')):
            x, y, z = r[0], r[1], r[2]
            if (x >> 9, z >> 9) != key:
                continue
            befores.append((b, x, y, z, r[3], overlay.get((x, y, z))))
            overlay[x, y, z] = r[4]
            if len(r) > 5 and r[5]:
                be_over[x, y, z] = r[5].get('id')
            elif r[3].split('[')[0] != r[4].split('[')[0]:
                be_over[x, y, z] = None
    return overlay, be_over, befores


def region_task(key, method=None):
    rx, rz = key
    name = f'r.{rx}.{rz}.mca'
    src = source_of(key, method)
    if src[2]:
        snap_dir, batches, use_morning, extra = src
        overlay, be_over, befores = build_overlay(key, (batches, extra), True)
        batches_label = batches + ['morning-diff'] + extra
    else:
        snap_dir, batches, use_morning = src
        overlay, be_over, befores = build_overlay(key, batches, False)
        batches_label = batches
    if method == 'morning':
        cur_buf = (FW / 'b784c_blast_repair_chests' / name).read_bytes()      # compare the two methods
        cur_overlay = {}
        for r in json.loads(ROWS['784c'].read_text('utf8')):
            cur_overlay[r[0], r[1], r[2]] = r[4]
    else:
        cur_buf = (WORLD / REGION / name).read_bytes()
        cur_overlay = {}
    excluded = set()
    for r in json.loads(ROWS['785'].read_text('utf8')):
        if (r[0] >> 9, r[2] >> 9) == key:
            excluded.add((r[0], r[1], r[2]))
    ref_buf = (snap_dir / name).read_bytes() if (snap_dir / name).exists() else None
    by_chunk = defaultdict(dict)
    for (x, y, z), a in overlay.items():
        by_chunk[x >> 4, z >> 4][x, y, z] = a
    cur_by_chunk = defaultdict(dict)
    for (x, y, z), a in cur_overlay.items():
        cur_by_chunk[x >> 4, z >> 4][x, y, z] = a
    befores_by_chunk = defaultdict(list)
    for t in befores:
        befores_by_chunk[t[1] >> 4, t[3] >> 4].append(t)
    diffs, chain_bad, chain_checked, chunks_parsed, be_changes, new_chunks, out_of_world = [], [], 0, 0, [], [], []
    for lz in range(32):
        for lx in range(32):
            cx, cz = rx * 32 + lx, rz * 32 + lz
            cr, rr = raw_chunk(cur_buf, cx, cz), raw_chunk(ref_buf, cx, cz)
            ov = by_chunk.get((cx, cz), {})
            cov = cur_by_chunk.get((cx, cz), {})
            if cr == rr and not ov and not cov:
                continue
            if rr is None and not ov:
                # a chunk the reference never saved: generated during play (open sea / outer terrain), not damage
                new_chunks.append([cx, cz])
                continue
            chunks_parsed += 1
            croot, rroot = parse(cr), parse(rr)
            if not ov and str(rroot.get('Status', 'minecraft:full')).split(':')[-1] != 'full':
                # a proto-chunk in the reference (biomes / structure_starts) that play finished generating: not damage
                new_chunks.append([cx, cz])
                continue
            cs, rs = sections(croot), sections(rroot)
            ce, re_ = entities(croot), entities(rroot)
            rnames, cnames = {}, {}

            def rn_of(sy):
                if sy not in rnames:
                    r = rs.get(sy); rnames[sy] = names(r) if r is not None else AIRSEC
                return rnames[sy]

            def cn_of(sy):
                if sy not in cnames:
                    c = cs.get(sy); cnames[sy] = names(c) if c is not None else AIRSEC
                return cnames[sy]
            changed = {}
            for sy in set(cs) | set(rs):
                if not MIN_SECTION <= sy <= MAX_SECTION:
                    # a section outside the dimension's height (y -1344..319): the game never loads it and drops it
                    # when it saves the chunk again
                    if (sy in rs) != (sy in cs):
                        out_of_world.append([cx, cz, sy])
                    continue
                c, r = cs.get(sy), rs.get(sy)
                if c is not None and r is not None and c[0] == r[0] and (
                        (c[1] is None and r[1] is None) or (c[1] is not None and r[1] is not None and np.array_equal(np.asarray(c[1]), np.asarray(r[1])))):
                    continue
                cn, rn = cn_of(sy), rn_of(sy)
                for at in np.nonzero(cn != rn)[0].tolist():
                    x, y, z = cx * 16 + (at & 15), sy * 16 + (at >> 8), cz * 16 + ((at >> 4) & 15)
                    changed[x, y, z] = [rn[at], cn[at]]
            # chain check: the first row of each batch per cell must match what lay there before it
            for b, x, y, z, before, prev in befores_by_chunk.get((cx, cz), []):
                at = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)
                expect_before = prev if prev is not None else rn_of(y >> 4)[at]
                chain_checked += 1
                if expect_before != before:
                    chain_bad.append([b, x, y, z, before, expect_before])
            for (x, y, z), a in ov.items():
                at = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)
                cur = changed[x, y, z][1] if (x, y, z) in changed else cn_of(y >> 4)[at]
                changed[x, y, z] = [a, cur]
            for (x, y, z), a in cov.items():
                at = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)
                exp = changed[x, y, z][0] if (x, y, z) in changed else rn_of(y >> 4)[at]
                changed[x, y, z] = [exp, a]
            for (x, y, z), (exp, cur) in changed.items():
                if exp == cur or (x, y, z) in excluded:
                    continue
                ebe = be_over[x, y, z] if (x, y, z) in be_over else re_.get((x, y, z))
                diffs.append([x, y, z, exp, cur, ebe, ce.get((x, y, z))])
            # block entity added or lost where the block state is the same
            for p in set(re_) | set(ce):
                if p in changed or p in ov or p in excluded:
                    continue
                if re_.get(p) != ce.get(p):
                    be_changes.append([*p, re_.get(p), ce.get(p)])
    return dict(region=list(key), method=method or 'live', snapshot=str(snap_dir), batches=batches_label,
                chunks_parsed=chunks_parsed, chain_checked=chain_checked, chain_bad=chain_bad[:50], chain_bad_count=len(chain_bad),
                excluded_785=len(excluded), new_chunks=new_chunks, out_of_world_sections=out_of_world, diffs=diffs, be_changes_same_block=be_changes)


def split_morning():
    PARTS.mkdir(parents=True, exist_ok=True)
    raw = json.loads((Y / 'diff_raw.json').read_text('utf8'))
    for r in raw:
        key = tuple(r['region'])
        (PARTS / f'morning_{key[0]}_{key[1]}.json').write_text(
            json.dumps([[c[0], c[1], c[2], c[4], c[7]] for c in r['diffs']]), 'utf8')


def main():
    if len(sys.argv) >= 4 and sys.argv[1] == '--region':
        key = (int(sys.argv[2]), int(sys.argv[3]))
        method = sys.argv[4] if len(sys.argv) > 4 else None
        tag = f'_{method}' if method else ''
        (PARTS / f'diff_{key[0]}_{key[1]}{tag}.json').write_text(json.dumps(region_task(key, method)), 'utf8')
        return
    import subprocess
    from concurrent.futures import ThreadPoolExecutor
    split_morning()
    folder = WORLD / REGION
    keys = []
    for p in sorted(folder.glob('r.*.mca')):
        if p.stat().st_mtime >= SINCE and p.stat().st_size:
            _, x, z, _ = p.name.split('.')
            keys.append((int(x), int(z)))
    print('regions saved since 12-01 12:40:', len(keys), keys, flush=True)
    t = time.time()

    def run(job):
        key, method = job
        args = [sys.executable, __file__, '--region', str(key[0]), str(key[1])] + ([method] if method else [])
        subprocess.run(args, check=True)
        tag = f'_{method}' if method else ''
        return json.loads((PARTS / f'diff_{key[0]}_{key[1]}{tag}.json').read_text('utf8'))

    jobs = [(k, None) for k in keys] + [((0, 0), 'morning')]
    with ThreadPoolExecutor(16) as pool:
        results = list(pool.map(run, jobs))
    print(f'{time.time() - t:.0f} s', flush=True)
    cross = results.pop()
    print('cross-check r.0.0 (morning method vs b784c snapshot): cells differing', len(cross['diffs']),
          'chain', cross['chain_checked'], 'bad', cross['chain_bad_count'], 'sample', cross['diffs'][:5], flush=True)
    for r in results:
        print(r['region'], Path(r['snapshot']).name if 'R66BASE' not in r['snapshot'] else 'R66BASE', r['batches'], 'parsed', r['chunks_parsed'],
              'diffs', len(r['diffs']), 'new_chunks', len(r['new_chunks']), 'out_of_world_sections', len(r['out_of_world_sections']), 'chain', r['chain_checked'], 'bad', r['chain_bad_count'], 'excl785', r['excluded_785'],
              'be_same_block', len(r['be_changes_same_block']), flush=True)
    (OUT / 'diff_summary.json').write_text(json.dumps([{k: v for k, v in r.items() if k not in ('diffs',)} | {'diff_count': len(r['diffs'])} for r in results], indent=0), 'utf8')
    (OUT / 'diff_crosscheck_r00.json').write_text(json.dumps(cross), 'utf8')


if __name__ == '__main__':
    main()
