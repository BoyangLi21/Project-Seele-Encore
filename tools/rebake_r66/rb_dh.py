"""Step 3: offline DH 2.3.4 re-bake of the LOD0 (detail level 0) rows that hold R66 changed chunks.

Replicates LodDataBuilder.createFromChunk (MERGE_SAME_BLOCKS, recalculateChunkHeightmaps=false) and
DhLightingEngine (pullLightingForPregeneratedChunks=false: DH relights pulled chunks itself, 3x3 chunk neighbourhood,
opacity 0/1/16). Only the 16x16 columns of changed chunks are replaced; every other column, the row's palette order
and generation flags stay. Changed rows get ApplyToParent=1 so DH rebuilds LOD 1..9 itself (its update propagator
reads 'WHERE ApplyToParent = 1'). Blobs are compressed with the DH jar's own LZ4 classes (tools/java/DhLz4).

  rb_dh.py validate   compare re-built UNCHANGED chunks with the stored columns (states, heights, light)
  rb_dh.py bake       write dh/lod0_patch.sqlite (replacement rows) and the manifest
"""
import sys, json, time, struct, collections, subprocess, sqlite3
from pathlib import Path
import numpy as np
sys.path.insert(0, str(Path(__file__).parent))
sys.path.append('F:/eva/.claude/codex-fb3-render-work/pydep')
import lz4.frame, lzma
from rb_world import region_chunks, read_chunk, Palette
import rb_blocks as B

ROOT = Path('D:/eva-r66-test/rebake')
JAVA = 'E:/Users/liboy/jdks/jdk-17.0.19+10/bin/java.exe'
DHJAR = 'F:/eva/artifacts/r53_repair_20261015/client/mods/DistantHorizons-2.3.4-b-1.20.1-fabric-forge.jar'
MIN_Y, MAX_Y = -1344, 320
BIOME = 'projectseele:geofront_surface'


def unpack(b, m):
    if m == 1:
        return lz4.frame.LZ4FrameDecompressor().decompress(b + bytes(4))
    if m == 3:
        return lzma.LZMADecompressor().decompress(b)
    return b


def decode_row(row, cols):
    m = row[cols.index('CompressionMode')]
    data = unpack(row[cols.index('Data')], m); gen = unpack(row[cols.index('ColumnGenerationStep')], m)
    wc = unpack(row[cols.index('ColumnWorldCompressionMode')], m); mp = unpack(row[cols.index('Mapping')], m)
    n = struct.unpack_from('>i', mp)[0]; k = 4; names = []
    for _ in range(n):
        L = struct.unpack_from('>H', mp, k)[0]; names.append(mp[k + 2:k + 2 + L].decode('utf-8')); k += 2 + L
    assert k == len(mp)
    columns = []; k = 0
    for i in range(4096):
        L = struct.unpack_from('>H', data, k)[0]
        columns.append(list(struct.unpack_from('>%dQ' % L, data, k + 2))); k += 2 + 8 * L
    assert k == len(data)
    return columns, bytearray(gen), bytearray(wc), names


def encode_mapping(names):
    out = bytearray(struct.pack('>i', len(names)))
    for n in names:
        e = n.encode('utf-8'); out += struct.pack('>H', len(e)) + e
    return bytes(out)


def encode_data(columns):
    out = bytearray()
    for c in columns:
        out += struct.pack('>H', len(c)) + struct.pack('>%dQ' % len(c), *c)
    return bytes(out)


def jhash_long_list(c):
    h = 1
    for e in c:
        h = (31 * h + ((e ^ (e >> 32)) & 0xffffffff)) & 0xffffffff
    return h


def checksum(level, x, z, columns, gen, wc):
    """FullDataSourceV2.hashCode (Codex's DhMerge.Row.hash, checked against native rows)."""
    pos = (level + 6) | ((x & 0xfffffff) << 8) | ((z & 0xfffffff) << 36)
    a = (pos ^ (pos >> 32)) & 0xffffffff
    d = 1
    for c in columns:
        d = (31 * d + jhash_long_list(c)) & 0xffffffff
    def bh(bs):
        h = 1
        for b in bs:
            h = (31 * h + (b - 256 if b > 127 else b)) & 0xffffffff
        return h
    a = (a * 31 + d) & 0xffffffff
    a = (a * 17 + bh(gen)) & 0xffffffff
    a = (a * 43 + bh(wc)) & 0xffffffff
    return a - (1 << 32) if a >= 1 << 31 else a


