"""Classify the differences found by pt_diff.py and write the restore rows. Reads only; never writes a world.

Inputs: parts/diff_*.json (pt_diff.py), the formal world (current block states, guard tables, city topology; read only).
Each difference is one of:
  keep  - game running state: the whole-city lift (raised at 23:40, the reference had it lowered), the battlefield
          fixture table and the street-pass furniture shown with the raised city, EVA cage / entry plug runtime, lift
          cabins and door interlocks, boarding gate stairs, grass/dirt random ticks, leaf distance, crop/bamboo growth,
          water that started flowing
  restore - a block lost to the play (block -> air/fire, or its state broken next to such a loss) outside every guard;
          rows go to restore_rows.json (no switch), city lift cells to restore_rows_city_lift.json (--allow-city-lift)
  list  - lost blocks that are not safe to put back blindly (cause unknown, lone plant halves, unsupported plants,
          guarded cells); listed in classified.json and areas.json for the main session
Writes restore_rows*.json, classified_summary.json (every non-trivial cell with its class and reason; the bulk keep
classes are counted, not listed), areas.json.
"""
import json, sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, 'D:/eva-r66-test/playtest_repair_20261202')
import ptlib  # noqa: E402
import nbtlib  # noqa: E402
from map_pipeline.city_protection import load as city_load, unpack  # noqa: E402
from map_pipeline.lift_protection import load as lift_load  # noqa: E402
from map_pipeline.launch_protection import load as launch_load  # noqa: E402

WORLD = ptlib.WORLD
OUT = Path('D:/eva-r66-test/playtest_repair_20261202')
AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}
LOST_TO = AIR | {'minecraft:fire', 'minecraft:soul_fire'}
CAGE_RUNTIME = {'projectseele:lcl', 'minecraft:barrier', 'projectseele:nerv_floor_panel', 'projectseele:entry_plug_bridge_deck',
                'projectseele:entry_plug_bridge_guard', 'minecraft:iron_block', 'minecraft:polished_andesite_slab',
                'minecraft:polished_andesite_stairs', 'minecraft:andesite_wall'}
LIFT_CABIN = {'projectseele:tv_staff_lift_panel_r45', 'projectseele:tv_staff_lift_band_r45', 'projectseele:tv_utility_lift_ceiling_r45',
              'projectseele:nerv_structural_panel', 'projectseele:nerv_machine_panel', 'minecraft:sea_lantern',
              'minecraft:polished_deepslate', 'movingelevators:button_block', 'movingelevators:display_block'}
GROWTH = {'minecraft:farmland', 'minecraft:wheat', 'minecraft:carrots', 'minecraft:potatoes', 'minecraft:beetroots',
          'minecraft:bamboo', 'minecraft:bamboo_sapling', 'minecraft:sugar_cane', 'minecraft:sweet_berry_bush', 'minecraft:cactus',
          'minecraft:kelp', 'minecraft:kelp_plant', 'minecraft:vine', 'minecraft:cocoa'}
KEEP_NAMES = ('door', 'trapdoor', 'lamp', 'lantern', 'mtr:', 'create:', 'movingelevators:', 'lever', 'button', 'pressure_plate', 'redstone')


def base(s):
    return s.split('[', 1)[0] if s else s


def towers():
    d = nbtlib.load(next((WORLD / 'dimensions/projectseele/geofront/data').glob('projectseele_city_rigid_topology_r45_*.dat')))['data']
    out = []
    for i, tw in enumerate(d['Towers']):                 # the 100 objects the lift moves (log: objects=100)
        x, y, z = unpack(int(tw['Centre'])); fp = tw['Footprint']
        out.append(dict(name=f'towers/{i}', x0=x + int(fp['MinX']), x1=x + int(fp['MaxX']), z0=z + int(fp['MinZ']), z1=z + int(fp['MaxZ']),
                        y=y, h=int(tw['Height']), low=int(tw['RetractedBaseY'])))
    return out


