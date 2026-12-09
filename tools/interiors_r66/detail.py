"""Small-scale joinery, textiles, bent tube furniture and fittings, in sixteenths of a metre."""
import math
import numpy as np

from joinery import kitchen
from surfaces import finish

TAU = math.tau


def populate(g):
    face, box, unit = g.face, g.box, g.unit
    vessel, beam = g.vessel, g.beam

    def tube(path, radius, mat, sides=8):
        """Sweep a circular section along a bent centre line, including the elbows."""
        p = np.asarray(path, float)
        d = np.diff(p, axis=0)
        d /= np.linalg.norm(d, axis=1)[:, None]
        t = np.vstack((d[0], d[:-1]+d[1:], d[-1]))
        t /= np.linalg.norm(t, axis=1)[:, None]
        seed = np.eye(3)[np.argmin(abs(t[0]))]
        rings = []
        for c, axis in zip(p,t):
            u = seed - axis*np.dot(seed,axis)
            u /= np.linalg.norm(u)
            v = np.cross(axis,u)
            rings.append([c+radius*(u*math.cos(i*TAU/sides)+v*math.sin(i*TAU/sides)) for i in range(sides)])
            seed = u
        for a,b in zip(rings,rings[1:]):
            for i in range(sides):
                j=(i+1)%sides
                face(mat,[a[i],a[j],b[j],b[i]])
        for ring,center,rev in [(rings[0],p[0],True),(rings[-1],p[-1],False)]:
            for i in range(sides):
                tri=[center,ring[i],ring[(i+1)%sides]]
                face(mat,tri[::-1] if rev else tri)

    def cushion(x,y,z,rx,rz,h,mat,power=.38,angle=0):
        # Stacked superellipse sections give the mattress piping, pillow and seat a curved silhouette.
        rings=[]
        for height,scale in [(0,.91),(.12,.985),(.4,1),(.75,.98),(.92,.9),(1,.64)]:
            ring=[]
            for i in range(32):
                a=-TAU*i/32
                c,s=math.cos(a),math.sin(a)
                X=rx*math.copysign(abs(c)**power,c)*scale
                Z=rz*math.copysign(abs(s)**power,s)*scale
                ring.append([x+X*math.cos(angle)-Z*math.sin(angle),y+height*h,z+Z*math.cos(angle)+X*math.sin(angle)])
            rings.append(ring)
        for i in range(32):
            j=(i+1)%32
            for a,b in zip(rings,rings[1:]):face(mat,[a[i],a[j],b[j],b[i]])
            face(mat,[(x,y+h*1.04,z),rings[-1][i],rings[-1][j]])
            face(mat,[(x,y,z),rings[0][j],rings[0][i]])

    def drape(z0,z1,top,ward):
        # Across-width stations follow the top, outer edge, then the loose vertical hem on either side.
        xstations=[.70,.62,.74,1.18,2.4,4,6,8,10,12,13.6,14.82,15.26,15.38,15.30]
        drop=[3.4,2,.6,.05,0,0,0,0,0,0,0,.05,.6,2,3.4]
        def point(i,j):
            t=j/22
            x=xstations[i]
            side=abs(x-8)/8
            phase=t*17+x*.72
            ripple=(.13 if ward else .34)*(math.cos(phase)+.57*math.sin(2*phase+t*9))
            pleat=(.18 if ward else .89)*math.exp(-((t-.37-(x-8)*.014)/.08)**2)
            z=z0+(z1-z0)*t+(0 if ward else .48*math.sin(x*.6))*(1-t)**4
            return (x+(math.sin(t*25)*.16*(1 if i>7 else -1) if drop[i]>1 else 0),
                    top-drop[i]*(1+.24*math.sin(t*21+x*.09))+ripple*(.3+side*.7)+pleat,z)
        for i in range(len(xstations)-1):
            for j in range(22):
                a,b,c,d=point(i,j),point(i,j+1),point(i+1,j+1),point(i+1,j)
                mat='cuff' if ward and j<3 else ('blanket' if ward else 'linen')
                face(mat,[a,b,c]);face(mat,[a,c,d])

    def split_bed(prefix):
        faces=g.GEO.pop('whole_bed')
        for part,sign,off in [('head',-1,0),('foot',1,16)]:
            unit(prefix+'_'+part)
            for mat,poly in faces:
                pts=[]
                for a,b in zip(poly,np.roll(poly,-1,axis=0)):
                    da,db=sign*(a[2]-16),sign*(b[2]-16)
                    if da>=0:pts.append(a)
                    if da*db<0:pts.append(a+(b-a)*((16-a[2])/(b[2]-a[2])))
                for i in range(1,len(pts)-1):
                    tri=np.array([pts[0],pts[i],pts[i+1]])-[0,0,off]
                    if np.linalg.norm(np.cross(tri[1]-tri[0],tri[2]-tri[0]))>1e-7:face(mat,tri)

    def bed(ward):
        unit('whole_bed')
        metal='hospital' if ward else 'iron'
        deck=8.15 if ward else 6.0
        for x in (1.20,14.80):
            tube([(x,deck,.85),(x,deck,31.15)],.36,metal)
            for z in (1.05,30.95):
                if ward:
                    beam((x,.64,z-.43),(x,.64,z+.43),.60,'rubber',12)
                    beam((x,.64,z-.48),(x,.64,z+.48),.28,'steel',10)
                    box(x-.20,1.03,z-.42,x+.20,1.85,z+.42,'steel')
                else:
                    vessel(x,0,z,[(0,.34),(.5,.34)],'rubber')
                tube([(x,1.75 if ward else .34,z),(x,deck+.2,z)],.31,metal)
            if ward:
                tube([(x,deck,9),(x,deck+2.7,9),(x,deck+3.2,9.5),(x,deck+3.2,19.6),(x,deck+2.7,20.1),(x,deck,20.1)],.20,metal)
                tube([(x,2.5,2),(x,3.4,4),(x,3.4,28),(x,2.5,30)],.23,metal)
        for z in (1.05,30.95):
            h=deck+(8.1 if z<2 else 5.2)
            tube([(1.2,deck,z),(1.2,h-.8,z),(1.40,h-.27,z),(1.93,h,z),(14.07,h,z),
                  (14.60,h-.27,z),(14.8,h-.8,z),(14.8,deck,z)],.30 if ward else .33,metal,10)
            tube([(1.35,deck+1.6,z),(14.65,deck+1.6,z)],.22,metal)
            for x in ((3.3,6.45,9.55,12.7) if ward else (4.3,8,11.7)):
                tube([(x,deck+1.6,z),(x,h-.12,z)],.14 if ward else .20,metal)
        box(1.45,deck-.6,1.25,14.55,deck+.05,30.75,metal)
        cushion(8,deck+.05,16,6.72,14.57,2.0,'pillow',.18)
        cushion(8,deck+2.08,5.45,5.1,2.85,1.34,'cuff' if ward else 'pillow',.46,-.035 if ward else .085)
        drape(9.15 if ward else 10.25,30.50,deck+2.40,ward)
        if ward:
            # Removable enamel infill below the foot rail and a telescopic lift cradle.
            cushion(8,deck-1.24,30.55,6.25,.23,4.62,'blanket',.28)
            box(5.38,3.12,8.8,10.62,4.24,22.4,'hospital')
            beam((6.2,4.2,14.3),(9.85,7.94,18.55),.51,'steel',12)
            beam((6.1,4.1,14.15),(8.52,6.50,16.98),.66,'hospital',12)
            tube([(9.8,deck-.42,29.7),(9.8,deck-1.42,30.47),(10.9,deck-1.42,30.47)],.14,'steel')
            tube([(3,3.5,4),(13,7.95,25)],.28,'steel')
            tube([(3,8,25),(13,3.5,4)],.28,'steel')
        else:
            # A narrow bandage and a rumpled dark school garment break up the white bedsheet.
            g.cloth(5.4,deck+3.41,4.80,10.6,6.4,'paper',.1)
            for x,z,r in [(7,5.4,.39),(7.5,5.55,.24),(8,5.65,.12)]:
                vessel(x,deck+3.58,z,[(0,r),(.03,r*.9)],'blood',9)
            cushion(3.9,deck+2.66,17.65,2.86,2.53,.83,'denim',.55,.19)
            # One sleeve falls over the front edge in the side-on shot.
            for i in range(9):
                def sleeve(t,j):
                    x,y=[(5.2,deck+3.24),(2.9,deck+3.37),(1.15,deck+2.84),(.49,deck+1.25),(.46,deck-.74)][j]
                    return (x+.17*math.sin(t*15+j*.3),y+.20*math.sin(13*t+j*.35),16.1+5.61*t+.33*j)
                for j in range(4):
                    q=[sleeve(i/9,j),sleeve((i+1)/9,j),sleeve((i+1)/9,j+1),sleeve(i/9,j+1)]
                    face('denim',q);face('denim',q[::-1])
            for x,z,r in [(5.95,5.34,.59),(6.63,5.57,.33),(9.04,5.55,.46),(9.58,5.39,.19)]:
                vessel(x,deck+3.59,z,[(0,r),(.026,r*.94)],'blood',11)
            g.cloth(10.1,deck+3.07,18.15,14.8,24.4,'denim',.33)
            tube([(2,deck+6.65,1),(2.1,deck+7.50,1),(2.7,deck+13.48,1.58),(3.1,deck+13.80,1.85),(6.85,deck+11.30,3.55)],.16,'iron')
            vessel(7,deck+10.43,3.6,[(0,1.25),(.48,1.13),(1,.50)],'iron',16)
        # The hospital mattress is broader. Both frames are longer than the vanilla two-metre bed.
        # Keep Rei's curtained edge in place when widening it towards the chair.
        sx,sz=(1.43,1.075) if ward else (1.42,1.30)
        anchor=8 if ward else 15.8
        for _,verts in g.GEO['whole_bed']:
            verts[:,0]=anchor+(verts[:,0]-anchor)*sx
            verts[:,2]*=sz
            verts[:,1]*=1.08 if ward else 1.04
        split_bed('clinical_bed' if ward else 'steel_cot')
    bed(False);bed(True)

    # The room with the moving boxes has a wooden single bed. Misato sleeps on the tatami.
    for kind,base in [('apartment_bed',5.05),('apartment_futon',.17)]:
        unit('whole_bed')
        raised=kind=='apartment_bed'
        if raised:
            for x in (.23,14.91):
                box(x,.30,.30,x+.86,5.05,36.55,'edge')
            for z in (.30,35.7):box(.23,.31,z,15.77,5.05,z+.85,'wood')
            box(.38,2.3,1.1,15.62,4.9,35.65,'oak')
        cushion(8,base,18.45,8.82,18.18,1.91,'pillow',.20)
        cushion(7.7,base+1.92,4.64,6.23,3.41,1.12,'pillow',.47,.045)
        drape(10.1,36.1,base+2.40,False)
        for mat,vs in g.GEO['whole_bed']:
            vs[:,0]=8+(vs[:,0]-8)*(1.15 if raised else 1.11)
            if not raised:vs[:,1]=np.maximum(vs[:,1],.09)
        split_bed(kind)
    unit('glasses')
    box(1.45,.46,3.8,14.55,11.65,15.6,'lacquer')
    box(1.15,11.65,3.53,14.85,12.14,15.82,'edge')
    for y in (.9,4.28,7.65):
        box(1.83,y,3.55,14.17,y+2.99,3.86,'lacquer')
        tube([(6.61,y+1.72,3.52),(6.7,y+1.50,3.15),(9.3,y+1.50,3.15),(9.39,y+1.72,3.52)],.095,'steel')
    # Both lens rims and temples mirror one another; only the right lens is fractured.
    base=12.14
    cushion(8,base,7.70,1.78,1.13,.19,'iron',.36)
    cushion(8,base+.14,7.67,1.69,1.04,.09,'denim',.38)
    base+=.31
    lens_polys=[]
    for side in (-1,1):
        cx=8+side*.695
        perimeter=[]
        for i in range(38):
            a=TAU*i/38; c,s=math.cos(a),math.sin(a)
            vx=.638*math.copysign(abs(c)**.64,c)*(1+.055*s)
            vy=.299*math.copysign(abs(s)**.64,s)
            perimeter.append((cx+vx,base+.36+.86*vy,7.02+.49*vy+.055*c*c))
        tube(perimeter+[perimeter[0]],.037,'wire',8)
        tube(perimeter[:20],.044,'wire',8)
        # The player's 8-pixel face gives each temple a horizontal gold bar.
        hinge=(cx+side*.638,base+.36,7.075)
        tube([hinge,(cx+side*.71,base+.36,7.075),(cx+side*.71,base+.36,7.44)],.044,'wire',8)
        center=(cx,base+.36,7.015)
        lens_polys.extend([[center,perimeter[i],perimeter[(i+1)%38]] for i in range(38)])
        tube([(cx+side*.71,base+.36,7.44),(cx+side*.71,base+.36,8.36),
              (cx+side*.67,base+.32,8.64)],.033,'wire',8)
        tube([(cx+side*.67,base+.32,8.64),(cx+side*.57,base+.26,8.83),
              (cx+side*.48,base+.23,8.86)],.047,'lacquer',8)
    tube([(7.943,base+.36,7.075),(7.974,base+.435,7.09),(8.026,base+.435,7.09),
          (8.057,base+.36,7.075)],.036,'wire',8)
    for path in [[(8.69,.32,7.00),(8.61,.49,7.094),(8.72,.58,7.135),(8.64,.65,7.19)],
                 [(8.61,.49,7.094),(8.43,.55,7.13),(8.32,.54,7.12)]]:
        tube([(x,base+y,z-.026) for x,y,z in path],.009,'chalk',6)
    for j in range(3):
        box(2.35+j*.09,base-.31+j*.09,10.4,5.80+j*.09,base-.25+j*.09,14.35,'paper')
    unit('spectacle_lenses')
    for tri in lens_polys:face('lens',tri);face('lens',tri[::-1])

    unit('medicine')
    box(1.4,.5,2.4,14.6,14.4,14.7,'enamel');box(1.70,.81,2.06,14.29,13.98,2.45,'enamel')
    tube([(2.36,9.1,2.04),(2.36,9.28,1.67),(2.36,12.26,1.67),(2.36,12.38,2.04)],.12,'steel')
    for x,z,h in [(9.65,7,2.11),(12.2,8.6,1.73),(8.4,11,1.47),(5.8,11.8,1.85)]:
        g.bottle(x,14.4,z,.65,h,'amber')
    vessel(4.6,14.4,7.2,[(0,.74),(1.93,.85),(2.04,.89),(1.97,.72),(.28,.61)],'ceramic',18)
    tube([(10.7,11.0,2.01),(11.75,8.44,.82),(13.18,11.0,2.01)],.11,'linen')
    cushion(11.86,5.65,1.34,1.85,.83,3.15,'linen',.69,.11)

    unit('hanger')
    for a in (0,TAU/3,2*TAU/3):
        tube([(8,16,8),(8+2.64*math.cos(a),12.85,8+2.64*math.sin(a))],.07,'steel')
    ring=[(8+2.68*math.cos(i*TAU/30),12.8,8+2.68*math.sin(i*TAU/30)) for i in range(31)]
    tube(ring,.103,'steel')
    for i in (1,8,13,19,26):
        x,y,z=ring[i];h=2.25+(i%4)*.56
        tube([(x,y,z),(x,y-.41,z)],.073,'pipe')
        q=[(x-.34,y-.4,z),(x+.40,y-.4,z+.10),(x+.31,y-.4-h,z+.24),(x-.48,y-.20-h,z+.16)]
        face('linen',q);face('linen',q[::-1])

    kitchen(g,tube,cushion)
    finish(g,tube,cushion)
