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
    return parse(path.read_text(encoding='utf-8-sig'))


def parse(text):
    text = re.sub(r'"(?:\\.|[^"\\])*"|/\*.*?\*/|//[^\r\n]*',
                  lambda m: m[0] if m[0][0] == '"' else '', text, flags=re.S)
    return json.loads(re.sub(r',(\s*[}\]])', r'\1', text))


def key(name):
    return name.split(':')[-1]


def material(item):
    name = key(item.get('tag', item.get('item')))
    return MATERIALS.get(name, name.split('/')[-1])


def melee(data):
    return dict(damage=data.get('damage', 2), distance=data.get('distance', 1.25),
                degrees=data.get('range_angle', 30), windup=data.get('prep', .1),
                knockback=data.get('knockback', .4), cooldown=data.get('cooldown', 0))


def effects(props):
    # Accept both legacy linear modifiers and the current three-stage representation.
    fields = dict(props)
    fields.update(props.get('recoil', {}))
    for k, v in props.get('recoil_modifier', {}).items():
        fields.setdefault(k, {'multiplier': 1 + v})
    for k, v in props.items():
        if k.endswith('_addend'):
            fields.setdefault(k.removesuffix('_addend'), {'addend': v})
    mods = {k: [v.get('addend', 0), v.get('percent', 0), v.get('multiplier', 1)]
            for k, v in fields.items() if isinstance(v, dict) and
            {'multiplier','addend','percent'}.intersection(v)}
    return dict(weight=props.get('weight', 0), mods=mods,
                strike=melee(props['melee']) if props.get('melee') else None,
                push=push(props.get('recoil_push', {})))


def push(spec):
    return {k:spec.get(k+'_strength', 0) for k in ('ground','air','sneak','crawl')} | {
        'extra':spec.get('projectile_multiplier',0) if spec.get('per_projectile') else 0}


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
            lens = display.get('scope_lens', {})
            parts[name] = dict(slot=index.get('type', 'adapter'), effects=effects(props),
                               lens=lens.get('vision_mode','NORMAL'), hideFlash=props.get('flash_hider', 0),
                               silencing=props.get('silence',{}).get('distance_addend',0),
                               zoom=display.get('zoom', [1.3]), level=props.get('extended_mag_level', 0),
                               quiet=props.get('silence', {}).get('use_silence_sound', False),
                               blade=props.get('melee', {}).get('damage', 0),
                               fits=sorted(set(expand(index.get('allowed_attachments', [])))))
    guns = {}
    for name, index in indexes['guns'].items():
        rule = read(data / 'data/guns' / (key(index['data']) + '.json'))
        screen = read(root/'assets/tacz/display/guns'/(key(index['display'])+'.json'))
        tag = tags / 'allow_attachments' / (name + '.json')
        allow = set(expand(read(tag))) if tag.exists() else set()
        guns[name] = gun_rule(index,rule,screen,parts,allow,recipes[name]['fitted'])
    if list(map(len, [guns, ammo, parts, recipes])) != [70, 25, 134, 199]:
        raise ValueError('Expected the default TaCZ 1.2.0 pack. Check the reference revision.')
    return dict(guns=guns, ammo=ammo, parts=parts, recipes=recipes)


def gun_rule(index,rule,screen,parts,allow,fitted):
    bullet = rule['bullet']
    extra = bullet['extra_damage']
    trigger = rule.get('burst_data', {})
    charge = rule.get('charging', {}).get('semi', {})
    script = rule.get('script_param', {})
    reload = rule['reload'].get('cooldown', {'empty': script.get('intro_empty'), 'tactical': script.get('intro')})
    strike = rule.get('melee', {})
    heat = rule.get('heat',{})
    feed = rule['reload'].get('feed', {})
    specials = {key(k):effects(v) for k,v in rule.get('exclusive_attachments',{}).items()}
    factory = [x if isinstance(x, dict) else {'attachments':[x], 'default_attached':x}
               for x in rule.get('builtin_attachments', {}).values()]
    builtins = {key(x) for group in factory for x in group['attachments']}
    for group in factory:
        if 'default_attached' in group and all(parts[v]['slot'] != parts[key(group['default_attached'])]['slot']
                                               for v in fitted):
            fitted.append(key(group['default_attached']))
    kick = rule['recoil']
    ranges = [[x['distance'] if isinstance(x['distance'], (float, int)) else 10000,
               x['damage']] for x in extra.get('damage_adjust', [])]
    return dict(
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
        blast=bullet.get('explosion', {}).get('radius', 3), power=bullet.get('explosion', {}).get('damage', 3),
        explosive=bullet.get('explosion', {}).get('explode', False),
        fuse=bullet.get('explosion', {}).get('delay', -1),
        blastPush=bullet.get('explosion', {}).get('knockback', False),
        spread=rule['inaccuracy'], pitch=max(abs(v) for v in kick['pitch'][0]['value']),
        yaw=max(abs(v) for v in kick['yaw'][0]['value']),
        aim=rule['aim_time'], draw=rule['draw_time'], empty=reload['empty'], tactical=reload.get('tactical', reload['empty']),
        cycle=rule.get('bolt_action_time', script.get('bolt_time', 0)),
        timing={k: v for k, v in script.items() if type(v) in (int, float)},
        melee=strike.get('default', {}).get('damage', 2), reach=strike.get('distance', 1),
        strike=melee(strike.get('default',{})), bashTime=strike.get('cooldown', 1),
        movement=rule.get('movement_speed',{}), weight=rule['weight'], special=specials,
        heat=dict(max=heat.get('max',0),cost=heat.get('per_shot',0),cooling=heat.get('cooling_multiplier',0),
                  lock=heat.get('over_heat_time',0),delay=heat.get('cooling_delay',0),
                  stored=heat.get('inventory_cooling_per_tick',0), spread=heat.get('max_inaccuracy',1),
                  rate=heat.get('max_rpm_mod',1)),
        emptyFeed=feed.get('empty',0), tacticalFeed=feed.get('tactical',0),
        zoom=screen.get('iron_zoom',1.32), proneKick=rule.get('crawl_recoil_multiplier',.5),
        canProne=rule.get('can_crawl',True), canSlide=rule.get('can_slide',True),
        sprint=rule['sprint_time'], push=push(rule.get('recoil_push',{})),
        igniteTime=bullet.get('ignite_entity_time', 2), tracer=bullet.get('tracer_count_interval',0),
        factory=fitted,
        accepts=sorted((allow | builtins | set(fitted)).intersection(parts)), builtins=sorted(builtins))
