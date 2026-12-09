"""Plan the three renovations in the inspected GeoFront save. Emits strict before/after rows, never writes a world."""
import argparse
import json
from collections import Counter
from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/'map_buildings'))
from mca import World
from canon_homes import door, stair
AIR='minecraft:air'
REG='dimensions/projectseele/geofront/region'
def m(s):return 'minecraft:'+s
def model(kind,face='north'):return f'projectseele:residential_fixture[facing={face},kind={kind}]'
class Plan:
    def __init__(self,world):
        self.world=world;self.cells={};self.tags={};self.signs=[]
    def put(self,x,y,z,s):
        self.cells[x,y,z]=s;self.tags.pop((x,y,z),None)
    def box(self,x,y,z,X,Y,Z,s):
        for xx in range(x,X+1):
            for yy in range(y,Y+1):
                for zz in range(z,Z+1):self.put(xx,yy,zz,s)
    def prop(self,x,y,z,key,d='north'):self.put(x,y,z,model(key,d))
    def doorway(self,x,y,z,face='east',kind='birch_door'):
        for dy,state in enumerate(door(kind,face)):self.put(x,y+dy,z,state)
    def furnace(self,x,y,z,face='north'):
        self.put(x,y,z,m('furnace[facing='+face+',lit=false]'))
        self.tags[x,y,z]={'id':'minecraft:furnace','snbt':'{}'}
    def bed(self,x,y,z,c='white',face='north'):
        # Position is the head. The foot is in the opposite direction.
        dx,dz={'north':(0,1),'east':(-1,0),'south':(0,-1),'west':(1,0)}[face]
        for px,pz,part in ((x,z,'head'),(x+dx,z+dz,'foot')):
            self.put(px,y,pz,m(f'{c}_bed[facing={face},occupied=false,part={part}]'))
            self.tags[px,y,pz]={'id':'minecraft:bed','snbt':'{}'}
    def futon(self,x,y,z,face):
        dx,dz={'north':(0,1),'east':(-1,0),'south':(0,-1),'west':(1,0)}[face]
        for xx,zz,part in ((x,z,'head'),(x+dx,z+dz,'foot')):
            self.put(xx,y,zz,f'projectseele:residential_futon[facing={face},occupied=false,part={part}]')
    def sign(self,x,y,z,face,lines):
        self.put(x,y,z,m(f'oak_wall_sign[facing={face},waterlogged=false]'))
        self.signs.append(dict(pos=[x,y,z],front=lines,color='black'))
    def rows(self):
        out=[]
        for pt,s in sorted(self.cells.items()):
            old=self.world.get(*pt)
            if old is None:raise ValueError(('unsaved chunk',pt))
            if old!=s:
                row=[*pt,old,s]
                if pt in self.tags:row.append(self.tags[pt])
                out.append(row)
        return out
