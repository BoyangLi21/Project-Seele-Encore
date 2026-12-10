"""Whole trees of a box: each trunk (26-connected logs) with the leaves of its crown, for templates and for the
reference density and species mix.

A leaf belongs to the nearest trunk whose axis is within 4.6 columns, that stands below it and whose top is at most
4 under it, preferring trunks whose crown is of the leaf's species (two passes). Per tree it records the game's leaf
walk (face-touching leaves of the tree, from its logs) so templates can be held to "every leaf within 6 of its own
log". Writes <box>_whole.json; templates.json for the formal box."""
import json
import sys
from collections import Counter

import numpy as np
from scipy import ndimage as nd
from scipy.spatial import cKDTree

from lib823 import GROUND, HERE, Box, base, is_leaf, is_log

REACH = 4.6
ABOVE_TOP = 4


def species(state):
    return base(state).split(':')[1].rsplit('_', 1)[0]


def leaf_walk(logs, leaves):
    """Game leaf distance inside one tree: steps over face-touching leaves from the logs; 99 = never reached."""
    dist = {c: 99 for c in leaves}
    front = list(logs)
    for d in range(1, 8):
        nxt = []
        for x, y, z in front:
            for n in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z), (x, y - 1, z), (x, y, z + 1), (x, y, z - 1)):
                if dist.get(n, 0) == 99:
                    dist[n] = d
                    nxt.append(n)
        front = nxt
    return dist


