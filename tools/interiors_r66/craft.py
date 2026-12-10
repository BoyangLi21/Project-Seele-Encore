"""Original geometry for the residential and recovery rooms. Dimensions in sixteenths of a block."""
from pathlib import Path
import json, math
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / 'src/main/resources/assets/projectseele'
MODELS = ASSETS / 'models/block/residence'
TEX = 'projectseele:block/residence_atlas'
COLORS = {
    'plaster':'e0d4be','ivory':'e3d7a9','enamel':'c9d6cd','lacquer':'614439',
    'wood':'9c7147','oak':'bd965b','edge':'76563c','tatami':'98975e',
    'steel':'849196','pipe':'3c4248','black':'322e32','lilac':'b8b1c8',
    'ceramic':'ede7d9','linen':'d6d8d2','fold':'a6b6c0','teal':'6c8f96',
    'rust':'975847','clay':'b47c67','trim':'d4ae92','cement':'868783',
    'curtain':'495b79','light':'f4f1c9','blue':'6d83a0','gold':'b28c48',
    'red':'a14134','amber':'b48a48','leaf':'48624b','olive':'697e49',
    'soil':'4e4039','paper':'ded5b8','label':'eee4ce','green':'496c56',
    'wall':'bccbcb','tile':'b7c2c6','shadow':'788f9d','rose':'ba9492',
    'lens':'9fb4ae','ink':'4b555a','cork':'aa8b69','pillow':'e7e1d4',
    'sky':'bad5de','denim':'535569','blood':'823d3d','rubber':'53524b',
    'panel':'c7b69c','rice':'e8dabb','broth':'a67c45','scrub':'729597',
    'stain':'9a796d','mirror':'b8cccd','foil':'9ba4a0','chalk':'f3e8cf','backsplash':'d9ca9f'
}
COLORS.update(iron='34373c', hospital='566b70', cuff='e2e8dd', blanket='92aba1', seat='624f43',
              wire='cca445', tabletop='a58555', burgundy='74434d', vinyl='b99872', carpet='af9191', slab='8a8382')
