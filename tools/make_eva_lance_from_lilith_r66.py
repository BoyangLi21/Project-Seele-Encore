"""R66: the EVA's Lance of Longinus becomes the spear Lilith carries (owner 11-29: "枪的模型就用莉莉丝身上那把枪").

Reads the private meshes from an installed jar: lilith_spear (Kiki's Lilith, CC BY 4.0, approved 11-18) and the old
longinus_lance (EUD 1.1.0, permission pending, so it should go). The spear's long axis, forked tip and length are
fitted onto the old lance's axis, tip and length inside the EVA's "lance" bone, so the hands keep their grip and the
existing lance motions keep working. Writes longinus_lance.mesh.json and longinus_lance.png into OUT (private
resources: never into Git, travel only in the installed jar), plus a side-by-side check image.

usage: make_eva_lance_from_lilith_r66.py INSTALLED_JAR OUT_DIR
"""
import io, json, sys, zipfile
from pathlib import Path
import numpy as np

jar, out = Path(sys.argv[1]), Path(sys.argv[2]); out.mkdir(parents=True, exist_ok=True)
z = zipfile.ZipFile(jar)
old = json.loads(z.read('assets/projectseele/mesh/longinus_lance.mesh.json'))
spear = json.loads(z.read('assets/projectseele/mesh/lilith_spear.mesh.json'))
S = 8
ov = np.array(old['parts']['lance']['vertices'], float).reshape(-1, S)
sv = np.array(spear['parts']['root']['vertices'], float).reshape(-1, S)


def frame(v):
    """Centre, unit long axis pointing at the forked (wider) end, and the extent along it."""
    p = v[:, :3]; c = p.mean(0); u, s, vt = np.linalg.svd(p - c, full_matrices=False); a = vt[0]
    t = (p - c) @ a; lo, hi = t.min(), t.max(); L = hi - lo
    def width(sel):
        q = p[sel] - c; r = q - np.outer(q @ a, a); return np.linalg.norm(r, axis=1).max() if sel.any() else 0
    if width(t < lo + .12 * L) > width(t > hi - .12 * L):   # the forked tip is the wider end
        a, t, lo, hi = -a, -t, -hi, -lo
    return c, a, lo, hi, vt


oc, oa, olo, ohi, _ = frame(ov)
sc, sa, slo, shi, svt = frame(sv)
scale = (ohi - olo) / (shi - slo)
# Rotation taking the spear axis onto the old axis (Rodrigues), keeping the spear's own roll.
v = np.cross(sa, oa); cth = float(sa @ oa)
if np.linalg.norm(v) < 1e-9:
    R = np.eye(3) if cth > 0 else -np.eye(3)
else:
    k = np.array([[0, -v[2], v[1]], [v[2], 0, -v[0]], [-v[1], v[0], 0]])
    R = np.eye(3) + k + k @ k * ((1 - cth) / (np.linalg.norm(v) ** 2))
p = sv[:, :3] - (sc + sa * slo)                 # spear butt at the origin
p = (p @ R.T) * scale + (oc + oa * olo)         # onto the old lance's butt, scaled to its length
n = sv[:, 5:8] @ R.T
new = sv.copy(); new[:, :3] = p; new[:, 5:8] = n / np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-9)
mesh = dict(format_version=1, source='Kiki260100 Lilith - Sketchfab (CC BY 4.0), the spear fitted to the EVA lance bone (R66)',
            local_only=True, release_approved=True, model_height=old.get('model_height', 190.0), stride=S,
            parts={'lance': {'pivot': old['parts']['lance']['pivot'], 'vertices': [round(x, 5) for x in new.reshape(-1).tolist()]}},
            triangle_count=len(new) // 3)
(out / 'longinus_lance.mesh.json').write_text(json.dumps(mesh, separators=(',', ':')), 'utf8')
(out / 'longinus_lance.png').write_bytes(z.read('assets/projectseele/textures/entity/lilith_spear.png'))
# Check image: both lances projected on the old lance's plane of greatest spread.
from PIL import Image, ImageDraw
_, _, _, _, ovt = frame(ov); ax, ay = oa, ovt[1]
img = Image.new('RGB', (900, 300), (30, 30, 36)); d = ImageDraw.Draw(img)
allp = np.vstack([ov[:, :3], new[:, :3]]); X = allp @ ax; Y = allp @ ay
sx = 860 / (X.max() - X.min()); sy = min(sx, 120 / max(1e-6, (Y.max() - Y.min())))
def draw(pts, y0, col):
    for q in pts: d.point((20 + (q @ ax - X.min()) * sx, y0 + (q @ ay - Y.mean()) * sy), fill=col)
draw(ov[:, :3], 80, (230, 120, 120)); draw(new[:, :3], 220, (120, 200, 240))
d.text((10, 10), 'old EUD lance (red)  /  Lilith spear fitted (blue)', fill=(255, 255, 255))
img.save(out / 'lance_check.png')
print(json.dumps(dict(old_length=round(ohi - olo, 2), spear_length=round(shi - slo, 2), scale=round(scale, 4),
                      triangles=len(new) // 3)))