def main():
    cells = ptlib.load_diffs()
    E, L = ptlib.Expected(), ptlib.Live()
    city, lifts, launch = city_load(WORLD), lift_load(WORLD), launch_load(WORLD)
    positions = [tuple(c[:3]) for c in cells]
    in_city, in_lift, in_launch = city.inside(positions), lifts.inside(positions), launch.inside(positions)
    mech = {tuple(b[:3]) for n, b in launch.boxes if n == 'mechanical-cell'}
    bf = {(c[0], c[1], c[2]): c for c in json.loads((WORLD / 'battlefield_r21.json').read_text('utf8'))['cells']}
    flat = json.loads((WORLD / 'street_pass_r64.json').read_text('utf8'))['cells']
    street_pass = {(flat[i], flat[i + 1], flat[i + 2]) for i in range(0, len(flat), 3)}
    gates = json.loads((WORLD / 'regional_boarding_gates.json').read_text('utf8'))['gates']
    boarding = {(s[0], s[1], s[2]): g['id'] for g in gates for s in g.get('stairs', [])}
    tw = towers()
    col_tower = {}
    for t in tw:
        for x in range(t['x0'], t['x1'] + 1):
            for z in range(t['z0'], t['z1'] + 1):
                col_tower[x, z] = t

    def city_move(x, y, z, now):
        t = col_tower.get((x, z))
        if t is None:
            return None
        s = t['y'] - t['low']
        if t['y'] <= y <= t['y'] + t['h'] + 3 and E.state(x, y - s, z) == now:
            return f"city raised: {t['name']} body moved up {s}"
        if t['low'] <= y <= t['low'] + t['h'] + 3 and now in AIR:
            return f"city raised: {t['name']} shaft left empty"
        return None

    # lost cells (expected block, now air/fire) at or above the GeoFront floor, used to find blast areas
    lost = [c for c in cells if c[3] not in AIR and c[4] in LOST_TO]
    counts, listed, restore, city_rows = Counter(), [], [], []
    for c in cells:
        x, y, z, exp, now, be_exp, be_now = c
        p = (x, y, z)
        be, bn = base(exp), base(now)
        cls, why = 'keep', None
        if p in bf and exp == bf[p][4] and now == bf[p][3]:
            why = 'battlefield fixture shown with the raised city (R21 BATTLEFIELD RESTORED 23:38)'
        elif p in street_pass and be in AIR:
            why = 'street-pass furniture shown with the raised city'
        elif p in in_city and city_move(x, y, z, now):
            why = 'city lift raised at 23:38-23:40 (reference: lowered), rigid move'
        elif (be in CAGE_RUNTIME or bn in CAGE_RUNTIME) and y < 0:
            why = 'EVA cage / entry plug runtime (LCL fill, plug bridge, cage floor) in the hangar'
        elif p in boarding:
            why = f'boarding gate stairs placed by the game ({boarding[p]})'
        elif 'lift_door_interlock' in be or 'lift_door_interlock' in bn:
            why = 'lift door interlock (lift runtime)'
        elif (be in LIFT_CABIN or bn in LIFT_CABIN) and (be in AIR or bn in AIR) and y < 0:
            why = 'lift cabin moved to another floor (lift runtime)'
        elif p in in_lift:
            why = 'inside a lift travel volume (lift runtime)'
        elif {be, bn} == {'minecraft:grass_block', 'minecraft:dirt'}:
            why = 'grass died or spread on a random tick'
        elif be == bn and be.endswith('_leaves'):
            why = 'leaf distance update'
        elif (be in GROWTH and bn in GROWTH | AIR and not (be == 'minecraft:sugar_cane' and bn in AIR)) or (be in AIR and bn in GROWTH):
            why = 'crop / bamboo / farmland random tick'
        elif be in AIR and bn.startswith('minecraft:water'):
            why = 'water started flowing (unsettled water woken by a neighbour update)'
        elif be == bn:
            why = 'state change only (doors, lamps, connections)'
        elif exp not in AIR and now in LOST_TO:
            cls = 'list'
            if p in in_city:
                why = 'lost inside a city lift volume, not explained by the lift move'
            elif p in in_launch or p in mech:
                why = 'lost inside the launch space or a machinery cell (writer guard)'
            elif any(k in be for k in KEEP_NAMES):
                why = 'door / lamp / MTR / Create / redstone block'
            elif be == 'minecraft:sugar_cane':
                why = 'sugar cane popped off (no water beside it); its item lies next to it; would pop again'
            elif be == 'minecraft:tall_grass':
                above, below = (x, y + 1, z), (x, y - 1, z)
                half = 'lower' if 'half=lower' in exp else 'upper'
                other = above if half == 'lower' else below
                other_exp, other_now = E.state(*other), L.state(*other)
                if other_now == other_exp:
                    why = f'tall grass {half} half lost while its other half still stands: list only'
                else:
                    why = f'tall grass {half} half lost, other half {base(other_exp)} -> {base(other_now)}'
            else:
                cls = 'restore'
                why = 'block lost to the play outside every guard'
        else:
            cls, why = 'list', 'other change'
        counts[(cls, why if 'city raised' not in why else 'city lift raised (rigid move)')] += 1
        if cls != 'keep' or why.startswith('water') or why.startswith('state change'):
            listed.append(dict(pos=[x, y, z], expected=exp, current=now, cls=cls, why=why, be_expected=be_exp, be_current=be_now))
        if cls == 'restore':
            row = [x, y, z, now, exp]
            e = E.block_entity(x, y, z)
            if e is not None:
                if e.get('_overlay_only') or str(e['id']) != 'trafficcraft:colored_block_entity':
                    listed[-1]['cls'] = cls = 'list'
                    listed[-1]['why'] = f'needs a {e["id"]} block entity the rows cannot give'
                else:
                    row.append({'id': 'trafficcraft:colored_block_entity', 'color': int(e['color'])})
            if cls == 'restore':
                (city_rows if p in in_city else restore).append(row)
    restore.sort(); city_rows.sort()
    (OUT / 'restore_rows.json').write_text(json.dumps(restore), 'utf8')
    (OUT / 'restore_rows_city_lift.json').write_text(json.dumps(city_rows), 'utf8')
    (OUT / 'classified_summary.json').write_text(json.dumps(dict(
        counts=[[k[0], k[1], v] for k, v in counts.most_common()], cells=listed), indent=0), 'utf8')
    # areas: lost or restored cells grouped by touching 16x16 columns
    pts = [c['pos'] for c in listed if c['cls'] in ('restore', 'list') and c['current'] in LOST_TO]
    cols = defaultdict(list)
    for q in pts:
        cols[q[0] >> 4, q[2] >> 4].append(q)
    seen, areas = set(), []
    for k in sorted(cols):
        if k in seen:
            continue
        stack, group = [k], []
        seen.add(k)
        while stack:
            a = stack.pop(); group.append(a)
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    n = (a[0] + dx, a[1] + dz)
                    if n in cols and n not in seen:
                        seen.add(n); stack.append(n)
        m = [q for g in group for q in cols[g]]
        xs, ys, zs = [q[0] for q in m], [q[1] for q in m], [q[2] for q in m]
        rows_here = [r for r in restore + city_rows if (r[0] >> 4, r[2] >> 4) in group]
        areas.append(dict(area=len(areas), lost_cells=len(m), rows=len(rows_here),
                          bbox=dict(x=[min(xs), max(xs)], y=[min(ys), max(ys)], z=[min(zs), max(zs)]),
                          by_block=Counter(base(r[4]) for r in rows_here).most_common(),
                          listed=Counter(c['why'] for c in listed if c['cls'] == 'list' and (c['pos'][0] >> 4, c['pos'][2] >> 4) in group).most_common()))
    rows_all = restore + city_rows
    chunks = sorted({(r[0] >> 4, r[2] >> 4) for r in rows_all})
    summary = dict(differences=len(cells), restore_rows=len(restore), city_lift_rows=len(city_rows),
                   counts=[[k[0], k[1], v] for k, v in counts.most_common()], areas=areas, chunks=chunks)
    (OUT / 'areas.json').write_text(json.dumps(summary, indent=1), 'utf8')
    print(json.dumps({k: v for k, v in summary.items() if k != 'chunks'}, indent=1)[:8000])


if __name__ == '__main__':
    main()
