"""Build original low-poly, pixel-textured models and short synthesized sound effects."""
import json
import random
import struct
import zlib
from pathlib import Path

NS = 'hotcocotacz'
SLOTS = ['scope', 'muzzle', 'grip', 'laser', 'extended_mag', 'stock', 'adapter']
PALETTE = dict(steel=0x505861, dark=0x282D34, grip=0x363C43, black=0x151A1F, edge=0x8C979F,
               wood=0x8E4B29, walnut=0x613426, sand=0xB29568, olive=0x57614B,
               brass=0xD6A34F, copper=0xAD5738, ember=0xFD573A, lens=0x319597, blue=0x406178)
FACES = ('up','down','north','south','east','west')


def dump(path, obj):
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_text(json.dumps(obj, separators=(',', ':'), ensure_ascii=False), encoding='utf-8')


def texture(path, tone, base):
    def chunk(tag, value):
        return struct.pack('>I',len(value)) + tag + value + struct.pack('>I',zlib.crc32(tag+value))
    rnd = random.Random(tone)
    lines = bytearray()
    for y in range(16):
        lines.append(0)
        stripe = rnd.randrange(-13,14) if tone in ('wood','walnut') else 0
        for x in range(16):
            delta = rnd.randrange(-7,8) + stripe
            if tone == 'grip' and (x+y) % 4 == 0:
                delta -= 19
            if tone == 'lens':
                delta += 55 if 8 <= x+y <= 12 else -15
            for shift in [16,8,0]:
                lines.append(max(0,min(255,((base >> shift) & 255)+delta)))
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR',struct.pack('>IIBBBBB',16,16,8,2,0,0,0))
                     + chunk(b'IDAT',zlib.compress(lines)) + chunk(b'IEND',b''))


def transform(rotation, offset, scale):
    return dict(rotation=rotation,translation=offset,scale=[scale]*3)


class Model:
    # Barrel points along -Z. Boxes are expressed in sixteenths of a block.
    def __init__(self, scale=1):
        self.elements = []
        self.scale = scale

    def box(self, mat, width, low, high, front, back, x=8):
        bounds = {'from':[x-width/2,low,front], 'to':[x+width/2,high,back]}
        # Implicit vanilla UVs run outside the sprite for boxes extending beyond the 16px cell.
        dims=(width,high-low,back-front)
        surfaces={}
        for face in FACES:
            i,j=(0,2) if face in ('up','down') else (2,1) if face in ('east','west') else (0,1)
            u,v=(round(min(16,max(1,dims[a])),4) for a in (i,j))
            surfaces[face]=dict(texture='#'+mat,uv=[0,0,u,v])
        bounds['faces']=surfaces
        self.elements.append(bounds)

    def center_icon(self):
        # An attached mesh is positioned relative to the gun. As an item it needs its own pivot.
        for axis in range(3):
            low = min(box['from'][axis] for box in self.elements)
            high = max(box['to'][axis] for box in self.elements)
            shift = 8 - .5*(low+high)
            for box in self.elements:
                for edge in ('from','to'):
                    box[edge][axis] += shift

    def save(self, out, name):
        mats = {e['faces']['up']['texture'][1:] for e in self.elements}
        tex = {k:f'{NS}:item/{k}' for k in sorted(mats)}
        tex['particle'] = f'{NS}:item/steel'
        model = dict(textures=tex,elements=self.elements,display={
            'gui':transform([12,-65,0],[0,0,0],self.scale),
            'fixed':transform([0,90,0],[0,0,0],self.scale),
            'ground':transform([0,65,0],[0,2,0],.55),
            'firstperson_righthand':transform([0,7,0],[-3.1,3.5,-1.2],1.1),
            'firstperson_lefthand':transform([0,7,0],[-3.1,3.5,-1.2],1.1),
            'thirdperson_righthand':transform([0,0,0],[0,2,-1],.95),
            'thirdperson_lefthand':transform([0,0,0],[0,2,-1],.95)})
        dump(out/f'models/item/{name}.json',model)
        return dict(type='minecraft:model',model=f'{NS}:item/{name}')


