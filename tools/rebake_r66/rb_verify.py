"""Step 5: decode the staged Xaero files back, prove unchanged chunks are untouched, and draw before/after crops."""
import sys, json, collections
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, str(Path(__file__).parent))
sys.path.insert(1, 'F:/eva/.claude/worktrees/r66/tools')
from rb_xraw import read_raw, decode, height_of, top_height_of, nbt_state_string
from xaero_cache_codec import Cache, unpack_heights
import rb_xbake as XB

ROOT = Path('D:/eva-r66-test/rebake')
IN, OUT, VER = ROOT / 'input/xaero', ROOT / 'xaero', ROOT / 'verify'
TEX = XB.texture_colours()
_n = {}


def sname(b):
    if b is None:
        return 'minecraft:grass_block'
    if b not in _n:
        _n[b] = nbt_state_string(b).split('[')[0]
    return _n[b]


def raw_image(tiles, rx, rz, x0, z0, x1, z1):
    """Plain render of raw records (texture colour, Codex slope shade, water tint) for the crop, north up."""
    w, h = x1 - x0, z1 - z0
    img = np.zeros((h, w, 3), np.uint8); hg = np.full((h, w), -32768, np.int32)
    for (tx, tz), (px, tail) in tiles.items():
        bx, bz = rx * 512 + tx * 16, rz * 512 + tz * 16
        if bx + 16 <= x0 or bx >= x1 or bz + 16 <= z0 or bz >= z1:
            continue
        for i, (v, a, e, o, b) in enumerate(px):
            x, z = bx + i // 16, bz + i % 16
            if not (x0 <= x < x1 and z0 <= z < z1):
                continue
            name = sname(a) if v & 1 else 'minecraft:grass_block'
            c = np.asarray(TEX(name) or (128, 128, 128), float)
            if name == 'minecraft:grass_block':
                c = np.array([84, 120, 60.])
            if name.endswith(':air'):
                c = np.array([16, 20, 22.])
            if o:
                water = any(s is None for m, s in o)
                tint = np.array([40, 70, 160.]) if water else np.array([200, 220, 230.])
                c = c * 0.45 + tint * 0.55
            img[z - z0, x - x0] = np.clip(c, 0, 255); hg[z - z0, x - x0] = height_of(v, e)
    up = np.roll(hg, 1, 0); left = np.roll(hg, 1, 1)
    du = np.where((up != -32768) & (hg != -32768), hg - up, 0).clip(-3, 3); dl = np.where((left != -32768) & (hg != -32768), hg - left, 0).clip(-3, 3)
    du[0] = 0; dl[:, 0] = 0
    sc = np.clip(1 + du * .055 + dl * .027, .76, 1.24)[:, :, None]
    return np.clip(img * sc, 0, 255).astype(np.uint8)


def cache_image(path, rx, rz, x0, z0, x1, z1):
    c = Cache.open(path, leaf=True)
    img = np.zeros((z1 - z0, x1 - x0, 3), np.uint8)
    for k, t in c.tiles.items():
        tx, tz = rx * 512 + (k >> 4) * 64, rz * 512 + (k & 15) * 64
        if tx + 64 <= x0 or tx >= x1 or tz + 64 <= z0 or tz >= z1:
            continue
        a = np.asarray(t.image())[:, :, :3]
        sx0, sz0 = max(x0, tx), max(z0, tz); sx1, sz1 = min(x1, tx + 64), min(z1, tz + 64)
        img[sz0 - z0:sz1 - z0, sx0 - x0:sx1 - x0] = a[sz0 - tz:sz1 - tz, sx0 - tx:sx1 - tx]
    return img


def region_tiles(base, rel):
    p = base / rel
    return decode(read_raw(p))[1] if p.exists() else None