def dh_serial(state):
    name, p = B.props(state)
    if name in B.AIR:
        return 'AIR'
    return name + '_STATE_' + ''.join('{%s:%s}' % (k, p[k]) for k in sorted(p))


DH_ZERO_TOKENS = ('glass', 'pane', 'bars', 'chain', 'torch', 'rail', 'button', 'lever', 'pressure_plate', 'sign', 'banner', 'door',
                  'trapdoor', 'ladder', 'vine', 'flower', 'sapling', 'fern', 'grass', 'bush', 'poppy', 'dandelion', 'tulip', 'orchid',
                  'allium', 'bluet', 'daisy', 'cornflower', 'lily', 'rose', 'mushroom', 'end_rod', 'cobweb', 'tripwire', 'redstone_wire',
                  'candle', 'pot', 'lantern', 'kelp', 'seagrass', 'sugar_cane', 'bamboo_sapling', 'scaffolding', 'carpet', 'skull', 'head',
                  'fence_gate', 'lightning_rod', 'bed', 'barrier', 'light', 'structure_void')


def dh_opacity(state):
    """BlockStateWrapper.calculateOpacity: air 0; liquid && !canOcclude 1; propagatesSkyLightDown && !canOcclude 0; else 16."""
    name, p = B.props(state)
    if name in B.AIR:
        return 0
    L = B.learned().get('dh_opacity', {})
    if name in L:
        return L[name]
    short = name.split(':', 1)[1]
    zero = (any(t in short for t in DH_ZERO_TOKENS) and short not in ('grass_block', 'light_gray_concrete', 'lightning_rod')
            and not short.endswith(('_concrete', '_terracotta', '_wool', 'stone', '_block', 'glass_block')))
    if short in ('tinted_glass',):
        zero = False
    if name == 'minecraft:water' or name in B.ALWAYS_WATER:
        return 1
    if zero:
        return 1 if p.get('waterlogged') == 'true' else 0
    return 16


class World:
    def __init__(self, pal):
        self.pal = pal; self.regions = {}; self.cache = {}
        self.op = np.zeros(0, np.int8); self.em = np.zeros(0, np.int8); self.ser = []; self.saved = {}; self.canon = {}

    def update(self):
        m = len(self.pal.states)
        if m > len(self.ser):
            new = self.pal.states[len(self.ser):]
            self.op = np.concatenate([self.op, [dh_opacity(s) for s in new]]).astype(np.int8)
            self.em = np.concatenate([self.em, [B.emission(s) for s in new]]).astype(np.int8)
            self.ser.extend(dh_serial(s) for s in new)

    def chunk(self, cx, cz):
        k = (cx, cz)
        if k in self.cache:
            return self.cache[k]
        rk = (cx >> 5, cz >> 5)
        if rk not in self.regions:
            f = ROOT / f'input/region/r.{rk[0]}.{rk[1]}.mca'
            self.regions[rk] = region_chunks(f) if f.exists() else {}
        rd = self.regions[rk]; idx = (cz & 31) * 32 + (cx & 31)
        res = None
        if idx in rd:
            ch = read_chunk(rd, idx, self.pal)
            secs = {sy: a for sy, a in ch.sections.items() if (a != 0).any() and np.isin(a, self.air_ids()).sum() < 4096}
            res = secs
            lit = 'starlight.light_version' in ch.nbt or bool(ch.blight)
            self.saved[k] = (ch.blight, ch.slight) if lit else None
        if len(self.cache) > 400:
            self.cache.clear()
        self.cache[k] = res
        self.update()
        return res

    def air_ids(self):
        return [i for i, s in enumerate(self.pal.states) if s.partition('[')[0] in B.AIR] or [0]