def weapon(out, name, g, rigs):
    category = g['category']
    pistol = category == 'pistol'
    bull = name in ('p90','aug','qbz_95','qbz_191','qr_24')
    timber = name in ('ak47','kar98','m1897','m870','m1866','springfield1873','db_long','db_short','svd','rpk','pkm')
    accent = 'wood' if timber else 'sand' if name.startswith(('scar','mrad','m320','mk18')) else 'grip'
    metal = 'brass' if name in ('deagle_golden','timeless50') else 'steel' if name in ('m1911','deagle','taurus500','m107') else 'dark'
    seed = zlib.crc32(name.encode())
    front = {'pistol':3.6, 'smg':1, 'sniper':-6.5, 'dmr':-5.5, 'mg':-4.8, 'rifle':-3,
             'shotgun':-4, 'rpg':-5}[category] + (seed % 6 - 2)*.24
    if name == 'db_short': front = 1
    m = Model(1.25 if pistol else .7 if front < -4 else .82)
    b = m.box
    if category == 'rpg':
        b('olive',3,7,10,front,16)
        for z in [front,2,7,13,16]:
            b('dark',3.4,6.8,10.2,z,z+.75)
        b('black',2.65,7.2,9.8,front-.1,front)
        if name == 'rpg7':
            b('olive',3.6,6.65,10.35,front-2,front)
            b('copper',2.2,7.35,9.65,front-3,front-2)
            b('brass',1,8,9,front-4,front-3)
        b('grip',1.5,3,7,5,7)
        b('black',1.2,4,7,10,11.5)
    else:
        rear = 11 if pistol else 11.8
        width = 2.4 if category == 'mg' else 1.7 if pistol else 2
        b(metal,width,7,9.2,4.5 if not pistol else front,rear)
        b('steel',width+.12,8.9,9.3,5.2,rear-.6)
        b('black',width+.05,6.65,7.1,5.2,10.8)
        b('grip' if not timber else 'walnut',1.5,4.4,7,8.6,10.5)
        b(accent,1.55,3.2,5,9,10.8)
        b('black',1.65,3,3.4,9,10.85)
        b('black',.5,5.8,6.8,6.9,7.2)
        b('dark',.55,5.65,5.95,6.9,8.9)
        b('steel',.4,6.2,6.9,8.1,8.4)
        b('black',.15,7.8,8.6,6.4,8.8,8+width/2)
        b('edge',.25,7.9,8.3,7,8.65,8+width/2)
        for side in (-1,1):
            x = 8+side*width/2
            b('grip',.24,7.12,8.71,8.93,10.85,x)
            b('steel',.26,8.5,8.82,6.3,10.85,x)
            for i in (5.3,8.75,10.45): b('edge',.28,7.32,7.62,i,i+.29,x)
            b('black',.22,8.05,8.38,5.32,6.18,x)
        b('brass',.32,7.8,8,9.55,10,8-width/2)
        b('ember',.2,7.3,7.65,9.3,9.65,8-width/2)
        if pistol:
            b('black',1.1,7.65,8.9,front-.3,front)
            b('steel',.65,8,8.55,front-.38,front-.3)
            if name.startswith(('rhino','taurus')):
                b('steel',2.25,6.8,9,6.3,8.6)
            for i in range(4):
                b('black',1.85,7.4,8.9,9.2+i*.36,9.32+i*.36)
        else:
            b('steel',1,7.7,8.7,front,5)
            b('black',1.28,7.56,8.84,front-.2,front+.8)
            b('dark',.65,7.9,8.5,front-.26,front-.2)
            hg = front+1.4+(seed%3)*.32
            b(accent,1.85,7.05,9,hg,4.95)
            b('dark',1.65,8.95,9.3,hg,5.5)
            for i in range(max(0,int((4.5-hg)/.86))):
                z = hg+.25+i*.86
                b('black',1.91,8,8.55,z,z+.47)
            if name.startswith('db_'): b('steel',1,6.6,7.6,front,5)
            if category == 'shotgun': b('dark',1.1,6.25,7.3,front+.8,5.3)
            if name == 'minigun':
                for x in [7,9]:
                    for y in [7,9]: b('steel',1,y,y+1,front-1,5,x)
            if category == 'mg': b('olive',4.25,3.7,7,4.4,7.2)
            elif category != 'shotgun' or name == 'aa12':
                z = 11.5 if bull else 4.8
                depth = 2 if category in ('sniper','dmr') else 3.2
                b('black',1.65,6.9-depth,7,z,z+2)
                b('grip',1.72,6.2-depth,7.3-depth,z-.22,z+1.93)
                if name.startswith(('ak','rpk')): b('black',1.7,5.2-depth,6.45-depth,z-.72,z+1.55)
            if name not in ('db_short','uzi','tec_9'):
                b('walnut' if timber else 'dark',1.35,7.4,8.8,11.5,16)
                b(accent,1.9,6.65,8.95,13.7,17.3)
                b('black',2,5.75,9,17.25,17.85)
                b(accent,1.6,6.1,6.8,15.75,17.4)
        b('black',.4,8.55,9.9,front+.75,front+1.16)
        b('ember',.22,9.65,9.88,front+1.16,front+1.22)
        for x in [7.45,8.55]: b('black',.35,9.2,9.8,10.1,10.62,x)
        for i in range(5 if not pistol else 2):
            b('black',1.35,9.28,9.48,5.8+i*.7,6.15+i*.7)
    from tools.variants import receiver
    receiver(m,name,g,front)
    # Keep cohorts of moving pieces distinct, with a simpler model for inventories and bystanders.
    from tools.motion import rig
    rigs[name] = rig(name, g, m, SLOTS, fitting, Model, front, pistol, bull, PALETTE)
    parts = [m.save(out,name)]
    for i, slot in enumerate(SLOTS):
        if not any(slot == x for x in g['slots']): continue
        a = Model(m.scale)
        fitting(a,slot,front,pistol)
        parts.append(dict(type='minecraft:condition',property='minecraft:custom_model_data',index=i,
                          on_true=a.save(out,name+'_'+slot),on_false={'type':'minecraft:empty'}))
    return dict(type='minecraft:composite',models=parts)