def wing(p):
    # Two stepped elevations rise around a working fourteen-stop core.
    # West terraces face the valley. The north elevation overlooks the road.
    for y in range(133,180):
        for x in range(-68,-16):
            for z in range(765,785):
                if -45<=x<=-37 and 769<=z<=778:continue
                old=p.world.get(x,y,z)
                if (x>=-66 and 767<=z<=781) or (x==-29 and z==765):
                    if x==-29 and z==765:continue  # existing road light
                    if old!=AIR:p.put(x,y,z,AIR)
    for k in range(15):
        y=132+3*k
        west=-68+max(0,k-3); nwest=767
        north=766+max(0,k-3)
        for x in range(west,-16):
            n=nwest if x < -45 else (767 if x <=-37 else north)
            for z in range(n,785):
                if -45<=x<=-37 and 769<=z<=778:continue
                terrace=(x < -45 and x < west+2) or (x > -37 and z < north+2)
                floor='smooth_stone' if k in (0,14) or terrace else ('smooth_quartz' if z>=782 else 'birch_planks')
                p.put(x,y,z,m(floor))
                if k < 14:
                    if x==west or (x>-37 and z==north):p.prop(x,y,z,'terrace_edge')
                    elif z==n and x<=-37:p.prop(x,y,z,'stucco')
        if k==14:
            for z in range(nwest,785):p.prop(west,y+1,z,'balcony','west')
            for x in range(-36,-16):p.prop(x,y+1,north,'balcony')
            for x in range(west,-16):p.prop(x,y+1,784,'balcony','south')
            # Capped return walls follow the roofline back to the stair head.
            for z in range(north,785):p.prop(-17,y+1,z,'balcony','east')
            for x in range(west,-45):p.prop(x,y+1,nwest,'balcony')
            break
        # North-east bays.
        for x in range(-36,-16):
            for dy in (1,2):
                p.prop(x,y+dy,north+2,'slider' if (x+36)%5 in (1,3) else 'stucco')
                if (x+36)%5 in (2,4):
                    p.put(x,y+dy,north+2,m('light_blue_stained_glass_pane[east=true,north=false,south=false,waterlogged=false,west=true]'))
            p.prop(x,y+1,north,'balcony')
            if x in (-36,-31,-26,-21,-17):
                for j in range(3):
                    p.prop(x,y+j,north,'rake'+str(j) if k>=3 else 'blade')
                    p.prop(x,y+j,north+1,'blade')
        # West-facing veranda. The beam edge is truly inclined in all three meshes.
        for z in range(nwest,785):
            p.prop(west,y+1,z,'balcony','west')
            if z in (767,771,775,779,784):
                for j in range(3):
                    p.prop(west,y+j,z,'rake'+str(j) if k>=3 else 'blade','west')
                    p.prop(west+1,y+j,z,'blade','west')
            for dy in (1,2):
                p.prop(west+2,y+dy,z,'stucco')
                if z%4 in (0,1,2):
                    p.put(west+2,y+dy,z,m('light_blue_stained_glass_pane[east=false,north=true,south=true,waterlogged=false,west=false]'))
        for dy in (1,2):
            p.box(west+2,y+dy,nwest,-46,y+dy,nwest,model('stucco'))
            for xx in (-51,-50):
                p.put(xx,y+dy,nwest,m('gray_stained_glass'))
            p.box(-17,y+dy,north+2,-17,y+dy,781,model('stucco'))
            p.box(west+2,y+dy,781,-46,y+dy,781,model('stucco'))
            p.box(-36,y+dy,781,-17,y+dy,781,model('stucco'))
            # Central lobby opening towards the road, stair corridor south remains connected.
            for x in range(-45,-36):
                if x not in (-44,-43):p.prop(x,y+dy,767,'stucco')
            p.box(-46,y+dy,nwest,-46,y+dy,781,model('stucco'))
        for x in range(west+2,-16):
            p.prop(x,y+1,784,'balcony','south')
            if (x+63)%8==0:p.put(x,y+3,783,m('sea_lantern'))
        # Reachable flats along the rear gallery, with internal party walls and paired windows.
        units=[(-36,-28,north+3),(-26,-18,north+3)]
        if k!=10:
            party=(west+3-47)//2
            p.box(party,y+1,nwest+1,party,y+2,780,model('stucco'))
            units.extend(((west+3,party-1,nwest+1),(party+1,-47,nwest+1)))
        for lo,hi,zn in units:
            p.doorway(lo+2,y+1,781,'south','dark_oak_door')
            for xx in (hi-1,hi):
                if xx!=lo+2:p.put(xx,y+2,781,m('light_gray_stained_glass'))
            furnishings_z=min(zn+1,779)
            p.prop(lo+1,y+1,furnishings_z,'desk','south')
            p.prop(lo+1,y+1,furnishings_z+1,'dining_chair','north')
            p.futon(hi,y+1,furnishings_z,'east')
            p.prop(hi,y+1,780,'sink','south')
            p.put(lo+3,y+3,780,m('sea_lantern'))
        p.box(-27,y+1,north+3,-27,y+2,780,model('stucco'))
        if k in (2,5,8,12):p.prop(-24,y+1,north+1,'balcony_pot')
        if k in (3,6,9,13):p.prop(west+1,y+1,773,'balcony_pot')
        # Open access to the central staircase and all rear galleries.
        p.box(-45,y+1,779,-38,y+2,783,AIR)
    # Retain the existing public lift and stair shell and cut a two-wide ground entrance to its lobby.
    for xx in (-45,-44):
        p.box(xx,133,767,xx,134,768,AIR)
    p.prop(-46,133,767,'stucco');p.prop(-46,134,767,'stucco')
    p.sign(-46,134,766,'north',['コンフォート17','COMFORT 17','',''])
    # The lobby continues to the road path at floor height.
    for x in (-45,-44):
        for z in range(763,769):p.put(x,132,z,m('polished_andesite'))
    # Central service tower (original car, shaft and stair connections inside it).
    for xx in range(-45,-36):
        for z in range(768,779):
            if z in (768,778) or xx in (-45,-37):
                p.box(xx,175,z,xx,178,z,model('stucco'))
            p.put(xx,179,z,m('smooth_quartz'))
    for xx in (-43,-42,-41):
        p.put(xx,177,768,m('gray_stained_glass'))
    home(p)