def light_block(world, cxs, czs, targets=None):
    """DH lighting over chunks cxs x czs (inclusive ranges incl. a 1-chunk border). Returns (vol ids, y0, block, sky, minNE per chunk)."""
    nx, nz = len(cxs), len(czs)
    chunks = {(cx, cz): world.chunk(cx, cz) for cx in cxs for cz in czs}
    lo = min((min(s) for s in chunks.values() if s), default=0); hi = max((max(s) for s in chunks.values() if s), default=0)
    y0 = lo * 16; H = (hi - lo + 1) * 16 + 1
    vol = np.zeros((H, nz * 16, nx * 16), np.int32)
    allow = np.zeros((H, nz * 16, nx * 16), bool)
    sky = np.zeros((H, nz * 16, nx * 16), np.int8)
    minne = {}
    for (cx, cz), secs in chunks.items():
        ix, iz = (cx - cxs[0]) * 16, (cz - czs[0]) * 16
        if not secs:
            continue
        for sy, a in secs.items():
            vol[(sy - lo) * 16:(sy - lo + 1) * 16, iz:iz + 16, ix:ix + 16] = a
        mn, mx = min(secs) * 16, (max(secs) + 1) * 16
        minne[(cx, cz)] = mn
        allow[mn - y0:, iz:iz + 16, ix:ix + 16] = True
    world.update()
    op = world.op[vol]; em = world.em[vol]
    # sky: from each chunk's max non-empty height down while opacity == 0
    for (cx, cz), secs in chunks.items():
        if not secs:
            continue
        ix, iz = (cx - cxs[0]) * 16, (cz - czs[0]) * 16
        mx = (max(secs) + 1) * 16 - y0
        sub = op[:mx, iz:iz + 16, ix:ix + 16]
        blocked = np.cumsum((sub[::-1] != 0), axis=0)[::-1] > 0  # True where some opaque block at or above
        sky[:mx, iz:iz + 16, ix:ix + 16] = np.where(blocked, 0, 15)
        sky[mx:, iz:iz + 16, ix:ix + 16] = 15
    cost = np.maximum(1, op).astype(np.int16)
    def relax(L, fixed):
        L = L.astype(np.int16)
        for _ in range(15):
            best = L.copy()
            for ax in (0, 1, 2):
                for d in (1, -1):
                    sh = np.roll(L, d, axis=ax)
                    idx = [slice(None)] * 3; idx[ax] = 0 if d == 1 else -1; sh[tuple(idx)] = 0
                    best = np.maximum(best, sh - cost)
            best = np.where(allow, best, L)
            best = np.maximum(best, fixed)
            if np.array_equal(best, L):
                break
            L = best
        return np.clip(L, 0, 15).astype(np.int8)
    need_replica = not USE_SAVED_LIGHT or targets is None or any(world.saved.get(t) is None for t in targets)
    if need_replica:
        block = relax(em, em.astype(np.int16))
        skyl = relax(sky, sky.astype(np.int16))
    else:
        # every target chunk has the game's light: the flood is not needed (sections without a saved sky array keep the column fill)
        block = np.clip(em, 0, 15).astype(np.int8); skyl = sky.copy()
    if USE_SAVED_LIGHT:
        # the game's own (Starlight) light where the save has it: DH reads the client's light for chunks it builds live
        for (cx, cz), secs in chunks.items():
            sv = world.saved.get((cx, cz))
            if sv is None or not secs:
                continue
            ix, iz = (cx - cxs[0]) * 16, (cz - czs[0]) * 16
            bl, sl = sv
            for sy in range(lo, hi + 2):
                a = (sy - lo) * 16
                if a >= H:
                    break
                b = min(a + 16, H)
                block[a:b, iz:iz + 16, ix:ix + 16] = bl[sy][:b - a] if sy in bl else 0
                if sy in sl:
                    skyl[a:b, iz:iz + 16, ix:ix + 16] = sl[sy][:b - a]
    return vol, y0, block, skyl, minne


def build_columns(world, vol, y0, block, sky, minne, cx, cz, cxs, czs, names, index):
    """LodDataBuilder.createFromChunk for one chunk: list of (relX, relZ, column longs) with ids into names."""
    ix, iz = (cx - cxs[0]) * 16, (cz - czs[0]) * 16
    out = []
    mn = minne.get((cx, cz))
    def nid(key):
        key = world.canon.get(key.lower(), key)
        i = index.get(key)
        if i is None:
            i = index[key] = len(names); names.append(key)
        return i
    air_key = BIOME + '_DH-BSW_AIR'
    H = vol.shape[0]
    for x in range(16):
        for z in range(16):
            col = vol[:, iz + z, ix + x]
            if mn is None:
                out.append((x, z, [(nid(air_key)) | ((MAX_Y - MIN_Y) << 32) | (0 << 44) | (15 << 56)]))
                continue
            # walk top-down: runs of equal state from the first non-air down to minNonEmpty
            ids = col
            top = -1
            airset = {int(i) for i in np.unique(ids) if world.ser[i] == 'AIR'}
            isair = np.isin(ids, list(airset)) if airset else np.zeros(len(ids), bool)
            if (~isair).any():
                top = int(np.flatnonzero(~isair)[-1])
            lastY = MAX_Y
            cur_key = air_key; bl, sl = 0, 15
            pts = []
            if top < 0:
                # empty column: the heightmap is the minimum build height (DH emits one tall air point)
                out.append((x, z, [nid(air_key) | ((MAX_Y - MIN_Y) << 32) | (1 << 44) | (15 << 56)]))
                continue
            ystop = mn - y0
            yi = top
            while yi >= ystop:
                s = int(ids[yi]); key = BIOME + '_DH-BSW_' + world.ser[s]
                if key != cur_key:
                    y = y0 + yi
                    pts.append(nid(cur_key) | ((lastY - y) << 32) | ((y + 1 - MIN_Y) << 44) | ((bl & 15) << 60) | ((sl & 15) << 56))
                    cur_key = key; lastY = y
                    if yi + 1 < H:
                        bl, sl = int(block[yi + 1, iz + z, ix + x]), int(sky[yi + 1, iz + z, ix + x])
                    else:
                        bl, sl = 0, 15
                yi -= 1
            y = y0 + yi
            pts.append(nid(cur_key) | ((lastY - y) << 32) | ((y + 1 - MIN_Y) << 44) | ((bl & 15) << 60) | ((sl & 15) << 56))
            out.append((x, z, pts))
    return out


