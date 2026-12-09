"""Layout revisions after batches 900–903. Read-only planner and strict map handoff preflight."""
import argparse
import json
from pathlib import Path
from plan import AIR, REG, Plan, World, emit, m


def bed(p,x,y,z,kind,direction):
    dx,dz={'east':(-1,0),'south':(0,-1),'north':(0,1)}[direction]
    for px,pz,end in ((x,z,'head'),(x+dx,z+dz,'foot')):
        p.put(px,y,pz,f'projectseele:{kind}[facing={direction},occupied=false,part={end}]')


def home(p):
    def furnish(u,h,v,kind,facing='north'):
        p.prop(-46-u,162+h,767+v,kind,facing)
    for u in range(1,13):
        for v in range(5,10):
            if (u,v)!=(2,5):furnish(u,0,v,'dining_vinyl' if u<=6 else 'lounge_carpet')
    bed(p,-53,163,769,'apartment_futon','north')
    bed(p,-57,163,782,'apartment_futon','south')
    bed(p,-49,163,782,'apartment_bed','south')
    # The hanging units form a return. The rail behind the hob sits below the hood.
    furnish(1,2,6,'utensils','west')
    furnish(10,1,1,'wardrobe','south');furnish(10,2,1,'closet_rail','south')
    furnish(8,1,1,'vanity','south');furnish(8,1,2,'vanity_chair','south')
    p.put(-56,163,769,AIR)
    furnish(9,1,7,'floor_cushions');furnish(11,1,7,'floor_cushions','east')
    furnish(9,1,10,'sideboard','north')
    for u,v in [(3,8),(9,7),(9,2),(4,14),(10,14),(5,11),(2,3)]:
        furnish(u,3,v,'stucco')
        furnish(u,2,v,'flat_lamp')
    for u,v in ((4,6),(9,1),(10,8)):
        p.put(-46-u,164,767+v,m('light[level=12,waterlogged=false]'))
    # A low television bench and corner CRT face diagonally across the gathering area.
    furnish(12,1,10,'tv','east')


def apartment(p):
    for x in range(-191,-186):
        for z in range(514,520):
            for y in (103,104):
                if (x,z,y) in ((-191,518,103),(-191,519,104)):continue
                p.put(x,y,z,AIR)
    for x in range(-191,-186):
        for z in range(514,520):
            if (x,z)!=(-190,514):p.prop(x,102,z,'slab_floor')
    # Foyer with its own threshold, kitchenette at the entry end and a clear path into the sleeping area.
    for x in (-191,-190):
        p.put(x,102,518,m('smooth_stone'))
    p.prop(-191,103,514,'rei_sink','south');p.prop(-190,103,514,'rei_hob','south')
    p.furnace(-190,102,514)
    p.prop(-187,103,518,'shoes','east')
    # Look towards the blue curtain: headboard to the left, low chest beyond the foot, fridge on return.
    bed(p,-187,103,519,'steel_cot','east')
    p.prop(-187,104,519,'hanger')
    p.prop(-190,103,519,'glasses')
    p.prop(-191,103,517,'medicine','east')
    p.prop(-191,103,515,'bandages','east')
    p.put(-188,103,518,'another_furniture:brown_stool[low=false,waterlogged=false]')
    p.prop(-189,105,516,'concrete')
    p.prop(-188,104,514,'flat_lamp')
    p.put(-188,104,518,m('light[level=12,waterlogged=false]'))
    p.put(-190,104,515,m('light[level=10,waterlogged=false]'))
    # Carry the exposed slab and shutter wall through the entire window bay.
    for x in range(-191,-186):
        for y in (103,104):
            p.prop(x,y,520,'curtain' if -189<=x<=-188 else 'concrete')


def ward(p):
    for x in range(-33,-22):
        for z in range(396,404):
            for y in range(-527,-523):
                p.put(x,y,z,AIR)
    # A thin lining leaves the public access gallery clear beside the ward door.
    for z in range(396,404):
        for y in range(-527,-523):
            p.prop(-22,y,z,'ward_lining','west')
            p.prop(-23,y,z,'ward_wall')
    p.doorway(-23,-527,403,'east','iron_door')
    for y in (-527,-526):
        pos=(-23,y,403);p.put(*pos,p.cells[pos].replace('minecraft:iron_door','projectseele:ward_door'))
    # Ward leaves open by hand; keep the floor level at both sides of the jamb.
    p.prop(-34,-526,401,'ward_wall')
    for z in range(396,404):
        for y in range(-527,-523):p.prop(-33,y,z,'ward_wall')
        for x in range(-32,-23):p.prop(x,-524,z,'ward_ceiling')
    for x in range(-33,-22):
        for y in range(-527,-523):p.prop(x,y,404,'ward_wall')
    # Rear left gallery joins the public lobby, the original doors remain a second exit.
    for y in (-527,-526):
        p.put(-23,y,395,AIR)
        p.prop(-22,y,395,'ward_lining','west')
    for z in (399,400):p.prop(-24,-526,z,'ward_service','west')
    bed(p,-28,-527,402,'clinical_bed','south')
    p.prop(-29,-527,402,'visitor_seat','east')
    # Rectangular recessed ceiling light aligned to bed centre. Eliminate the long bank of luminous blocks.
    for z in (400,401):
        for x in (-29,-28):p.prop(x,-525,z,'ward_lamp')



JOBS={'b904_c17_interior':home,'b905_rei_interior':apartment,'b906_ward_interior':ward}


def generate(world):
    plans={}
    for name,fn in JOBS.items():
        p=Plan(world);fn(p);plans[name]=p
    return plans


def preflight(formal,old_batches,plans):
    """Read formal save, overlay only outstanding 900–903 rows and prove each revision's before state."""
    prior={}
    for folder in ('b900_comfort17','b901_rei402','b902_pyramid_ward102','b903_c17_parking_access'):
        for x,y,z,a,b,*_ in json.loads((old_batches/folder/'rows.json').read_text('utf8')):
            prior[x,y,z]=(a,b)
    for name,p in plans.items():
        current=pending=0
        for x,y,z,old,new,*_ in p.rows():
            pt=(x,y,z);actual=formal.get(*pt)
            if actual==old:current+=1
            elif prior.get(pt)==(actual,old):pending+=1
            else:raise ValueError(('unexpected formal block',pt,actual,old))
        print(name,'direct before matches',current,'after prior batches',pending)


if __name__=='__main__':
    cli=argparse.ArgumentParser()
    for key in ('v1_world','formal_world','batches','output'):cli.add_argument(key,type=Path)
    args=cli.parse_args()
    plans=generate(World(args.v1_world/REG))
    preflight(World(args.formal_world/REG),args.batches,plans)
    emit(plans,args.output)