def fitting(m,slot,front,pistol=False):
    b = m.box
    if slot == 'scope':
        b('dark',1.45,9.25,10,6,9.5)
        b('black',1.8,9.95,11.75,5.8,9.8)
        b('lens',1.32,10.15,11.5,9.8,9.86)
        b('lens',1.32,10.15,11.5,5.73,5.8)
        b('grip',2,9.89,11.8,6.7,7.1)
        b('steel',1,11.75,12.2,7.45,8.45)
    elif slot == 'muzzle':
        b('dark',1.45,7.5,8.95,front-3.6,front)
        b('black',1.6,7.4,9.05,front-1.2,front-.6)
    elif slot == 'grip':
        b('black',1.55,6.1,7.3,1.2,3.7)
        b('grip',1.15,3.9,6.2,1.6,2.98)
    elif slot == 'laser':
        b('steel',1.1,7.2,8.5,2.5,5.3,6.6)
        b('ember',.45,7.6,8.05,2.33,2.5,6.6)
    elif slot == 'stock':
        b('grip',2.15,6.65,9.1,12,17.2)
        b('dark',2.25,5.8,9.22,17,17.9)
    elif slot == 'adapter': b('sand',1.75,9.32,9.91,5.7,9.8)
    else:
        z = 9 if pistol else 4.6
        b('grip',1.65,1.3,4.2,z,z+1.85)
        b('black',1.8,1.2,1.6,z-.15,z+2)


def glass(out):
    # A single mask replaces hundreds of rounded-edge submissions on each scoped frame.
    def chunk(tag, data):
        return struct.pack('>I',len(data))+tag+data+struct.pack('>I',zlib.crc32(tag+data))
    n = 384
    image = bytearray()
    for y in range(n):
        image.append(0)
        for x in range(n):
            r = ((x+.5-n/2)**2 + (y+.5-n/2)**2)**.5/(n/2)
            if r >= .993: color = (9,12,14,255)
            elif r >= .983: color = (68,85,86,255)
            elif r >= .962: color = (24,30,34,248)
            else: color = (8,29,31,round(126*(r/.962)**5))
            image.extend(color)
    path = out/'textures/gui/sprites/optic.png'
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',n,n,8,6,0,0,0))
                     +chunk(b'IDAT',zlib.compress(image,9))+chunk(b'IEND',b''))


