"""Read the written scratch world back: every row's after state, and the whole dumped box equal to the planned after-state."""
import json, sys
from pathlib import Path
import numpy as np
from plan import REG, World
scratch = sys.argv[1]
w = World(Path(scratch) / REG)
rows = json.load(open('rows.json', encoding='utf8'))
wrong = [r[:5] for r in rows if w.get(r[0], r[1], r[2]) != r[4]]
d = np.load('box.npz'); N = json.load(open('box_names.json', encoding='utf8'))
X0, Y0, Z0 = [int(v) for v in d['origin']]
a = d['after']
ny, nz, nx = a.shape
diff = []
for y in range(ny):
    for z in range(nz):
        for x in range(nx):
            s = w.get(x + X0, y + Y0, z + Z0) or '<none>'
            if s != N[a[y, z, x]]:
                diff.append([x + X0, y + Y0, z + Z0, N[a[y, z, x]], s])
res = dict(rows=len(rows), rows_wrong=len(wrong), box=[[X0, Y0, Z0], [X0 + nx - 1, Y0 + ny - 1, Z0 + nz - 1]], box_cells=int(a.size), box_cells_differing=len(diff), first=wrong[:5] + diff[:5])
json.dump(res, open('readback.json', 'w'), indent=1)
print(json.dumps(res, indent=1))
