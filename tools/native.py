"""Build a matched native pair from the same data, without repackaging Minecraft or any loader."""
import json
import shutil
from pathlib import Path

FIXTURES = dict(gun_bench='BARREL', ammo_bench='BARREL', part_bench='BARREL',
                iron_storage='BARREL', gold_storage='BARREL', diamond_storage='BARREL',
                iron_box='PAPER', gold_box='PAPER', diamond_box='PAPER',
                case='ITEM_FRAME', pegboard='ITEM_FRAME', glow_board='GLOW_ITEM_FRAME',
                statue='ARMOR_STAND', range_target='TARGET', rail_target='MINECART')


NAMES = dict(gun_bench='枪械工作台',ammo_bench='弹药工作台',part_bench='配件工作台',
             iron_storage='铁弹药库',gold_storage='金弹药库',diamond_storage='钻石弹药库',
             iron_box='铁弹药盒',gold_box='金弹药盒',diamond_box='钻石弹药盒',case='枪械展示柜',
             pegboard='枪械挂板',glow_board='发光挂板',statue='射击雕像',range_target='训练标靶',rail_target='移动标靶')


def entries(catalog):
    for name in catalog['guns']:
        yield name,'PAPER',1,'gun'
    for name,size in catalog['ammo'].items():
        yield name,'PAPER',size,'ammo'
    for name in catalog['parts']:
        yield name,'PAPER',64,'part'
    for name,carrier in FIXTURES.items():
        size=1 if name.endswith(('_storage','_box')) or carrier=='MINECART' else 16 if name=='statue' else 64
        yield name,carrier,size,'fixture'


def build_pair(catalog,role,dest,dependencies,compile_to,pack):
    native=compile_to('native-'+role,['native/common','native/'+role],dependencies+[dest])
    shutil.copytree(dest,native,dirs_exist_ok=True)
    data=sorted(entries(catalog),key=lambda x:x[0])
    if len(set(row[0] for row in data))!=len(data):
        raise ValueError('Duplicate native item name')
    table=native/'cn/hotcoco/tacz/registration/items.tsv'
    table.write_bytes(''.join('\t'.join(map(str,line))+'\n' for line in data).encode('utf8'))
    resources=Path('native/resources')
    if role=='server':
        shutil.copy2(resources/'hotcocotacz.lophine.mixins.json',native)
        meta=json.loads((resources/'leaves-plugin.json').read_text(encoding='utf8'))
        meta['version']=(dest/'plugin.yml').read_text(encoding='utf8').split("version: '",1)[1].split("'",1)[0]
        (native/'leaves-plugin.json').write_text(json.dumps(meta,indent=2),encoding='utf8')
    else:
        shutil.copy2(resources/'hotcocotacz.native.mixins.json',native)
        meta=native/'fabric.mod.json'
        info=json.loads(meta.read_text(encoding='utf8'))
        info['mixins'].append('hotcocotacz.native.mixins.json')
        info['entrypoints']['main']=['cn.hotcoco.tacz.NativeClient']
        info['name']+=' Native'
        meta.write_text(json.dumps(info,ensure_ascii=False,indent=2),encoding='utf8')
        root=native/'assets/hotcocotacz'
        for lang in (root/'lang').glob('*.json'):
            keys=json.loads(lang.read_text(encoding='utf8'))
            for name,_,_,_ in data:
                label=name.upper().replace('_',' ')
                chinese=lang.stem=='zh_cn'
                keys['item.hotcocotacz.'+name]=NAMES.get(name,label) if chinese else label
                if name in catalog['guns']:
                    gun=catalog['guns'][name]
                    mag=gun['capacity'] or ('背包' if chinese else 'Belt')
                    keys['guide.hotcocotacz.'+name]=f"{gun['ammo'].upper()}  ·  {mag}  ·  {gun['rpm']} RPM"
                elif name in catalog['ammo']:
                    limit=catalog['ammo'][name]
                    keys['guide.hotcocotacz.'+name]=f"每组 {limit} 发" if chinese else f"{limit} rounds per stack"
                elif name in catalog['parts']:
                    count=sum(name in gun['accepts'] for gun in catalog['guns'].values())
                    keys['guide.hotcocotacz.'+name]=f"适配 {count} 把枪 · 手持枪械按 Z" if chinese else f"Fits {count} weapons"
            lang.write_text(json.dumps(keys,ensure_ascii=False,indent=2),encoding='utf8')
        for name,carrier in FIXTURES.items():
            item=root/'items'/(name+'.json')
            if name.endswith('_bench'):
                spec=json.loads((root/'items/worktop'/f'{name}.json').read_text(encoding='utf8'))
                item.write_text(json.dumps(spec),encoding='utf8')
            if not item.exists():
                spec={'model':{'type':'minecraft:model','model':'minecraft:item/'+carrier.lower()}}
                if carrier in ('BARREL','TARGET'):
                    spec['model']['model']='minecraft:block/'+carrier.lower()
                item.write_text(json.dumps(spec),encoding='utf8')
    pack(role+'-native',native,native_mode=True)