def stable_serial(path):
    # libsndfile randomizes the Ogg stream ID. Recompute each page's format checksum.
    raw = bytearray(path.read_bytes())
    offset = 0
    while offset < len(raw):
        assert raw[offset:offset+4] == b'OggS'
        body = offset + 27 + raw[offset+26]
        end = body + sum(raw[offset+27:body])
        struct.pack_into('<I',raw,offset+14,zlib.crc32(path.name.encode()))
        struct.pack_into('<I',raw,offset+22,0)
        crc = 0
        for octet in raw[offset:end]:
            crc ^= octet << 24
            for _ in range(8):
                crc = ((crc << 1) ^ (0x04c11db7 if crc & 0x80000000 else 0)) & 0xffffffff
        struct.pack_into('<I',raw,offset+22,crc)
        offset = end
    path.write_bytes(raw)


def sounds(out, guns):
    # Short filtered noise impulses, no samples or music.
    import numpy as np
    import soundfile as sf
    folder = out/'sounds'
    folder.mkdir(exist_ok=True)
    bank = {}
    rng = np.random.default_rng(217)
    tones = dict(pistol=145, rifle=96, sniper=63, mg=89, shotgun=72, smg=156, dmr=79, rpg=51,
                 quiet=216, latch=650, insert=320, dry=920, hit=1180)
    for name, freq in tones.items():
        t = np.arange(int(24000*(.13 if freq>250 else .47)))/24000
        noise = rng.normal(size=len(t))
        snap = noise*np.exp(-t*(160 if freq>250 else 97))
        low = np.convolve(noise,np.ones(11)/4,mode='same')*np.exp(-t*15)
        body = np.sin(np.pi*2*(freq*t-0.25*freq*t**2))*np.exp(-t*25)
        s = .75*snap + .58*low + .92*body
        if freq>250: s = .4*snap + .6*body + .11*low
        if name=='quiet': s = .21*snap + .2*low + .84*body
        v = np.tanh(s*1.6)*.84
        sf.write(folder/(name+'.ogg'),v,24000,format='OGG',subtype='VORBIS')
        stable_serial(folder/(name+'.ogg'))
        if freq > 250:
            bank[name] = dict(sounds=[NS+':'+name])
    for name, gun in guns.items():
        for action, tone in [('fire',gun['category']), ('quiet','quiet')]:
            pitch = .88 + (zlib.crc32(name.encode())%27)/100
            bank[action+'.'+name] = dict(sounds=[dict(name=NS+':'+tone,pitch=pitch)])
    dump(out/'sounds.json',bank)


def impact_atlas(assets):
    import math
    def chunk(tag,data):
        return struct.pack('>I',len(data))+tag+data+struct.pack('>I',zlib.crc32(tag+data))
    bits=bytearray()
    rng=random.Random(172)
    rim=[(137,130,118),(183,222,243),(170,109,58),(137,149,164)]
    for y in range(32):
        bits.append(0)
        for x in range(256):
            kind=x//32
            u=(x%32-15.5)/16
            v=(y-15.5)/16
            r=math.hypot(u,v)
            pixel=(0,0,0,0)
            if kind==4 and r<1:
                pixel=(255,255,255,int(255*(1-r*r)**2))
            if kind<4:
                rough=r+rng.uniform(-.09,.09)
                if kind==1 and r<.99 and abs(math.sin(math.atan2(v,u)*4+r*.7))<.08:
                    pixel=(199,233,242,255)
                if kind==2 and abs(u)*2+abs(v)<.9:pixel=(111,69,42,255)
                if rough<(.36 if kind==1 else .65):
                    pixel=(*rim[kind],255) if rough>.47 else (43,39,37,255)
                if rough<(.25 if kind==1 else .32):pixel=(16,14,13,255)
            bits.extend(pixel)
    path=assets/'textures/effect/impacts.png'
    path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',256,32,8,6,0,0,0))
                     +chunk(b'IDAT',zlib.compress(bits,9))+chunk(b'IEND',b''))


