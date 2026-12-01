"""Classify the differences found by blast_diff.py and write the restore rows. Reads only; never writes a world.

Inputs: diff_raw.json (blast_diff.py), the formal world (current block states and its guard tables, read only).
Writes to D:/eva-r66-test/blast_repair/:
  restore_rows.json        rows [x, y, z, before (= current world), after (= expected pre-battle state)], with the
                           TrafficCraft paint block entity as a sixth item where the reference had one
  restore_rows_city_lift.json  the blast cells of the raised city lift tower original96/62 and its street hatch layer
                           (the writer's city guard refuses them; write with --allow-city-lift)
  restore_rows_chests.json the two office chests (block + their reference block entity); the writer cannot give a
                           minecraft:chest entity, so these are kept apart for the main session to decide
  classified.json          every difference with its class and reason
  areas.json               damaged areas (bounding boxes, counts) and the chunks the rows touch
"""
import json, sys
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools')
sys.path.insert(0, 'F:/eva/.claude/worktrees/r66/tools/map_buildings')
from tokyo3_plates_r66 import World  # noqa: E402

WORLD = Path('F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025')
OUT = Path('D:/eva-r66-test/blast_repair')
AIR = {'minecraft:air', 'minecraft:cave_air', 'minecraft:void_air'}
BLAST_LEFT = AIR | {'minecraft:fire', 'minecraft:soul_fire'}
KEEP_NAMES = ('door', 'trapdoor', 'lamp', 'minecraft:lantern', 'soul_lantern', 'mtr:', 'create:', 'movingelevators:', 'lever', 'button',
              'pressure_plate', 'redstone')
# EVA cage and entry plug runtime blocks (the hangar fills the cages with LCL and lays the plug bridges per sortie)
CAGE_RUNTIME = {'projectseele:lcl', 'minecraft:barrier', 'projectseele:nerv_floor_panel', 'projectseele:entry_plug_bridge_deck',
                'projectseele:entry_plug_bridge_guard', 'minecraft:iron_block', 'minecraft:polished_andesite_slab',
                'minecraft:polished_andesite_stairs', 'minecraft:andesite_wall'}
TRANSPARENT = ('glass', 'leaves', 'slab', 'stairs', 'fence', 'wall', 'bars', 'pane', 'carpet', 'snow', 'grass', 'fern',
               'flower', 'torch', 'sign', 'rail', 'button', 'lever', 'plate')


def base(s):
    return s.split('[', 1)[0] if s else s


