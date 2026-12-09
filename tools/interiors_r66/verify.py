"""Read-only acceptance checks for strict batches and the installed GeoFront copy."""
import argparse
import json
from collections import deque
from pathlib import Path
from plan import AIR, REG, World

def walkable(state):
    if not state:
        return False
    return (state == AIR or state.startswith('minecraft:light[') or '_door[' in state or '_button[' in state or '_wall_sign[' in state
            or 'pressure_plate[' in state or ',kind=shoes]' in state)

def route(world, start, goals, bounds):
    y=start[1]
    seen={start};queue=deque(seen)
    while queue:
        x,_,z=queue.popleft()
        for xx,zz in ((x+1,z),(x-1,z),(x,z+1),(x,z-1)):
            pos=(xx,y,zz)
            if pos in seen or not (bounds[0]<=xx<=bounds[2] and bounds[1]<=zz<=bounds[3]):
                continue
            if all(walkable(world.get(xx,yy,zz)) for yy in (y,y+1)) and world.get(xx,y-1,zz) not in (None,AIR):
                seen.add(pos);queue.append(pos)
    missing=set(goals)-seen
    if missing:raise ValueError(('disconnected',start,sorted(missing)))
    return len(goals)

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('world',type=Path);parser.add_argument('batches',type=Path)
    parser.add_argument('--before',action='store_true',help='Preflight the untouched source instead of checking results')
    args=parser.parse_args()
    world=World(args.world/REG)
    checked=set()
    for name in ['b900_comfort17','b901_rei402','b902_pyramid_ward102','b903_c17_parking_access']:
        rows=json.loads((args.batches/name/'rows.json').read_text('utf8'))
        for x,y,z,before,after,*entity in rows:
            p=(x,y,z)
            assert p not in checked,('duplicate',p)
            expected=before if args.before else after
            if world.get(*p)!=expected:raise ValueError((name,p,expected,world.get(*p)))
            if entity and not args.before:
                assert world.block_entity(*p)==entity[0]['id'],('lost block entity',p)
            checked.add(p)
        print(name,len(rows))
    if args.before:
        print('All before states match',len(checked));return
    for k in range(14):
        y=133+3*k
        assert 'elevator_block' in world.get(-43,y,772)
        assert 'button' in world.get(-38,y+1,776)
        route(world,(-39,y,777),[(-39,y,782),(-30,y,782),(-36,y,782)],(-46,775,-18,784))
        west=-68+max(0,k-3)
        party=(west+3-47)//2
        starts=[-36,-26]+([west+3,party+1] if k!=10 else [])
        for lo in starts:
            assert 'half=lower' in world.get(lo+2,y,781) and 'half=upper' in world.get(lo+2,y+1,781)
    heads=[p for p in checked if (world.get(*p) or '').startswith('projectseele:residential_futon')
           and 'part=head' in world.get(*p)]
    assert len(heads)==56,len(heads)
    for x,y,z in heads:
        head=world.get(x,y,z)
        direction=head.split('facing=')[1].split(',')[0]
        dx,dz={'east':(-1,0),'north':(0,1),'south':(0,-1)}[direction]
        assert world.get(x+dx,y,z+dz)==head.replace('part=head','part=foot')
    route(world,(-51,163,781),[(-46,163,780),(-39,163,777),(-54,163,772),(-55,163,770),(-56,163,779),(-55,163,781),(-59,163,774)],(-61,767,-37,784))
    route(world,(-191,103,518),[(-190,103,518),(-189,103,515),(-189,103,517)],(-192,514,-187,519))
    route(world,(-28,-527,388),[(-31,-527,395),(-29,-527,401),(-27,-527,401)],(-33,388,-23,403))
    for x,z,y in [(-48,772,162),(-190,514,102)]:
        assert world.block_entity(x,y,z)=='minecraft:furnace'
    for x in range(-11,-7):
        for z in range(772,779):
            assert world.get(x,136,z) not in (None,AIR)
            assert all(world.get(x,y,z)==AIR for y in (137,138,139)),('parking',x,z)
    print('Fourteen lift stops, corridor and room routes, both working furnace blocks and the 4 x 7 car bay verified.')
if __name__=='__main__':main()