NAMES=list(COLORS)
GEO={}
def atlas():
    img=Image.new('RGB',(256,256)); rng=np.random.default_rng(1702)
    for i,(mat,h) in enumerate(COLORS.items()):
        c=np.array(list(bytes.fromhex(h)))
        y,x=np.mgrid[:32,:32]
        v=rng.normal(0,1.3,(32,32))
        if mat in ('wood','oak','edge','lacquer'): v+=2*np.sin(x*.67+np.sin(y/10)) + (x%11==0)*-3
        if mat in ('linen','fold','pillow','curtain','denim'): v+=(x%3==0)*2-(y%4==1)*1.8
        if mat=='tatami': v+=(y%3==0)*8-(x%4==0)*4; v[:,:2]-=15
        if mat=='backsplash': v[(y%8==0)|(x%8==0)]-=36
        if mat in ('cement','clay','tile','wall'): v+=rng.normal(0,2,(32,32)); v[:1,:]-=9;v[:,:1]-=8
        if mat=='carpet':v+=rng.normal(0,2.6,(32,32))+(x%2==0)*1.2
        if mat=='slab':
            v+=2.3*np.sin(x*.20+y*.13)+1.4*np.cos(y*.23);v[0,:]-=19;v[:,0]-=16
        if mat=='vinyl':v+=1.4*np.sin(x*.14+y*.12)
        if mat=='cement':
            for xx in (5,27):
                for yy in (5,27): v[yy:yy+2,xx:xx+2]-=22
        if mat=='label':
            for yy in (6,10,15,20): v[yy:yy+2,5:24]-=45
        img.paste(Image.fromarray(np.uint8(np.clip(c+v[:,:,None],0,255))),((i%8)*32,(i//8)*32))
    return img

def face(m, pts):
    GEO[name].append((m,np.array(pts,float)))
def solid(verts,faces,m):
    center=np.mean(verts,axis=0)
    for f in faces:
        pts=np.asarray([verts[i] for i in f],float)
        if np.dot(np.cross(pts[1]-pts[0],pts[2]-pts[0]),pts.mean(axis=0)-center)<0: pts=pts[::-1]
        face(m,pts)
def box(x,y,z,X,Y,Z,m):
    assert X>x and Y>y and Z>z,(name,x,y,z,X,Y,Z)
    solid([(a,b,c) for a in (x,X) for b in (y,Y) for c in (z,Z)],
          [(0,1,3,2),(4,6,7,5),(0,4,5,1),(2,3,7,6),(0,2,6,4),(1,5,7,3)],m)
def beam(a,b,r,m,segments=5):
    a=np.array(a,float); b=np.array(b,float); v=b-a; v/=np.linalg.norm(v)
    u=np.cross(v, [0,1,0] if abs(v[1])<.9 else [1,0,0]);u*=r/np.linalg.norm(u)
    w=np.cross(v,u)
    ring=[u*math.cos(i*math.tau/segments)+w*math.sin(i*math.tau/segments) for i in range(segments)]
    for i in range(segments):
        j=(i+1)%segments
        face(m,[a+ring[i],a+ring[j],b+ring[j],b+ring[i]])
        face(m,[a,a+ring[j],a+ring[i]])
        face(m,[b,b+ring[i],b+ring[j]])
def vessel(x,y,z,profile,m,n=10):
    rings=[[(x+r*math.cos(-i*math.tau/n),y+h,z+r*math.sin(-i*math.tau/n)) for i in range(n)] for h,r in profile]
    for i in range(n):
        j=(i+1)%n
        for lo,hi in zip(rings,rings[1:]):face(m,[lo[i],lo[j],hi[j],hi[i]])
        face(m,[(x,y+profile[-1][0],z),rings[-1][i],rings[-1][j]])
        face(m,[(x,y+profile[0][0],z),rings[0][j],rings[0][i]])
def bottle(x,y,z,r,h,m='green'):
    vessel(x,y,z,[(0,r*.92),(h*.06,r),(h*.65,r),(h*.8,r*.46),(h,r*.46)],m)
    vessel(x,y+h*.2,z,[(0,r*1.015),(h*.29,r*1.015)],'label')
    vessel(x,y+h,z,[(0,r*.52),(.24,r*.52)],'foil')
def can(x,y,z,r=1,h=3):
    vessel(x,y,z,[(0,r*.86),(.18,r),(h-.2,r),(h,r*.86)],'amber')
    vessel(x,y+.6,z,[(0,r*1.01),(.8,r*1.01)],'ivory')
    vessel(x,y+h,z,[(0,r*.9),(.1,r*.9)],'foil')
    box(x-.24,y+h+.08,z-.32,x+.24,y+h+.14,z+.25,'ink')
def dish(x,y,z,r,m='ceramic'):
    vessel(x,y,z,[(0,r*.44),(.18,r*.55),(.58,r),(.7,r)],m,12)
def bowl(x,y,z,r):
    vessel(x,y,z,[(0,r*.4),(.28,r*.47),(1,r*.86),(1.45,r)],'ceramic',12)
    vessel(x,y+1.46,z,[(0,r*.82),(.07,r*.82)],'broth',12)
def unit(n):
    global name
    name=n;GEO[n]=[]
def cloth(x,y,z,X,Z,m,ampl=.5):
    # Shared vertices give the blanket a continuous rippled silhouette.
    cols,rows=8,8
    def v(i,j):
        wave=.50*math.sin(i*1.5+j*.6)+.36*math.cos(j*1.7-i*.3)
        return [x+(X-x)*i/cols,y+ampl*wave,z+(Z-z)*j/rows]
    for i in range(cols):
        for j in range(rows):
            a,b,c,d=v(i,j),v(i,j+1),v(i+1,j+1),v(i+1,j)
            face(m,[a,b,d]);face(m,[b,c,d])
    for side in [0,cols]:
        for j in range(rows):
            a,b=v(side,j),v(side,j+1)
            q=[a,[a[0],y-1.1,a[2]],[b[0],y-1.1,b[2]],b]
            face(m,q if side==cols else q[::-1])
def furniture():
    for n in ['stucco','salmon','concrete','tatami','ward_wall','ward_floor','ward_shade','ward_sun','ward_ceiling']:
        unit(n); box(0,0,0,16,16,16,dict(stucco='plaster',salmon='clay',concrete='cement',tatami='tatami',ward_wall='wall',ward_floor='tile',ward_shade='shadow',ward_sun='ivory',ward_ceiling='shadow')[n])
    for key in ('ward_diag0','ward_diag1','ward_diag2'):
        unit(key);box(0,0,0,16,16,16,'wall')
    unit('terrace_edge');box(0,0,0,16,3.1,16,'cement');box(0,3.1,0,16,16,16,'clay')
    unit('kitchen_tiles');box(0,0,0,16,16,16,'backsplash')
    unit('hood')
    bottom=[(.6,5.5,3),(15.4,5.5,3),(15.4,5.5,15.8),(.6,5.5,15.8)]
    top=[(3.8,10.6,8.7),(12.2,10.6,8.7),(12.2,10.6,15.8),(3.8,10.6,15.8)]
    solid(bottom+top,[(0,1,2,3),(4,5,6,7),(0,1,5,4),(1,2,6,5),(2,3,7,6),(3,0,4,7)],'steel')
    box(3.8,10.6,8.7,12.2,16,15.8,'steel');box(1,5.25,3.2,15,5.51,15.4,'ink')
    for k in range(3):
        unit('rake'+str(k)); a=k*16/3;b=(k+1)*16/3
        # Thin partition blade cut by one continuous three-rise/one-run plane.
        if k==2:b-=.015
        pts=[(x,y,z) for x in (5.8,10.2) for y,front in ((0,a),(16,b)) for z in (front,16)]
        solid(pts,[(0,1,3,2),(4,6,7,5),(0,4,5,1),(2,3,7,6),(0,2,6,4),(1,5,7,3)],'clay')
        face('trim',[(5.8,0,a-.035),(5.8,16,b-.035),(10.2,16,b-.035),(10.2,0,a-.035)])
    unit('blade');box(5.8,0,0,10.2,16,16,'clay')
    unit('balcony');box(0,0,4,16,12,8,'clay');box(0,11.5,3.6,16,12.6,8.4,'trim')
    unit('slider');box(0,0,6,16,1,8,'pipe');box(0,15,6,16,16,8,'pipe')
    for x in (.2,14.8):box(x,0,6,x+1,16,8,'steel')
    # An open window with a slim transom. Glass is represented by the vanilla panes in alternating bays.
    unit('paper_screen');box(0,0,7,16,16,8,'paper')
    for x in (0,7.6,15.2):box(x,0,6.5,x+.8,16,7,'wood')
    for y in (0,5,10,15):box(0,y,6.4,16,y+.7,7,'wood')
    unit('balcony_pot');vessel(8,0,8,[(0,2),(4,3),(4.6,3.2)],'clay')
    for t in range(9):
        a=t*2.4; tip=(8+3.8*math.cos(a),7+t*.76,8+3.8*math.sin(a))
        beam((8,4,8),tip,.14,'edge')
        x,y,z=tip
        for j in (-1,1):
            q=[(x-1.3,y-1.5,z),(x+j*2,y+.9,z+.7),(x,y+2,z)]
            face('olive' if t%2 else 'leaf',q);face('leaf',q[::-1])
    unit('sun_lounger');box(2,4,1,14,5,15,'wood');box(2.4,5,1,13.6,6,15,'ivory')
    for x in (3,12):
        beam((x,0,2),(x,4,4),.4,'steel');beam((x,0,14),(x,4,12),.4,'steel')
    unit('dining_chair');box(2.5,6.7,3,13.5,8,13,'oak')
    for x in (3.3,12.7):
        beam((x,0,3),(x,7.3,4),.6,'wood');beam((x,0,13),(x,15,12.8),.6,'wood')
    box(3,10.6,12.1,13,14.5,13.4,'oak')
    for n in ['dining_left','dining_right','low_table']:
        unit(n);h=5 if n=='low_table' else 11
        box(0,h-1.1,.5,16,h,15.5,'oak' if h==11 else 'lacquer')
        for x in ((1.3,) if n=='dining_left' else (13.2,) if n=='dining_right' else (1.3,13.2)):
            for z in (2,12):box(x,0,z,x+1.4,h-1,z+1.7,'wood')
        if n=='dining_left':
            box(4,h,5,11,h+.35,10,'lacquer');bottle(6,h+.35,7.8,.83,2.5,'black');vessel(9,h+.35,7,[(0,.65),(1.5,.68)],'ceramic')
            dish(11,h,12,1.8)
        elif n=='dining_right':
            bowl(4,h,6,1.8);can(11,h,10,.76,2.4);beam((4,h+.8,12),(10,h+.8,11.1),.13,'edge')
        else: dish(5,h,8,2.7);vessel(11,h,10,[(0,.7),(2,.8)],'amber')
    for n in ['sink','hob','rice_counter','dishes','rei_sink','rei_hob']:
        unit(n);age=n.startswith('rei');c='enamel' if age else 'ivory'
        box(.2,.4,2,15.8,10.9,15.8,c);box(0,10.9,1.7,16,11.5,16,'steel')
        for x in (1,8.2):
            box(x,1.5,1.65,x+6.7,10.1,2,c);box(x+4.1,7.9,1.25,x+5.8,8.4,1.67,'pipe')
        if n in ('sink','rei_sink'):
            box(2.5,11.51,5,12,11.6,13,'ink');box(3.4,11.61,5.9,11.1,11.7,12.1,'steel')
            for a,b in [((11,11.5,14),(11,15.1,14)),((11,15.1,14),(9,15.1,12)),((9,15.1,12),(9,14.1,12))]:beam(a,b,.32,'foil')
        elif n in ('hob','rei_hob'):
            for x,z in [(4.5,7),(11.3,10.5)]:
                vessel(x,11.5,z,[(0,2.15),(.25,2.15)],'black')
                for a in (0,math.pi/2):
                    beam((x-2.65*math.cos(a),12,z-2.65*math.sin(a)),(x+2.65*math.cos(a),12,z+2.65*math.sin(a)),.18,'pipe')
            for x in (4,8.5,12):box(x,8.2,1.1,x+1.1,9.2,1.7,'black')
        elif n=='rice_counter':
            vessel(8,11.5,9,[(0,2.4),(.4,3.1),(2.7,3),(3.5,2.5)],'ceramic');box(6.8,15.05,8,9.2,15.6,9,'pipe')
        else:
            for j in range(3):dish(5,11.5+j*.45,8,2.9)
            bowl(11,11.5,11,2.2)
    unit('cupboard');box(0,6,7,16,16,16,'ivory')
    for x in (.5,8.2):box(x,6.3,6.6,x+7.3,15.6,7,'panel');box(x+3,7,6.2,x+4.1,7.6,6.7,'pipe')
    unit('plate_rack')
    for y in (5.8,10.6,15.4):box(0,y,7,16,y+.55,16,'ivory')
    for x in (.25,15.25):box(x,5.8,7,x+.5,16,16,'wood')
    for y in (6.5,11.3):
        for x in (4.1,11.4):
            for j in range(3):dish(x,y+j*.55,11,2.1)
    unit('fridge');box(.8,0,2,15.2,16,15.5,'enamel');box(1,1,1.5,15,15.2,2,'enamel')
    box(1.8,9.3,.95,2.4,14.6,1.7,'steel')
    unit('freezer_top');box(.8,0,2,15.2,7.4,15.5,'enamel');box(1,.5,1.45,15,7.2,2,'enamel')
    box(2,7.5,3,14,13.9,14.2,'ceramic');box(3,8.3,2.7,11,13.1,3,'black');box(12.1,10,2.65,13,11.7,3,'steel')
    unit('pen_cabin');box(.2,0,1.3,15.8,16,16,'enamel');box(1,1,1,15,15,1.4,'steel')
    box(2.5,2,.8,13.5,13.4,1.1,'teal');box(3.6,3,.65,12.4,11,.81,'ink')
    box(3.7,12,.5,8,12.8,.82,'ivory');box(13.5,7,.3,14.3,11,1,'pipe')
    unit('tv');box(1,0,3,15,5,15,'wood');box(2,5,4,14,13.8,14,'pipe')
    box(2.6,5.8,3.5,11.8,13,4,'black');box(3.3,6.5,3.35,11.2,12.2,3.55,'teal')
    for y in (7,10):box(12.3,y,3.6,13.2,y+.7,4,'foil')
    unit('sideboard');box(.3,0,3,15.7,9,15,'wood');box(.05,9,2.5,15.95,9.6,15.6,'edge')
    for j in range(5):bottle(2.3+2.7*j,9.6,7+j%2*2,.65+(j%2)*.15,2.5+j%3,'green' if j%2 else 'amber')
    unit('washstand');box(1,0,5,15,10.8,16,'enamel');vessel(8,10.7,9,[(0,3.5),(.9,5), (1.2,5.1)],'ceramic')
    box(3,12,15,13,16,15.7,'mirror')
    unit('tub');box(0,1,0,16,7,16,'ceramic');box(1,7,1,15,7.2,15,'teal')
    unit('wc');vessel(8,0,7,[(0,2.6),(4,2.3),(6,4),(7,4.1)],'ceramic');box(3,5,12,13,12,15,'ceramic')
    unit('desk');box(.5,10,5,15.5,11.2,15.6,'wood')
    for x in (1,13.8):box(x,0,6,x+1.1,10,15,'edge')
    box(2,11.2,9,5.8,14.5,10,'lacquer');box(2.5,11.6,8.8,5.3,14,9,'mirror')
    beam((13,11.2,13),(12,15,10),.24,'pipe');vessel(11.8,14.5,9.5,[(0,1.4),(.9,.6)],'pipe')
    unit('wardrobe');box(.4,0,4,15.6,16,16,'lacquer')
    for y in (1,4):box(1,y,3.7,15,y+2.5,4,'wood');box(6.5,y+1,3.2,9.5,y+1.6,3.7,'pipe')
    for i,c in enumerate(['denim','ivory','red','linen']):box(2+i*2.9,7.5-i%2,3.8,4+i*2.9,15.3,5.6,c)
    unit('futon_head');box(1,.2,0,15,1.45,16,'linen');cloth(1.1,2,0,14.9,16,'linen',.46);box(3,2.1,9.7,13,3.7,15.4,'pillow')
    unit('futon_foot');box(1,.2,0,15,1.5,16,'linen');cloth(.6,2,0,15.4,16,'fold',.88)
    unit('cartons')
    for x,z,a,c in [(1,1,6,'cork'),(8,3,6.4,'paper'),(3,8,7,'cork')]:
        box(x,0,z,x+a,4.8,z+a,c);box(x+a*.48,4.8,z,x+a*.62,5,z+a,'label')
        box(x+1.3,1.4,z-.03,x+3.8,3,z,'label')
    unit('clutter');can(4,0,5);can(8,0,3,.75,2.7);bottle(12,0,10,.9,4.4,'amber');box(2,.05,9,7,.3,14,'label')
    unit('shoes')
    for x in (4.4,9.2):
        box(x,0,6,x+2.65,1.5,12,'rubber');box(x+.15,1,6.2,x+2.5,2.3,10,'linen')
    unit('ward_bedrail')
    for x in (1.7,14.3):
        beam((x,.2,13),(x,12.7,13),.42,'steel')
    for y in (4,11.9):beam((1.7,y,13),(14.3,y,13),.46,'steel')
    for x in (4.5,8,11.5):beam((x,4,13),(x,12,13),.25,'steel')
    unit('ward_stool')
    for x in (3.5,11):beam((x,0,4),(x+1,6.8,5),.4,'steel');beam((x,0,12),(x+1,6.8,11),.4,'steel')
    box(2.6,6.4,2.6,13.4,7.7,13.4,'blue')
    unit('ward_lamp');box(0,14.4,0,16,16,16,'steel');box(0,14.1,0,16,14.5,16,'light')
    unit('ward_outlets');box(.8,7.2,14.8,15.2,9.5,16,'ceramic')
    for x in (2,5,12):box(x,7.8,14.55,x+.8,8.8,14.8,'ink')
    unit('glasses');box(.8,.4,2,15.2,11.1,15.5,'lacquer');box(.5,11.1,1.7,15.5,11.7,15.6,'wood')
    for y in (1.3,4.6,7.9):
        box(1.3,y,1.65,14.7,y+2.7,2,'edge');box(7,y+1.1,1.1,9,y+1.65,1.65,'pipe')
    box(1.7,11.7,4,10.3,12.15,8.1,'black');box(2,12.15,4.2,10,12.32,7.9,'denim')
    box(1.8,12.1,8.08,10.2,13.75,8.45,'black')
    for i,cx in enumerate((4.04,7.85)):
        ring=[(cx+1.58*math.cos(t*math.tau/10),12.67+.13*i+.16*math.cos(t*math.tau/10),5.85+.91*math.sin(t*math.tau/10)) for t in range(10)]
        for j in range(10):beam(ring[j],ring[(j+1)%10],.12,'gold',4)
        beam(ring[5 if i==0 else 0],(cx+(-1.15 if i==0 else 1.45),12.98,7.65),.12,'gold',4)
    beam((5.52,12.76,5.8),(6.33,12.91,5.7),.13,'gold',5)
    for j in range(2):box(11,11.7+j*.38,9,14.3,12+j*.38,13,'paper')
    unit('medicine');box(1,0,1.5,15,13.2,15.3,'enamel');box(1.4,.6,1.1,14.6,12.8,1.6,'steel');box(2,7.5,.7,2.8,11.3,1.2,'pipe')
    for x,z,h in [(9,6,2.5),(12,9,2),(8,11,2)]:
        bottle(x,13.2,z,.7,h,'amber')
    vessel(4.6,13.2,9,[(0,.9),(2.6,1.1)],'ceramic')
    cloth(11,8.3,.25,14.2,1.15,'linen',.35)
    unit('rei_chair')
    for x in (3.2,12.8):
        beam((x,.2,2),(x,8,12),.34,'pipe');beam((x,.2,13.4),(x,14.5,3.7),.34,'pipe')
    box(2.8,6.6,3.2,13.2,7.5,12.5,'wood');box(3.4,10.6,3.5,12.6,14,4.2,'edge')
    unit('curtain')
    for i in range(8):
        a=10.7+1.2*math.cos(i*math.pi*.65);bb=10.7+1.2*math.cos((i+1)*math.pi*.65)
        q=[(i*2,0,a),((i+1)*2,0,bb),((i+1)*2,16,bb),(i*2,16,a)]
        face('curtain',q);face('curtain',q[::-1])
    unit('rei_rail')
    for x in (1,15):beam((x,.1,13.1),(x,14.2,13.1),.48,'pipe')
    beam((1,14.2,13.1),(15,14.2,13.1),.48,'pipe')
    for x in (4.3,8.1,11.6):beam((x,5.3,13.1),(x,14.2,13.1),.31,'pipe')
    unit('bed_lamp');box(10,0,8,14,2.4,13,'pipe')
    beam((12,2,10),(12,11.6,13),.36,'pipe');beam((12,11.6,13),(7,15,9),.37,'pipe')
    vessel(7,13.5,8.6,[(0,1.5),(1.2,.95)],'ink')
    unit('bandages');box(3,.2,4.4,12.8,3.2,12.7,'paper')
    for j in range(4):
        cloth(4+j*.75,3.7+j*.23,5,10.1+j*.8,11.5,'linen' if j%2 else 'pillow',.36)
    box(8.5,4.75,7.7,10.2,4.87,9.4,'blood')
    unit('hanger');beam((8,13.1,8),(8,16,8),.19,'pipe')
    for j in range(12):
        a=j*math.tau/12; b=(j+1)*math.tau/12
        pt=lambda a:(8+3*math.cos(a),12.6,8+3*math.sin(a))
        beam(pt(a),pt(b),.18,'steel')
        if j%3==0:
            x,y,z=pt(a);beam((x,y,z),(x,y-1,z),.12,'steel')
            cloth(x-.6,y-2,z-.15,x+.7,z+.45,'linen',.24)
    hanger=GEO['hanger'][:]
    for key,material in [('rei_pillow','linen'),('rei_duvet','fold'),('ward_pillow','pillow'),('ward_duvet','linen')]:
        # Anchored in the air cell over a functioning vanilla bed, whose top is at 9/16.
        unit(key)
        cloth(-.2,-6.30,.04,16.2,15.96,material,.45 if 'ward' in key else .85)
        for side in (-.2,16.2):
            for i in range(8):
                a=i*2;b=a+2
                hem=lambda z:-8.2-.75*math.cos(z*.65)
                pts=[(side,-6.7,a),(side,-6.7,b),(side,hem(b),b),(side,hem(a),a)]
                face(material,pts if side<0 else pts[::-1])
        if 'pillow' in key:
            box(2,-5.9,.5,14,-4.4,5.8,'pillow')
        if key=='rei_pillow':
            GEO[key].extend(hanger)
            cloth(2.1,-4.12,1.7,10.4,5.0,'paper',.20)
            box(7,-3.9,2.2,8.2,-3.77,2.8,'blood')
        if key=='rei_duvet':
            cloth(1.1,-5.35,7,9.4,12.4,'denim',.65)
def export():
    # The Lilith-level copy of Rei's room (owner 2026-12-10) has neither the commander's broken glasses nor blood:
    # the same chest of drawers without the case and glasses on top; Rei's cot and the bandage box without blood.
    GEO['dresser']=[(m,p) for m,p in GEO['glasses'] if p[:,1].max()<=12.15]
    GEO['steel_cot_clean_head']=[(m,p) for m,p in GEO['steel_cot_head'] if m!='blood']
    GEO['lab_bandages']=[(m,p) for m,p in GEO['bandages'] if m!='blood']
    outdir=ASSETS/'textures/block';outdir.mkdir(exist_ok=True,parents=True)
    # Direct reference from the active commander skin: dark red near the bridge, warm rose at the temples.
    lens=Image.new('RGBA',(64,32))
    for x in range(64):
        edge=abs((x+.5)/32-1)**.85
        for y in range(32):
            glint=max(0,1-abs(y-7-.22*x)/2)*.16
            rgb=np.array((144,49,32))*(1-edge)+np.array((214,108,98))*edge
            lens.putpixel((x,y),(*map(int,rgb*(1-glint)+np.array((244,190,145))*glint),161))
    lens.save(outdir/'residence_spectacle_glass.png')
    atlas().save(outdir/'residence_atlas.png',optimize=True)
    MODELS.mkdir(parents=True,exist_ok=True)
    (MODELS/'surfaces.mtl').write_text('newmtl finish\nKa 0 0 0\nKd 1 1 1\nmap_Kd '+TEX+'\n',encoding='ascii')
    (MODELS/'lenses.mtl').write_text('newmtl finish\nKa 0 0 0\nKd 1 1 1\nmap_Kd projectseele:block/residence_spectacle_glass\n',encoding='ascii')
    mesh_only={'steel_cot_head','steel_cot_foot','steel_cot_clean_head','clinical_bed_head','clinical_bed_foot','spectacle_lenses','apartment_futon_head','apartment_futon_foot','apartment_bed_head','apartment_bed_foot'}
    variants={}
    for key,faces in GEO.items():
        lines=['mtllib surfaces.mtl','o '+key,'usemtl finish']
        verts={}; uvs={}; fs=[]
        for material,pts in faces:
            i=NAMES.index(material); tx=i%8;ty=i//8
            norm=np.abs(np.cross(pts[1]-pts[0],pts[2]-pts[0]))
            axes=[(2,1),(0,2),(0,1)][int(np.argmax(norm))]
            xy=pts[:,axes]; uv=(xy-xy.min(axis=0))/np.maximum(.000001,xy.max(axis=0)-xy.min(axis=0))
            ids=[]
            for point,(u,v) in zip(pts,uv):
                pos=tuple(round(t/16,6) for t in point)
                tex=(round((tx+.025+u*.95)/8,6),round((ty+.025+(1-v)*.95)/8,6))
                if key=='spectacle_lenses':
                    tex=(round(max(.01,min(.99,(point[0]-6.66)/2.69)),6),
                         round(max(.01,min(.99,(point[1]-12.5)/.65)),6))
                ids.append((verts.setdefault(pos,len(verts)+1),uvs.setdefault(tex,len(uvs)+1)))
            fs.append('f '+' '.join('%d/%d'%z for z in ids))
        lines+=['v '+' '.join(map(str,v)) for v in verts]+['vt '+' '.join(map(str,v)) for v in uvs]+fs
        if key=='spectacle_lenses':lines[0]='mtllib lenses.mtl'
        (MODELS/(key+'.obj')).write_text('\n'.join(lines)+'\n',encoding='ascii')
        if len(faces)==6 and len({m for m,pts in faces})==1 and all(np.all((pts==0)|(pts==16)) for m,pts in faces):
            # Native full-block faces get vanilla neighbor culling, UV orientation and light sampling.
            index=NAMES.index(faces[0][0]);u=(index%8)*2;v=(index//8)*2
            cube={d:{'uv':[u+.05,v+.05,u+1.95,v+1.95],'texture':'#finish','cullface':d}
                  for d in ('down','up','north','south','west','east')}
            model={'textures':{'particle':TEX,'finish':TEX},'elements':[{'from':[0,0,0],'to':[16,16,16],'faces':cube}]}
        else:
            model=dict(loader='forge:obj',model='projectseele:models/block/residence/'+key+'.obj',automatic_culling=False,shade_quads=True,flip_v=False,textures={'particle':TEX})
        if key=='glasses':
            model={'loader':'forge:composite','textures':{'particle':TEX},'children':{
                'cabinet':model,'lenses':{'loader':'forge:obj','model':'projectseele:models/block/residence/spectacle_lenses.obj',
                'render_type':'minecraft:translucent','automatic_culling':False,'textures':{'particle':TEX}}}}
        (MODELS/(key+'.json')).write_text(json.dumps(model,indent=2)+'\n',encoding='ascii')
        if key in mesh_only:continue
        for j,d in enumerate(('north','east','south','west')):
            variants['facing='+d+',kind='+key]={'model':'projectseele:block/residence/'+key,'y':j*90}
    (ASSETS/'blockstates/residential_fixture.json').write_text(json.dumps({'variants':variants},indent=2)+'\n',encoding='ascii')
    bedding={f'facing={facing},part={part}':{'model':'projectseele:block/residence/futon_'+part,'y':(j*90+180)%360}
             for j,facing in enumerate(('north','east','south','west')) for part in ('head','foot')}
    (ASSETS/'blockstates/residential_futon.json').write_text(json.dumps({'variants':bedding},indent=2)+'\n',encoding='ascii')
    for bed in ('steel_cot','clinical_bed','apartment_futon','apartment_bed'):
        states={f'facing={d},part={part}':{'model':'projectseele:block/residence/'+bed+'_'+part,'y':90*j}
                for j,d in enumerate(('north','east','south','west')) for part in ('head','foot')}
        (ASSETS/('blockstates/'+bed+'.json')).write_text(json.dumps({'variants':states},indent=2)+'\n',encoding='ascii')
    states={f'facing={d},part={part}':{'model':'projectseele:block/residence/'+('steel_cot_clean_head' if part=='head' else 'steel_cot_foot'),'y':90*j}
            for j,d in enumerate(('north','east','south','west')) for part in ('head','foot')}
    (ASSETS/'blockstates/lab_cot.json').write_text(json.dumps({'variants':states},indent=2)+'\n',encoding='ascii')

    from ward_finishes import export as ward_finishes
    ward_finishes(ASSETS)
    from ward_room_art import export as ward_room_art
    ward_room_art(ASSETS)

furniture()
from detail import populate
import sys
populate(sys.modules[__name__])
if __name__=='__main__':export()
