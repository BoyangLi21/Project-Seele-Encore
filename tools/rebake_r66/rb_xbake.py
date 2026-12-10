"""Step 2: re-sample the R66 changed chunks into Xaero's data, offline, and stage only the affected files.

Inputs: a cold copy of the changed region files (input/region) and a copy of the affected Xaero files
(input/xaero, same relative layout as xaero/world-map/HOTFIX^us^20261025/projectseele$geofront).
Output: xaero/<same relative paths> — raw region records (cm$converted[/caves/-2147483648]/X_Z.zip), leaf caches
(cache_1, whichever of .xwmc / .xwmc.outdated exists) and the zoom caches (cache/1..3) above changed leaf tiles.

Raw records: replica of Xaero 1.47 MapWriter (surface layer) and, for the shared cave layer, Codex's 759 floor
survey inside the GeoFront mask plus Xaero full-cave mode outside it (validated on unchanged neighbours).
Leaf colours: learned from the native cache pixels of the same layer for the same (state, overlay, slopes).
"""
import sys, json, time, collections, shutil, hashlib
from pathlib import Path
import numpy as np
from PIL import Image
sys.path.insert(0, str(Path(__file__).parent))
sys.path.insert(1, 'F:/eva/.claude/worktrees/r66/tools')
from rb_world import region_chunks, read_chunk, Palette
from rb_xraw import read_raw, decode, encode, write_zip, height_of, top_height_of, light_of, nbt_state_string
import rb_xsample as S
from xaero_cache_codec import Cache, unpack_heights

ROOT = Path('D:/eva-r66-test/rebake')
CLIENT = 'F:/eva/artifacts/r53_repair_20261015/client'
CODEX_FLOOR_PALETTE = Path('F:/eva/.claude/field-review-759/floor-palette.json')


def texture_colours():
    """Codex's texture-average colours from the client's packs and jar (gf_atlas_final.Colours), as Codex's 759 fallback."""
    sys.path.append('F:/eva/.claude/map-roads-work/pydeps'); sys.path.append('F:/eva/.claude/codex-road41-work/render/scripts')
    import gf_atlas_final as gf
    gf.SOURCES = [CLIENT + '/resourcepacks/SEELE_CC0_NERV256_Candidate_v14r1.zip', CLIENT + '/resourcepacks/SEELE_PBRJG_Terrain128_Candidate_v14.zip',
                  CLIENT + '/mods/projectseele-0.1.0-all.jar', *gf.SOURCES]
    col = gf.Colours(); memo = {}
    def get(name):
        if name not in memo:
            try:
                memo[name] = col(name)
            except Exception:
                memo[name] = None
        return memo[name]
    return get
IN = ROOT / 'input/xaero'
OUT = ROOT / 'xaero'
LAYERS = {'surface': ('cm$converted', ''), 'cave': ('cm$converted/caves/-2147483648', 'caves/-2147483648/')}

_names = {}
VIRTUAL = {}; VMASK = {}


def sname(b):
    if b is None:
        return 'minecraft:grass_block'
    r = _names.get(b)
    if r is None:
        r = _names[b] = nbt_state_string(b)
    return r


def pix_info(p):
    v, a, e, o, b = p
    st = sname(a) if v & 1 else 'minecraft:grass_block[snowy=false]'
    return st, height_of(v, e), top_height_of(v, e), light_of(v), tuple(m & ~0x400 for m, s in o), tuple(sname(s) if s else None for m, s in o)


def leaf_file(layer, rx, rz):
    base = IN / LAYERS[layer][1] / 'cache_1'
    for n in (f'{rx}_{rz}.xwmc', f'{rx}_{rz}.xwmc.outdated'):
        if (base / n).exists():
            return base / n
    return None