def main():
    raw = json.loads((OUT / 'diff_raw.json').read_text('utf8'))
    cur = World(WORLD)
    bf = json.loads((WORLD / 'battlefield_r21.json').read_text('utf8'))
    battlefield = {(c[0], c[1], c[2]) for c in bf['cells']}
    flat = json.loads((WORLD / 'street_pass_r64.json').read_text('utf8'))['cells']
    street_pass = {(flat[i], flat[i + 1], flat[i + 2]) for i in range(0, len(flat), 3)}
    gates = json.loads((WORLD / 'regional_boarding_gates.json').read_text('utf8'))['gates']
    boarding = {(s[0], s[1], s[2]): g['id'] for g in gates for s in g.get('stairs', [])}

    from map_pipeline.city_protection import load as city_load
    from map_pipeline.lift_protection import load as lift_load
    from map_pipeline.launch_protection import load as launch_load
    city, lifts, launch = city_load(WORLD), lift_load(WORLD), launch_load(WORLD)

    cells = [c for r in raw for c in r['diffs']]
    positions = [tuple(c[:3]) for c in cells]
    in_city, in_lift, in_launch = city.inside(positions), lifts.inside(positions), launch.inside(positions)
    mech = {tuple(b[:3]) for n, b in launch.boxes if n == 'mechanical-cell'}

    # Blast cells: a block (not air) in the expected state that is now air or fire, at or above the street (y >= 0).
    blast = [c for c in cells if c[3] not in AIR and c[4] in BLAST_LEFT and c[1] >= 0]
    # Areas: blast cells grouped by 16 x 16 columns that touch (8-neighbour)
    cols = defaultdict(list)
    for c in blast:
        cols[c[0] >> 4, c[2] >> 4].append(c)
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
        members = [c for g in group for c in cols[g]]
        areas.append(members)

    def area_of(c, pad=6):
        for i, m in enumerate(areas):
            if len(m) < 20:
                continue
            xs = [q[0] for q in m]; zs = [q[2] for q in m]; ys = [q[1] for q in m]
            if min(xs) - pad <= c[0] <= max(xs) + pad and min(zs) - pad <= c[2] <= max(zs) + pad and min(ys) - pad <= c[1] <= max(ys) + pad:
                return i
        return None

    classified, restore, chests, city_rows = [], [], [], []
    for c in cells:
        x, y, z, exp, now, mid, be_ref, be_cur, b783 = c
        p = (x, y, z)
        be, bn = base(exp), base(now)
        cls, why = 'keep', ''
        if y < 0 and (be in CAGE_RUNTIME or bn in CAGE_RUNTIME):
            why = 'EVA cage / entry plug runtime (LCL fill, plug bridge, cage floor) in the hangar'
        elif p in boarding:
            why = f'boarding gate stairs placed by the game ({boarding[p]})'
        elif 'lift_door_interlock' in be or 'lift_door_interlock' in bn:
            why = 'lift door interlock (lift runtime)'
        elif be == 'minecraft:grass_block' and bn == 'minecraft:dirt' or be == 'minecraft:dirt' and bn == 'minecraft:grass_block':
            above = cur.state(x, y + 1, z)
            why = f'grass died or spread on a random tick (block above now {base(above)})'
        elif be == bn and be.endswith('_leaves') and area_of(c) is None:
            why = 'leaf distance update (no block lost nearby)'
        elif be == bn and be.endswith('_leaves'):
            cls, why = 'restore', 'leaf state changed by the blast (its log or neighbour leaves were blown away)'
        elif be == bn:
            why = 'state change only (doors, lamps, connections)'
        elif exp not in AIR and now in BLAST_LEFT:
            a = area_of(c)
            if p in in_city:
                # the raised tower original96/62 and its street hatch layer: the writer refuses these without
                # --allow-city-lift; the lift itself faults on a changed hatch cell, so they go to their own file
                cls = 'restore_city_lift'
                why = ('city lift hatch cover (y 80) blown away: needs --allow-city-lift' if y == 80 else
                       'raised city lift tower body blown away: needs --allow-city-lift')
            elif p in in_lift:
                why = 'inside a lift shaft or lift device cell: writer guard, list only'
            elif p in in_launch or p in mech:
                why = 'inside the launch space or a machinery cell: writer guard, list only'
            elif p in battlefield:
                why = 'battlefield fixture table cell (shown or hidden with the city), list only'
            elif any(k in be for k in KEEP_NAMES):
                why = 'door / lamp / MTR / Create / redstone block: list only'
            elif a is None:
                why = 'lost outside the blast area (not a crater), cause unknown: list only'
            else:
                cls, why = 'restore', 'blown away by the blast'
        else:
            why = 'other change, not blast damage'
        classified.append(dict(pos=[x, y, z], expected=exp, current=now, between_fights=mid, cls=cls, why=why,
                               area=area_of(c), street_pass=p in street_pass, be_ref=be_ref))
        if cls == 'restore_city_lift':
            city_rows.append([x, y, z, now, exp])
        if cls == 'restore':
            if be_ref == 'minecraft:chest':
                chests.append([x, y, z, now, exp])
            else:
                restore.append([x, y, z, now, exp])
    # block entities from the reference: TrafficCraft paint goes on the row; chests carry their snbt in the side file
    sys.path.insert(0, 'D:/eva-r66-test/ring_remove')
    from ringlib import Regions
    snaps = {r['region'][0] * 1000 + r['region'][1]: Regions(Path(r['snapshot'])) for r in raw}
    for row in restore:
        x, y, z = row[:3]
        e = snaps[(x >> 9) * 1000 + (z >> 9)].entity_at(x, y, z)
        if e is not None:
            if str(e['id']) != 'trafficcraft:colored_block_entity':
                raise SystemExit(f'{(x, y, z)}: reference block entity {e["id"]} the writer cannot give')
            row.append({'id': 'trafficcraft:colored_block_entity', 'color': int(e['color'])})
    for row in chests:
        x, y, z = row[:3]
        e = snaps[(x >> 9) * 1000 + (z >> 9)].entity_at(x, y, z)
        snbt = {k: v for k, v in e.items() if k not in ('x', 'y', 'z', 'id', 'keepPacked')}
        import nbtlib
        row.append({'id': 'minecraft:chest', 'snbt': nbtlib.Compound(snbt).snbt()})
    restore.sort(); chests.sort(); city_rows.sort()
    if any(len(r) > 5 for r in city_rows):
        raise SystemExit('a city lift row needs a block entity')
    (OUT / 'restore_rows_city_lift.json').write_text(json.dumps(city_rows), 'utf8')
    (OUT / 'restore_rows.json').write_text(json.dumps(restore), 'utf8')
    (OUT / 'restore_rows_chests.json').write_text(json.dumps(chests), 'utf8')
    (OUT / 'classified.json').write_text(json.dumps(classified), 'utf8')

    rows_all = restore + chests + city_rows
    chunks = sorted({(r[0] >> 4, r[2] >> 4) for r in rows_all})
    area_info = []
    for i, m in enumerate(areas):
        xs = [q[0] for q in m]; zs = [q[2] for q in m]; ys = [q[1] for q in m]
        mine = [r for r in rows_all if area_of(r) == i]
        area_info.append(dict(area=i, blast_cells=len(m), bbox=dict(x=[min(xs), max(xs)], y=[min(ys), max(ys)], z=[min(zs), max(zs)]),
                              rows=len(mine), by_block=Counter(base(r[4]) for r in mine).most_common()))
    summary = dict(
        differences=len(cells),
        restore_rows=len(restore), chest_rows=len(chests), city_lift_rows=len(city_rows),
        city_lift_rows_hatch_y80=sum(1 for r in city_rows if r[1] == 80),
        restore_by_block=Counter(base(r[4]) for r in rows_all).most_common(),
        restore_by_kind=Counter('leaf state' if base(r[3]) == base(r[4]) else f'{base(r[3])} -> block' for r in rows_all).most_common(),
        rows_on_street_pass_cells=sum(1 for r in rows_all if tuple(r[:3]) in street_pass),
        between_fights=Counter('intact at 10:36' if c['between_fights'] == c['expected'] else
                               'already damaged at 10:36' if c['between_fights'] == c['current'] else
                               'no copy between the fights' if c['between_fights'] is None else 'other'
                               for c in classified if c['cls'] == 'restore'),
        kept=Counter(c['why'].split(' (')[0] if 'grass' in c['why'] else c['why'] for c in classified if c['cls'] == 'keep').most_common(),
        kept_cells_by_reason_and_change=Counter((c['why'] if 'grass' not in c['why'] else 'grass died or spread', base(c['expected']), base(c['current']))
                                                for c in classified if c['cls'] == 'keep').most_common(40),
        listed_blast_like=[c for c in classified if c['cls'] == 'keep' and c['expected'] not in AIR and c['current'] in BLAST_LEFT and c['pos'][1] >= 0],
        areas=area_info, chunks=chunks, chunk_count=len(chunks),
        regions=sorted({(cx >> 5, cz >> 5) for cx, cz in chunks}),
    )
    (OUT / 'areas.json').write_text(json.dumps(summary, indent=1), 'utf8')
    brief = {k: v for k, v in summary.items() if k not in ('chunks', 'kept_cells_by_reason_and_change')}
    print(json.dumps(brief, indent=1, default=str)[:6000])


if __name__ == '__main__':
    main()
