"""Kitchen, parlour and open dresser furniture. Built independently of the scene camera."""
import math
import numpy as np


def kitchen(g,tube,cushion):
    box,unit,beam,vessel=g.box,g.unit,g.beam,g.vessel
    def mug(x,y,z,c='ceramic'):
        vessel(x,y,z,[(0,.68),(.18,.70),(1.55,.85),(1.62,.78),(.3,.57)],c,18)
        tube([(x+.72,y+1.32,z),(x+1.16,y+1.28,z),(x+1.31,y+1.06,z),(x+1.24,y+.60,z),(x+.69,y+.43,z)],.095,c)
    def drink(x,y,z,r,h,c):
        vessel(x,y,z,[(0,r*.74),(.09,r*.9),(.25,r),(h-.25,r),(h-.08,r*.84),(h,r*.84)],c,18)
        vessel(x,y+.70,z,[(0,r*1.008),(.47,r*1.008)],'label',18)
        vessel(x,y+h,z,[(0,r*.87),(.06,r*.87)],'steel',18)
        cushion(x,y+h+.065,z-.22,r*.27,r*.33,.025,'ink',.9)
        cushion(x,y+h+.095,z+.08,r*.18,r*.29,.034,'foil',.9)
    def tray(x,y,z):
        box(x,y,z,x+5.24,y+.25,z+3.73,'lacquer')
        g.bottle(x+1.34,y+.25,z+1.52,.61,2.08,'black')
        vessel(x+3.68,y+.25,z+1.8,[(0,.56),(1.23,.58),(1.41,.48)],'ceramic',16)
        vessel(x+3.68,y+1.66,z+1.8,[(0,.48),(.30,.39)],'red',14)
    def chop(x,y,z):
        for s in (0,.31):tube([(x+s,y,z),(x+4.45+s,y+.17,z+.94)],.061,'edge',6)
    def open_bowl(x,y,z,r):
        vessel(x,y,z,[(0,r*.29),(.23,r*.39),(.47,r*.57),(1.19,r*.91),(1.63,r),(1.67,r*.925),(1.14,r*.81),(.39,r*.29)],'ceramic',22)
        vessel(x,y+.46,z,[(0,r*.30),(.11,r*.42)],'broth',18)
    for kind in ('dining_left','dining_right'):
        unit(kind);left=kind=='dining_left'
        box(0,10.96,.33,16,11.38,15.67,'edge')
        box(0,11.38,.23,16,11.77,15.77,'tabletop')
        for z in (1.20,14.0):box(0,9.69,z,16,11.07,z+.62,'wood')
        x=1.18 if left else 13.60
        for z in (1.15,13.6):box(x,0,z,x+1.19,11.01,z+1.19,'edge')
        h=11.77
        if left:
            tray(9.95,h,5.31);open_bowl(4.56,h,10.34,1.92);chop(2.95,h+.1,13.43)
            drink(3.78,h,3.28,.64,2.13,'amber')
            drink(6.81,h,4.22,.64,2.13,'red')
        else:
            mug(5.39,h,11.66)
            open_bowl(10.23,h,4.79,1.72);chop(8.63,h+.11,7.47)
            g.dish(12.5,h,12.2,1.32);g.dish(12.5,h+.44,12.2,1.26)
            drink(3.3,h,4.68,.64,2.13,'amber')
    unit('dining_chair')
    cushion(8,6.73,7.7,4.01,3.74,.89,'tabletop',.35)
    for x in (4.6,11.4):
        tube([(x-.20,0,4.05),(x,6.92,4.82)],.32,'wood')
        tube([(x+.15,0,11.46),(x,6.95,10.47),(x,11.84,11.87),(x,13.43,12.2)],.33,'wood')
        tube([(x,2.6,4.44),(x,2.6,11.09)],.19,'edge')
    cushion(8,10.65,11.75,3.76,.38,2.63,'tabletop',.34)
    unit('low_table')
    cushion(8,4.54,8,7.66,6.25,.73,'lacquer',.17)
    for x in (1.53,13.45):
        for z in (2.51,12.3):box(x,.05,z,x+1.02,4.7,z+1.15,'edge')
    g.dish(7.47,5.31,8.25,2.32);g.bottle(12,5.31,9.8,.60,2.88,'amber')
    mug(4.5,5.31,5.1);chop(3.67,5.32,11.53)
    unit('floor_cushions')
    cushion(7.85,.06,8.17,4.65,4.44,.97,'denim',.37,-.17)

    unit('sink')
    # Four strips form a real opening; the basin sides taper towards a recessed drain.
    box(0,.50,3,16,8.6,15.92,'ivory')
    for x in (.2,8.1):
        box(x,1.04,2.72,x+7.67,10.69,3,'ivory')
        beam((x+3.6,8.7,2.47),(x+3.6,8.7,2.75),.29,'pipe',10)
    for a,b,c,d in [(0,1.63,2.9,16),(12.2,1.63,16,16),(2.9,1.63,12.2,4.7),(2.9,12.55,12.2,16)]:
        box(a,10.92,b,c,11.62,d,'steel')
    a=[(2.9,11.62,4.7),(2.9,11.62,12.55),(12.2,11.62,12.55),(12.2,11.62,4.7)]
    b=[(4.1,9.0,6),(4.1,9.0,11.33),(11.0,9.0,11.33),(11.0,9.0,6)]
    for i in range(4):
        q=[a[i],b[i],b[(i+1)%4],a[(i+1)%4]];g.face('steel',q);g.face('steel',q[::-1])
    g.face('steel',b);vessel(8.18,9.01,9.48,[(0,.42),(.05,.42)],'ink',12)
    tube([(9.3,11.62,14.22),(9.3,14.2,14.22),(9.3,14.70,13.8),(9.3,14.77,12.5),(9.3,14.4,11.3),(9.3,13.97,11.3)],.19,'foil')

    # Microwave cavity, controls and double door seam on the tall refrigerator.
    unit('fridge')
    box(.49,0,2.35,15.51,16,15.78,'enamel')
    for x,X in ((.72,8.95),(9.09,15.29)):
        box(x,.67,1.52,X,15.98,2.36,'enamel')
    for x in (8.35,9.67):tube([(x,10.25,1.5),(x,10.4,1.15),(x,15,1.15),(x,15.14,1.5)],.15,'steel')
    unit('freezer_top')
    box(.49,0,2.35,15.51,6.11,15.78,'enamel');box(.74,.20,1.54,15.27,5.98,2.35,'enamel')
    box(2.17,6.18,3.48,14.22,11.68,12.93,'ceramic');box(2.68,6.75,3.29,11.57,11.16,3.5,'pipe')
    box(3.03,7.16,3.20,11.08,10.75,3.3,'ink')
    for y in (7.35,8.79):beam((12.81,y,3.12),(12.81,y,3.5),.44,'steel',14)
    unit('utensils')
    tube([(3,13.5,14.88),(13,13.5,14.88)],.14,'foil')
    for x in (5.2,9.67):
        tube([(x,13.65,14.97),(x,13.94,14.54),(x,13.51,14.24),(x,9.63,13.66)],.12,'steel')
        cushion(x,8.24,13.48,.81,.30,1.53,'steel',.66)
    unit('wardrobe')
    for x in (1,14.72):box(x,.1,4.94,x+.47,16,15.84,'lacquer')
    box(1,.1,15.25,15.19,15.92,15.8,'edge')
    for y in (.15,2.71,5.26):box(1.16,y,4.69,15.06,y+2.31,15.30,'wood');box(6.77,y+.9,4.41,9.4,y+1.26,4.73,'pipe')
    unit('closet_rail')
    for x in (1,14.72):box(x,0,4.94,x+.47,12.3,15.84,'lacquer')
    box(1,0,15.25,15.19,12.36,15.8,'edge');box(1,12,4.78,15.19,12.54,15.84,'wood')
    tube([(1.36,10.64,9.24),(14.91,10.64,9.24)],.19,'steel')
    for k,mat in enumerate(('denim','linen','rust','pillow','curtain','red')):
        x=2.56+1.96*k;z=9.5
        tube([(x,10.9,z+.12),(x,10.97,z-.27),(x,9.96,z-.56),(x,8.93,z)],.09,'wire')
        tube([(x,9.06,z),(x,8.14,z-2.22),(x,8.14,z+2.13),(x,9.06,z)],.093,'oak')
        for j in range(9):
            a=j/9;b=(j+1)/9
            def hem(t):return (x+.25*math.sin(12*t+k),-3.75+1.8*math.sin(t*2.9+k),z-2.61+5.2*t)
            def top(t):return (x+.28*math.sin(12*t+k),8.22+.57*math.sin(t*math.pi),z-2.26+4.52*t)
            q=[top(a),top(b),hem(b),hem(a)]
            g.face(mat,q);g.face(mat,q[::-1])
    unit('vanity')
    for x in (.72,14.26):box(x,.15,5.3,x+1.02,10.13,14.83,'edge')
    box(.23,10.13,4.78,15.78,10.8,15.42,'wood')
    box(1.36,10.81,12.85,6.68,15.23,13.27,'lacquer');box(1.71,11.16,12.78,6.32,14.9,12.86,'mirror')
    for x,z,c,h in [(8.85,9.57,'amber',1.7),(10.07,10.27,'green',1.22),(8.10,11.32,'black',2.12)]:g.bottle(x,10.8,z,.33,h,c)
    vessel(13,10.81,12.12,[(0,.98),(.29,.95)],'iron')
    tube([(13,11.1,12.12),(13.42,14.24,12.04),(11.57,15.19,11.12)],.14,'iron')
    vessel(11.52,14.28,10.99,[(0,.98),(.70,.66),(1.01,.28)],'iron',14)
    # Framed evening harbour above the dressing table, composed from pigment shapes.
    box(1.3,18.30,15.54,15.2,25.05,15.96,'edge')
    box(1.71,18.71,15.45,14.8,24.64,15.55,'pillow')
    box(2.01,19.04,15.40,14.49,24.37,15.45,'shadow')
    box(2.02,19.05,15.35,14.48,20.99,15.41,'curtain')
    ridge=[(2.03,20.8),(3.44,21.74),(4.97,21.25),(7.16,22.06),(8.81,21.21),
           (10.64,21.47),(12.55,22.18),(14.47,21.68)]
    for (x,y),(X,Y) in zip(ridge,ridge[1:]):
        q=[(x,20.76,15.30),(x,y,15.30),(X,Y,15.30),(X,20.76,15.30)]
        g.face('ink',q);g.face('ink',q[::-1])
    box(8.04,20.40,15.26,11.62,20.74,15.32,'iron')
    tube([(10.16,20.70,15.25),(10.16,21.62,15.25)],.06,'iron')
    unit('vanity_chair')
    for x in (4.33,11.67):
        for z in (5.44,10.59):tube([(x,0,z),(x*.95+.4,6.92,z)],.25,'pipe')
    cushion(8,6.55,8.11,4.06,3.49,.99,'burgundy',.64)
    for x in (5.35,10.65):tube([(x,6.84,10.57),(x,12.6,11.47)],.22,'edge')
    cushion(8,8.69,11.4,3.91,.75,5.74,'burgundy',.72)
    unit('flat_lamp')
    vessel(8,15.0,8,[(0,3.67),(.21,4.0),(.55,4.12),(.99,3.97)],'enamel',28)
    vessel(8,14.77,8,[(0,3.18),(.15,3.59),(.23,3.66)],'light',28)
    unit('ward_service')
    box(.65,6.14,14.87,15.35,8.07,15.97,'enamel')
    for x,c in ((2.3,'teal'),(4.48,'amber'),(11.42,'ceramic'),(13.48,'ceramic')):
        beam((x,7.13,14.55),(x,7.13,14.88),.44,c,12)
        beam((x,7.13,14.47),(x,7.13,14.57),.17,'ink',8)
    unit('visitor_seat')
    for x in (4.10,11.9):
        tube([(x,.28,4.3),(x,6.35,5.14),(x,6.92,6.21),(x,6.92,10.2),(x,6.29,10.91),(x,.28,11.82)],.24,'hospital')
        tube([(x,5.97,10.85),(x,11.37,12.03)],.23,'hospital')
    cushion(8,6.83,8,4.31,3.67,.72,'scrub',.46)
    cushion(8,9.13,11.77,3.99,.37,2.93,'scrub',.43)
    # Owner 12-10: the seat stands 6/16 back (+z, away from what it faces); ResidentialFixture.VISITOR_SEAT_BACK moves
    # the sitter with it.
    g.GEO['visitor_seat']=[(m,p+[0,0,6]) for m,p in g.GEO['visitor_seat']]
