"""summary.json for batch 823: counts, bbox, species mix against the reference forest, density, checks and read-back."""
import json
from collections import Counter

import numpy as np
from scipy import ndimage as nd
from scipy.spatial import cKDTree

from lib823 import HERE, is_leaf, is_log, Box

rows = json.loads((HERE / 'rows.json').read_text('utf8'))
plan = json.loads((HERE / 'plan.json').read_text('utf8'))
ver = json.loads((HERE / 'verify.json').read_text('utf8'))
rb = json.loads((HERE / 'readback.json').read_text('utf8'))
inst = json.loads((HERE / 'scratch_test' / 'installation.json').read_text('utf8'))
Z = np.load(HERE / 'zones.npz')
X0, Z0 = (int(v) for v in Z['origin'])
now = Box(HERE / 'now.npz')
T = json.loads((HERE / 'now_whole.json').read_text('utf8'))['trees']
P = json.loads((HERE / 'preroad_whole.json').read_text('utf8'))['trees']
dch = nd.distance_transform_edt(~Z['changed2d'])
ring = (dch >= 10) & (dch <= 50) & ~Z['keep_out'] & Z['growable']
zone = Z['plant_zone'] & Z['growable']


def mix(trees):
    c = Counter(f"{t['log_species']}/{t['leaf_species']}" if 'combo' not in t else t['combo'] for t in trees)
    n = sum(c.values())
    return {k: f'{v} ({100 * v / n:.0f}%)' for k, v in c.most_common(6)}


ring_t = [t for t in T if ring[t['z'] - Z0, t['x'] - X0]]
zone_now = [t for t in T if zone[t['z'] - Z0, t['x'] - X0]]
zone_pre = [t for t in P if zone[t['z'] - Z0, t['x'] - X0]]
new = plan['trees']
leafy = np.array([is_leaf(n) or is_log(n) for n in now.names] + [False])[now.grid].any(0)
newcol = np.zeros_like(leafy)
for x, y, z, b, a in rows:
    if a != 'minecraft:air':
        newcol[z - Z0, x - X0] = True
