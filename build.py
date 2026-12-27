"""Offline JDK 25 build. Only our classes and generated resources enter the jars."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import zipfile
from tools.catalog import scan
from tools.addons import load_addons

ROOT = Path(__file__).resolve().parent
BUILD = ROOT / 'build'
VERSION = '0.1.0-dev.3'
os.chdir(ROOT)
cfg = json.loads(Path('local.json').read_text(encoding='utf-8-sig'))
server = Path(cfg['server']).resolve()
mc = Path(cfg['minecraft']).resolve()
profile = mc / 'versions' / cfg['profile']


def client_libs():
    meta = json.loads((profile / (profile.name + '.json')).read_text(encoding='utf-8-sig'))
    for lib in meta['libraries']:
        group, name, version, *extra = lib['name'].split(':')
        if extra and extra != ['natives-windows']:
            continue
        jar = '-'.join([name, version] + extra) + '.jar'
        path = mc / 'libraries' / group.replace('.', '/') / name / version / jar
        if path.is_file():
            yield path
    yield profile / (profile.name + '.jar')


def fabric_api():
    return next((profile / 'mods').glob('fabric-api-*+26.3.jar'))


def fabric_libs():
    out = BUILD / 'api'
    out.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(fabric_api()) as z:
        for name in z.namelist():
            if name.startswith('META-INF/jars/') and name.endswith('.jar'):
                dest = out / Path(name).name
                if not dest.exists() or dest.stat().st_size != z.getinfo(name).file_size:
                    dest.write_bytes(z.read(name))
                yield dest


def compile_to(name, roots, deps):
    target = BUILD / name
    if target.exists():
        shutil.rmtree(target)
    target.mkdir(parents=True)
    files = [str(p) for folder in roots for p in sorted(Path(folder).rglob('*.java'))]
    cp = os.pathsep.join(map(str, deps))
    args = ['--release', '25', '-encoding', 'UTF-8', '-proc:none', '-d', str(target), '-cp', cp, *files]
    argfile = BUILD / (name + '.args')
    argfile.write_text('\n'.join('"' + arg.replace('\\', '/') + '"' for arg in args), encoding='utf-8')
    subprocess.run(['javac', '-J-Dfile.encoding=UTF-8', '-J-Dstdout.encoding=UTF-8',
                    '-J-Dstderr.encoding=UTF-8', '@' + str(argfile)], check=True)
    return target


def pack(name, folder, native_mode=False):
    parent=BUILD/'native' if native_mode else BUILD/'compat'
    parent.mkdir(parents=True,exist_ok=True)
    output = parent / f'HotcocoTACZ-{name}-{VERSION}.jar'
    with zipfile.ZipFile(output, 'w') as z:
        for p in sorted(folder.rglob('*')):
            if p.is_file():
                info = zipfile.ZipInfo(p.relative_to(folder).as_posix())
                z.writestr(info, p.read_bytes(), compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
    print(output.name, output.stat().st_size, 'bytes')


def main():
    tasks = sys.argv[1:] or ['test', 'server', 'client']
    libraries = sorted((server / 'libraries').rglob('*.jar')) + [Path(cfg['sdk'])]
    base = scan(Path(cfg['reference']))
    catalog = load_addons(base,cfg.get('extraPacks',[]))
    data = json.dumps(catalog, separators=(',', ':'), ensure_ascii=False,allow_nan=False)
    if 'test' in tasks:
        test_libs = [p for p in libraries if p.name.startswith('gson-')]
        dest = compile_to('tests', ['common', 'rules', 'tests'], test_libs)
        from tests.pack_test import check_pack
        check_pack(base)
        (dest / 'catalog.json').write_text(json.dumps(base,allow_nan=False),encoding='utf8')
        subprocess.run(['java', '-ea', '-cp', os.pathsep.join(map(str, [dest, *test_libs])),
                        'cn.hotcoco.tacz.RulesTest'], check=True)
    for role in ('server', 'client'):
        if role not in tasks:
            continue
        if role == 'server':
            dest = compile_to(role, ['common', 'rules', 'server/src'], libraries)
            (dest / 'catalog.json').write_text(data, encoding='utf8')
        else:
            from tools.visuals import generate
            dest = compile_to(role, ['common', 'client/src'], [*client_libs(), *fabric_libs()])
            generate(catalog, dest)
        shutil.copytree(Path(role) / 'resources', dest, dirs_exist_ok=True)
        meta = dest / ('plugin.yml' if role == 'server' else 'fabric.mod.json')
        meta.write_text(meta.read_text(encoding='utf8').replace('@VERSION@', VERSION), encoding='utf8')
        pack(role, dest)
        if role=='server':
            sdk=BUILD/'sdk'/f'HotcocoTACZ-api-{VERSION}.jar'
            sdk.parent.mkdir(exist_ok=True)
            with zipfile.ZipFile(sdk,'w') as z:
                for cls in sorted((dest/'cn/hotcoco/tacz/api').glob('*.class')):
                    z.writestr(zipfile.ZipInfo(cls.relative_to(dest).as_posix()),cls.read_bytes(),compress_type=zipfile.ZIP_DEFLATED)
        from tools.native import build_pair
        deps=[*client_libs(),*fabric_libs()] if role=='client' else [
            server/'versions/26.3/lophine-26.3.jar', server/'lophine.jar', *libraries,
            *(p for p in client_libs() if 'mixin' in p.name)]
        build_pair(catalog,role,dest,deps,compile_to,pack)


if __name__ == '__main__':
    main()
