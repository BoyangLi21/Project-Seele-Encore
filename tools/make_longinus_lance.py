"""make_longinus_lance.py <private pack assets/projectseele folder> <output assets/projectseele folder>

The Lance of Longinus at the length a Unit wields it (HELD, 68 blocks; owner 11-29), made from Kiki's spear
(mesh/lilith_spear.mesh.json, private: Kiki's CC BY 4.0 model, never in git; 100.2 blocks in the formal chamber):

  mesh/longinus_lance.mesh.json + textures/entity/longinus_lance.png: the lance a Unit holds, laid out in its lance
      bone (the two files EvaUnit01Renderer has always looked for);
  mesh/lilith_spear_r66.mesh.json: the same spear where it stands in Lilith (LilithRenderer), hers scaled about its
      tip, so the fork goes as deep into her as before and the shaft standing out of her chest is shorter.
      LilithSpearR66's BUTT is that scaled butt.

They go into the private asset pack, not into git.

The mesh is one part, "lance", laid out in the EVA's lance bone: the grip point at the motion rig's lance socket, the
shaft down the bone's -Y to the fork, the butt above the hand. EvaLanceDrawR66 holds the same numbers
(HELD, GRIP, the bone's axes): change them together.
"""
import json, shutil, sys
import numpy as np

SOURCE = sys.argv[1].rstrip('/'); OUT = sys.argv[2].rstrip('/')
MODEL, CONTAINMENT = 0.82, 1.95        # LilithRenderer's model scale; the formal world's containment scale
BUTT = np.array([-6.69, 26.12, -39.78]); TIP = np.array([1.77, 13.85, 9.38])   # LilithSpearR66, per unit of containment scale
HELD = 68.0                            # blocks: the lance as a Unit holds it (the length the lance motions were made for)
GRIP = 5.5                             # blocks from its butt to the right hand's grip, at that length
PIVOT = [-24.4912, 88.3424, 0.8752]    # the motion rig's lance socket on Unit-01, in the Unit's geometry (EvaLanceDrawR66.MESH_GRIP x 16, x mirrored)
PER_BLOCK = 16.0 / 5.0                 # geometry units a block (EvaScale.RENDER_SCALE = 5 blocks a model unit)

j = json.load(open(SOURCE + '/mesh/lilith_spear.mesh.json', encoding='utf8'))
stride = j['stride']
parts = j['parts']
items = list(parts.items()) if isinstance(parts, dict) else [(p.get('name'), p) for p in parts]
rows = []
for name, p in items:
    key = 'vertices' if 'vertices' in p else 'data'
    v = np.array(p[key], dtype=np.float64).reshape(-1, stride)
    v[:, :3] += np.array(p.get('pivot', [0, 0, 0]))
    rows.append(v)
v = np.concatenate(rows)
# Lilith's own space at zero yaw, in blocks at the formal world's size (the loader mirrors x, her zero yaw turns x and z)
at = np.stack([v[:, 0], v[:, 1], -v[:, 2]], 1) / 16.0 * MODEL * CONTAINMENT
normal = np.stack([v[:, 5], v[:, 6], -v[:, 7]], 1)
butt, tip = BUTT * CONTAINMENT, TIP * CONTAINMENT
along = (tip - butt) / np.linalg.norm(tip - butt)
up = np.array([0.0, 1.0, 0.0])
ez = up - (up @ along) * along; ez /= np.linalg.norm(ez)      # the bone's +Z: world up, squared to the shaft
ey = -along                                                  # the bone's +Y: toward the butt
ex = np.cross(ey, ez)
full = float(np.linalg.norm(tip - butt))
shrink = HELD / full
grip = butt + along * (GRIP / shrink)
local = (at - grip) @ np.stack([ex, ey, ez], 1) * shrink      # blocks in the bone's frame, at the held length
turned = normal @ np.stack([ex, ey, ez], 1)
out = v.copy()
out[:, 0], out[:, 1], out[:, 2] = -local[:, 0] * PER_BLOCK, local[:, 1] * PER_BLOCK, local[:, 2] * PER_BLOCK
out[:, 5], out[:, 6], out[:, 7] = -turned[:, 0], turned[:, 1], turned[:, 2]
header = {k: j[k] for k in j if k != 'parts'}
header['source'] = j.get('source', '') + '; the spear layer laid into the EVA lance bone at its size on Lilith (R66)'
header['release_approved'] = False
header['length_blocks'] = HELD
header['length_on_lilith_blocks'] = round(full, 2)
header['grip_blocks_from_butt'] = GRIP
header['parts'] = {'lance': {'pivot': PIVOT, 'vertices': [round(float(x), 4) for x in out.reshape(-1)]}}
import os
os.makedirs(OUT + '/mesh', exist_ok=True); os.makedirs(OUT + '/textures/entity', exist_ok=True)
json.dump(header, open(OUT + '/mesh/longinus_lance.mesh.json', 'w', encoding='utf8'), separators=(',', ':'))

# Lilith's own spear at the held length: every vertex of her mesh scaled about the tip, in her mesh's own space
# (16 units a block before the model scale, x as stored, her z negated against LilithSpearR66's frame).
k = HELD / full
tip_mesh = np.array([TIP[0], TIP[1], -TIP[2]]) * 16.0 / MODEL
spear = {kk: j[kk] for kk in j if kk != 'parts'}
spear['source'] = j.get('source', '') + '; scaled about its tip to the length a Unit wields it (R66)'
spear['release_approved'] = False
spear['length_blocks'] = HELD
spear['scale_about_tip'] = round(k, 6)
spear['parts'] = {}
for name, p in items:
    key = 'vertices' if 'vertices' in p else 'data'
    pv = np.array(p.get('pivot', [0, 0, 0]), dtype=np.float64)
    v = np.array(p[key], dtype=np.float64).reshape(-1, stride).copy()
    absolute = v[:, :3] + pv
    v[:, :3] = tip_mesh + (absolute - tip_mesh) * k - pv
    part = dict(p); part[key] = [round(float(x), 4) for x in v.reshape(-1)]
    spear['parts'][name] = part
json.dump(spear, open(OUT + '/mesh/lilith_spear_r66.mesh.json', 'w', encoding='utf8'), separators=(',', ':'))
new_butt = TIP + (BUTT - TIP) * k
print('lilith spear: scaled %.6f about the tip; BUTT per unit of containment scale %s (LilithSpearR66)' % (k, np.round(new_butt, 4)))
shutil.copyfile(SOURCE + '/textures/entity/lilith_spear.png', OUT + '/textures/entity/longinus_lance.png')
print('lance: %d triangles, %.1f blocks long as held, grip %.1f from the butt; butt at y %+.1f, fork tip at y %+.1f geometry units from the pivot'
      % (len(out) // 3, header['length_blocks'], GRIP, out[:, 1].max(), out[:, 1].min()))