def filters(assets):
    texture(assets/'textures/effect/heat.png','heat',0xff00ff)
    for mode,name in enumerate(('glass','white','black','iron','night')):
        def render(frag, src, dest, uniform, key, values):
            return dict(vertex_shader='minecraft:core/screenquad',fragment_shader=frag,
                        inputs=[dict(sampler_name='In',target=src)], output=dest,
                        uniforms={uniform:[dict(name=key,type='vec4',value=values)]})
        passes=[render(NS+':post/objective','minecraft:main','focus','Objective','mode',
                       [float(mode),.065,8.,.27]),
                render('minecraft:post/blit','focus','minecraft:main','BlitConfig','ColorModulate',[1.,1.,1.,1.])]
        dump(assets/f'post_effect/{name}.json',dict(targets={'focus':{}},passes=passes))


def panels(assets):
    pigments=dict(white=0xe5e6dc,orange=0xcd7125,magenta=0xb445ac,light_blue=0x65afdd,yellow=0xd2b639,
                  lime=0x80b239,pink=0xd78c9e,gray=0x4b5154,light_gray=0x8f9697,cyan=0x297987,
                  purple=0x814d99,blue=0x3b5492,brown=0x785338,green=0x596f2f,red=0x953734,black=0x25262d,
                  slate=0x53616b,glass=0x3f5363,locked=0x453636)
    for tone,color in pigments.items():
        name='rack_'+tone
        texture(assets/f'textures/item/{name}.png',name,color)
        model=Model(.8)
        model.box(name,15.4,.3,15.7,7.8,8.1)
        for k in range(5):
            pos=.5+3.75*k
            width=.25 if k in (0,4) else .08
            model.box('dark',15.3,pos-width/2,pos+width/2,7.50,7.8)
            model.box('dark',width,.35,15.65,8.1,8.36,pos)
        if tone=='locked':model.box('brass',.8,15.1,15.72,7.3,7.5)
        node=model.save(assets,name)
        path=assets/f'models/item/{name}.json'
        doc=json.loads(path.read_text())
        doc['display']['fixed']=transform([0,0,0],[0,0,0],1.6)
        dump(path,doc)
        dump(assets/f'items/{name}.json',dict(model=node))


def worktops(assets):
    # Wrap the vanilla collision shape and leave the front latch clear.
    for name,tone in {'gun_bench':'sand','ammo_bench':'copper','part_bench':'lens',
                      'iron_storage':'edge','gold_storage':'brass','diamond_storage':'lens'}.items():
        m=Model(.74)
        b=m.box
        b('dark',16.08,-.04,16.04,-.04,16.04)
        b('steel',16.3,.4,1,-.15,16.15)
        b(tone,16.3,14.85,15.5,-.15,16.15)
        for x in [1,15]:
            b('black',1.4,1,14.82,-.24,16.24,x)
            b('edge',.5,13.5,14.05,16.24,16.34,x)
        if name.endswith('storage'):
            for y in [1.6,6,10.4]:
                b('olive',11.8,y,y+3.85,16,16.4)
                b('black',5,y+1.45,y+2.6,16.4,16.65)
                b(tone,3.5,y+1.8,y+2.35,16.65,16.8)
            b(tone,14,16,16.5,1,15)
        else:
            b('walnut',16.75,15.55,16.5,-.38,16.38)
            for y in [1.6,5.8,10]:
                b('grip',11.7,y,y+3.7,16.04,16.23)
                b('edge',3.4,y+1.5,y+2.12,16.23,16.59)
            b('steel',15,16.25,23.5,.5,1.5)
            b(tone,15.5,23.45,24,.3,1.7)
            for i in range(5):
                b('dark',.5,18.2,22.5,1.5,1.9,2+i*1.4)
                b('edge',.9,21.8,22.8,1.7,2,2+i*1.4)
            b('grip',10.6,16.5,16.7,4,14,6.2)
            if name=='gun_bench':
                b('dark',7,16.74,18,8,9.6,6)
                b('steel',4,17.15,17.6,8.3,9.3,11)
                b('wood',3,16.7,18,8,9.75,2)
                b('blue',4,16.4,18,3,6,13)
                b('steel',1,18,20.3,3,6,12)
                b('steel',1,18,20.3,3,6,14)
            elif name=='ammo_bench':
                b('copper',2,16.5,23,4,6,12)
                b('brass',4,22,23,4,9,12)
                b('steel',1,20,22,7.3,8.3,12)
                for i in range(4):
                    b('brass',.95,16.7,18.45,10,11,3+i*1.45)
                    b('copper',.65,18.45,19.3,10.2,10.85,3+i*1.45)
            else:
                b('black',2.5,16.7,19.2,6,11,6)
                b('lens',1.9,17,18.9,11,11.25,6)
                b('steel',.75,16.4,23,4,4.8,13)
                b('steel',4,22.2,23.2,4,5,11.5)
                b('lens',2,21.5,22.5,3.7,6.1,10)
        ref='worktop/'+name
        node=m.save(assets,ref)
        path=assets/f'models/item/{ref}.json'
        doc=json.loads(path.read_text())
        doc['display']['fixed']=transform([0,0,0],[0,0,0],1)
        doc['display']['gui']=transform([24,-34,0],[0,-1.8,0],.57)
        dump(path,doc)
        dump(assets/f'items/{ref}.json',dict(model=node))


