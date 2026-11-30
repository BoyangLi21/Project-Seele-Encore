"""make_lance_fork_variants_r66.py <private assets/projectseele folder> <output assets/projectseele folder> [share ...]

Owner 2026-11-30: the 68-block lance's head takes too large a share. tools/make_longinus_lance.py scales Kiki's spear
uniformly, so the two-pronged fork keeps the source model's share, 34.5% of the length from the point. This writes
variants with a shorter fork, for the client option lance.forkShare (shares in percent, default 25 20 15):

  mesh/longinus_lance_f<NN>.mesh.json     the held lance (EvaUnit01Renderer)
  mesh/lilith_spear_r66_f<NN>.mesh.json   the spear in Lilith (LilithRenderer)

Only the fork changes: the point and the butt stay where they are (so HELD, GRIP, LilithSpearR66's BUTT/TIP, the
draw stance and the shaft hit are unchanged). Along the shaft the fork is pressed into the new share and the shaft
stretched to fill the length; across it the fork narrows from its root (unchanged, so the collar meets the shaft) to
the point (by the same ratio as the length), so it does not turn stubby. Normals are kept.
They go into the private asset pack with the two meshes they are made from, never into git.
"""
import json, os, sys
import numpy as np

ROOT = sys.argv[1].rstrip('/')
OUT = sys.argv[2].rstrip('/')
SHARES = [float(s) / 100 for s in sys.argv[3:]] or [.25, .20, .15]
FORK = .345                                  # the source fork's share, point to collar (measured on the held mesh)
PER_BLOCK = 16.0 / 5.0
HELD, GRIP = 68.0, 5.5
MODEL = 0.82
BUTT = np.array([-6.69, 26.12, -39.78]); TIP = np.array([1.77, 13.85, 9.38])   # LilithSpearR66 before R66's scaling


def fork_map(points, tip, butt, share):
    length = np.linalg.norm(butt - tip); axis = (butt - tip) / length
    rel = points - tip
    t = rel @ axis
    across = rel - np.outer(t, axis)
    f = t / length
    k = share / FORK
    fork = f <= FORK
    new_f = np.where(fork, f * k, share + (f - FORK) * (1 - share) / (1 - FORK))
    widen = np.where(fork, k + (1 - k) * np.clip(f / FORK, 0, 1), 1.0)
    return tip + np.outer(new_f * length, axis) + across * widen[:, None]


def variant(name, part, tip, butt, share, absolute):
    j = json.load(open(f'{ROOT}/mesh/{name}.mesh.json', encoding='utf8'))
    stride = j['stride']
    p = j['parts'][part]
    key = 'vertices' if 'vertices' in p else 'data'
    pivot = np.array(p.get('pivot', [0, 0, 0]), dtype=np.float64)
    v = np.array(p[key], dtype=np.float64).reshape(-1, stride)
    pts = v[:, :3] + (pivot if absolute else 0)
    moved = fork_map(pts, tip, butt, share)
    v[:, :3] = moved - (pivot if absolute else 0)
    p = dict(p); p[key] = [round(float(x), 4) for x in v.reshape(-1)]
    j['parts'][part] = p
    j['fork_share'] = share
    j['source'] = j.get('source', '') + f'; fork pressed to {share:.0%} of the length (R66, owner pick to come)'
    os.makedirs(f'{OUT}/mesh', exist_ok=True)
    out = f'{OUT}/mesh/{name}_f{round(share * 100):02d}.mesh.json'
    json.dump(j, open(out, 'w', encoding='utf8'), separators=(',', ':'))
    return out, len(v)


if __name__ == '__main__':
    lance_tip = np.array([0.0, -(HELD - GRIP) * PER_BLOCK, 0.0])     # the held mesh: the shaft down the bone's -Y
    lance_butt = np.array([0.0, GRIP * PER_BLOCK, 0.0])
    spear = json.load(open(f'{ROOT}/mesh/lilith_spear_r66.mesh.json', encoding='utf8'))
    k = spear['scale_about_tip']
    tip_mesh = np.array([TIP[0], TIP[1], -TIP[2]]) * 16.0 / MODEL
    butt_mesh = np.array([BUTT[0], BUTT[1], -BUTT[2]]) * 16.0 / MODEL
    spear_butt = tip_mesh + (butt_mesh - tip_mesh) * k
    part = next(iter(spear['parts']))
    for share in SHARES:
        print(variant('longinus_lance', 'lance', lance_tip, lance_butt, share, False))
        print(variant('lilith_spear_r66', part, tip_mesh, spear_butt, share, True))
