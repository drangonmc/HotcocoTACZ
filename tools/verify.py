"""Run on a clean build to check the packaging boundary and asset links."""
from pathlib import Path
import io
import json
import zipfile
import soundfile

build = Path(__file__).resolve().parents[1]/'build'


def jar(role):
    found = list((build / ('native' if role.endswith('-native') else 'compat')).glob(f'HotcocoTACZ-{role}-*.jar'))
    if len(found) != 1:
        raise RuntimeError(f'Expected one {role} jar in {build}, got {found}')
    z = zipfile.ZipFile(found[0])
    assert z.testzip() is None
    for p in z.namelist():
        assert not p.endswith(('.class',)) or p.startswith('cn/hotcoco/tacz/'), p
        assert not p.startswith(('assets/tacz/', 'com/tacz/')), p
    return z


with jar('server') as server, jar('client') as client:
    assert not any(p.endswith(('.ogg','.png')) or p.startswith('assets/') for p in server.namelist())
    assert 'fabric.mod.json' not in server.namelist()
    assert 'plugin.yml' not in client.namelist() and 'catalog.json' not in client.namelist()
    data = json.loads(server.read('catalog.json'))
    index = json.loads(client.read('visual-index.json'))
    for k, n in [('guns',70),('parts',134),('ammo',25),('recipes',199)]:
        assert len(data[k]) >= n, k
        if k != 'recipes':
            assert sorted(index[k]) == sorted(data[k]), k
    all_items = set(data['guns']) | set(data['parts']) | set(data['ammo'])
    assert len(all_items) == sum(len(data[k]) for k in index)
    assert set(data['recipes']) <= all_items
    for recipe in data['recipes'].values():
        assert recipe['amount'] > 0 and all(value > 0 for value in recipe['cost'].values())
        assert set(recipe['fitted']) <= set(data['parts'])
    assets = 'assets/hotcocotacz/'
    def resource(folder, ref, extension):
        assert ref.startswith('hotcocotacz:')
        return assets + folder + '/' + ref.split(':')[1] + '.' + extension

    def check_model(node):
        if node['type'] == 'minecraft:empty':
            return
        if node['type'] == 'minecraft:condition':
            check_model(node['on_true'])
            check_model(node['on_false'])
        elif node['type'] == 'minecraft:composite':
            for piece in node['models']:
                check_model(piece)
        else:
            model = json.loads(client.read(resource('models', node['model'], 'json')))
            assert model['elements']
            for texture in model['textures'].values():
                assert client.read(resource('textures', texture, 'png')).startswith(b'\x89PNG')
            for box in model['elements']:
                assert all(-16 <= a < b <= 32 for a, b in zip(box['from'], box['to'])), node
                for face in box['faces'].values():
                    assert face['texture'][1:] in model['textures']

    items = [n for n in client.namelist() if n.startswith(assets+'items/')]
    assert len(items)==len(all_items)+31 and all_items <= {Path(n).stem for n in items}
    for item in items:
        check_model(json.loads(client.read(item))['model'])
    rigs=json.loads(client.read('rigs.json'))
    assert set(rigs)==set(data['guns'])
    assert all('body' in parts and 'case' in parts for parts in rigs.values())
    for part in rigs.values():
        for group in part.values():
            for color,x,y,z,sx,sy,sz in group:
                assert 0<=color<16 and min(sx,sy,sz)>0
    sounds = json.loads(client.read(assets+'sounds.json'))
    for gun in data['guns']:
        assert 'fire.'+gun in sounds and 'quiet.'+gun in sounds
    referenced = set()
    for event in sounds.values():
        for sound in event['sounds']:
            name = sound if isinstance(sound, str) else sound['name']
            referenced.add(resource('sounds', name, 'ogg'))
    assert len(referenced) == 13
    for name in referenced:
        samples, rate = soundfile.read(io.BytesIO(client.read(name)))
        assert rate == 24000 and len(samples) > 2000 and .02 < max(abs(samples)) <= 1
    for entry in client.namelist():
        if entry.endswith('.json'):
            json.loads(client.read(entry))
    print(f'PASS {len(items)} item definitions, {len(sounds)} sound events, {len(referenced)} decoded effects')
    print('PASS no client assets on server, no server rules on client, dependencies provided externally')

# Native bundles are separately built. A missing ID, changed capacity or crossed pair is a release error.
with jar('server-native') as server, jar('client-native') as client:
    table='cn/hotcoco/tacz/registration/items.tsv'
    assert server.read(table)==client.read(table)
    assert not any(p.startswith('assets/') or p.endswith(('.png','.ogg','.fsh')) for p in server.namelist())
    assert 'leaves-plugin.json' in server.namelist() and 'catalog.json' not in client.namelist()
    assert json.loads(server.read('catalog.json'))==data
    assert json.loads(server.read('leaves-plugin.json'))['main']=='cn.hotcoco.tacz.HotcocoTACZ'
    assert 'hotcocotacz.native.mixins.json' in json.loads(client.read('fabric.mod.json'))['mixins']
    rows=[line.split('\t') for line in client.read(table).decode().splitlines()]
    keys={r[0] for r in rows}
    assert len(keys)==len(rows)==len(all_items)+15 and all_items<=keys
    for name,material,size,group in rows:
        assert 1<=int(size)<=99
        if name in data['guns']: assert int(size)==1 and group=='gun'
        if name in data['ammo']: assert data['ammo'][name]==int(size) and group=='ammo'
        assert assets+'items/'+name+'.json' in client.namelist()
    for section in ('en_us','zh_cn'):
        dictionary=json.loads(client.read(assets+'lang/'+section+'.json'))
        assert all('item.hotcocotacz.'+name in dictionary for name in keys)
    print('PASS',len(rows),'matching native registrations, translations, stack limits and models')