def generate(catalog, dest: Path):
    assets = dest/'assets'/NS
    for tone, base in PALETTE.items():
        texture(assets/f'textures/item/{tone}.png',tone,base)
    def register(name, node):
        dump(assets/f'items/{name}.json',dict(model=node, hand_animation_on_swap=False))
    rigs = {}
    for name, gun in catalog['guns'].items():
        slots = {catalog['parts'][i]['slot'] for i in gun['accepts']}
        register(name, weapon(assets,name,dict(gun,slots=slots),rigs))
    from tools.motion import atlas
    atlas(assets, PALETTE)
    dump(dest/'rigs.json',rigs)
    for name, part in catalog['parts'].items():
        slot = part['slot']
        model = Model({'adapter':3.3,'stock':2,'scope':2.8,'extended_mag':3.55}.get(slot,3.25))
        from tools.variants import accessory
        accessory(model,name,part,fitting)
        model.center_icon()
        if slot=='extended_mag':
            if name.startswith('ammo_mod'):
                model.box('copper',1.7,8,8.6,6.95,9.05)
            for i in range(part['level']):
                model.box('brass',1.84,6.95+i*.51,7.23+i*.51,7.1,8.9)


        if slot=='laser': model.box('ember',1.15,7.9,8.16,7.7,8.18)
        register(name,model.save(assets,name))
    for name, size in catalog['ammo'].items():
        m = Model(1.15)
        height = 4+min(4,50/size)
        for x,y in [(6,3),(9,4)]:
            m.box('ember' if name=='12g' else 'brass',2,y,y+height,7,9,x)
            m.box('copper',1.4,y+height,y+height+1.6,7.3,8.7,x)
            m.box('brass',2.3,y-.5,y,6.87,9.13,x)
        register(name,m.save(assets,name))
    for tier,tone in [('iron','steel'),('gold','brass'),('diamond','lens')]:
        for kind in ['_box','_storage']:
            m = Model(1.05)
            m.box('olive',7,4,10,3,13)
            m.box(tone,7.5,9,10.5,2.75,13.25)
            m.box('dark',1.5,7,10,7,9,4.4)
            m.box('black',1.5,10.5,11.3,6,10)
            register(tier+kind,m.save(assets,tier+kind))
    glass(assets)
    filters(assets)
    impact_atlas(assets)
    panels(assets)
    worktops(assets)
    dump(dest/'handling.json', {n:[g['gravity'],g['drag'],g['life'],g['aim'],g['zoom'],g['category']]
                               for n,g in catalog['guns'].items()})
    sounds(assets,catalog['guns'])
    dump(dest/'visual-index.json', {k:list(catalog[k]) for k in ('guns','ammo','parts')})