def home(p):
    # Plan coordinates run from the entry towards the long west balcony;
    # Misato's tatami room is above the living room on the supplied plan.
    x0,z0=-46,767
    def cell(u,h,v,s):p.put(x0-u,162+h,z0+v,s)
    def prop(u,h,v,key,face='north'):cell(u,h,v,model(key,face))
    def wall(us,vs):
        for u in us:
            for v in vs:
                for h in (1,2):prop(u,h,v,'stucco')
    for u in range(1,13):
        for v in range(1,16):
            cell(u,0,v,m('birch_planks'))
            cell(u,1,v,AIR);cell(u,2,v,AIR)
            cell(u,3,v,model('stucco'))
    # Recessed entry on the return gallery. A two-block clear passage rejoins the stair landing.
    for v in range(12,17):
        for h in (1,2):p.put(-45,162+h,z0+v,AIR)
    p.doorway(-46,163,780,'east','dark_oak_door')
    p.prop(-46,164,779,'stucco')
    p.sign(-45,164,779,'east',['11-A-2','葛城','',''])
    for v in (12,13):
        for u in (1,2):cell(u,0,v,m('polished_andesite'))
    prop(1,1,12,'shoes')
    # Outer west windows open to three private balcony doors and a continuous corner veranda.
    for v in range(1,16):
        for h in (1,2):cell(13,h,v,m('light_blue_stained_glass_pane[east=false,north=true,south=true,waterlogged=false,west=false]'))
    for v in (3,7,14):p.doorway(x0-13,163,z0+v,'west','birch_door')
    for v in (1,6,10,15):prop(14,1,v,'balcony_pot')
    prop(14,1,2,'sun_lounger','west')
    # Tatami room, paper sliders, guest bedding and a desk at the window.
    for u in range(7,13):
        for v in range(1,5):prop(u,0,v,'tatami')
    wall([6],range(1,5));wall(range(7,13),[4])
    for u in (8,9,10):
        cell(u,1,4,AIR);cell(u,2,4,AIR)
    for h in (1,2):prop(11,h,4,'paper_screen')
    prop(8,1,1,'wardrobe');prop(10,1,1,'desk','south');prop(10,1,2,'dining_chair')
    p.futon(x0-7,163,z0+2,'north');prop(11,1,3,'clutter')
    # The north wall and east return form the cream L-shaped system kitchen.
    for u in range(1,6):
        for h in (1,2):prop(u,h,4,'kitchen_tiles')
    for v in (3,4):
        for h in (1,2):cell(6,h,v,AIR)
    for u,key in [(1,'fridge'),(2,'hob'),(3,'rice_counter'),(4,'dishes'),(5,'sink')]:
        prop(u,1,5,key,'south')
        prop(u,2,5,{1:'freezer_top',2:'hood',4:'plate_rack'}.get(u,'cupboard'),'south')
    p.furnace(x0-2,162,z0+5)
    prop(5,1,6,'dishes','east');prop(5,2,6,'cupboard','east')
    prop(5,1,7,'balcony_pot')
    # Pantry behind the kitchen is entered through the break at the east end.
    for u in range(2,6):prop(u,1,1,'cartons')
    prop(3,1,3,'sideboard','south')
    for u,key in [(4,'dining_left'),(3,'dining_right')]:prop(u,1,8,key)
    for u in (3,4):
        prop(u,1,7,'dining_chair','south');prop(u,1,9,'dining_chair')
    # The bird's cold store is inset between dining room and sanitary core.
    prop(10,1,7,'low_table');prop(12,1,10,'tv','east');prop(10,1,10,'sideboard')
    # Entrance corridor, independent tub, washbasin and WC.
    wall(range(2,7),[10]);wall([2,5,7],[11,12]);wall(range(3,7),[12])
    for u,v in [(3,10),(6,10),(2,11),(5,11),*((u,12) for u in range(2,8))]:
        for h in (1,2):cell(u,h,v,AIR)
    prop(3,1,11,'tub');prop(4,1,11,'washstand','east');prop(6,1,11,'wc')
    prop(6,1,9,'pen_cabin');prop(6,2,9,'cupboard')
    # Separate bedrooms beyond the living space, boxes and books where the room was used for storage.
    wall(range(2,13),[13]);wall([7],[14,15]);wall([2],[14,15])
    for u in (5,9):
        for h in (1,2):cell(u,h,13,AIR)
    for u in (6,10):
        for h in (1,2):prop(u,h,13,'paper_screen')
    p.bed(x0-3,163,z0+15,'white','south')
    prop(6,1,15,'cartons');prop(6,1,14,'desk')
    p.futon(x0-11,163,z0+15,'south');prop(8,1,15,'wardrobe')
    # Continuous back wall with new room entrance taking the east jamb.
    wall(range(1,14),[16])
    # Shared ceiling lights are in the slab, clear of the 2 m walking height.
    for u,v in [(3,8),(9,7),(9,2),(4,14),(10,14),(5,11),(2,3)]:
        cell(u,3,v,m('sea_lantern'))

