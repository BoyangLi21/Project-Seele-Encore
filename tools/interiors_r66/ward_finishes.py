"""Paint the clinical room's quiet blue shadow and oblique daylight into seamless block finishes."""
from pathlib import Path
import json
import numpy as np
from PIL import Image, ImageDraw


def export(assets):
    out=assets/'textures/block';models=assets/'models/block/residence'
    size=128
    y,x=np.mgrid[:size,:size];u=(x+.5)/size;v=(y+.5)/size
    shade=np.array((115,139,159));sun=np.array((209,201,169))
    grain=np.random.default_rng(401).normal(0,.67,(size,size,1))
    def native(kind,color):
        values=color+grain
        if kind in ('ward_floor','ward_ceiling'):
            values[0,:]-=9;values[:,0]-=8
        key='residence_'+kind
        Image.fromarray(np.uint8(np.clip(values,0,255))).save(out/(key+'.png'),optimize=True)
        texture='projectseele:block/'+key
        (models/(kind+'.json')).write_text(json.dumps({'parent':'minecraft:block/cube_all','textures':{'all':texture}},indent=2)+'\n','ascii')
    for k in range(3):
        boundary=(k+u)/3
        blend=np.clip(.5+(boundary-(1-v))/.026,0,1)[:,:,None]
        native('ward_diag'+str(k),shade*(1-blend)+sun*blend)
    edge=np.clip(.5+(2/3-(1-v))/.026,0,1)[:,:,None]
    native('ward_shade',shade*(1-edge)+sun*edge)
    for name,color in [('ward_wall',shade),('ward_sun',sun),('ward_floor',(158,170,168)),('ward_ceiling',(104,124,145))]:
        native(name,np.broadcast_to(color,(size,size,3)))
    # Draw a flush painted leaf with a lever and recessed edge. Both halves meet at the same seam.
    sheet=Image.new('RGB',(128,256),(137,156,165));d=ImageDraw.Draw(sheet)
    d.rectangle((0,0,127,255),outline=(77,98,110),width=3)
    d.rectangle((4,3,123,252),outline=(101,120,130),width=2)
    d.line((7,5,120,5),fill=(168,182,182));d.line((7,6,7,248),fill=(154,170,174))
    d.rectangle((96,137,103,153),fill=(115,130,131));d.rectangle((96,139,102,152),outline=(181,188,182))
    d.rectangle((84,140,100,143),fill=(65,78,80));d.line((84,140,99,140),fill=(195,200,193))
    d.rectangle((4,246,123,251),fill=(122,139,145))
    for half,y0 in [('top',0),('bottom',128)]:sheet.crop((0,y0,128,y0+128)).save(out/('residence_ward_door_'+half+'.png'))
    src='city_personnel_door';dst='ward_door'
    states=assets/'blockstates'
    desc=json.loads((states/(src+'.json')).read_text())
    for variant in desc['variants'].values():
        parent=variant['model'].split('/')[-1].replace(src,'door')
        key=parent.replace('door',dst,1)
        variant['model']='projectseele:block/residence/'+key
        model={'parent':'minecraft:block/'+parent,'textures':{h:'projectseele:block/residence_ward_door_'+h for h in ('top','bottom')}}
        (models/(key+'.json')).write_text(json.dumps(model,indent=2)+'\n','ascii')
    (states/(dst+'.json')).write_text(json.dumps(desc,indent=2)+'\n','ascii')
