"""Compact model coordinates in sixteenths, centered on the receiver. No external artwork."""
import random
import struct
import zlib


def atlas(assets, palette):
    def chunk(tag,data):
        return struct.pack('>I',len(data))+tag+data+struct.pack('>I',zlib.crc32(tag+data))
    colors=list(palette.items())
    rnd=random.Random(17)
    pixels=bytearray()
    for y in range(128):
        pixels.append(0)
        for x in range(512):
            i=(y//32)*4+x//128
            name,rgb=colors[i] if i<len(colors) else ('',0)
            shade=rnd.randint(-10,10)
            if name in ['wood','walnut']:shade+=(y*27%22)-9
            if name=='grip' and (x+y)%3==1:shade-=17
            if name=='lens':shade+=60 if 3<(x+y)%11<7 else -16
            pixels.extend(max(0,min(255,((rgb>>s)&255)+shade)) for s in (16,8,0))
    path=assets/'textures/effect/range.png'
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_bytes(b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>IIBBBBB',512,128,8,2,0,0,0))
                     +chunk(b'IDAT',zlib.compress(pixels,9))+chunk(b'IEND',b''))


def rig(name, gun, model, slots, fitting, factory, front, pistol, bull, palette):
    buckets={}
    def add(key, box):
        index=list(palette).index(box['faces']['up']['texture'][1:])
        origin=box['from']
        size=[round(b-a,4) for a,b in zip(origin,box['to'])]
        buckets.setdefault(key,[]).append([index,*[round(p-8,4) for p in origin],*size])
    for box in model.elements:
        x,y,z=box['from']
        X,Y,Z=box['to']
        color=box['faces']['up']['texture'][1:]
        part='body'
        if pistol and y>=7:part='slide'
        if not pistol and x>8.7 and z==7 and color=='edge':part='bolt'
        if gun['category']=='shotgun' and y==6.25:part='pump'
        if name=='minigun' and z<front:part='rotor'
        if not pistol and Y<=7.1 and (4<=z<=4.8 or (bull and 10.5<z<=11.5)) and y<6:part='magazine'
        if pistol and y<=3:part='magazine'
        if gun['category']=='rpg' and z<front:part='rocket'
        add(part,box)
    for index,slot in enumerate(slots):
        if slot not in gun['slots']:continue
        layer=factory()
        fitting(layer,slot,front,pistol)
        for box in layer.elements:add(str(index),box)
    detail=factory()
    b=detail.box
    if gun['category'] not in ['rpg','pistol']:
        b('black',.44,8.1,8.5,6.8,8.32,6.87)
        b('edge',.35,8.25,8.65,6.78,7.43,6.63)
        if gun['bolt']=='manual_action':
            b('steel',1.45,8.25,8.65,8.7,9.1,9.5)
            b('black',.68,8.15,8.86,8.56,9.27,10.28)
    if gun['category']=='pistol':
        b('black',1.32,3.42,6.35,9.2,10.65)
    for box in detail.elements:add('magazine' if pistol else 'bolt',box)
    if 'scope' in gun['slots']:
        dot=factory()
        dot.box('steel',1.65,9.25,9.63,6.1,8.72)
        dot.box('black',1.65,10.86,11.06,6.35,7.0)
        for x in (7.295,8.705):dot.box('dark',.24,9.61,10.86,6.35,7.0,x)
        dot.box('ember',.12,10.12,10.24,6.46,6.58)
        for box in dot.elements:add('dot',box)
    case=factory()
    radius=.43 if gun['ammo']=='12g' else .27 if pistol else .34
    case.box('ember' if gun['ammo']=='12g' else 'brass',radius,-radius/2,radius/2,7.64,8.36)
    case.box('brass',radius+.06,-radius/2-.03,radius/2+.03,8.31,8.44)
    for box in case.elements:
        for axis in ('from','to'):box[axis][1]+=8
        add('case',box)
    return buckets