def crop(name, layer, x0, z0, x1, z1, scale=2):
    rawdir = XB.LAYERS[layer][0]; cpfx = XB.LAYERS[layer][1]
    panels = []
    for kind in ('raw', 'cache'):
        before = np.zeros((z1 - z0, x1 - x0, 3), np.uint8); after = before.copy(); have = False
        for rx in range(x0 >> 9, ((x1 - 1) >> 9) + 1):
            for rz in range(z0 >> 9, ((z1 - 1) >> 9) + 1):
                if kind == 'raw':
                    rel = Path(rawdir) / f'{rx}_{rz}.zip'
                    tb = region_tiles(IN, rel)
                    if tb is None:
                        continue
                    ta = region_tiles(OUT, rel) or tb
                    before = np.maximum(before, raw_image(tb, rx, rz, x0, z0, x1, z1)); after = np.maximum(after, raw_image(ta, rx, rz, x0, z0, x1, z1)); have = True
                else:
                    for n in (f'{rx}_{rz}.xwmc', f'{rx}_{rz}.xwmc.outdated'):
                        pb = IN / cpfx / 'cache_1' / n
                        if pb.exists():
                            pa = OUT / cpfx / 'cache_1' / n
                            if not pa.exists():
                                continue  # leaf cache not touched (outdated: Xaero redraws it from the raw records)
                            before = np.maximum(before, cache_image(pb, rx, rz, x0, z0, x1, z1)); after = np.maximum(after, cache_image(pa, rx, rz, x0, z0, x1, z1)); have = True
        if have:
            panels.append((kind, before, after))
    if not panels:
        return None
    w, h = (x1 - x0) * scale, (z1 - z0) * scale
    sheet = Image.new('RGB', (w * 2 + 30, (h + 22) * len(panels) + 26), (24, 24, 24)); d = ImageDraw.Draw(sheet)
    d.text((8, 6), f'{name}  [{layer}]  x {x0}..{x1}  z {z0}..{z1}  (north up)', fill=(230, 230, 230))
    for r, (kind, b, a) in enumerate(panels):
        y = 26 + r * (h + 22)
        label = 'raw records, plain render' if kind == 'raw' else 'leaf cache (what the map shows)'
        d.text((8, y), f'BEFORE - {label}', fill=(200, 200, 200)); d.text((w + 22, y), f'AFTER - {label}', fill=(200, 200, 200))
        sheet.paste(Image.fromarray(b).resize((w, h), Image.NEAREST), (8, y + 14)); sheet.paste(Image.fromarray(a).resize((w, h), Image.NEAREST), (w + 22, y + 14))
    out = VER / f'{name}.png'; out.parent.mkdir(parents=True, exist_ok=True); sheet.save(out)
    diff = sum(int((p[1] != p[2]).any(axis=2).sum()) for p in panels)
    return str(out), diff


def identity_check():
    """Every staged file: tiles outside changed chunks are identical to the input (raw by value, cache by bytes)."""
    changed = {(a, b) for a, b, _ in json.loads((ROOT / 'changed_chunks.json').read_text())['chunks']}
    man = json.loads((ROOT / 'xaero_manifest.json').read_text())
    rep = collections.Counter(); problems = []
    for rel in man['files']:
        rel = Path(rel); a, b = IN / rel, OUT / rel
        if rel.suffix == '.zip':
            rx, rz = map(int, rel.stem.split('_'))
            tb = decode(read_raw(a))[1]; ta = decode(read_raw(b))[1]
            if set(tb) != set(ta):
                problems.append(f'{rel}: tile set changed')
            for k in tb:
                cx, cz = rx * 32 + k[0], rz * 32 + k[1]
                same = tb[k] == ta[k]
                if (cx, cz) in changed:
                    rep['raw_tiles_in_changed_chunks'] += 1; rep['raw_tiles_rewritten'] += int(not same)
                else:
                    rep['raw_tiles_unchanged_checked'] += 1
                    if not same:
                        problems.append(f'{rel}: unchanged chunk {cx},{cz} altered')
        else:
            leaf = rel.parent.name == 'cache_1'
            cb, ca = Cache.open(a, leaf=leaf), Cache.open(b, leaf=leaf)
            parts = rel.parts; level = 0 if leaf else int(parts[-2])
            rx, rz = map(int, rel.name.split('.')[0].split('_'))
            for k, t in cb.tiles.items():
                same = ca.tiles[k].raw == t.raw
                # tile covers leaf-tile range; does it contain a changed chunk?
                span = 4 << level
                tx0, tz0 = (rx * 8 + (k >> 4)) * span, (rz * 8 + (k & 15)) * span
                touched = any((tx0 <= cx < tx0 + span) and (tz0 <= cz < tz0 + span) for cx, cz in changed)
                if touched:
                    rep[f'cache_L{level}_tiles_over_changed'] += 1; rep[f'cache_L{level}_tiles_rewritten'] += int(not same)
                else:
                    rep[f'cache_L{level}_tiles_unchanged_checked'] += 1
                    if not same:
                        problems.append(f'{rel}: tile {k} altered without a changed chunk')
            if ca.versions.keys() != cb.versions.keys():
                problems.append(f'{rel}: tile keys changed')
    return dict(rep), problems


if __name__ == '__main__':
    rep, problems = identity_check()
    print(json.dumps(rep, indent=1)); print('problems', problems[:10])
    places = [('odawara_bay_ruins_774', 'surface', 3440, 590, 3740, 860, 2),
              ('odawara_bay_ruins_774_cave', 'cave', 3440, 590, 3740, 860, 2),
              ('street_exits_danger_elevator_782', 'surface', -48, -80, 108, 12, 5),
              ('geofront_road_766_cave', 'cave', 40, 380, 240, 700, 2),
              ('car_train_station_771', 'surface', -440, 290, -260, 470, 3),
              ('car_train_bridge_771_cave', 'cave', -360, 380, -200, 520, 3),
              ('geofront_west_766_cave', 'cave', -620, 512, -480, 700, 3)]
    out = {}
    for p in places:
        r = crop(*p)
        out[p[0]] = r; print(p[0], r)
    (ROOT / 'verify/verify.json').write_text(json.dumps(dict(identity=rep, problems=problems, crops=out), indent=1))
