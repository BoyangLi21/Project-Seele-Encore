import json
from collections import Counter
rows = json.load(open('rows.json', encoding='utf8'))
info = json.load(open('plan_info.json', encoding='utf8'))
chk = json.load(open('checks.json', encoding='utf8'))
rb = json.load(open('readback.json', encoding='utf8'))
inst = json.load(open('installation_scratch.json', encoding='utf8'))
base = lambda s: s.split('[')[0]
s = {
 'batch': 822,
 'name': 'lookout_lower',
 'world': 'F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025',
 'dimension': 'projectseele:geofront',
 'owner_request': '2026-12-10: the Ep2 lookout (batches 800-802) stands on a 15-17 m stone base; lower the deck about 4 m, standing height 207 -> 203',
 'rows': len(rows),
 'bbox': info['bbox'],
 'standing_height': {'before': 207, 'after': 203, 'floor_blocks_y': {'before': 206, 'after': 202}},
 'deck': {'x': [-304, -290], 'z': [-324, -311], 'landing': {'x': [-292, -290], 'z': [-328, -325]},
          'what': 'every deck and landing column moved down 4 from y 206 up: floor 206 -> 202, rails, benches and telescope post 207 -> 203, '
                  'corner/landing/telescope lanterns and the telescope head 208 -> 204; the base rows 203-205 went, 202 is the floor; the smooth stone band at 201 now sits right under the rim',
          'telescope': [-297, 203, -312], 'benches': 'z -318, x -301..-299 and -295..-293, y 203, seats facing south as before'},
 'stair': {'treads_kept': 'x -307..-297, y 192..202, z -327..-325 (untouched)', 'top_tread': [-297, 202],
           'walkway': 'x -296..-293, z -327..-325: the four top treads and their base above 202 removed, polished andesite floor at 202 (walking 203) into the landing',
           'north_rail': 'z -328, x -296..-293: stone bricks at 202, wall at 203, joined to the kept rail wall at x -297 and the landing rail',
           'path': 'car park apron (-309, 192, -326) -> treads -> walkway -> landing -> deck opening x -292..-291, z -324 -> deck, feet 203; 2-high clear all the way'},
 'ground': {'cut': 'grass strip z -330, x -292..-288 (top 203, 1 above the new floor, 2 north of the landing rail) cut to 202, grass on top',
            'cells_above_new_floor_within_6_after': len(chk['ground_above_new_floor_within_6'])},
 'walls': 'the rail walls are given connections by the batch-800 rule on both sides (batch 802 left them joined on one side only with raised posts everywhere): straight runs are low walls, posts at corners, ends and under lanterns',
 'sign': 'the 第3新東京市 / 展望台 sign is on the car park kerb (-309, 192, -324), not on the deck: unchanged, signs.json []',
 'face_heights_rim_to_ground': {'before': {'west': 15, 'south': '15-17', 'east': '6-16'}, 'after': {'west': 11, 'south': '11-13', 'east': '2-12'}, 'note': 'plus the 1-high rail wall'},
 'unchanged': 'switchback road, car park, kerb, apron, its lamps and the sign; nothing outside the deck/landing/stair footprint except the 5-column ground strip',
 'before_states': dict(Counter(base(r[3]) for r in rows).most_common()),
 'after_states': dict(Counter(base(r[4]) for r in rows).most_common()),
 'block_entities': {'given': 0, 'under_rows': 0},
 'checks': {
   'floating_pieces_in_work_box_before': len(chk['floating_before']), 'floating_pieces_after': len(chk['floating_after']), 'new_floating': len(chk['new_floating']),
   'walk_car_park_to_deck_found': chk['walk_found'], 'deck_feet_y': chk['deck_feet_y'],
   'rows_outside_complex': chk['rows_outside_complex'], 'max_distance_outside_complex': 2,
 },
 'scratch_test': {
   'world': 'D:/eva-r66-test/scratch_b822 (formal r.-1.-1.mca + level.dat + the protection files), deleted after the test',
   'command': 'write_deep_cells.py --world <scratch> --rows rows.json --out <scratch out> --allow-block-entities --refresh-heightmaps --signs signs.json',
   'installation': inst,
   'independent_readback': {'rows_wrong': rb['rows_wrong'], 'box': rb['box'], 'box_cells': rb['box_cells'], 'box_cells_differing_from_plan': rb['box_cells_differing']},
   'protections': 'city lift, lift and launch guards passed inside the writer',
 },
 'write': 'python tools/write_deep_cells.py --world <formal> --rows rows.json --out <backup folder> --refresh-heightmaps (one region r.-1.-1.mca; no signs, no block entities)',
 'scripts': ['dump.py (box from formal + pre-lookout backups)', 'plan822.py (rows)', 'apply_box.py', 'checks822.py', 'readback822.py', 'slice.py/show.py (text views)', 'summarize822.py'],
}
json.dump(s, open('summary.json', 'w', encoding='utf8'), indent=1, ensure_ascii=False)
print(json.dumps(s['checks']), s['rows'], s['bbox'])
