"""Room-specific finishes and the independent objects seen against their walls."""
import math


def finish(g,tube,cushion):
    box,unit=g.box,g.unit
    for kind,mat in [('dining_vinyl','vinyl'),('lounge_carpet','carpet'),('slab_floor','slab')]:
        unit(kind);box(0,0,0,16,16,16,mat)
    unit('ward_lining');box(0,0,14,16,16,16,'wall')
    unit('curtain')
    # Rounded pleats continue vertically across both cells and meet adjacent panels.
    for i in range(40):
        def pt(t,y):
            return (16*t,y,10.65+1.17*math.cos(math.tau*3*t)+.29*math.sin(math.tau*6*t))
        a,b=i/40,(i+1)/40
        q=[pt(a,0),pt(b,0),pt(b,16),pt(a,16)]
        g.face('curtain',q);g.face('curtain',q[::-1])
    unit('tv')
    box(.6,.65,4.3,15.4,4.64,15.75,'edge');box(.35,4.64,4,15.65,5.13,15.92,'wood')
    box(1.35,1.36,4.12,14.59,3.95,4.33,'ink')
    for i,c in enumerate(('denim','paper','rust','black','paper')):
        box(2.0+i*.70,1.4,3.99,2.50+i*.70,3.77,4.68,c)
    box(8.12,1.49,3.85,13.63,2.53,5.11,'pipe');box(9.22,2.01,3.80,12.45,2.25,3.87,'ink')
    sections=[]
    for z,half,h in ((3.65,6.13,4.31),(4.3,6.34,4.4),(8.69,5.94,4.16),(14.14,3.82,2.95)):
        sections.append([(8-half,9.59-h,z),(8+half,9.59-h,z),(8+half,9.59+h,z),(8-half,9.59+h,z)])
    for a,b in zip(sections,sections[1:]):
        for i in range(4):
            q=[a[i],b[i],b[(i+1)%4],a[(i+1)%4]];g.face('pipe',q);g.face('pipe',q[::-1])
    box(1.86,5.3,3.59,14.13,13.9,3.68,'iron')
    # A softly bowed glass face with a wider bezel on the tuning side.
    rings=[]
    for scale,z in [(1,3.56),(.95,3.37),(.84,3.21),(.55,3.08)]:
        ring=[]
        for i in range(32):
            a=i*math.tau/32
            c,s=math.cos(a),math.sin(a)
            ring.append((7.03+scale*4.51*math.copysign(abs(c)**.50,c),9.68+scale*3.36*math.copysign(abs(s)**.5,s),z))
        rings.append(ring)
    for i in range(32):
        j=(i+1)%32
        for a,b in zip(rings,rings[1:]):g.face('ink',[a[j],a[i],b[i],b[j]])
        g.face('ink',[(7.03,9.68,3.04),rings[-1][j],rings[-1][i]])
    for y in (10.04,11.83):g.beam((12.80,y,3.13),(12.8,y,3.59),.50,'steel',15)
    for i in range(7):box(12.02,6.16+i*.37,3.48,13.69,6.29+i*.37,3.59,'pipe')
    unit('shoes')
    for i,x in enumerate((5.15,8.57)):
        z=7.1+i*.67
        cushion(x,.04,z,1.05,2.02,.41,'rubber',.64,.12-i*.3)
        cushion(x,.38,z,1.03,1.96,.88,'linen',.69,.12-i*.3)
        cushion(x,1.13,z+.55,.61,.88,.12,'ink',.75)
        for j in range(3):tube([(x-.39,1.22,z-.41-j*.25),(x+.40,1.23,z-.47-j*.25)],.047,'chalk',5)
    unit('ward_lamp')
    # Diffuser is nearly flush, with a rebated edge instead of a luminous cube.
    box(0,15.42,0,16,16,16,'shadow');box(.12,15.28,.12,15.88,15.43,15.88,'enamel')
    box(.26,15.22,.26,15.74,15.28,15.74,'light')
    unit('balcony_pot')
    g.vessel(8,0,8,[(0,2.27),(.50,2.43),(4.08,3.03),(4.3,3.17),(4.55,3.17),(4.55,2.91)],'clay',20)
    g.vessel(8,4.34,8,[(0,2.87),(.02,2.87)],'soil',20)
    for i in range(14):
        a=i*2.32;length=2.3+(i%5)*.42;h=6.1+i*.61
        cx,cz=8+.27*math.sin(a),8+.28*math.cos(a)
        dx,dz=math.cos(a),math.sin(a);w=.72+i%3*.13
        tube([(8,4.37,8),(cx,h-1.0,cz),(cx+1.28*dx,h,cz+1.28*dz)],.085,'olive',6)
        root=(cx,h-.63,cz); mid=(cx+dx*length*.60,h+.36,cz+dz*length*.60)
        tip=(cx+dx*length,h+.25+i%2*.61,cz+dz*length)
        for sign,c in ((1,'leaf'),(-1,'olive')):
            side=(mid[0]-dz*w*sign,mid[1]-.27,mid[2]+dx*w*sign)
            for tri in ([root,mid,side],[mid,tip,side]):
                g.face(c,tri);g.face(c,tri[::-1])