ax_all = np.array([[t['ax'] - .5, t['az'] - .5] for t in T] + [[t['x'], t['z']] for t in new])
kd = cKDTree(ax_all)
nn_new = kd.query(np.array([[t['x'], t['z']] for t in new]), k=2)[0][:, 1]
nn_ring = cKDTree(np.array([[t['ax'], t['az']] for t in T])).query(np.array([[t['ax'], t['az']] for t in ring_t]), k=2)[0][:, 1]
trunk_cheb = [int(Z['cheb'][t['z'] - Z0, t['x'] - X0]) for t in new]
summary = dict(
    batch=823,
    task='replant the bare slopes between the Ep2 switchback hairpins (batches 800-802), kept away from the road',
    world='F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025',
    dimension='projectseele:geofront',
    region_files=['r.-1.-1.mca'],
    trees=len(new),
    rows=len(rows),
    rows_logs=sum(is_log(r[4]) for r in rows), rows_leaves=sum(is_leaf(r[4]) for r in rows),
    rows_tall_grass_other_half_to_air=sum(r[4] == 'minecraft:air' for r in rows),
    signs=0, entities=0,
    bbox=ver['bbox'],
    buffer=dict(rule='no log or leaf in a column within 4 (chessboard) of a road feature column, so at least 4 bare columns between',
                feature_columns='any built (non-natural) block from 8 under the column ground upward: asphalt, markings, kerbs, '
                                'guardrails/walls, retaining walls, lamps, signs, portal lining, buildings; plus gravel laid by 800-802',
                measured_min_chessboard_to_open_road=ver['min_chessboard_to_open_road'],
                measured_min_euclid_to_open_road=ver['min_euclid_to_open_road'],
                measured_min_chessboard_to_any_built_near_ground=ver['min_chessboard_to_built_near_ground'],
                trunk_distance_to_feature_columns=dict(min=min(trunk_cheb), median=float(np.median(trunk_cheb)))),
    lookout_keepout=dict(box=ver['lookout_keepout_box'], rule='deck, podium, landing, stair, car park, lamps, sign, kerb wall '
                         '(batch 800 summary) and the bbox of batch 822 rows, each +8', rows_inside=ver['rows_in_lookout_box'],
                         min_chessboard_to_b822_column=ver['min_chessboard_to_b822_column']),
    sight_line='the lowered deck (b822 floor 202, eye 204.6) keeps its view south-south-east as batch 800 cleared it: '
               'bearings 116-185 from five rail points, every tree cell top a block under the line to y 80 at z 0',
    species_new=mix(new),
    species_reference_ring=mix(ring_t),
    species_before_road_same_zone=mix(zone_pre),
    density=dict(reference_ring_trunks_per_100_columns=round(100 * len(ring_t) / ring.sum(), 2),
                 zone_before_road=round(100 * len(zone_pre) / zone.sum(), 2),
                 zone_now_before_823=round(100 * len(zone_now) / zone.sum(), 2),
                 zone_after_823=round(100 * (len(zone_now) + len(new)) / zone.sum(), 2),
                 canopy_cover_ring=round(float(leafy[ring].mean()), 3),
                 canopy_cover_zone_before_823=round(float(leafy[zone].mean()), 3),
                 canopy_cover_zone_after_823=round(float((leafy | newcol)[zone].mean()), 3),
                 nearest_trunk_median_new=round(float(np.median(nn_new)), 2),
                 nearest_trunk_median_ring=round(float(np.median(nn_ring)), 2),
                 zone_columns=int(zone.sum())),
    templates=dict(source='whole trees of the untouched forest in the box (all their columns at least 6 from any column '
                          'batches 800-802 touched, 3 from built blocks), single straight trunk on soil, every leaf reached '
                          'within 6 by the tree\'s own face-touching leaves from its logs, at least 60 % of the species pair\'s '
                          'median leaf count', distinct_templates_used=len({t['template'] for t in new}),
                   rotations=dict(Counter(t['rotation'] for t in new)),
                   cells_template_total=ver['template_cells_total'], cells_written=ver['template_cells_written'],
                   left_out=dict(into_rock_or_earth=sum(t['shaved'] for t in new), yielded_to_another_crown=sum(t['overlap'] for t in new),
                                 leaf_walk_cut=sum(t['dropped'] for t in new))),
    trees_south_of_first_leg_z_gt_minus125=sum(1 for t in new if t['z'] > -125),
    tunnel=dict(note='the R1 road tunnel runs 21+ blocks under part of the replanted hill (x -446..-370, z -189..-138); no tree '
                     'is within 4 of the open road or the portal mouth', trees_over_or_beside_tunnel=ver.get('tunnel_trees_over'),
                min_height_of_tree_cell_above_tunnel_road=ver.get('tunnel_min_height_of_tree_cell_over_tunnel_road'),
                min_distance_to_portal_centre=ver['min_distance_to_R1_portal_centre']),
    checks={k: ver[k] for k in ('before_mismatch_count', 'bad_transition_count', 'duplicate_cells', 'block_entities_under_rows',
                                'rows_within_3_of_open_road', 'rows_within_3_of_built_near_ground', 'rows_over_open_road_columns',
                                'rows_in_lookout_box', 'rows_shared_with_b822', 'rows_on_cells_of_800_802',
                                'rows_on_cells_of_800_802_not_air', 'cells_over_sight_line', 'tree_problems', 'leaf_walk_max',
                                'new_logs_touching_other_trunks', 'min_trunk_gap', 'cells_not_matching_template',
                                'new_floating_pieces', 'ok')},
    scratch_write_test=dict(tool='write_deep_cells.py --refresh-heightmaps on a copy of r.-1.-1.mca (copy deleted)',
                            installation=inst, full_box_readback=rb),
    write=dict(command='write_deep_cells.py --world <formal> --rows rows.json --signs signs.json --refresh-heightmaps --out <backup>',
               after='incremental Xaero/DH re-bake of the touched chunks'),
)
(HERE / 'summary.json').write_text(json.dumps(summary, indent=1, ensure_ascii=False), 'utf8')
print(json.dumps(summary, indent=1, ensure_ascii=False))
