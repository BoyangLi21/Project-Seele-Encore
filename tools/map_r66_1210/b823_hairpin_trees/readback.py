"""After the scratch write: read the written scratch region with the box reader and compare every cell of the box with
the formal box plus the rows (independent of write_deep_cells' own read-back). Writes readback.json."""
import json, sys
import numpy as np
from lib823 import Dense, HERE, Box
scratch = sys.argv[1]
after = Dense(scratch + '/dimensions/projectseele/geofront/region')
now = Box(HERE / 'now.npz')
rows = json.loads((HERE / 'rows.json').read_text('utf8'))
want = np.array(now.names, dtype=object)[now.grid]
for x, y, z, b, a in rows:
    want[y - now.y0, z - now.z0, x - now.x0] = a
got = np.array(after.names, dtype=object)[after.grid]
diff = np.argwhere(got != want)
rowset = {(x, y, z) for x, y, z, b, a in rows}
wrong = [tuple(int(v) for v in (k + now.x0, i + now.y0, j + now.z0)) for i, j, k in diff]
res = dict(box_cells=int(want.size), cells_differing_from_plan=len(wrong), of_which_rows=sum(1 for p in wrong if p in rowset),
           examples=wrong[:10], rows=len(rows))
(HERE / 'readback.json').write_text(json.dumps(res, indent=1), 'utf8')
print(res)
