"""Offline check of the second R66 episode-1 row files against the stopped world (read only).

For every rows file: each before state equals what tokyo3_plates_r66.World reads now; no cell is listed twice, in the
file or across the files given; no row cell holds a block entity; none is a protected (battlefield), street-pass or
fixture-table cell, in another batch's rows, in the car train corridor or at an MTR rail; how the writer's guards
treat the rows (city lift, personnel lift, launch space; inside a launch space the --allow-launch-repaint rule
wall block -> wall block is applied); and which rows carry a block entity the writer cannot give yet.

usage: ep1_details2_r66_check.py WORLD rows.json [rows.json ...]
"""
import json
import sys
from collections import Counter
from pathlib import Path

from ep1_details2_r66_common import KeepOut, chunks_in
from tokyo3_plates_r66 import World

WRITER_ENTITIES = {'projectseele:nerv_staff_gate'}       # write_deep_cells.PROJECT_ENTITIES today


def main():
    world, files = sys.argv[1], sys.argv[2:]
    w = World(world)
    ko = KeepOut(world)
    from plan_launch_tunnel_skin import PAINTABLE, anchors
    allowed = PAINTABLE | {'projectseele:nerv_strip_light', 'projectseele:nerv_machine_edge'}
    rail = anchors(world)
    seen_all = Counter()
    loaded = []
    for f in files:
        rows = json.loads(Path(f).read_text('utf8'))
        loaded.append((f, rows))
        seen_all.update(tuple(r[:3]) for r in rows)
    for f, rows in loaded:
        pos = [tuple(r[:3]) for r in rows]
        xs, zs = [p[0] for p in pos], [p[2] for p in pos]
        ents = {}
        for cx, cz, root in chunks_in(world, min(xs), max(xs), min(zs), max(zs)):
            for e in root.get('block_entities', []):
                ents[(int(e['x']), int(e['y']), int(e['z']))] = str(e['id'])
        mismatch = [r for r in rows if w.state(*r[:3]) != r[3]]
        reasons = Counter()
        for p in pos:
            why = ko.reason(*p)
            if why:
                reasons[why] += 1
            if (p[0], p[1], p[2]) in ko.field:
                reasons['fixture-table cell'] += 1
        inside = ko.launch.inside(pos)
        repaint_refused = [r for r in rows if tuple(r[:3]) in inside and (
            tuple(r[:3]) in rail or r[3].split('[')[0] not in allowed or r[4].split('[')[0] not in allowed)]
        entity_rows = [r for r in rows if len(r) > 5 and r[5]]
        report = dict(file=Path(f).name, rows=len(rows), before_mismatch=len(mismatch),
                      before_mismatch_sample=mismatch[:3],
                      duplicates_in_file=sum(1 for v in Counter(pos).values() if v > 1),
                      shared_with_other_files=sum(1 for p in set(pos) if seen_all[p] > Counter(pos)[p]),
                      block_entities=sum(p in ents for p in pos), keep_out=dict(reasons),
                      city_lift=len(ko.city.inside(pos)), personnel_lift=len(ko.lift.inside(pos)),
                      launch_space=len(inside), launch_repaint_refused=len(repaint_refused),
                      entity_rows=len(entity_rows),
                      entity_rows_writer_refuses=sum(1 for r in entity_rows if r[5].get('id') not in WRITER_ENTITIES
                                                     and not str(r[5].get('id', '')).startswith('mtr:')),
                      y_range=[min(p[1] for p in pos), max(p[1] for p in pos)],
                      box=[min(xs), min(zs), max(xs), max(zs)])
        print(json.dumps(report))


if __name__ == '__main__':
    main()