def rei(p):
    x0,y0,z0=-191,102,514
    def prop(x,z,k,face='north',h=1):p.prop(x0+x,y0+h,z0+z,k,face)
    for x in range(5):
        for z in range(6):
            p.prop(x0+x,y0,z0+z,'concrete')
            for h in (1,2):
                if (x,z,h) in ((0,4,1),(0,5,2)):continue
                p.put(x0+x,y0+h,z0+z,AIR)
    for x in range(5):
        for h in (1,2):p.prop(x0+x,y0+h,z0-1,'concrete')
    for z in range(6):
        for h in (1,2):p.prop(x0+5,y0+h,z0+z,'concrete')
    for x in (1,2,3):
        for h in (1,2):prop(x,6,'curtain','north',h)
    # Cooking line inside the entry, leaving the threshold, plate and release button clear.
    prop(0,0,'rei_sink','south');prop(1,0,'rei_hob','south')
    p.furnace(x0+1,y0,z0);prop(2,0,'medicine','south')
    prop(0,3,'shoes');prop(1,5,'glasses','north')
    prop(4,1,'bandages');prop(1,2,'rei_chair','east')
    p.bed(x0+3,y0+1,z0+3,'white','north')
    prop(3,2,'rei_rail');prop(3,5,'rei_rail','south');prop(4,3,'bed_lamp','west')
    prop(3,3,'rei_pillow',h=2);prop(3,4,'rei_duvet',h=2);prop(4,5,'clutter')
    p.put(x0+2,y0+3,z0+2,m('sea_lantern'))
    p.put(x0+2,y0,z0+4,m('polished_andesite'))
    p.put(x0,y0,z0+4,m('polished_andesite'))

