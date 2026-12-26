"""Build-time importer for additional declarative TaCZ 1.x packs.
Only reads JSON in the pack. Never extracts or executes pack content.
"""
import math
import re
import zipfile
from pathlib import Path
from collections import Counter
from tools.catalog import parse, effects, gun_rule, material, key

KINDS = ('guns','ammo','attachments','slot_adapters')
GROUPS = {'pistol','rifle','sniper','shotgun','mg','smg','dmr','rpg'}
SLOTS = {'scope','muzzle','laser','grip','stock','extended_mag','adapter'}
VALID = re.compile(r'^[a-z0-9_.-]{1,48}$')


def short(ns, value):
    owner, local = value.split(':',1) if ':' in value else (ns,value)
    result = local if owner=='tacz' else owner+'__'+local
    if not VALID.fullmatch(result):
        raise ValueError('Unsupported ID: '+value)
    return result


def collect(path):
    if path.is_dir():
        for p in sorted(path.rglob('*.json')):
            if p.stat().st_size<=512*1024 and p.resolve().is_relative_to(path.resolve()):
                yield p.relative_to(path).as_posix(),p.read_bytes()
    else:
        with zipfile.ZipFile(path) as z:
            for f in z.infolist():
                if f.filename.endswith('.json') and f.file_size<=512*1024:
                    yield f.filename,z.read(f)


def validate(name,g):
    if g['category'] not in GROUPS or not g['modes'] or set(g['modes'])-{'semi','auto','burst'}:
        raise ValueError('Unsupported firing group: '+name)
    for k,low,high in [('capacity',1,512),('rpm',1,2400),('pellets',1,32),('burst',1,16),
                       ('speed',1,1600),('life',.05,10),('damage',0,1000),('blast',0,12),
                       ('power',0,1000),('empty',.05,60),('tactical',.05,60),('drag',0,.99)]:
        if not low<=g[k]<=high:
            raise ValueError(f'{name}: unsupported {k}')
    if any(not 1<=n<=512 for n in g['extended']) or g['timing'].get('loop',1)<=0:
        raise ValueError('Reload values out of bounds: '+name)