def height_grid(tiles, rx, rz):
    """Region-wide 512x512 effective heights from raw pixels (for slopes); -32768 where unknown."""
    g = np.full((512, 512), -32768, np.int32)
    for (tx, tz), (px, tail) in tiles.items():
        for i, p in enumerate(px):
            g[tz * 16 + i % 16, tx * 16 + i // 16] = height_of(p[0], p[2])
    return g


def slopes(g, zz, xx):
    h = g[zz, xx]
    up = g[zz - 1, xx] if zz > 0 else -32768
    dg = g[zz - 1, xx - 1] if zz > 0 and xx > 0 else -32768
    vs = 0 if up == -32768 or h == -32768 else int(np.clip(h - up, -3, 3))
    ds = 0 if dg == -32768 or h == -32768 else int(np.clip(h - dg, -3, 3))
    return vs, ds


class ColourModel:
    """Native cache colour by raw pixel description, learned from the same layer's caches."""

    def __init__(self):
        self.k1 = collections.defaultdict(list); self.k2 = collections.defaultdict(list); self.k3 = collections.defaultdict(list)
        self.alpha = collections.defaultdict(list); self.hrule = collections.Counter()

    def learn(self, tiles, cache, g, rx, rz, skip_chunks):
        for (tx, tz), (px, tail) in tiles.items():
            cx, cz = rx * 32 + tx, rz * 32 + tz
            if (cx, cz) in skip_chunks:
                continue
            key = ((tx >> 2) << 4) | (tz >> 2)
            t = cache.tiles.get(key)
            if t is None:
                continue
            img = np.asarray(t.image()); hh = unpack_heights(t.heights)
            ox, oz = (tx & 3) * 16, (tz & 3) * 16
            for i in range(0, 256, 3):
                x, z = i // 16, i % 16
                st, h, top, light, ovp, ovs = pix_info(px[i])
                vs, ds = slopes(g, tz * 16 + z, tx * 16 + x)
                c = img[oz + z, ox + x]
                if hh[oz + z, ox + x] == -32768 and h != -32768:
                    self.hrule['cache_empty'] += 1
                    continue
                ov = (ovp, ovs)
                self.k1[(st, ov, vs, ds)].append(c[:3]); self.k2[(st, ov)].append(c[:3])
                self.k3[(st.split('[')[0], bool(ovp))].append(c[:3])
                self.alpha[(light, ovp[0] if ovp else -1)].append(int(c[3]))

    def finish(self):
        def med(d, n):
            return {k: np.median(np.asarray(v), axis=0) for k, v in d.items() if len(v) >= n}
        self.m1 = med(self.k1, 3); self.m2 = med(self.k2, 2); self.m3 = med(self.k3, 1)
        self.ma = {k: int(np.median(v)) for k, v in self.alpha.items()}
        # flat->slope ratio per (vs, ds), from states seen both flat and sloped
        ratio = collections.defaultdict(list)
        for (st, ov, vs, ds), c in self.m1.items():
            f = self.m1.get((st, ov, 0, 0))
            if f is not None and (vs, ds) != (0, 0) and f.min() > 20:
                ratio[(vs, ds)].append(c / f)
        self.ratio = {k: np.median(np.asarray(v), axis=0) for k, v in ratio.items()}

    def fit_fallback(self, texture):
        """Flat colour of any state from its texture average (gain fitted on measured states), and per overlay
        signature a per-channel linear map from the flat colour of the block under it."""
        self.texture = texture
        flat = {}
        for (st, ov), c in self.m2.items():
            if ov == ((), ()):
                flat[st] = self.m1.get((st, ov, 0, 0), c)
        self.flat = flat
        gains = []
        for st, c in flat.items():
            t = texture(st.split('[')[0])
            if t is not None and min(t) > 10:
                gains.append(np.asarray(c) / np.asarray(t))
        self.gain = np.median(np.asarray(gains), axis=0) if gains else np.ones(3)
        self.lin = {}
        by_ov = collections.defaultdict(list)
        for (st, ov), c in self.m2.items():
            if ov != ((), ()) and st in flat:
                by_ov[ov].append((flat[st], c))
        for ov, pairs in by_ov.items():
            F = np.asarray([p[0] for p in pairs], float); Cc = np.asarray([p[1] for p in pairs], float)
            if len(pairs) >= 3:
                coef = [np.polyfit(F[:, k], Cc[:, k], 1) for k in range(3)]
            else:
                coef = [(0.0, float(np.median(Cc[:, k]))) for k in range(3)]
            self.lin[ov] = coef

    def flat_of(self, st):
        f = self.flat.get(st)
        if f is None:
            t = self.texture(st.split('[')[0])
            if t is None:
                return None
            f = np.asarray(t) * self.gain
        return np.asarray(f, float)

    def colour(self, st, ov, vs, ds, light):
        c = self.m1.get((st, ov, vs, ds))
        how = 'exact'
        if c is None:
            f = self.m1.get((st, ov, 0, 0))
            if f is None:
                f = self.m2.get((st, ov))
            if f is None:
                f = self.m3.get((st.split('[')[0], bool(ov[0])))
                how = 'name'
            else:
                how = 'state'
            if f is None:
                base = self.flat_of(st)
                coef = self.lin.get(ov) if ov != ((), ()) else None
                if coef is None and ov != ((), ()) and self.lin:
                    # nearest overlay signature: same overlay states, closest opacity / light
                    cands = [k for k in self.lin if k[1] == ov[1] and len(k[0]) == len(ov[0])] or list(self.lin)
                    coef = self.lin[min(cands, key=lambda k: sum(abs(((a >> 11) & 15) - ((b >> 11) & 15)) * 4 + abs(((a >> 4) & 15) - ((b >> 4) & 15))
                                                                for a, b in zip(k[0], ov[0])) if len(k[0]) == len(ov[0]) else 99)]
                if base is None or (ov != ((), ()) and coef is None):
                    return None, 'none'
                f = base if coef is None else np.asarray([coef[k][0] * base[k] + coef[k][1] for k in range(3)])
                how = 'texture'
            c = f * self.ratio.get((vs, ds), np.ones(3))
        a = self.ma.get((light, ov[0][0] if ov[0] else -1))
        if a is None:
            a = self.ma.get((light, -1), 255)
        return np.clip(np.rint(c), 0, 255).astype(np.uint8), a, how


def main():
    t0 = time.time()
    chs = json.loads((ROOT / 'changed_chunks.json').read_text())['chunks']
    changed = {(a, b) for a, b, _ in chs}
    by_region = collections.defaultdict(list)
    for cx, cz in sorted(changed):
        by_region[(cx >> 5, cz >> 5)].append((cx, cz))
    if OUT.exists():
        shutil.rmtree(OUT)
    pal = Palette(); C = S.Classes(pal)
    global TEX
    TEX = texture_colours()
    floor_pal = json.loads(CODEX_FLOOR_PALETTE.read_text())
    floor_pal['minecraft:water'] = [4, 42, 116]; floor_pal['minecraft:bubble_column'] = [4, 42, 116]; floor_pal['minecraft:air'] = [16, 20, 22]
    report = dict(regions={}, files=[], colour_sources=collections.Counter())
    world = {}
    def chunk(cx, cz):
        rn = (cx >> 5, cz >> 5)
        if rn not in world:
            world[rn] = region_chunks(ROOT / f'input/region/r.{rn[0]}.{rn[1]}.mca')
        rd = world[rn]; idx = (cz & 31) * 32 + (cx & 31)
        if idx not in rd:
            return None
        ch = read_chunk(rd, idx, pal); cv = S.chunk_volume(ch); C.update()
        if cv is None:
            return None
        if cv[2] is None:
            bl, sl = S.approx_light(cv[0], C); cv = (cv[0], cv[1], bl, sl)
        return cv
    for layer, (rawdir, cachepfx) in LAYERS.items():
        # 1. raw records
        model = ColourModel(); decoded = {}; decoded_info = {}
        for (rx, rz), cl in sorted(by_region.items()):
            rf = IN / rawdir / f'{rx}_{rz}.zip'
            if not rf.exists():
                report['regions'][f'{layer} {rx}_{rz}'] = 'no raw region (unexplored)'; continue
            data = read_raw(rf); groups, tiles = decode(data)
            assert encode(groups, tiles) == data
            old = {k: (list(v[0]), v[1]) for k, v in tiles.items()}
            g_old = height_grid(tiles, rx, rz)
            lf = leaf_file(layer, rx, rz)
            cache = Cache.open(lf, leaf=True) if lf else None
            if cache is not None:
                model.learn(tiles, cache, g_old, rx, rz, changed)
            else:
                od = ROOT / 'input/xaero_outdated' / LAYERS[layer][1] / 'cache_1' / f'{rx}_{rz}.xwmc.outdated'
                if od.exists():  # the live picture (see rb_snapshot); changed chunks are skipped
                    model.learn(tiles, Cache.open(od, leaf=True), g_old, rx, rz, changed)
            changed_px = {}; n_tiles = 0
            floor_info = decoded_info.setdefault((rx, rz), {})
            for cx, cz in cl:
                tk = (cx & 31, cz & 31)
                if tk not in tiles:
                    continue
                cv = chunk(cx, cz)
                if cv is None:
                    continue
                px_old, tail = tiles[tk]
                info = {}
                new = S.surface_tile(C, cv, px_old[0][4]) if layer == 'surface' else S.cave_tile(C, cv, cx, cz, px_old, info)
                diff = [i for i in range(256) if new[i] != px_old[i] and pix_info(new[i]) != pix_info(px_old[i])]
                if diff:
                    merged = list(px_old)
                    for i in diff:
                        merged[i] = new[i]
                    tiles[tk] = (merged, tail); changed_px[tk] = diff; n_tiles += 1
                    if info:
                        floor_info[(rx, rz, tk)] = info
            decoded[(rx, rz)] = (groups, tiles, old, changed_px, lf, cache)
            npx = sum(len(v) for v in changed_px.values())
            report['regions'][f'{layer} {rx}_{rz}'] = dict(changed_chunks=len(cl), tiles_changed=n_tiles, pixels_changed=npx,
                                                          leaf_cache=lf.name if lf else None)
            if changed_px:
                out = OUT / rawdir / f'{rx}_{rz}.zip'
                enc = encode(groups, tiles); write_zip(out, enc)
                g2, t2 = decode(read_raw(out))
                assert g2 == groups and t2 == tiles
                # every tile not in changed_px is value-identical to the input
                assert all(t2[k] == (old[k][0], old[k][1]) for k in old if k not in changed_px)
                report['files'].append(str(out.relative_to(OUT)))
        model.finish(); model.fit_fallback(TEX)
        # 2. leaf caches + zoom caches
        leaf_updates = {}  # (rx,rz) -> {key: (rgba, h, t)}
        for (rx, rz), (groups, tiles, old, changed_px, lf, cache) in decoded.items():
            if not changed_px:
                continue
            staged = cache is not None
            if cache is None:
                # leaf cache is outdated (Xaero redraws it from the raw records); still colour the changed pixels on top
                # of the outdated picture for the area-map atlas
                od = ROOT / 'input/xaero_outdated' / cachepfx / 'cache_1' / f'{rx}_{rz}.xwmc.outdated'
                if not od.exists():
                    continue
                cache = Cache.open(od, leaf=True)
            g = height_grid(tiles, rx, rz)
            finfo = decoded_info.get((rx, rz), {})
            ty_grid = None
            if finfo:
                # Codex slope scale works on the floor top y; unchanged columns keep the cache's top heights
                ty_grid = np.full((512, 512), -32768, np.int32)
                for key, t in cache.tiles.items():
                    ty_grid[(key & 15) * 64:(key & 15) * 64 + 64, (key >> 4) * 64:(key >> 4) * 64 + 64] = unpack_heights(t.top_heights)
                for (_, _, (tx, tz)), inf in finfo.items():
                    for i, (tsid, ty, light) in inf.items():
                        ty_grid[tz * 16 + i % 16, tx * 16 + i // 16] = ty
            work = {}
            for (tx, tz), idxs in changed_px.items():
                key = ((tx >> 2) << 4) | (tz >> 2)
                t = cache.tiles.get(key)
                if t is None:
                    continue
                if key not in work:
                    work[key] = [np.array(t.image()), unpack_heights(t.heights).copy(), unpack_heights(t.top_heights).copy()]
                img, hh, th = work[key]
                ox, oz = (tx & 3) * 16, (tz & 3) * 16
                for i in idxs:
                    x, z = i // 16, i % 16
                    st, h, top, light, ovp, ovs = pix_info(tiles[(tx, tz)][0][i])
                    inf = finfo.get((rx, rz, (tx, tz)), {}).get(i)
                    if inf is not None:
                        tsid, ty, flight = inf
                        zz, xx = tz * 16 + z, tx * 16 + x
                        name = pal.states[tsid].split('[')[0]
                        c = floor_pal.get(name)
                        if c is None:
                            c = TEX(name) or (128, 128, 128)
                            report['colour_sources']['codex fallback ' + name] += 1
                        wat = name in ('minecraft:water', 'minecraft:bubble_column')
                        if ty == -32768 or wat:
                            sc = 1.0
                        else:
                            u = ty_grid[zz - 1, xx] if zz > 0 else ty
                            l_ = ty_grid[zz, xx - 1] if xx > 0 else ty
                            du = int(np.clip(ty - u, -3, 3)) if u != -32768 else 0
                            dl = int(np.clip(ty - l_, -3, 3)) if l_ != -32768 else 0
                            sc = float(np.clip(1 + du * .055 + dl * .027, .76, 1.24))
                        img[oz + z, ox + x, :3] = np.rint(np.asarray(c, float) * sc).astype(np.uint8); img[oz + z, ox + x, 3] = flight * 17
                        hh[oz + z, ox + x] = h if ty != -32768 else -32768; th[oz + z, ox + x] = ty
                        report['colour_sources'][layer + ' codex-floor'] += 1
                        continue
                    vs, ds = slopes(g, tz * 16 + z, tx * 16 + x)
                    r = model.colour(st, (ovp, ovs), vs, ds, light)
                    if r[0] is None:
                        report['colour_sources']['unmeasured'] += 1
                        report.setdefault('unmeasured_states', collections.Counter())[layer + ' ' + st.split('[')[0] + (' +ov' if ovp else '')] += 1
                        continue
                    rgb, a, how = r
                    report['colour_sources'][layer + ' ' + how] += 1
                    img[oz + z, ox + x, :3] = rgb; img[oz + z, ox + x, 3] = a
                    air = st.startswith('minecraft:air') and h <= S.WORLD_BOTTOM
                    hh[oz + z, ox + x] = -32768 if air else h
                    th[oz + z, ox + x] = -32768 if air else top
            VIRTUAL[(layer, rx, rz)] = {k: (v[0], v[1], v[2]) for k, v in work.items()}
            VMASK[(layer, rx, rz)] = {(tx, tz): [i for i in idxs if finfo.get((rx, rz, (tx, tz)), {}).get(i) is not None]
                                     for (tx, tz), idxs in changed_px.items()}
            if not staged:
                continue
            updates = {k: cache.tiles[k].replaced(Image.fromarray(v[0], 'RGBA'), v[1], v[2]) for k, v in work.items()}
            if updates:
                out = OUT / lf.relative_to(IN); out.parent.mkdir(parents=True, exist_ok=True)
                cache.write(out, updates)
                chk = Cache.open(out, leaf=True)
                for k, v in work.items():
                    assert np.array_equal(np.asarray(chk.tiles[k].image()), v[0])
                for k in cache.tiles:
                    if k not in updates:
                        assert chk.tiles[k].raw == cache.tiles[k].raw
                report['files'].append(str(out.relative_to(OUT)))
                leaf_updates[(rx, rz)] = {k: v for k, v in work.items()}
        # zoom levels: average 2x2 of changed child tiles into the parent quadrant (native 4-channel mean, max height)
        levels = sorted(int(p.name) for p in (IN / cachepfx / 'cache').iterdir() if p.is_dir() and p.name.isdigit()) if (IN / cachepfx / 'cache').exists() else []
        changed_tiles = {}  # level -> {(tx,tz): (rgba,h,t)} at that level, tile coords
        changed_tiles[0] = {}
        for (rx, rz), d in leaf_updates.items():
            for k, v in d.items():
                changed_tiles[0][(rx * 8 + (k >> 4), rz * 8 + (k & 15))] = v
        opened = {}
        for level in range(1, 4):
            prev = changed_tiles.get(level - 1, {})
            if not prev or level not in levels:
                break
            cur = {}
            parents = {(tx >> 1, tz >> 1) for tx, tz in prev}
            for ptx, ptz in parents:
                prx, prz = ptx >> 3, ptz >> 3
                f = IN / cachepfx / 'cache' / str(level) / f'{prx}_{prz}.xwmc'
                if not f.exists():
                    continue
                if f not in opened:
                    opened[f] = [Cache.open(f, leaf=False), {}]
                pc, upd = opened[f]
                key = ((ptx & 7) << 4) | (ptz & 7)
                pt = pc.tiles.get(key)
                if pt is None:
                    continue
                if key in upd:
                    img, hh, th, vers = upd[key]
                else:
                    img = np.array(pt.image()); hh = unpack_heights(pt.heights).copy(); th = unpack_heights(pt.top_heights).copy()
                    vers = list(np.frombuffer(pt.raw[-16:], '>i4'))
                for dz in range(2):
                    for dx in range(2):
                        ck = (ptx * 2 + dx, ptz * 2 + dz)
                        if ck not in prev:
                            continue
                        cimg, ch_, ct = prev[ck]
                        area = np.s_[dz * 32:dz * 32 + 32, dx * 32:dx * 32 + 32]
                        img[area] = np.rint(cimg.reshape(32, 2, 32, 2, 4).astype(np.float64).mean((1, 3))).astype(np.uint8)
                        hh[area] = ch_.reshape(32, 2, 32, 2).max((1, 3)); th[area] = ct.reshape(32, 2, 32, 2).max((1, 3))
                        vers[dz * 2 + dx] = int(vers[dz * 2 + dx]) + 1 if int(vers[dz * 2 + dx]) >= 0 else int(vers[dz * 2 + dx])
                upd[key] = (img, hh, th, vers)
                cur[(ptx, ptz)] = (img, hh, th)
            changed_tiles[level] = cur
        for f, (pc, upd) in opened.items():
            if not upd:
                continue
            raws = {}
            for key, (img, hh, th, vers) in upd.items():
                r = pc.tiles[key].replaced(Image.fromarray(img, 'RGBA'), hh, th)
                raws[key] = r[:-16] + np.asarray(vers, '>i4').tobytes()
            out = OUT / f.relative_to(IN); out.parent.mkdir(parents=True, exist_ok=True)
            pc.write(out, raws)
            report['files'].append(str(out.relative_to(OUT)))
        report[layer + '_levels'] = {str(k): len(v) for k, v in changed_tiles.items()}
    import pickle
    (ROOT / 'virtual_tiles.pkl').write_bytes(pickle.dumps(dict(tiles=VIRTUAL, mask=VMASK, changed=sorted(changed))))
    report['colour_sources'] = dict(report['colour_sources'])
    report['unmeasured_states'] = dict(report.get('unmeasured_states', {}))
    report['seconds'] = round(time.time() - t0, 1)
    # source hashes: the install is only valid while the live files still equal these inputs
    src = {}
    for rel in report['files']:
        p = IN / rel
        src[rel] = hashlib.sha256(p.read_bytes()).hexdigest() if p.exists() else None
    report['input_sha256'] = src
    (ROOT / 'xaero_manifest.json').write_text(json.dumps(report, indent=1))
    print(json.dumps({k: v for k, v in report.items() if k not in ('input_sha256',)}, indent=1))


if __name__ == '__main__':
    main()
