"""Where the three canonical Units and their entry plugs are in the saved formal world (reads only). Writes units_report.json."""
import json, re
from pathlib import Path
import nbtlib

HERE = Path('D:/eva-r66-test/playtest_repair_20261202')
W = Path('F:/eva/artifacts/r53_repair_20261015/client/saves/HOTFIX_20261025')
D = W / 'dimensions/projectseele/geofront/data'


def U(v):
    x = 0
    for p in v:
        x = (x << 32) | (int(p) & 0xFFFFFFFF)
    h = f'{x:032x}'
    return f'{h[:8]}-{h[8:12]}-{h[12:16]}-{h[16:20]}-{h[20:]}'


def chunk_long(l):
    l &= (1 << 64) - 1
    x, z = l & 0xFFFFFFFF, l >> 32
    return [x - (1 << 32) if x >= 1 << 31 else x, z - (1 << 32) if z >= 1 << 31 else z]


def block_long(v):
    v &= (1 << 64) - 1
    x, y, z = v >> 38, v & 0xFFF, (v >> 12) & 0x3FFFFFF
    return [x - (1 << 26) if x >= 1 << 25 else x, y - (1 << 12) if y >= 1 << 11 else y, z - (1 << 26) if z >= 1 << 25 else z]


now = json.loads((HERE / 'entities/now.json').read_text('utf8'))
ns = json.loads((HERE / 'entities/now_snbt.json').read_text('utf8'))
base = json.loads((HERE / 'entities/base.json').read_text('utf8'))
N = {e['uuid']: e for e in now}
fleet = nbtlib.load(W / 'data/projectseele_eva_fleet.dat')['data']['Fleet']
routes = nbtlib.load(D / 'projectseele_nerv_routes_r52.dat')['data']
actor_chunk = {U(a['Actor']): chunk_long(int(a['Chunk'])) for a in routes['InstallationActorChunks']}
destroyed = nbtlib.load(D / 'projectseele_destroyed_entry_plugs_r31.dat')['data']
yashima = nbtlib.load(D / 'projectseele_tv_yashima_r50.dat')['data']
campaign = nbtlib.load(D / 'projectseele_tv_campaign_r24.dat')['data']
equipment = nbtlib.load(D / 'projectseele_tv_mission_equipment_r45.dat')['data']
pilot_return = nbtlib.load(D / 'projectseele_pilot_return_r39.dat')['data']
names = {0: 'EVA-00', 1: 'EVA-01', 2: 'EVA-02'}
units = []
for f in fleet:
    v = int(f['Variant']); u = U(f['Canonical']); plug = U(f['EntryPlug']) if 'EntryPlug' in f else None
    e = N.get(u)
    info = dict(unit=names[v], uuid=u, fleet_phase=str(f['Phase']), fleet_entry_plug=plug, carrier=int(f['Carrier']),
                saved_entity=None, last_actor_chunk=actor_chunk.get(u))
    if e:
        s = ns[u]
        info['saved_entity'] = dict(id=e['id'], pos=e['pos'], yaw=e['rot'][0], chunk=e['chunk'], entity_file=e['region'], rider_of=e['rider_of'],
                                    passengers=e['passengers'], health=e.get('Health'),
                                    plug_inserted=re.search(r'SeeleEntryPlugInserted: (\w+)', s).group(1))
    racks = [dict(uuid=r['uuid'], pos=r['pos'], chunk=r['chunk'], entity_file=r['region'],
                  baseline_pos=next((b['pos'] for b in base if b['uuid'] == r['uuid']), None))
             for r in now if r['id'] == 'projectseele:nerv_carrier_platform' and f'EvaVariant: {v},' in ns[r['uuid']] and r['pos'][1] > 0]
    info['surface_launch_rack'] = racks
    plugs = {}
    for k, d in destroyed.items():
        if int(d['Variant']) == v:
            plugs[str(k)] = dict(destroyed_at_tick=int(d['DestroyedAt']), position=block_long(int(d['Position'])))
    info['destroyed_entry_plugs'] = plugs
    if plug:
        info['fleet_entry_plug_saved_entity'] = (N[plug]['pos'], N[plug]['chunk'], N[plug]['region']) if plug in N else None
    units.append(info)
transports = [dict(uuid=e['uuid'], pos=e['pos'], chunk=e['chunk'], cargo=re.search(r'Cargo: (\w+)', ns[e['uuid']]).group(1), passengers=e['passengers'])
              for e in now if e['id'] == 'projectseele:un_transport']
cannon = [dict(uuid=e['uuid'], pos=e['pos'], chunk=e['chunk'], assigned=U([int(x) for x in re.search(r'AssignedEvaR52: \[I; ([^\]]+)\]', ns[e['uuid']]).group(1).split(',')]),
               note=re.search(r'ReturnNoteR66: "([^"]*)"', ns[e['uuid']]).group(1)) for e in now if e['id'] == 'projectseele:yashima_cannon_r52']
pilots = [dict(uuid=e['uuid'], pos=e['pos'], chunk=e['chunk'], rider_of=e['rider_of']) for e in now if e['id'] == 'projectseele:training_pilot']
report = dict(
    units=units, un_transports=transports, yashima_cannon=cannon, training_pilots=pilots,
    pilot_return_orders=[dict(unit=U(o['Unit']), stage=str(o['Stage']), position=block_long(int(o['Position']))) for o in pilot_return['Orders']],
    yashima_state=dict(shots=int(yashima['Shots']), generation=int(yashima['Generation']), fire_target=U(yashima['FireTargetR50'])),
    campaign=dict(active=str(campaign['Active']), completed=[str(c) for c in campaign['Completed']], phase=str(campaign['Phase'])),
    equipment_loans=[dict(item=str(l['Item']['id']), status=str(l['Status']), unit=int(l['Unit']), eva=U(l['Eva'])) for l in equipment['Loans']],
    notes=['Air-transport jobs: all COMPLETE or CANCELLED, none Carrying; every un_transport has Cargo 0b.',
           'EVA-00 and EVA-01 have no saved entity in any GeoFront or overworld entity file (searched every chunk for their uuid bytes); '
           'their uuids are only referenced by the Yashima launch racks, the Yashima cannon, the routes/air-transport/campaign data and the fleet.',
           'Log 23:33:31: Yashima shield impact on fbe61635 (EVA-00) third=true health 182 -> 0, articulated impact at (-1189, 205, -1379); '
           '23:33:49 field ejection of 66519c87 (EVA-01), plug a5390e79 landed (-1281.5, 176.2, -1453.5) and was destroyed 23:33:52; '
           '23:40:45 field ejection of b55591fa (EVA-02), plug dc23ab16 landed (174.5, 83.2, 107.5) and was destroyed 23:40:47.'])
(HERE / 'units_report.json').write_text(json.dumps(report, indent=1, ensure_ascii=False), 'utf8')
print(json.dumps(report, indent=1, ensure_ascii=False)[:6000])