def load_addons(base, paths):
    if not paths:
        return base
    catalog={k:dict(v) for k,v in base.items()}
    files={}
    namespaces=set()
    total=0
    for path in paths:
        for name, raw in collect(Path(path)):
            match=re.fullmatch(r'(?:(?:[^/]+)/)?(assets|data)/([a-z0-9_.-]+)/(.*)\.json',name)
            if not match:
                continue
            tree,ns,local=match.groups()
            if ns in ('minecraft','forge','tacz') or not local.startswith(('index/','data/','recipes/','tacz_tags/','display/')):
                continue
            if '..' in local or '\\' in local or local.startswith('/'):
                raise ValueError('Invalid resource path')
            total+=len(raw)
            if total>32*1024*1024 or len(files)>=12000:raise ValueError('Too many definitions')
            k=(tree,ns,local)
            if k in files:raise ValueError('Duplicate definition: '+name)
            files[k]=parse(raw.decode('utf-8-sig'))
            namespaces.add(ns)

    def fetch(tree,ns,folder,reference):
        if ':' in reference:ns,reference=reference.split(':',1)
        return files.get((tree,ns,folder+'/'+reference))

    def expand(ns,ids,stack=()):
        for entry in ids:
            if not entry.startswith('#'):
                yield short(ns,entry)
                continue
            tag=entry[1:]
            if tag in stack or len(stack)>20:raise ValueError('Cyclic tag '+tag)
            rows=fetch('data',ns,'tacz_tags/attachments',tag)
            if rows is None:raise ValueError('Unresolved tag '+tag)
            yield from expand(tag.split(':')[0] if ':' in tag else ns,rows,stack+(tag,))

    indices=[]
    existing=set(catalog['guns'])|set(catalog['ammo'])|set(catalog['parts'])
    for (tree,ns,local),doc in sorted(files.items()):
        if tree!='data':continue
        if local.startswith('recipes/') and isinstance(doc.get('result'),dict) and 'id' in doc['result']:
            result=doc['result']
            identifier=short(ns,result['id'])
            if identifier in catalog['recipes']:raise ValueError('Duplicate recipe '+identifier)
            cost=Counter()
            for line in doc['materials']:
                cost[material(line['item'])]+=line.get('count',1)
            amount=result.get('count',1)
            if not cost or min(cost.values())<=0 or not 1<=amount<=512:raise ValueError('Invalid costs '+identifier)
            catalog['recipes'][identifier]=dict(cost=dict(cost),amount=amount,
                    fitted=[short(ns,x) for x in result.get('attachments',{}).values()])
        if not local.startswith('index/'):continue
        _,kind,local=local.split('/',2)
        if kind not in KINDS:continue
        name=short(ns,local)
        if name in existing:raise ValueError('Duplicate ID '+name)
        existing.add(name)
        if kind=='ammo':
            size=doc.get('stack_size',64)
            if not 1<=size<=99:raise ValueError('Ammo stack size '+name)
            catalog['ammo'][name]=size
            continue
        data=fetch('data',ns,'data/'+kind,doc['data'])
        display=fetch('assets',ns,'display/'+kind,doc.get('display',local+'_display')) or {}
        if data is None:raise ValueError('Missing data: '+name)
        if kind=='guns':
            indices.append((ns,local,name,doc,data,display))
        else:
            slot=doc.get('type','adapter')
            if slot not in SLOTS:raise ValueError('Unsupported attachment slot '+slot)
            zoom=display.get('zoom',[1.3])
            if not zoom or min(zoom)<1 or max(zoom)>32:raise ValueError('Unsupported zoom '+name)
            catalog['parts'][name]=dict(slot=slot,effects=effects(data),
                lens=display.get('scope_lens',{}).get('vision_mode','NORMAL'),
                hideFlash=data.get('flash_hider',0),silencing=data.get('silence',{}).get('distance_addend',0),
                zoom=zoom,level=data.get('extended_mag_level',0),
                quiet=data.get('silence',{}).get('use_silence_sound',False),
                blade=data.get('melee',{}).get('damage',0),fits=sorted(set(expand(ns,doc.get('allowed_attachments',[])))))
    if existing==set(base['guns'])|set(base['parts'])|set(base['ammo']):
        raise ValueError('No supported non-default TaCZ definitions in extraPacks')
    for ns,local,name,doc,rule,display in indices:
        if rule.get('script') not in (None,'tacz:xmag_reload_logic'):
            raise ValueError('Custom Lua not supported: '+name)
        rule['ammo']=short(ns,rule['ammo'])
        if rule['ammo'] not in catalog['ammo']:raise ValueError('Unknown ammo for '+name)
        rule['bullet'].setdefault('extra_damage',{})
        rule.setdefault('draw_time',.3)
        rule.setdefault('aim_time',.2)
        rule.setdefault('sprint_time',.2)
        rule.setdefault('weight',3)
        rule.setdefault('inaccuracy',dict(stand=4,move=5,sneak=2,aim=.12,lie=1))
        rule.setdefault('recoil',dict(pitch=[dict(value=[.6,.6])],yaw=[dict(value=[-.2,.2])]))
        if 'builtin_attachments' in rule:
            for slot,v in rule['builtin_attachments'].items():
                if isinstance(v,str):rule['builtin_attachments'][slot]=short(ns,v)
                else:
                    v['attachments']=[short(ns,x) for x in v['attachments']]
                    if 'default_attached' in v:v['default_attached']=short(ns,v['default_attached'])
        rule['exclusive_attachments']={short(ns,k):v for k,v in rule.get('exclusive_attachments',{}).items()}
        allowed=files.get(('data',ns,'tacz_tags/attachments/allow_attachments/'+local),[])
        allow=set(expand(ns,allowed))
        fitted=catalog['recipes'].get(name,{}).get('fitted',[])
        if (allow|set(fitted))-catalog['parts'].keys():raise ValueError('Unknown part for '+name)
        g=gun_rule(doc,rule,display,catalog['parts'],allow,fitted)
        validate(name,g)
        catalog['guns'][name]=g
    if set(catalog['recipes'])-existing:raise ValueError('Unknown recipe product')
    return catalog
