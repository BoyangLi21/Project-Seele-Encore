"""Re-clad the outer casing of the three launch bays beneath the GeoFront roof in the dome's dark grey panel.

The R64 casing (plan_r64_silo_exterior.py) is black concrete from the cavern floor to the roof. Past render distance the
dome far view draws it as one flat black slab, and close up black concrete shows no faces in cavern light either (owner,
12-03: dark grey panels instead). Only casing cells (on_facade) that hold black concrete change; anything else on the
facade is left and counted.

  frpy -I tools/plan_r66_silo_reclad.py <world> <rows.json>
"""
import argparse
import json
from collections import Counter
from pathlib import Path

import numpy as np
from plan_r64_silo_exterior import BLACK, EAST, FLOOR, NORTH, ROOF, SOUTH, WEST, on_facade
from query_blocks import iter_selected_sections

PANEL = 'projectseele:nerv_structural_panel'


def plan(world, output):
    dim = 'projectseele:geofront'
    wanted = {(cx, cz): set(range(FLOOR // 16, ROOF // 16 + 1))
              for cx in range(WEST // 16, EAST // 16 + 1) for cz in range(NORTH // 16, SOUTH // 16 + 1)}
    samples = {}
    for cx, cz, sy, palette, ids in iter_selected_sections(world, dim, wanted):
        samples[cx, sy, cz] = palette, np.asarray(ids).reshape(16, 16, 16)

    def state(x, y, z):
        p, ids = samples[x // 16, y // 16, z // 16]
        return p[ids[y % 16, z % 16, x % 16]]

    footprint = {(x, z) for x in (WEST, EAST) for z in range(NORTH, SOUTH + 1)}
    footprint.update((x, z) for z in (NORTH, SOUTH) for x in range(WEST, EAST + 1))
    rows, other = [], Counter()
    for x, z in sorted(footprint):
        for y in range(FLOOR, ROOF + 1):
            if not on_facade(x, y, z):
                continue
            old = state(x, y, z)
            if old == BLACK:
                rows.append([x, y, z, BLACK, PANEL])
            else:
                other[old] += 1
    output.write_text(json.dumps(rows), 'utf8')
    print('casing cells re-clad', len(rows), flush=True)
    print('casing cells left as they are', dict(other.most_common()), flush=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('world', type=Path)
    parser.add_argument('out', type=Path)
    args = parser.parse_args()
    plan(args.world, args.out)
