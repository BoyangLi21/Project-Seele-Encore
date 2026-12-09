"""Read back the three revision batches and verify beds, stove access and circulation."""
from pathlib import Path
import argparse
import json
from revision import JOBS
from plan import World, REG
from verify import route

def main(world,batches):
    r=World(world/REG);count=0;seen=set()
    for name in JOBS:
        for x,y,z,old,new,*entity in json.loads((batches/name/'rows.json').read_text('utf8')):
            assert (x,y,z) not in seen;seen.add((x,y,z))
            assert r.get(x,y,z)==new,(name,(x,y,z),r.get(x,y,z),new)
            count+=1
    for x,y,z,part,other,kind,facing in [
            (-53,163,769,'head',(-53,163,770),'apartment_futon','north'),
            (-57,163,782,'head',(-57,163,781),'apartment_futon','south'),
            (-49,163,782,'head',(-49,163,781),'apartment_bed','south'),
            (-187,103,519,'head',(-188,103,519),'steel_cot','east'),
            (-28,-527,401,'foot',(-28,-527,402),'clinical_bed','south')]:
        state=f'projectseele:{kind}[facing={facing},occupied=false,part={part}]'
        assert r.get(x,y,z)==state
        assert r.get(*other)==state.replace(part,'foot' if part=='head' else 'head')
        assert not r.block_entity(x,y,z) and not r.block_entity(*other)
    for x,y,z in [(-48,162,772),(-190,102,514)]:
        assert r.block_entity(x,y,z)=='minecraft:furnace'
    route(r,(-191,103,518),[(-190,103,518),(-189,103,515),(-189,103,518),(-190,103,517)],(-192,514,-187,519))
    route(r,(-28,-527,388),[(-31,-527,395),(-29,-527,401),(-27,-527,401),(-23,-527,403)],(-33,388,-23,403))
    route(r,(-51,163,781),[(-46,163,780),(-39,163,777),(-54,163,772),(-55,163,770),(-56,163,779),(-55,163,781),(-59,163,774)],(-61,767,-37,784))
    assert r.get(-188,103,518)=='another_furniture:brown_stool[low=false,waterlogged=false]'
    assert 'ward_door' in r.get(-23,-527,403)
    assert all('ward_lining' in r.get(-22,-527,z) for z in range(395,403))
    assert r.get(-33,-527,403).endswith('kind=ward_wall]') and r.get(-23,-526,402).endswith('kind=ward_wall]')
    assert all(r.get(x,y,404).endswith('kind=ward_wall]') for x in range(-33,-22) for y in range(-527,-523))
    assert all(r.get(-33,y,z).endswith('kind=ward_wall]') for y in range(-527,-523) for z in range(396,404))
    lamps=set()
    for x in range(-34,-21):
        for y in range(-527,-523):
            for z in range(396,405):
                block=r.get(x,y,z)
                assert not any(k in block for k in ('glass','minecraft:light[','sea_lantern','glowstone','ward_diffuser')), (x,y,z,block)
                if 'ward_lamp' in block:lamps.add((x,y,z))
    assert lamps=={(x,-525,z) for x in (-29,-28) for z in (400,401)}
    assert all(r.get(x,-526,403)=='minecraft:air' for x in range(-32,-23))
    print(f'{count} unique cells. All five bed pairs, both furnaces, and all three room routes checked.')
if __name__=='__main__':
    a=argparse.ArgumentParser();a.add_argument('world',type=Path);a.add_argument('batches',type=Path)
    args=a.parse_args();main(args.world,args.batches)
