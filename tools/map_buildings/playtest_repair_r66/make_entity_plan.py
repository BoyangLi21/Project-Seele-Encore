"""Build the vehicle entity-edit plan from the baseline (R66BASE, 11-29 14:53, plus batch 778) and the formal world now.
Reads only. Writes entity_edits.json (vehicles and leftover projectiles) and entity_edits_items_optional.json.

Vehicles: superbwarfare:*, projectseele:un_transport, boats, create contraptions (MTR trains are not entities).
  missing now        -> restore the whole baseline entity, same uuid (the NERV airport keeps placed aircraft by uuid
                        and never commissions a key twice, so a lost J-16 only comes back this way)
  moved > 0.5 / used -> replace with the baseline entity
  new since baseline -> remove (spawned during play)
Game-managed entities are left alone: projectseele:car_train_r66 (spawned from car_train_r66.json by the R66 car train),
nerv_hangar_door (re-created by the UN base with a new uuid), Units, entry plugs, launch racks, pilots (main session
resets those in code), staff, the speedboat's water bob and the un_transport R52AircraftSample field.
"""
import json, math
from pathlib import Path

HERE = Path('D:/eva-r66-test/playtest_repair_20261202')
DIM = 'dimensions/projectseele/geofront'


def vehicle(i):
    return i.startswith('superbwarfare:') or i in ('projectseele:un_transport', 'minecraft:boat', 'minecraft:chest_boat') or i.startswith('create:')


GAME_MANAGED = {'projectseele:car_train_r66', 'projectseele:nerv_hangar_door'}
PROJECTILES = {'superbwarfare:small_cannon_shell', 'superbwarfare:cannon_shell', 'superbwarfare:rpg_rocket', 'superbwarfare:missile',
               'superbwarfare:mortar_shell', 'superbwarfare:gun_grenade', 'superbwarfare:hand_grenade', 'superbwarfare:projectile'}


def main():
    now = json.loads((HERE / 'entities/now.json').read_text('utf8'))
    base = json.loads((HERE / 'entities/base.json').read_text('utf8'))
    bs = json.loads((HERE / 'entities/base_snbt.json').read_text('utf8'))
    ns = json.loads((HERE / 'entities/now_snbt.json').read_text('utf8'))
    # batch 778 removed the city Lilith from the baseline
    base = [e for e in base if not (e['id'] == 'projectseele:lilith' and abs(e['pos'][1] - 128.9) < 0.5)]
    N = {e['uuid']: e for e in now if e['rider_of'] is None}
    B = {e['uuid']: e for e in base if e['rider_of'] is None}
    plan, items = [], []
    for u, e in sorted(B.items(), key=lambda kv: kv[1]['id']):
        if not vehicle(e['id']):
            continue
        if u not in N:
            plan.append(dict(op='restore', dimension=DIM, chunk=e['chunk'], uuid=u, id=e['id'], pos=e['pos'],
                             why='placed vehicle missing now (destroyed or lost in play); whole baseline entity, same uuid',
                             snbt=bs[u]))
            continue
        n = N[u]
        d = math.dist(n['pos'], e['pos'])
        if d > 0.5 and e['id'] != 'superbwarfare:speedboat':
            if n['chunk'] != e['chunk']:
                # moved across chunks: take it out where it is and put the baseline back where it was
                plan.append(dict(op='remove', dimension=DIM, chunk=n['chunk'], uuid=u, id=e['id'], pos=n['pos'],
                                 why=f'placed vehicle moved {d:.1f} blocks into another chunk; baseline restored below'))
                plan.append(dict(op='restore', dimension=DIM, chunk=e['chunk'], uuid=u, id=e['id'], pos=e['pos'],
                                 why='baseline entity back at its placed spot', snbt=bs[u], after_remove=True))
            else:
                plan.append(dict(op='replace', dimension=DIM, chunk=n['chunk'], uuid=u, id=e['id'], pos=e['pos'], pos_now=n['pos'],
                                 why=f'placed vehicle moved {d:.1f} blocks / turret turned in play; baseline entity back', snbt=bs[u]))
    for u, n in sorted(N.items(), key=lambda kv: kv[1]['id']):
        if u in B or n['id'] in GAME_MANAGED:
            continue
        if vehicle(n['id']) and n['id'] not in PROJECTILES:
            plan.append(dict(op='remove', dimension=DIM, chunk=n['chunk'], uuid=u, id=n['id'], pos=n['pos'],
                             why='vehicle spawned during play (not in the baseline)'))
        elif n['id'] in PROJECTILES:
            plan.append(dict(op='remove', dimension=DIM, chunk=n['chunk'], uuid=u, id=n['id'], pos=n['pos'],
                             why='projectile still in flight in an unloaded chunk (fired by the player); explodes (radius 3) when its chunk loads'))
        elif n['id'] == 'minecraft:item':
            items.append(dict(op='remove', dimension=DIM, chunk=n['chunk'], uuid=u, id=n['id'], pos=n['pos'], optional=True,
                              why='dropped item from play (sugar cane that popped off); despawns 5 min after its chunk loads anyway'))
    # restore after remove for the same uuid needs the remove first; the tool's preflight runs on the world before the
    # plan, so a uuid that is removed and restored is kept as one replace when it stays in its chunk (above)
    if any(op.get('after_remove') for op in plan):
        raise SystemExit('cross-chunk move: split into two plans (remove first, then restore)')
    (HERE / 'entity_edits.json').write_text(json.dumps(plan, indent=1), 'utf8')
    (HERE / 'entity_edits_items_optional.json').write_text(json.dumps(items, indent=1), 'utf8')
    for op in plan + items:
        print(op['op'], op['id'], op['uuid'], op['pos'], op['chunk'], '-', op['why'][:90])


if __name__ == '__main__':
    main()