def ward(p):
    # Clinical bed and lobby doors stay at the medical-wing manifest's actual anchors.
    for x in range(-34,-21):
        for z in range(388,405):
            p.prop(x,-528,z,'ward_floor')
            p.prop(x,-523,z,'ward_ceiling')
            for y in range(-527,-523):
                p.put(x,y,z,AIR)
    # Sixteen metres from the lobby: a recessed patient-room entrance and a short quiet vestibule.
    for y in range(-527,-523):
        for x in range(-34,-21):
            row,step=divmod(-23-x,3)
            panel='ward_sun' if y+527 < row else ('ward_diag'+str(step) if y+527==row else 'ward_wall')
            p.prop(x,y,404,panel)
            if x not in (-32,-31):p.prop(x,y,395,'ward_wall')
        for z in range(388,405):
            p.prop(-34,y,z,'ward_wall')
            p.prop(-22,y,z,'ward_sun' if y+527 <= (z-396)*.34 else 'ward_wall')
    p.doorway(-32,-527,395,'north','birch_door');p.doorway(-31,-527,395,'north','birch_door')
    # Through-lit frosted recess in the side wall. The exposed opening is backed by a sealed light box.
    for z in range(398,404):
        for y in (-525,-524):
            p.put(-23,y,z,m('white_stained_glass'))
            p.put(-22,y,z,m('sea_lantern') if z%2==0 else m('white_concrete'))
        p.prop(-23,-526,z,'ward_wall')
    p.bed(-28,-527,401,'white','north')
    p.prop(-28,-526,401,'ward_pillow');p.prop(-28,-526,402,'ward_duvet')
    p.prop(-28,-527,400,'ward_bedrail')
    p.prop(-28,-527,403,'ward_bedrail','south')
    p.prop(-26,-527,401,'ward_stool','west')
    p.prop(-34,-526,401,'ward_outlets','east')
    for x in (-29,-28,-27):
        for z in (400,401):
            p.prop(x,-524,z,'ward_lamp')
    for x in (-31,-28,-25):p.put(x,-523,391,m('sea_lantern'))
    p.prop(-24,-527,390,'ward_stool','west')

def parking(p,root):
    for d in ('b810_comfort17_parking','b811b_c17_corner_road_OPTIONAL','b811_c17_roads'):
        for x,y,z,old,new,*extra in json.loads((root/d/'rows.json').read_text('utf8')):
            if d=='b811_c17_roads' and not (-54<=x<=-50 and 786<=z<=788):continue
            p.put(x,y,z,new)
            if extra:p.tags[x,y,z]=extra[0]
def generate(world,root):
    w=World(world/REG)
    plans={}
    for name,fn in [('b900_comfort17',wing),('b901_rei402',rei),('b902_pyramid_ward102',ward),('b903_c17_parking_access',lambda p:parking(p,root))]:
        p=Plan(w);fn(p);plans[name]=p
    # Notch the ground-floor corner around the existing road curve. The road batch owns the paving.
    facade=plans['b900_comfort17']
    for key in plans['b903_c17_parking_access'].cells:
        if key in facade.cells:
            x,y,z=key
            if not (-69<=x<=-63 and 765<=z<=768 and y<=133):raise ValueError(('unexpected shared edge',key))
            facade.cells.pop(key)
    return plans
def emit(plans,out):
    allrows={}
    for n,p in plans.items():
        folder=out/n;folder.mkdir(parents=True,exist_ok=True)
        rows=p.rows()
        for r in rows:
            xyz=tuple(r[:3])
            if xyz in allrows:raise ValueError(('overlapping batches',xyz,n,allrows[xyz]))
            allrows[xyz]=n
        (folder/'rows.json').write_text('[\n'+',\n'.join(json.dumps(r,ensure_ascii=False) for r in rows)+'\n]\n','utf8')
        (folder/'signs.json').write_text(json.dumps(p.signs,indent=2,ensure_ascii=False),'utf8')
        (folder/'entities.json').write_text('[]\n','utf8')
        print(n,len(rows),len(p.signs))
if __name__=='__main__':
    cli=argparse.ArgumentParser()
    cli.add_argument('world',type=Path);cli.add_argument('reference_batches',type=Path);cli.add_argument('output',type=Path)
    a=cli.parse_args();emit(generate(a.world,a.reference_batches),a.output)