def load_rows():
    con = sqlite3.connect(ROOT / 'input/dh/lod0_before.sqlite')
    cols = [r[1] for r in con.execute('pragma table_info(FullData)')]
    rows = {(r[1], r[2]): r for r in con.execute('select * from FullData where DetailLevel=0')}
    return cols, rows


LD = collections.Counter(); LS = collections.Counter(); VSTEP = 3; USE_SAVED_LIGHT = True


def main(mode):
    t0 = time.time()
    chs = json.loads((ROOT / 'changed_chunks.json').read_text())['chunks']
    changed = {(a, b) for a, b, _ in chs}
    secs = sorted({(cx >> 2, cz >> 2) for cx, cz in changed})
    cols, rows = load_rows()
    pal = Palette(); world = World(pal)
    stats = collections.Counter(); bad = collections.Counter()
    patch = {}
    # DH writes some mod enum values in upper case (value.toString()); reuse the stored spelling of every state
    for r in rows.values():
        for nm in decode_row(r, cols)[3]:
            world.canon.setdefault(nm.lower(), nm)
    for n, (sx, sz) in enumerate(secs):
        row = rows.get((sx, sz))
        if row is None:
            stats['missing_rows'] += 1; continue
        columns, gen, wc, names = decode_row(row, cols)
        stats['stored_checksum_ok'] += int(checksum(0, sx, sz, columns, gen, wc) == row[cols.index('DataChecksum')])
        cxs = list(range(sx * 4 - 1, sx * 4 + 5)); czs = list(range(sz * 4 - 1, sz * 4 + 5))
        targets = [(cx, cz) for cx in range(sx * 4, sx * 4 + 4) for cz in range(sz * 4, sz * 4 + 4)
                   if ((cx, cz) in changed) == (mode == 'bake')]
        if not targets:
            continue
        if mode == 'validate' and n % VSTEP:
            continue  # a third of the sections is plenty for the check
        vol, y0, block, sky, minne = light_block(world, cxs, czs, targets)
        index = {k: i for i, k in enumerate(names)}
        new_names = list(names)
        replaced = 0
        for cx, cz in targets:
            built = build_columns(world, vol, y0, block, sky, minne, cx, cz, cxs, czs, new_names, index)
            for x, z, pts in built:
                rx, rz = (cx & 3) * 16 + x, (cz & 3) * 16 + z
                ci = rx * 64 + rz
                old = columns[ci]
                if mode == 'validate':
                    stats['columns'] += 1
                    def strip(c, light):
                        return [(new_names[v & 0x7fffffff], (v >> 32) & 4095, (v >> 44) & 4095) + (((v >> 56) & 255,) if light else ()) for v in c]
                    a, b = strip(old, False), strip(pts, False)
                    if a == b:
                        sa_, sb_ = strip(old, True), strip(pts, True)
                        first = True
                        for p_, q_ in zip(sa_, sb_):
                            if p_[0].endswith('_AIR'):
                                continue
                            k_ = 'top' if first else 'below'
                            first = False
                            stats[k_ + '_points'] += 1
                            stats[k_ + '_sky_ok'] += int((p_[3] & 15) == (q_[3] & 15)); stats[k_ + '_blk_ok'] += int((p_[3] >> 4) == (q_[3] >> 4))
                        stats['geometry_exact'] += 1
                        if strip(old, True) == strip(pts, True):
                            stats['exact_with_light'] += 1
                        else:
                            for p, q in zip(strip(old, True), strip(pts, True)):
                                if p != q:
                                    stats['light_diff_points'] += 1
                                    LD[('sky', p[3] & 15, q[3] & 15)] += 1; LD[('blk', p[3] >> 4, q[3] >> 4)] += 1
                                    LS[p[0].split('_DH-BSW_')[1].split('_STATE_')[0]] += 1
                            stats['points_in_light_diff_columns'] += len(pts)
                    else:
                        sa = [p[0] for p in a]; sb = [p[0] for p in b]
                        key = 'same_states' if sa == sb else 'states_differ'
                        bad[key] += 1
                        if len(bad) < 6 or bad[key] < 3:
                            print('diff', cx, cz, x, z, a[:4], '|', b[:4])
                else:
                    if pts != old or gen[ci] != 9 or wc[ci] != 0:
                        columns[ci] = pts; gen[ci] = 9; wc[ci] = 0; replaced += 1
        if mode == 'bake' and replaced:
            patch[(sx, sz)] = (columns, gen, wc, new_names, row, replaced)
        if n % 10 == 0:
            print(mode, n, len(secs), dict(stats), round(time.time() - t0), 's', flush=True)
    if mode == 'validate':
        print(json.dumps(dict(stats=dict(stats), mismatch=dict(bad), seconds=round(time.time() - t0, 1))))
        print('light diffs', sorted(((k, v) for k, v in LD.items() if k[1] != k[2]), key=lambda x: -x[1])[:30])
        print('light diff states', LS.most_common(15))
        (ROOT / 'logs/dh_validate.json').write_text(json.dumps(dict(stats=dict(stats), mismatch=dict(bad))))
        return
    write_patch(patch, cols, stats, t0)


