"""Original silhouette details. Keep these optional solids attached to the receiver, not the magazine."""
def receiver(m,name,g,front):
    b=m.box
    group=g['category']
    if group=='pistol':
        if name in ('deagle','deagle_golden','timeless50'):
            b('brass' if name!='deagle' else 'edge',2,8.1,9.34,front-.74,7)
            b('black',1,7.42,8.02,front-.39,5.2)
        if name.startswith(('taurus','rhino')):
            b('steel',1.1,7.3,8.25,front-1.7,front+.6)
            b('dark',.99,8.39,9.43,front-1.6,front+.68)
        return
    if group=='rpg':
        b('olive',.5,10.15,11,3,10,6.1)
        b('steel',.6,9.7,10.7,3,4,6.5)
        return
    if name in ('m16a1','m16a4','qbz_95','g36k','aug','p90'):
        b('dark',1.3,10.68,11.4,4.1,10.8)
        for z in (4.15,10): b('black',1.12,9.18,10.7,z,z+.68)
        if name=='p90': b('wood',1.82,9.3,9.86,.1,8)
    elif name.startswith(('ak','rpk','type_81')):
        b('steel',.82,8.72,9.47,front+1,3.2)
        b('black',1.18,8.76,9.74,3,3.6)
        b('dark',1.1,8.25,9.72,front+.7,front+1.3)
        b('wood' if name in ('ak47','rpk') else 'grip',2.13,7.2,8.51,front+2,4.65)
    elif group in ('dmr','sniper'):
        b('steel',1.38,7.46,8.91,front-1,front+1)
        if name in ('m107','hm50b','m95','mrad'):
            b('dark',2.2,7.15,9,front-1.47,front+.15)
            for x in (6.9,9.1):
                b('black',.16,7.51,8.68,front-1.28,front-.81,x)
                b('black',.16,7.51,8.68,front-.65,front-.23,x)
        for x in (7.1,8.9):
            b('grip',.39,6.49,7.1,front+1.48,2.4,x)
            b('black',.67,6.41,7.29,front+1.28,front+1.86,x)
    elif group=='mg':
        if name=='minigun':
            for z in [front,1.5]:
                b('grip',3.58,6.83,10.25,z,z+.42)
        else:
            for i in range(5):
                b('brass',.27,7-i*.46,7.42-i*.46,5,6.5,5.83)
    elif name.startswith(('scar','hk','mk18','mcx','urgi','m4a1')):
        for x in [6.96,9.04]:
            b('black',.2,7.48,7.93,front+1.52,4.54,x)
            for i in range(4):
                b('steel',.24,7.5,7.87,1+i*.71,1.36+i*.71,x)
        if name.startswith('scar'):b('sand',2.12,8.56,9.02,1,10.3)
    if name in ('m1897','m870','spas_12'):
        for i in range(7):
            z=1.9+i*.38
            b('walnut' if name!='spas_12' else 'dark',2.13,6.17,7.72,z,z+.19)


def accessory(m,name,part,standard):
    slot=part['slot']
    b=m.box
    if slot=='scope' and name.startswith(('sight','oem')):
        m.scale=3.2
        b('grip',2.6,6,6.66,6.5,9.5)
        for x in (6.94,9.06): b('steel',.43,6.6,8.9,6.9,8.2,x)
        b('dark',2.5,8.71,9.18,6.83,8.28)
        b('ember',.24,7.6,7.86,7.91,8.11)
        return
    if slot=='muzzle' and 'bayonet' in name:
        m.scale=2
        b('walnut',.8,7.3,8.52,8,11)
        b('black',.78,6.68,9.47,7.62,8.04)
        b('edge',.41,7.4,8.57,4.17,7.65)
        b('steel',.39,7.53,8.07,3.37,4.17)
        return
    if slot=='muzzle' and 'brake' in name:
        b('steel',1.86,7,8.94,6.1,9.9)
        for i in range(3):b('black',2,7.34,8.47,6.56+i*.94,6.9+i*.94)
        return
    if slot=='adapter':
        depth=.5 if name.endswith('low') else 1.4 if name.endswith('high') else .9
        b('grip',1.5,6.6,7.06,5.9,10.1)
        for z in [6.2,9.28]: b('steel',1.1,7,7+depth,z,z+.5)
        b('sand',1.29,7+depth,7.42+depth,6,10)
        return
    if slot=='grip' and ('afg' in name or 'troy' in name):
        b('dark',1.42,8.14,8.8,5.9,10.1)
        for i in range(5): b('grip',1.26,5.88+i*.45,6.67+i*.45,8.7-i*.52,9.46-i*.52)
        return
    standard(m,slot,7)
    if slot=='scope' and max(part['zoom'])>=4:
        m.scale=2.25
        b('grip',2.42,9.8,12,4.1,6.4)
        b('lens',1.99,10,11.8,4.04,4.2)
        b('edge',2.42,9.8,12,4.6,4.83)
