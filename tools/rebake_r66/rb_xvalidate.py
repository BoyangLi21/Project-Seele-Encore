"""Validate the Xaero replica on UNCHANGED chunks next to the changed ones: re-sample them from the save and compare
with the native raw records (state, height, top height, light, overlays). Also learns block classes."""
import sys, json, collections, time
from pathlib import Path
sys.path.insert(0, str(Path(__file__).parent))
from rb_world import region_chunks, read_chunk, Palette
from rb_xraw import read_raw, decode, height_of, top_height_of, light_of, nbt_state_string
import rb_xsample as S

ROOT = Path('D:/eva-r66-test/rebake')
XA = ROOT / 'input/xaero'


def norm(px, cache):
    v, a, e, o, b = px
    def st(x):
        if x is None:
            return None
        r = cache.get(x)
        if r is None:
            r = cache[x] = nbt_state_string(x)
        return r
    return (st(a) if v & 1 else 'minecraft:grass_block', height_of(v, e), top_height_of(v, e), light_of(v),
            tuple((m & ~0x400, st(s)) for m, s in o))


def main(layer='surface', limit=600, ring=2):
    t0 = time.time()
    changed = {(a, b) for a, b, _ in json.loads((ROOT / 'changed_chunks.json').read_text())['chunks']}
    near = set()
    for cx, cz in changed:
        for dx in range(-ring, ring + 1):
            for dz in range(-ring, ring + 1):
                if (cx + dx, cz + dz) not in changed:
                    near.add((cx + dx, cz + dz))
    pal = Palette(); C = S.Classes(pal); nb = {}
    stats = collections.Counter(); bad = collections.Counter(); examples = {}
    regions = sorted({(cx >> 5, cz >> 5) for cx, cz in near})
    done = 0
    for rx, rz in regions:
        rf = ROOT / f'input/region/r.{rx}.{rz}.mca'
        sub = 'cm$converted' if layer == 'surface' else 'cm$converted/caves/-2147483648'
        xf = XA / sub / f'{rx}_{rz}.zip'
        if not rf.exists() or not xf.exists():
            continue
        rd = region_chunks(rf); groups, tiles = decode(read_raw(xf))
        for (tx, tz), (pixels, tail) in sorted(tiles.items()):
            cx, cz = rx * 32 + tx, rz * 32 + tz
            if (cx, cz) not in near:
                continue
            idx = (cz & 31) * 32 + (cx & 31)
            if idx not in rd:
                continue
            ch = read_chunk(rd, idx, pal); cv = S.chunk_volume(ch)
            if cv is None:
                continue
            C.update()
            vol, base, bl, sl = cv
            if bl is None:
                stats['no_light_chunks'] += 1
                bl, sl = S.approx_light(vol, C); cv = (vol, base, bl, sl)
            biome = pixels[0][4]
            mine = S.surface_tile(C, cv, biome) if layer == 'surface' else S.cave_tile(C, cv, cx, cz, pixels)
            for i in range(256):
                n = norm(pixels[i], nb); m = norm(mine[i], nb)
                stats['px'] += 1
                if n == m:
                    stats['exact'] += 1; continue
                keys = ['state', 'height', 'top', 'light', 'overlays']
                diff = [k for k, a, b in zip(keys, n, m) if a != b]
                for k in diff:
                    stats['diff_' + k] += 1
                if 'state' in diff or 'height' in diff:
                    key = (n[0].split('[')[0], m[0].split('[')[0])
                    bad[key] += 1
                    examples.setdefault(key, (cx * 16 + i // 16, cz * 16 + i % 16, n, m))
                elif diff == ['light']:
                    bad[('light', n[3], m[3])] += 1
                elif 'overlays' in diff:
                    bad[('ov', str(n[4])[:80], str(m[4])[:80])] += 1
            done += 1
            if done >= limit:
                break
        if done >= limit:
            break
    rep = dict(layer=layer, chunks=done, seconds=round(time.time() - t0, 1), stats=dict(stats),
               worst=[[list(k), v, examples.get(k)] for k, v in bad.most_common(40)])
    (ROOT / f'logs/validate_{layer}.json').write_text(json.dumps(rep, indent=1, default=str))
    print(json.dumps({k: rep[k] for k in ('layer', 'chunks', 'seconds', 'stats')}))
    for k, v, ex in rep['worst'][:25]:
        print(v, k, ex)


if __name__ == '__main__':
    main(sys.argv[1] if len(sys.argv) > 1 else 'surface', int(sys.argv[2]) if len(sys.argv) > 2 else 600)