def whole(name):
    box = Box(HERE / f'{name}.npz')
    G = box.grid
    names = box.names
    logcode = np.array([is_log(n) for n in names] + [False])
    leafcode = np.array([is_leaf(n) for n in names] + [False])
    logs = logcode[G]
    tid, n0 = nd.label(logs, structure=np.ones((3, 3, 3), bool))
    # The forest generator let a crown's lowest leaf replace the log it crosses, so one trunk can be two or three
    # log pieces stacked in one column with a leaf between: join a piece to the log found under its base through
    # at most three leaves.
    parent = list(range(n0 + 1))

    def find(a):
        while parent[a] != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a
    li0 = np.argwhere(logs)
    t0 = tid[logs]
    low = {}
    for (i, j, k), t in zip(li0, t0):
        if t not in low or i < low[t][0]:
            low[t] = (i, j, k)
    for t, (i, j, k) in low.items():
        for d in range(1, 5):
            if i - d < 0:
                break
            below = G[i - d, j, k]
            if logcode[below]:
                if d > 1:
                    parent[find(int(tid[i - d, j, k]))] = find(int(t))
                break
            if not leafcode[below]:
                break
    roots = sorted({find(t) for t in range(1, n0 + 1)})
    remap = np.zeros(n0 + 1, np.int32)
    for new, r in enumerate(roots, 1):
        remap[r] = new
    for t in range(1, n0 + 1):
        remap[t] = remap[find(t)]
    tid = remap[tid]
    n = len(roots)
    li = np.argwhere(logs)
    lt = tid[logs]
    order = np.argsort(lt)
    li, lt = li[order], lt[order]
    starts = np.searchsorted(lt, np.arange(1, n + 2))
    trunks = []
    for t in range(1, n + 1):
        c = li[starts[t - 1]:starts[t]]
        y0 = c[:, 0].min()
        b = c[c[:, 0] == y0]
        trunks.append(dict(id=t, ax=float(b[:, 2].mean() + box.x0 + .5), az=float(b[:, 1].mean() + box.z0 + .5),
                           y0=int(y0 + box.y0), y1=int(c[:, 0].max() + box.y0),
                           cells=[(int(k + box.x0), int(i + box.y0), int(j + box.z0)) for i, j, k in c],
                           base=[(int(k + box.x0), int(y0 + box.y0), int(j + box.z0)) for i, j, k in b]))
    ax = np.array([[t['ax'], t['az']] for t in trunks])
    ty0 = np.array([t['y0'] for t in trunks])
    ty1 = np.array([t['y1'] for t in trunks])
    lc = np.argwhere(leafcode[G])
    lx = lc[:, 2] + box.x0 + .5
    lz = lc[:, 1] + box.z0 + .5
    ly = lc[:, 0] + box.y0
    lsp_names = sorted({species(n_) for n_ in names if is_leaf(n_)})
    spc = np.array([lsp_names.index(species(n_)) if is_leaf(n_) else -1 for n_ in names] + [-1])
    lsp = spc[G[lc[:, 0], lc[:, 1], lc[:, 2]]]
    kd = cKDTree(ax)
    dd, ii = kd.query(np.c_[lx, lz], k=10, distance_upper_bound=REACH)
    valid = np.isfinite(dd)
    iic = np.where(valid, ii, 0)
    valid &= (ty0[iic] < ly[:, None]) & (ly[:, None] <= ty1[iic] + ABOVE_TOP)
    crown = np.full(n, -1)
    owner = np.full(len(lc), -1)
    for p in range(2):
        score = np.where(valid, dd, np.inf)
        if p == 1:
            score = score + np.where(crown[iic] == lsp[:, None], 0, 50)
        best = score.argmin(1)
        ok = np.isfinite(score[np.arange(len(lc)), best])
        owner = np.where(ok, iic[np.arange(len(lc)), best], -1)
        votes = np.zeros((n, len(lsp_names)), int)
        np.add.at(votes, (owner[ok], lsp[ok]), 1)
        crown = np.where(votes.sum(1) > 0, votes.argmax(1), -1)
    print(name, 'trunks', n, 'leaves', len(lc), 'unassigned', int((owner < 0).sum()))
    # nearest neighbours
    nn = kd.query(ax, k=2)[0][:, 1]
    same = np.full(n, np.inf)
    for s in range(len(lsp_names)):
        idx = np.nonzero(crown == s)[0]
        if len(idx) > 1:
            k2 = cKDTree(ax[idx])
            same[idx] = k2.query(ax[idx], k=2)[0][:, 1]
    by_owner = {}
    for q in np.nonzero(owner >= 0)[0]:
        by_owner.setdefault(int(owner[q]), []).append(q)
    recs = []
    for t, tr in enumerate(trunks):
        qs = by_owner.get(t, [])
        cs = crown[t]
        mine = [q for q in qs if lsp[q] == cs]
        foreign = len(qs) - len(mine)
        leaves = {(int(lc[q, 2] + box.x0), int(lc[q, 0] + box.y0), int(lc[q, 1] + box.z0)): names[G[lc[q, 0], lc[q, 1], lc[q, 2]]] for q in mine}
        walk = leaf_walk(tr['cells'], leaves)
        bx, by, bz = tr['base'][0]
        under = box.state(bx, by - 1, bz)
        logst = sorted({box.state(*c) for c in tr['cells']})
        # Manhattan reach of each leaf to the nearest own log
        lg = np.array(tr['cells'])
        if leaves:
            lv = np.array(list(leaves))
            man = np.abs(lv[:, None, :] - lg[None, :, :]).sum(2).min(1)
            maxman = int(man.max())
        else:
            maxman = 0
        recs.append(dict(id=tr['id'], x=bx, y=by, z=bz, ax=tr['ax'], az=tr['az'], height=tr['y1'] - tr['y0'] + 1,
                         base_cells=len(tr['base']), logs=len(tr['cells']), log_states=logst,
                         log_species='/'.join(sorted({species(s_) for s_ in logst})),
                         leaf_species=lsp_names[cs] if cs >= 0 else None, leaves=len(leaves), foreign_leaves=foreign,
                         walk_max=max(walk.values()) if walk else 0, walk_over6=sum(v > 6 for v in walk.values()),
                         manhattan_max=maxman, under=under, nn=float(nn[t]), nn_same=float(same[t]),
                         cells=[[*c, box.state(*c)] for c in tr['cells']] + [[*c, s_] for c, s_ in leaves.items()]))
    (HERE / f'{name}_whole.json').write_text(json.dumps(dict(leaf_species=lsp_names, trees=recs)), 'utf8')
    combo = Counter((r['log_species'], r['leaf_species']) for r in recs)
    print(combo.most_common(12))
    good = [r for r in recs if r['walk_over6'] == 0 and r['leaves'] >= 10]
    print('walk-complete trees', len(good), Counter((r['log_species'], r['leaf_species']) for r in good).most_common(12))
    return recs


if __name__ == '__main__':
    for nm in sys.argv[1:]:
        whole(nm)