def write_patch(patch, cols, stats, t0):
    out = ROOT / 'dh/lod0_patch.sqlite'
    out.parent.mkdir(parents=True, exist_ok=True)
    if out.exists():
        out.unlink()
    src = sqlite3.connect(ROOT / 'input/dh/lod0_before.sqlite')
    ddl = src.execute("select sql from sqlite_master where name='FullData'").fetchone()[0]
    dst = sqlite3.connect(out); dst.execute(ddl)
    dst.execute('create table Before (PosX INT, PosZ INT, DataChecksum INT, LastModifiedUnixDateTime BIGINT, primary key (PosX, PosZ))')
    proc = subprocess.Popen([JAVA, '-Xmx512m', '-cp', str(ROOT / 'tools/java') + ';' + DHJAR, 'DhLz4'], stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    def java(op, b):
        proc.stdin.write(op + struct.pack('>i', len(b)) + b); proc.stdin.flush()
        n = struct.unpack('>i', proc.stdout.read(4))[0]; r = proc.stdout.read(n); assert len(r) == n
        return r
    now = int(time.time() * 1000)
    manifest = []
    for (sx, sz), (columns, gen, wc, names, row, replaced) in sorted(patch.items()):
        raws = [encode_data(columns), bytes(gen), bytes(wc), encode_mapping(names)]
        blobs = [java(b'C', r) for r in raws]
        for r, b in zip(raws, blobs):
            assert java(b'D', b) == r, 'DH LZ4 roundtrip (Java)'
            assert unpack(b, 1) == r, 'DH LZ4 roundtrip (python lz4)'
        cs = checksum(0, sx, sz, columns, gen, wc)
        vals = dict(zip(cols, row))
        vals.update(DataChecksum=cs, Data=blobs[0], ColumnGenerationStep=blobs[1], ColumnWorldCompressionMode=blobs[2], Mapping=blobs[3],
                    CompressionMode=1, ApplyToParent=1, LastModifiedUnixDateTime=now)
        dst.execute('insert into FullData values (' + ','.join('?' * len(cols)) + ')', [vals[c] for c in cols])
        dst.execute('insert into Before values (?,?,?,?)', (sx, sz, row[cols.index('DataChecksum')], row[cols.index('LastModifiedUnixDateTime')]))
        manifest.append(dict(pos=[sx, sz], columns_replaced=replaced, checksum=cs, palette=len(names)))
    proc.stdin.close(); proc.wait(10)
    dst.commit(); assert dst.execute('pragma integrity_check').fetchone()[0] == 'ok'; dst.close()
    rep = dict(rows=len(manifest), columns_replaced=sum(m['columns_replaced'] for m in manifest), stats=dict(stats),
               seconds=round(time.time() - t0, 1), sections=manifest)
    (ROOT / 'dh_manifest.json').write_text(json.dumps(rep, indent=1))
    print(json.dumps({k: v for k, v in rep.items() if k != 'sections'}))


if __name__ == '__main__':
    main(sys.argv[1] if len(sys.argv) > 1 else 'validate')
