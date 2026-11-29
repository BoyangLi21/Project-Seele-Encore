"""Offline check of the R66 episode-1 row files against the stopped world (read only).

For every rows file: each before state equals what tokyo3_plates_r66.World reads now, no cell is listed twice, no row
cell holds a block entity or a protected cell, and how the writer's guards would treat the rows (city lift, personnel
lift, launch space; inside the launch space the --allow-launch-repaint rule wall block -> wall block is applied).

usage: ep1_details_r66_check.py WORLD rows.json [rows.json ...]
"""
import json
import sys
from collections import Counter
from pathlib import Path

from ep1_details_r66_common import chunks_in, guards, protected
from tokyo3_plates_r66 import World


def main():
    world, files = sys.argv[1], sys.argv[2:]
    w = World(world)
    prot, _ = protected(world)
    city, lift, launch = guards(world)
    from plan_launch_tunnel_skin import PAINTABLE, anchors
    allowed = PAINTABLE | {'projectseele:nerv_strip_light', 'projectseele:nerv_machine_edge'}
    rail = anchors(world)
    for f in files:
        rows = json.loads(Path(f).read_text('utf8'))
        pos = [tuple(r[:3]) for r in rows]
        xs, zs = [p[0] for p in pos], [p[2] for p in pos]
        ents = {}
        for cx, cz, root in chunks_in(world, min(xs), max(xs), min(zs), max(zs)):
            for e in root.get('block_entities', []):
                ents[(int(e['x']), int(e['y']), int(e['z']))] = str(e['id'])
        mismatch = [r for r in rows if w.state(*r[:3]) != r[3]]
        inside = launch.inside(pos)
        repaint_refused = [r for r in rows if tuple(r[:3]) in inside and (
            tuple(r[:3]) in rail or r[3].split('[')[0] not in allowed or r[4].split('[')[0] not in allowed)]
        report = dict(file=Path(f).name, rows=len(rows), before_mismatch=len(mismatch),
                      duplicates=sum(1 for v in Counter(pos).values() if v > 1),
                      block_entities=sum(p in ents for p in pos), protected=sum(p in prot for p in pos),
                      city_lift=len(city.inside(pos)), personnel_lift=len(lift.inside(pos)),
                      launch_space=len(inside), launch_repaint_refused=len(repaint_refused),
                      launch_repaint_refused_by_after=dict(Counter(r[4] for r in repaint_refused)))
        print(json.dumps(report))


if __name__ == '__main__':
    main()
