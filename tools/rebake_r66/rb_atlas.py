"""Step 4: patch the area-map pack (SEELE_GeoFront_Area_Maps.zip) where R66 changed chunks show:
surface.png (4 blocks/pixel box average of the Xaero surface leaf colours, as bake_r64_surface_atlas.py) and
geofront.png (Codex 759 floor colours, 1 block/pixel, as atlas760.py), plus their previews. Other members unchanged."""
import sys, io, json, zipfile, pickle, hashlib
from pathlib import Path
import numpy as np
from PIL import Image

ROOT = Path('D:/eva-r66-test/rebake')
SRC = Path('F:/eva/artifacts/r53_repair_20261015/client/resourcepacks/SEELE_GeoFront_Area_Maps.zip')
OUT = ROOT / 'resourcepacks/SEELE_GeoFront_Area_Maps.zip'
A = 'assets/projectseele/area_maps/'


def main():
    v = pickle.loads((ROOT / 'virtual_tiles.pkl').read_bytes())
    with zipfile.ZipFile(SRC) as z:
        idx = json.loads(z.read(A + 'index.json'))
        lay = {l['id']: l for l in idx['layers']}
        surf = np.array(Image.open(io.BytesIO(z.read(A + 'surface.png'))).convert('RGB'))
        geo = np.array(Image.open(io.BytesIO(z.read(A + 'geofront.png'))).convert('RGBA'))
        surf0, geo0 = surf.copy(), geo.copy()
        S = lay['surface']; G = lay['geofront']
        bpp = (S['maxX'] - S['minX']) // surf.shape[1]
        n_s = n_g = 0
        for (layer, rx, rz), tiles in v['tiles'].items():
            for key, (img, hh, th) in tiles.items():
                tx0, tz0 = rx * 512 + (key >> 4) * 64, rz * 512 + (key & 15) * 64
                if layer == 'surface':
                    if not (S['minX'] <= tx0 < S['maxX'] and S['minZ'] <= tz0 < S['maxZ']):
                        continue
                    small = Image.fromarray(img[:, :, :3]).resize((64 // bpp, 64 // bpp), Image.Resampling.BOX)
                    x, zz = (tx0 - S['minX']) // bpp, (tz0 - S['minZ']) // bpp
                    surf[zz:zz + 64 // bpp, x:x + 64 // bpp] = np.asarray(small); n_s += 1
            if layer == 'cave':
                for (tx, tz), idxs in v['mask'][(layer, rx, rz)].items():
                    key = ((tx >> 2) << 4) | (tz >> 2)
                    if key not in tiles:
                        continue
                    img = tiles[key][0]
                    for i in idxs:
                        x, zz = rx * 512 + tx * 16 + i // 16, rz * 512 + tz * 16 + i % 16
                        if G['minX'] <= x < G['maxX'] and G['minZ'] <= zz < G['maxZ']:
                            px = img[(tz & 3) * 16 + i % 16, (tx & 3) * 16 + i // 16]
                            geo[zz - G['minZ'], x - G['minX'], :3] = px[:3]; geo[zz - G['minZ'], x - G['minX'], 3] = 255; n_g += 1
        members = {}
        def png(a, mode=None, level=6):
            b = io.BytesIO(); Image.fromarray(a).save(b, format='PNG', compress_level=level); return b.getvalue()
        members[A + 'surface.png'] = png(surf, level=5)
        pv = Image.fromarray(surf); pv.thumbnail((384, 384), Image.Resampling.LANCZOS)
        b = io.BytesIO(); pv.save(b, format='PNG', compress_level=5); members[A + 'surface_preview.png'] = b.getvalue()
        members[A + 'geofront.png'] = png(geo, level=6)
        thumb = Image.open(io.BytesIO(z.read(A + 'geofront_preview.png')))
        b = io.BytesIO(); Image.fromarray(geo).convert(thumb.mode).resize(thumb.size, Image.Resampling.BOX).save(b, format='PNG'); members[A + 'geofront_preview.png'] = b.getvalue()
        OUT.parent.mkdir(parents=True, exist_ok=True)
        tmp = OUT.with_suffix('.tmp')
        with zipfile.ZipFile(tmp, 'w') as out:
            for it in z.infolist():
                out.writestr(it, members.get(it.filename, z.read(it.filename)))
            out.comment = z.comment
        tmp.replace(OUT)
    with zipfile.ZipFile(OUT) as o, zipfile.ZipFile(SRC) as z:
        assert o.testzip() is None and o.namelist() == z.namelist()
        same = [n for n in z.namelist() if n not in members and o.read(n) == z.read(n)]
        assert len(same) == len(z.namelist()) - len(members)
        assert np.array_equal(np.array(Image.open(o.open(A + 'surface.png')).convert('RGB')), surf)
        assert np.array_equal(np.array(Image.open(o.open(A + 'geofront.png')).convert('RGBA')), geo)
    ds = int((surf != surf0).any(axis=2).sum()); dg = int((geo != geo0).any(axis=2).sum())
    rep = dict(surface_tiles_pasted=n_s, surface_pixels_changed=ds, geofront_mask_pixels_written=n_g, geofront_pixels_changed=dg,
               members_replaced=sorted(members), members_identical=len(same), source_sha256=hashlib.sha256(SRC.read_bytes()).hexdigest())
    (ROOT / 'atlas_manifest.json').write_text(json.dumps(rep, indent=1)); print(json.dumps(rep, indent=1))
    # small before/after crops for the report
    def crop(a, b, x0, z0, x1, z1, name, scale):
        w, h = x1 - x0, z1 - z0
        sheet = Image.new('RGB', (w * scale * 2 + 12, h * scale), (24, 24, 24))
        sheet.paste(Image.fromarray(a[z0:z1, x0:x1, :3]).resize((w * scale, h * scale), Image.NEAREST), (0, 0))
        sheet.paste(Image.fromarray(b[z0:z1, x0:x1, :3]).resize((w * scale, h * scale), Image.NEAREST), (w * scale + 12, 0))
        sheet.save(ROOT / 'verify' / name)
    cx, cz = (-450 - S['minX']) // bpp, (-150 - S['minZ']) // bpp
    crop(surf0, surf, cx, cz, cx + 200, cz + 180, 'atlas_surface_city.png', 3)
    ox, oz = (3420 - S['minX']) // bpp, (560 - S['minZ']) // bpp
    crop(surf0, surf, ox, oz, ox + 90, oz + 80, 'atlas_surface_odawara.png', 5)
    gx, gz = -700 - G['minX'], 250 - G['minZ']
    crop(geo0, geo, gx, gz, gx + 1000, gz + 600, 'atlas_geofront_roads.png', 1)


if __name__ == '__main__':
    main()
