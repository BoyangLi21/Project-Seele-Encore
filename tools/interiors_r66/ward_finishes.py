"""Neutral clinical finishes. The enclosed ward is lit by its recessed ceiling fixture."""
from pathlib import Path
import json
import numpy as np
from PIL import Image, ImageDraw


def export(assets):
    out=assets/'textures/block';models=assets/'models/block/residence'
    size=128
    grain=np.random.default_rng(401).normal(0,.55,(size,size,1))
    for kind, color in [('ward_wall',(235,235,232)),('ward_ceiling',(230,230,228)),
                        ('ward_floor',(217,219,217))]:
        values=np.asarray(color)+grain
        if kind in ('ward_floor','ward_ceiling'):
            values[0,:]-=6;values[:,0]-=5
        key='residence_'+kind
        Image.fromarray(np.uint8(np.clip(values,0,255))).save(out/(key+'.png'),optimize=True)
        texture='projectseele:block/'+key
        (models/(kind+'.json')).write_text(json.dumps({'parent':'minecraft:block/cube_all','textures':{'all':texture}},indent=2)+'\n','ascii')
    # Use the same white plaster on thin partitions as on the room walls.
    faces={key:{"texture":"#wall"} for key in ("down","up","north","south","west","east")}
    for kind,parts in (("ward_lining",[([0,0,14],[16,16,16])]),
                       ("ward_corner",[([0,0,14],[16,16,16]),([14,0,0],[16,16,14])])):
        desc={"textures":{"particle":"#wall","wall":"projectseele:block/residence_ward_wall"},
              "elements":[{"from":a,"to":b,"faces":faces} for a,b in parts]}
        (models/(kind+".json")).write_text(json.dumps(desc,indent=2)+"\n","ascii")
    fixture_states=assets/'blockstates/residential_fixture.json'
    definitions=json.loads(fixture_states.read_text('utf8'))
    for i,face in enumerate(('north','east','south','west')):
        definitions['variants'][f'facing={face},kind=ward_corner']={'model':'projectseele:block/residence/ward_corner','y':i*90}
    fixture_states.write_text(json.dumps(definitions,indent=2)+'\n','ascii')
    # Saves containing an earlier ward finish receive the same white plaster.
    for kind in ('ward_diag0','ward_diag1','ward_diag2','ward_shade','ward_sun'):
        (models/(kind+'.json')).write_text(json.dumps({'parent':'projectseele:block/residence/ward_wall'},indent=2)+'\n','ascii')
    # Draw a flush painted leaf with a lever and recessed edge. Both halves meet at the same seam.
    sheet=Image.new('RGB',(128,256),(224,226,224));d=ImageDraw.Draw(sheet)
    d.rectangle((0,0,127,255),outline=(149,155,154),width=3)
    d.rectangle((4,3,123,252),outline=(183,188,186),width=2)
    d.line((7,5,120,5),fill=(236,237,233));d.line((7,6,7,248),fill=(228,230,226))
    d.rectangle((96,137,103,153),fill=(115,130,131));d.rectangle((96,139,102,152),outline=(181,188,182))
    d.rectangle((84,140,100,143),fill=(65,78,80));d.line((84,140,99,140),fill=(195,200,193))
    d.rectangle((4,246,123,251),fill=(187,192,189))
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
