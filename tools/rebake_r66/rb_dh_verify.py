"""Verify the staged DH rows: decode with the DH jar's LZ4 (Java) and python lz4, confirm every column outside the
changed chunks is identical to the stored row, checksums recompute, and draw top-down before/after crops."""
import sys, json, struct, sqlite3, subprocess, collections
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw
sys.path.insert(0, str(Path(__file__).parent))
import rb_dh as D
import rb_xbake as XB

ROOT = D.ROOT


def top_render(columns, names, tex):
    img = np.zeros((64, 64, 3), np.uint8); hg = np.full((64, 64), -32768, np.int32)
    for ci, col in enumerate(columns):
        x, z = ci // 64, ci % 64
        for v in col:
            nm = names[v & 0x7fffffff].split('_DH-BSW_')[1]
            if nm == 'AIR':
                continue
            st = nm.split('_STATE_')[0]
            c = tex(st) or (128, 128, 128)
            if st == 'minecraft:grass_block':
                c = (84, 120, 60)
            if st == 'minecraft:water':
                c = (40, 70, 160)
            img[z, x] = c; hg[z, x] = ((v >> 44) & 4095) - 1344 + ((v >> 32) & 4095)
            break
    up = np.roll(hg, 1, 0); du = np.where((up != -32768) & (hg != -32768), hg - up, 0).clip(-3, 3); du[0] = 0
    return np.clip(img * np.clip(1 + du * .06, .8, 1.2)[:, :, None], 0, 255).astype(np.uint8)


def main():
    changed = {(a, b) for a, b, _ in json.loads((ROOT / 'changed_chunks.json').read_text())['chunks']}
    before = sqlite3.connect(ROOT / 'input/dh/lod0_before.sqlite'); after = sqlite3.connect(ROOT / 'dh/lod0_patch.sqlite')
    cols = [r[1] for r in after.execute('pragma table_info(FullData)')]
    proc = subprocess.Popen([D.JAVA, '-Xmx512m', '-cp', str(ROOT / 'tools/java') + ';' + D.DHJAR, 'DhLz4'], stdin=subprocess.PIPE, stdout=subprocess.PIPE)
    def jdec(b):
        proc.stdin.write(b'D' + struct.pack('>i', len(b)) + b); proc.stdin.flush()
        n = struct.unpack('>i', proc.stdout.read(4))[0]; return proc.stdout.read(n)
    rep = collections.Counter(); problems = []
    renders = {}
    for row in after.execute('select * from FullData'):
        sx, sz = row[1], row[2]
        old = before.execute('select * from FullData where DetailLevel=0 and PosX=? and PosZ=?', (sx, sz)).fetchone()
        for name in ('Data', 'ColumnGenerationStep', 'ColumnWorldCompressionMode', 'Mapping'):
            b = row[cols.index(name)]
            if jdec(b) != D.unpack(b, 1):
                problems.append(f'{sx},{sz} {name}: Java and python LZ4 disagree')
        ca, ga, wa, na = D.decode_row(row, cols); cb, gb, wb, nb = D.decode_row(old, cols)
        if D.checksum(0, sx, sz, ca, ga, wa) != row[cols.index('DataChecksum')]:
            problems.append(f'{sx},{sz}: checksum')
        if na[:len(nb)] != nb:
            problems.append(f'{sx},{sz}: existing palette order changed')
        if row[cols.index('ApplyToParent')] != 1:
            problems.append(f'{sx},{sz}: ApplyToParent not set')
        for ci in range(4096):
            x, z = ci // 64, ci % 64
            cx, cz = sx * 4 + x // 16, sz * 4 + z // 16
            same = [na[v & 0x7fffffff] for v in ca[ci]] == [nb[v & 0x7fffffff] for v in cb[ci]] and \
                [v & ~0x7fffffff for v in ca[ci]] == [v & ~0x7fffffff for v in cb[ci]] and ga[ci] == gb[ci] and wa[ci] == wb[ci]
            if (cx, cz) in changed:
                rep['columns_in_changed_chunks'] += 1; rep['columns_rewritten'] += int(not same)
            else:
                rep['columns_outside_checked'] += 1
                if not same:
                    problems.append(f'{sx},{sz} column {ci} outside changed chunks altered')
        rep['rows'] += 1
        renders[(sx, sz)] = (cb, nb, ca, na)
    proc.stdin.close(); proc.wait(10)
    tex = XB.texture_colours()
    places = [('dh_odawara_bay_ruins_774', 3456, 576, 3776, 864, 2), ('dh_street_exits_782', -64, -128, 128, 0, 4),
              ('dh_car_train_station_771', -448, 256, -256, 448, 3), ('dh_ring_road_and_plates', -320, 128, 64, 512, 2)]
    out = {}
    for name, x0, z0, x1, z1, sc in places:
        w, h = x1 - x0, z1 - z0
        A = np.zeros((h, w, 3), np.uint8); Bm = A.copy(); have = False
        for (sx, sz), (cb, nb, ca, na) in renders.items():
            bx, bz = sx * 64, sz * 64
            if bx + 64 <= x0 or bx >= x1 or bz + 64 <= z0 or bz >= z1:
                continue
            have = True
            ib, ia = top_render(cb, nb, tex), top_render(ca, na, tex)
            a0, b0 = max(x0, bx), max(z0, bz); a1, b1 = min(x1, bx + 64), min(z1, bz + 64)
            A[b0 - z0:b1 - z0, a0 - x0:a1 - x0] = ib[b0 - bz:b1 - bz, a0 - bx:a1 - bx]
            Bm[b0 - z0:b1 - z0, a0 - x0:a1 - x0] = ia[b0 - bz:b1 - bz, a0 - bx:a1 - bx]
        if not have:
            continue
        sheet = Image.new('RGB', (w * sc * 2 + 12, h * sc + 18), (24, 24, 24)); d = ImageDraw.Draw(sheet)
        d.text((4, 3), f'{name} DH LOD0 top surface  x {x0}..{x1} z {z0}..{z1}  BEFORE | AFTER (only re-baked sections drawn)', fill=(220, 220, 220))
        sheet.paste(Image.fromarray(A).resize((w * sc, h * sc), Image.NEAREST), (0, 18))
        sheet.paste(Image.fromarray(Bm).resize((w * sc, h * sc), Image.NEAREST), (w * sc + 12, 18))
        p = ROOT / 'verify' / f'{name}.png'; sheet.save(p); out[name] = str(p)
    res = dict(stats=dict(rep), problems=problems[:20], crops=out)
    (ROOT / 'verify/dh_verify.json').write_text(json.dumps(res, indent=1)); print(json.dumps(res, indent=1))


if __name__ == '__main__':
    main()
