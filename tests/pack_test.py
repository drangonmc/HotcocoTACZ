"""An original data-only extension. Fixture generated in a temporary directory."""
import json
import tempfile
import zipfile
from pathlib import Path
from tools.addons import load_addons


def check_pack(base):
    with tempfile.TemporaryDirectory(dir='build') as tmp:
        pkg = Path(tmp)/'range.zip'
        with zipfile.ZipFile(pkg,'w') as out:
            def put(name,obj):
                out.writestr('data/range/'+name+'.json',json.dumps(obj))
            put('index/ammo/blue',{'stack_size':24})
            put('index/guns/cadet',{'type':'pistol','data':'range:cadet_data'})
            put('data/guns/cadet_data',dict(ammo='range:blue',ammo_amount=9,bolt='closed_bolt',rpm=330,
                bullet=dict(speed=160,gravity=.14,life=.8,damage=3),fire_mode=['semi'],
                reload=dict(type='magazine',feed=dict(empty=1.1,tactical=.8),cooldown=dict(empty=2,tactical=1.2))))
            put('tacz_tags/attachments/allow_attachments/cadet',['tacz:sight_t2'])
            put('recipes/gun/cadet',{'result':{'id':'range:cadet','type':'gun'},
                'materials':[{'item':{'tag':'forge:ingots/iron'},'count':3}]})
        modified = load_addons(base,[pkg])
        g=modified['guns']['range__cadet']
        assert g['ammo']=='range__blue' and g['capacity']==9 and g['damage']==3
        assert g['accepts']==['sight_t2'] and modified['ammo']['range__blue']==24
        assert modified['recipes']['range__cadet']['cost']=={'iron_ingot':3}
        assert 'range__cadet' not in base['guns']
        try:
            load_addons(base,[pkg,pkg])
        except ValueError:
            pass
        else:
            raise AssertionError('duplicate id was not rejected')
        print('PASS addon zip, references, materials and duplicate check')
