"""Read numeric rules and identifiers only. Never ship upstream files or run pack scripts."""
import json
import re
from pathlib import Path

MATERIALS = {
    'ingots/iron': 'iron_ingot', 'ingots/gold': 'gold_ingot', 'ingots/copper': 'copper_ingot',
    'ingots/netherite': 'netherite_ingot', 'gems/lapis': 'lapis_lazuli', 'gems/amethyst': 'amethyst_shard',
    'nuggets/iron': 'iron_nugget', 'rods/blaze': 'blaze_rod', 'rods/wooden': 'stick',
    'dusts/redstone': 'redstone', 'dusts/glowstone': 'glowstone_dust',
}


def read(path):
    # JSON with comments. Preserve quoted strings including URL slashes.
    text = path.read_text(encoding='utf-8-sig')
    text = re.sub(r'"(?:\\.|[^"\\])*"|/\*.*?\*/|//[^\r\n]*',
                  lambda m: m[0] if m[0][0] == '"' else '', text, flags=re.S)
    return json.loads(re.sub(r',(\s*[}\]])', r'\1', text))


def key(name):
    return name.split(':')[-1]


def material(item):
    name = key(item.get('tag', item.get('item')))
    return MATERIALS.get(name, name.split('/')[-1])


def scan(source: Path):
    root = source / 'src/main/resources/assets/tacz/custom/tacz_default_gun'
    data = root / 'data/tacz'
    tags = data / 'tacz_tags/attachments'
    indexes = {kind: {p.stem: read(p) for p in sorted((data / 'index' / kind).glob('*.json'))}
               for kind in ('guns', 'ammo', 'attachments', 'slot_adapters')}

    def expand(entries, seen=()):
        for name in entries:
            if name.startswith('#'):
                if name in seen:
                    raise ValueError(f'cyclic tag {name}')
                yield from expand(read(tags / (key(name) + '.json')), (*seen, name))
            else:
                yield key(name)

    recipes = {}
    for p in sorted((data / 'recipes').rglob('*.json')):
        recipe = read(p)
        product = recipe['result']
        recipes[key(product['id'])] = dict(cost={material(m['item']): m.get('count', 1) for m in recipe['materials']},
                                          amount=product.get('count', 1),
                                          fitted=list(map(key, product.get('attachments', {}).values())))
    ammo = {k: v['stack_size'] for k, v in indexes['ammo'].items()}
    parts = {}
    for kind in ('attachments', 'slot_adapters'):
        for name, index in indexes[kind].items():
            props = read(data / 'data' / kind / (key(index['data']) + '.json'))
            display = read(root / 'assets/tacz/display' / kind / (key(index['display']) + '.json'))
            props.update(props.get('recoil', {}))
            if 'ads_addend' in props:
                props.setdefault('ads', {'addend': props['ads_addend']})
            mods = {k: [v.get('addend', 0), v.get('percent', 0), v.get('multiplier', 1)]
                    for k, v in props.items() if isinstance(v, dict) and
                    {'multiplier', 'addend', 'percent'}.intersection(v)}
            parts[name] = dict(slot=index.get('type', 'adapter'), mods=mods,
                               zoom=display.get('zoom', [1.3]), level=props.get('extended_mag_level', 0),
                               quiet=props.get('silence', {}).get('use_silence_sound', False),
                               blade=props.get('melee', {}).get('damage', 0),
                               fits=sorted(set(expand(index.get('allowed_attachments', [])))))
    guns = {}
    for name, index in indexes['guns'].items():
        rule = read(data / 'data/guns' / (key(index['data']) + '.json'))
        bullet = rule['bullet']
        extra = bullet['extra_damage']
        trigger = rule.get('burst_data', {})
        charge = rule.get('charging', {}).get('semi', {})
        script = rule.get('script_param', {})
        reload = rule['reload'].get('cooldown', {'empty': script.get('intro_empty'), 'tactical': script.get('intro')})
        melee = rule.get('melee', {})
        tag = tags / 'allow_attachments' / (name + '.json')
        factory = [x if isinstance(x, dict) else {'attachments':[x], 'default_attached':x}
                   for x in rule.get('builtin_attachments', {}).values()]
        builtins = {key(x) for group in factory for x in group['attachments']}
        allow = set(expand(read(tag))) if tag.exists() else set()
        fitted = recipes[name]['fitted']
        for group in factory:
            if 'default_attached' in group and all(parts[v]['slot'] != parts[key(group['default_attached'])]['slot']
                                                   for v in fitted):
                fitted.append(key(group['default_attached']))
        kick = rule['recoil']
        ranges = [[x['distance'] if isinstance(x['distance'], (float, int)) else 10000,
                   x['damage']] for x in extra.get('damage_adjust', [])]
        guns[name] = dict(
            category=index['type'], ammo=key(rule['ammo']), capacity=rule.get('ammo_amount', 0),
            extended=rule.get('extended_mag_ammo_amount', []), bolt=rule['bolt'],
            modes=rule['fire_mode'], adjust=rule.get('fire_mode_adjust', {}),
            rpm=rule['rpm'], burst=trigger.get('count', 3), bpm=trigger.get('bpm', 900),
            continuous=trigger.get('continuous_shoot', False), interval=trigger.get('min_interval', .3),
            charge=round(charge.get('fire_threshold', 0) / charge.get('increase_per_tick', 1)),
            damage=bullet['damage'], ranges=ranges, pellets=bullet.get('bullet_amount', 1),
            head=extra.get('head_shot_multiplier', 1), armor=extra.get('armor_ignore', 0),
            speed=bullet['speed'], gravity=bullet['gravity'], drag=bullet.get('friction', 0),
            life=bullet['life'], pierce=bullet.get('pierce', 1), impact=bullet.get('knockback', 0),
            blast=bullet.get('explosion', {}).get('radius', 0), power=bullet.get('explosion', {}).get('damage', 0),
            spread=rule['inaccuracy'], pitch=max(abs(v) for v in kick['pitch'][0]['value']),
            yaw=max(abs(v) for v in kick['yaw'][0]['value']),
            aim=rule['aim_time'], draw=rule['draw_time'], empty=reload['empty'], tactical=reload.get('tactical', reload['empty']),
            cycle=rule.get('bolt_action_time', script.get('bolt_time', 0)),
            timing={k: v for k, v in script.items() if type(v) in (int, float)},
            melee=melee.get('default', {}).get('damage', 2), reach=melee.get('distance', 1),
            accepts=sorted((allow | builtins | set(fitted)).intersection(parts)), builtins=sorted(builtins))
    if list(map(len, [guns, ammo, parts, recipes])) != [70, 25, 134, 199]:
        raise ValueError('Expected the default TaCZ 1.2.0 pack. Check the reference revision.')
    return dict(guns=guns, ammo=ammo, parts=parts, recipes=recipes)
