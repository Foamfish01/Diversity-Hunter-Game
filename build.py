"""Build the three loader distributions against Mojang's unobfuscated Java 25 jars."""
from __future__ import annotations
import argparse, concurrent.futures as cf, hashlib, json, os, shutil, subprocess, time, zipfile
from pathlib import Path
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parent
LOCK = json.loads((ROOT/'versions.json').read_bytes())
CACHE = Path(os.getenv('DHG_CACHE', ROOT/'build/cache')).resolve()
DIST = ROOT/'dist'
VERSION = '0.2.0-preview.7-voice.1+team.3'
ID = 'diversityhunter'
NAME = 'Polaris Manhunt'
ARTIFACT = NAME.replace(' ', '')
ICON = 'assets/diversityhunter/textures/polaris.png'
REPOSITORY_URL = 'https://github.com/Foamfish01/Polaris-Manhunt'
DESCRIPTION = '高度客制化的猎人游戏模组。按人数或比例设定胜利目标，为猎人和逃生者分别配置装备、效果和生命数，自由调整追踪规则。'
MIXINS = 'diversityhunter.mixins.json'
JAVAC = Path(os.environ['JAVA_HOME'])/'bin/javac' if os.environ.get('JAVA_HOME') else 'javac'

def fetch(info, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.exists() and hashlib.sha1(path.read_bytes()).hexdigest() == info['sha1']:
        return path
    print("Fetching", info["url"], flush=True)
    request = Request(info["url"], headers={
        "User-Agent": f"{ARTIFACT}/{VERSION} (+{REPOSITORY_URL})"
    })
    for attempt in range(3):
        try:
            with urlopen(request, timeout=180) as response:
                blob = response.read()
            if hashlib.sha1(blob).hexdigest() != info['sha1']:
                raise ValueError('Checksum mismatch: '+info['url'])
            path.write_bytes(blob)
            return path
        except Exception:
            if attempt == 2: raise
            time.sleep(2)

def prepare(version):
    path = CACHE/version
    meta = json.loads(fetch(LOCK['versions'][version], path/'meta.json').read_bytes())
    fetch(meta['downloads']['client'], path/'client.jar')
    server = fetch(meta['downloads']['server'], path/'bundle.jar')
    libs = []
    with zipfile.ZipFile(server) as z:
        for key in z.namelist():
            if not key.endswith('.jar'): continue
            dest = path/('mc.jar' if key.startswith('META-INF/versions/') else 'lib/'+Path(key).name)
            dest.parent.mkdir(exist_ok=True)
            if not dest.exists() or dest.stat().st_size != z.getinfo(key).file_size:
                dest.write_bytes(z.read(key))
            libs.append(dest)
    return [path/'client.jar', *libs] + [CACHE/name for name in LOCK['deps']]

def select(text, minor):
    # Each bounded block holds one game API change. Keep the rest as shared Java.
    output, active = [], [True]
    for line in text.splitlines():
        marker = line.strip()
        if marker.startswith('// #if '): active.append(active[-1] and minor >= int(marker.split()[-1]))
        elif marker == '// #else': active[-1] = active[-2] and not active[-1]
        elif marker == '// #end': active.pop()
        elif active[-1]: output.append(line)
    if len(active) != 1: raise ValueError("Unclosed version block")
    return '\n'.join(output)+'\n'

def manifest(loader, version):
    base = 'Manifest-Version: 1.0\r\nAutomatic-Module-Name: dhg.mod\r\n'
    if loader == 'forge': base += 'MixinConfigs: '+MIXINS+'\r\n'
    files = {'META-INF/MANIFEST.MF':base+'\r\n', MIXINS:json.dumps({
        'required': True, 'minVersion':'0.8', 'package':'dhg.mixin', 'compatibilityLevel':'JAVA_21',
        'mixins':['ServerHooks','CommandHook','DialogHook','CompassHook','DeathHook','PortalHook','DragonHook','TeamChatHook'],
        'client':['HotkeyHook','HudHook','NameTagHook','ChatNameHook','XaeroRadarHook','TabNameHook','MatchBarHook','SoloTabHook','BearingHook'], 'injectors':{'defaultRequire':1}
    },indent=2)}
    if loader == 'fabric':
        files['fabric.mod.json']=json.dumps({'schemaVersion':1,'id':ID,'version':VERSION,'name':NAME,
            'description':DESCRIPTION,
            'authors':['Foamfish01'],'environment':'*','mixins':[MIXINS],
            'icon':ICON,
            'entrypoints':{'voicechat':['dhg.voice.PolarisVoicePlugin'],'modmenu':['dhg.client.ModMenuIntegration']},
            'contact':{'homepage':REPOSITORY_URL,'sources':REPOSITORY_URL,'issues':REPOSITORY_URL+'/issues'},
            'suggests':{'voicechat':'2.6.x','modmenu':'*'},
            'depends':{'minecraft':'='+version,'fabricloader':'>=0.18.4','java':'>=25'}},indent=2)
    else:
        neo = loader=='neoforge'
        toml = 'modLoader="javafml"\nloaderVersion="[1,)"\nlicense="All Rights Reserved"\n'
        toml += f'issueTrackerURL="{REPOSITORY_URL}/issues"\n'
        toml += f'[[mods]]\nmodId="{ID}"\nversion="{VERSION}"\ndisplayName="{NAME}"\nauthors="Foamfish01"\n'
        toml += f'displayURL="{REPOSITORY_URL}"\n'
        toml += f'logoFile="{ICON}"\nlogoBlur=false\ndescription="{DESCRIPTION}"\n'
        if not neo: toml += 'displayTest="IGNORE_ALL_VERSION"\n'
        else: toml += f'[[mixins]]\nconfig="{MIXINS}"\n'
        toml += f'[[dependencies.{ID}]]\nmodId="minecraft"\n'
        toml += 'type="required"\n' if neo else 'mandatory=true\n'
        toml += f'versionRange="[{version}]"\nordering="NONE"\nside="BOTH"\n'
        toml += f'[[dependencies.{ID}]]\nmodId="voicechat_api"\n'
        toml += 'type="optional"\n' if neo else 'mandatory=false\n'
        toml += 'versionRange="[2.6.20,)"\nordering="AFTER"\nside="BOTH"\n'
        files['META-INF/'+('neoforge.' if neo else '')+'mods.toml']=toml
    return files

def build(version):
    cp = prepare(version)
    stage = ROOT/'build'/version
    src, classes = stage/'src', stage/'classes'
    if stage.exists():
        assert stage.resolve().parent == (ROOT/'build').resolve() and not stage.is_symlink()
        shutil.rmtree(stage)
    classes.mkdir(parents=True)
    for f in (ROOT/'src').rglob('*.java'):
        target = src/f.relative_to(ROOT/'src')
        target.parent.mkdir(parents=True,exist_ok=True)
        target.write_text(select(f.read_text(encoding='utf8'),int(version.split('.')[1])),encoding='utf8')
    for name, package in [('Forge','net.minecraftforge'),('NeoForge','net.neoforged')]:
        (src/(name+'Entry.java')).write_text('package dhg.entry;\n@'+package+'.fml.common.Mod("'+ID+'")\npublic final class '+name+'Entry {}\n')
    subprocess.run([JAVAC,'-J-Duser.language=en','--release','25','-encoding','UTF-8','-proc:none',
                    '-cp',os.pathsep.join(map(str,cp)),'-d','classes',*[str(f.relative_to(stage)) for f in src.rglob('*.java')]],cwd=stage,check=True)
    for loader in ('fabric','forge','neoforge'):
        name = f'{ARTIFACT}-{VERSION}-mc{version}-{loader}.jar'
        entries = {k:v.encode() for k,v in manifest(loader,version).items()}
        resources = ROOT/'resources'
        for f in (resources/'assets').rglob('*'):
            if f.is_file() and (f.suffix in {'.png', '.ttf', '.txt'} or
                                loader=='fabric' and f.parent.name=='lang' and f.suffix=='.json'):
                entries[f.relative_to(resources).as_posix()] = f.read_bytes()
        for f in classes.rglob('*.class'):
            if loader!='fabric' and f.name=='ModMenuIntegration.class': continue
            if 'entry' in f.parts and f.stem.lower() != loader+'entry': continue
            entries[f.relative_to(classes).as_posix()] = f.read_bytes()
        with zipfile.ZipFile(DIST/name,'w',compression=zipfile.ZIP_DEFLATED) as jar:
            for key, value in sorted(entries.items()):
                jar.writestr(zipfile.ZipInfo(key, date_time=(2026,1,1,0,0,0)), value, compress_type=zipfile.ZIP_DEFLATED)
    print('Built',version,flush=True)

if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('versions', nargs='*')
    args = parser.parse_args()
    versions = args.versions or list(LOCK['versions'])
    if not set(versions).issubset(LOCK['versions']): parser.error('Unsupported version')
    DIST.mkdir(exist_ok=True)
    for key, info in LOCK['deps'].items(): fetch(info, CACHE/key)
    with cf.ThreadPoolExecutor(max_workers=3) as pool: list(pool.map(build, versions))
