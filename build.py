"""Build against the actual NeoForge server patchset with a local JDK 25."""
import sys, subprocess, hashlib, shutil, tempfile, zipfile, os, json, gzip, struct
from pathlib import Path
from urllib.request import urlretrieve

ROOT=Path(__file__).resolve().parent
os.chdir(ROOT)
DEV=ROOT/'.dev'
SERVER=DEV/'server'
VERSION='26.4.0.34-beta'
ART='net/neoforged/neoforge/'+VERSION
JARS={'ic2':'IndustrialCraft2-26.4-0.2.1.jar','buildcraft':'BuildCraft-26.4-0.2.1.jar','check':'FactoryChecks.jar'}
def prepare():
    DEV.mkdir(exist_ok=True)
    argfile=SERVER/'libraries'/ART/'win_args.txt'
    if not argfile.exists():
        installer=DEV/'installer.jar'
        url='https://maven.neoforged.net/releases/'+ART+'/neoforge-'+VERSION+'-installer.jar'
        if not installer.exists(): urlretrieve(url,installer)
        if hashlib.sha256(installer.read_bytes()).hexdigest()!='a58bccb39196b36da5faa61a60c4c4a2e5ade52474f902ad0d6559bbf9d30a10':
            raise ValueError("NeoForge installer checksum mismatch")
        subprocess.run(['java','-jar','installer.jar','--installServer','server'],cwd=DEV,check=True)
    args=argfile.read_text().replace('net.neoforged.fml.startup.Server','net.neoforged.fml.startup.GameTestServer')
    (SERVER/'testargs.txt').write_text(args,encoding='ascii')
    cp=[SERVER/'libraries/net/neoforged/minecraft-server-patched'/VERSION/f'minecraft-server-patched-{VERSION}.jar',
        SERVER/'libraries'/ART/f'neoforge-{VERSION}-universal.jar']
    cp.extend(SERVER/f for f in args.splitlines()[args.splitlines().index('-classpath')+1].split(';'))
    # Compile against the exact MixinExtras shipped inside this NeoForge version.
    mixin=DEV/'mixinextras-neoforge-0.5.5.jar'
    with zipfile.ZipFile(cp[1]) as neo: embedded=neo.read("META-INF/jarjar/"+mixin.name)
    if not mixin.exists() or mixin.read_bytes()!=embedded:mixin.write_bytes(embedded)
    return [*cp,mixin]

def client_api():
    patched=DEV/'clientcheck/libraries/net/neoforged/minecraft-client-patched'/VERSION/f'minecraft-client-patched-{VERSION}.jar'
    if not patched.exists():
        client=DEV/'client.jar'
        digest='4c2bf9e253762186ec9d85a4583ace96caa2a82e'
        if not client.exists():urlretrieve('https://piston-data.mojang.com/v1/objects/'+digest+'/client.jar',client)
        if hashlib.sha1(client.read_bytes()).hexdigest()!=digest:raise ValueError('client checksum')
        installer=DEV/'installer.jar'
        if hashlib.sha256(installer.read_bytes()).hexdigest()!='a58bccb39196b36da5faa61a60c4c4a2e5ade52474f902ad0d6559bbf9d30a10':
            raise ValueError('installer checksum')
        patch=DEV/'client.lzma'
        with zipfile.ZipFile(installer) as z:
            profile=json.loads(z.read('install_profile.json'))
            patch.write_bytes(z.read(profile['data']['BINPATCH']['client'].lstrip('/')))
        tool=SERVER/'libraries/net/neoforged/installertools/installertools/4.0.17/installertools-4.0.17-fatjar.jar'
        if hashlib.sha256(tool.read_bytes()).hexdigest()!='412c5f5bd74717d62441a3d5914945122f7f44f063c90284545bb0b9ba8751b9':
            raise ValueError('patcher checksum')
        patched.parent.mkdir(exist_ok=True,parents=True)
        subprocess.run(['java','-jar',str(tool),'--task','PROCESS_MINECRAFT_JAR','--no-mod-manifest',
            '--input',str(client),'--output',str(patched),'--extract-libraries-to',str(DEV/'clientcheck/libraries'),
            '--apply-patches',str(patch)],check=True)
    return patched

def jei_api():
    # Compile only. The optional JEI API is never bundled inside an IC2 or BuildCraft jar.
    directory=DEV/'jei'
    parts={'common-api':'2c4b78efd08ec33c03dfee7c3cfa81713ddb8b201883a00498b8c587ecce399c',
           'neoforge-api':'1ec7530f397e5ee867e889023c77944bb42ba4ff30171bb4682748dfd972118f'}
    jars={directory/f'jei-26.4-{key}-32.5.0.12.jar':value for key,value in parts.items()}
    if all(p.is_file() and hashlib.sha256(p.read_bytes()).hexdigest()==v for p,v in jars.items()):
        return list(jars)
    directory.mkdir(exist_ok=True,parents=True)
    release=directory/'jei-26.4-neoforge-32.5.0.12.jar'
    if not release.exists():
        urlretrieve('https://cdn.modrinth.com/data/u6dRKJwZ/versions/8g1gAL3D/'+release.name,release)
    if hashlib.sha256(release.read_bytes()).hexdigest()!='59084ee5e848e218ceda2c3ebf555f1553343bcff479c726c61c08b8aaaf187a':
        raise ValueError('JEI compile dependency checksum')
    return [release]

def probe_api():
    # Optional overlays. Only our adapter classes go into the BuildCraft JAR.
    directory=DEV/'interop'
    directory.mkdir(exist_ok=True,parents=True)
    pinned=[
        ('nvQzSEkH/versions/TGzBmrcQ/Jade-mc26.4-NeoForge-26.4.3.jar',
         '5e9b6d26d3a05dd2a912ec2f8e4e69bbe60e482f298bb049b9c6dfb9650925c4'),
        ('Eyw0UxEx/versions/4Uftsso5/theoneprobe-26.4_neo-17.0.0.jar',
         '864393f2850ccc1414ecd17bda90a1f84a16aefe972b08f89ad3145cfb0d0272')]
    jars=[]
    for source,sha in pinned:
        path=directory/source.split('/')[-1]
        if not path.is_file():urlretrieve('https://cdn.modrinth.com/data/'+source,path)
        if hashlib.sha256(path.read_bytes()).hexdigest()!=sha:raise ValueError('Overlay dependency checksum: '+str(path))
        jars.append(path)
    return jars

def build(mod,cp,classes,output):
    src=ROOT/'src'/mod
    target=classes/mod
    target.mkdir()
    def compile_sources(source,paths):
        response=classes/(source.name+'.args')
        options=['-proc:none','--release','25','-encoding','UTF-8','-d',str(target),'-cp',
            os.pathsep.join(map(str,paths)),*map(str,sorted(source.rglob('*.java')))]
        response.write_text('\n'.join('"'+x.replace('\\','/')+'"' for x in options),encoding='utf-8')
        subprocess.run(['javac','-J-Duser.language=en','@'+str(response)],check=True)
    if mod in ('check','solocheck'):
        shared=ROOT/'src/lab'
        conflicts={p.relative_to(shared) for p in shared.rglob('*.java')} & {p.relative_to(src) for p in src.rglob('*.java')}
        if conflicts:raise ValueError("Duplicate test classes: "+str(conflicts))
        compile_sources(shared,cp)
        compile_sources(src,[target,*cp])
    else:
        compile_sources(src,[*cp,*probe_api()] if mod=='buildcraft' else cp)
    if mod=='ic2':
        compile_sources(ROOT/'src/client',[target,client_api(),*jei_api(),*cp])
    if mod=='buildcraft':
        compile_sources(ROOT/'src/buildcraftclient',[target,client_api(),*jei_api(),*cp])
        compile_sources(ROOT/'src/overlay',[target,client_api(),*probe_api(),*cp])
    roots=[target,ROOT/'resources'/mod]
    cache=ROOT/'generated'/(mod+'-resources.zip')
    use_cache=cache.exists() and '--full' not in sys.argv
    if mod in ('ic2','buildcraft') and not use_cache:
        roots.append(ROOT/'generated'/mod if (ROOT/'generated'/mod).is_dir() else ROOT/'buildcraft-content/resources')
    with zipfile.ZipFile(output,'w',zipfile.ZIP_DEFLATED,compresslevel=9) as z:
        def put(name,data):
            entry=zipfile.ZipInfo(name,(2026,12,8,0,0,0))
            z.writestr(entry,data,zipfile.ZIP_DEFLATED,compresslevel=9)
        put('META-INF/MANIFEST.MF','Manifest-Version: 1.0\r\nFMLModType: MOD\r\n\r\n')
        put('pack.mcmeta',json.dumps({'pack':{'description':'Factory 26.4 / '+mod,'min_format':104,'max_format':129}}))
        if mod in ('check','solocheck'):
            bench='--bench' in sys.argv
            if '--cold' in sys.argv:
                roots.pop()
                roots.append(ROOT/'resources/cold')
                base='solocheck' if mod=='solocheck' else 'check'
                put('META-INF/neoforge.mods.toml',(ROOT/'resources'/base/'META-INF/neoforge.mods.toml').read_bytes())
            elif '--rf' in sys.argv:
                roots.pop()
                roots.append(ROOT/'resources/rf')
                put('META-INF/neoforge.mods.toml',(ROOT/'resources/check/META-INF/neoforge.mods.toml').read_bytes())
            elif bench:
                roots.pop()
                put('META-INF/neoforge.mods.toml',(ROOT/'resources/check/META-INF/neoforge.mods.toml').read_bytes())
                put('data/factorychecks/test_instance/factory_load.json', json.dumps(dict(type='minecraft:function',environment='minecraft:default',
                    function='factorychecks:factory_load',structure='factorychecks:lab',max_ticks=2300,setup_ticks=1,required=True)))
            else:
                roots.append(ROOT/('resources/tuned' if '--tuned' in sys.argv else 'resources/classic' if '--classic' in sys.argv else 'resources/lab'))
            if '--tuned' in sys.argv or '--rf' in sys.argv:
                roots.append(ROOT/'resources/interop')
            # Keep all test blocks in ticketed chunks, even when a test straddles the chunk boundary.
            def s(name): return struct.pack('>H',len(name))+name.encode('ascii')
            def ints(*values): return struct.pack('>'+len(values)*'i',*values)
            body=(b'\x0a'+s('')+b'\x09'+s('size')+b'\x03'+(ints(3,10,10,65) if bench else ints(3,11,6,11))
                +b'\x09'+s('entities')+b'\0'+ints(0)+b'\x09'+s('blocks')+b'\x0a'+ints(1)
                +b'\x09'+s('pos')+b'\x03'+ints(3,0,0,0)+b'\x03'+s('state')+ints(0)+b'\0'
                +b'\x09'+s('palette')+b'\x0a'+ints(1)+b'\x08'+s('id')+s('minecraft:air')+b'\0'
                +b'\x03'+s('DataVersion')+ints(5136)+b'\0')
            put('data/factorychecks/structure/lab.nbt',gzip.compress(body,mtime=0))
        for folder in roots:
            if not folder.is_dir(): raise FileNotFoundError(folder)
            for f in sorted(folder.rglob('*')):
                if not f.is_file():continue
                rel=f.relative_to(folder).as_posix()
                if rel=='pack.mcmeta':continue
                if rel in z.NameToInfo: raise ValueError('duplicate resource '+rel)
                if f.suffix=='.json':json.loads(f.read_text('utf-8'))
                put(rel,f.read_bytes())
        if use_cache:
            with zipfile.ZipFile(cache) as resources:
                for rel in resources.namelist():
                    if rel in z.NameToInfo:raise ValueError('duplicate resource '+rel)
                    put(rel,resources.read(rel))
        assert 'META-INF/neoforge.mods.toml' in z.namelist()
    print(mod,output.stat().st_size,flush=True)
    cp.insert(0,target)

if __name__=='__main__':
    cp=prepare()
    tuned='--tuned' in sys.argv
    classic='--classic' in sys.argv
    bench='--bench' in sys.argv
    rf='--rf' in sys.argv
    overlay='--overlays' in sys.argv
    cold='--cold' in sys.argv
    if rf and '--solo' in sys.argv:raise ValueError('--rf requires BuildCraft')
    if sum((tuned,classic,bench,rf,overlay,cold))>1:raise ValueError("Select one test profile per launch")
    run='--test' in sys.argv or tuned or bench or classic or rf or overlay or cold
    if bench and (tuned or '--solo' in sys.argv):raise ValueError('--bench requires both mods with their defaults')
    solo='--solo' in sys.argv
    dist=ROOT/'mods'
    dist.mkdir(exist_ok=True)
    stage=DEV/'cold' if cold else DEV/'overlays' if overlay else DEV/'tuned' if tuned else DEV/'classic' if classic else DEV/'rf' if rf else SERVER
    if run:
        # Only the disposable GameTest directories under .dev. Regenerate defaults on every
        # run so earlier default values cannot silently become user overrides in later tests.
        for filename in ('buildcraft.toml','ic2.toml','ic2-profile.toml','ic2-chunks.toml','ic2-recipes.toml','ic2-worldgen.toml'):
            previous=stage/'config'/filename
            if previous.is_file():
                backup=stage/'config-snapshots'/hashlib.sha256(previous.read_bytes()).hexdigest()[:16]
                backup.mkdir(exist_ok=True,parents=True)
                if not (backup/filename).exists():shutil.copyfile(previous,backup/filename)
                previous.unlink()
    if tuned or classic or rf or overlay or cold:
        # A separate game directory prevents a failed test from polluting the next default run.
        (stage/'config').mkdir(exist_ok=True,parents=True)
        for config in (ROOT/('verification/cold' if cold else 'verification/overlays' if overlay else 'verification/classic' if classic else 'verification/rf' if rf else 'verification/profile')).glob('*.toml'):
            shutil.copyfile(config,stage/'config'/config.name)
        (stage/'testargs.txt').write_text((SERVER/'testargs.txt').read_text('ascii').replace('libraries','../server/libraries'),encoding='ascii')
    mods=stage/'mods'
    mods.mkdir(exist_ok=True)
    if overlay:
        for lib in probe_api():shutil.copyfile(lib,mods/lib.name)
    with tempfile.TemporaryDirectory(dir=DEV) as tmp:
        for mod in (['ic2'] if solo else ['ic2','buildcraft']):
            if '--dist' in sys.argv or mod=='ic2' and '--bc' in sys.argv and not solo:
                assert (dist/JARS[mod]).is_file()
                cp.insert(0,dist/JARS[mod])
                continue
            build(mod,cp,Path(tmp),Path(tmp)/JARS[mod])
            shutil.copyfile(Path(tmp)/JARS[mod],dist/JARS[mod])
        if run:
            for mod,f in JARS.items():
                if mod=='check' or (mod=='buildcraft' and solo):
                    (mods/f).unlink(missing_ok=True)
                else: shutil.copyfile(dist/f,mods/f)
            build('solocheck' if solo else 'check',cp,Path(tmp),mods/JARS['check'])
            java=Path(shutil.which('javac')).with_name('java.exe')
            real=Path(os.environ.get('JAVA_HOME',java.parent.parent))/'bin/java.exe'
            subprocess.run([str(real if real.exists() else java),'-Xmx2500m','@testargs.txt','--report','solo.xml' if solo else 'bench.xml' if bench else 'checks.xml','--universe','factory-check-world'],cwd=stage,check=True,timeout=90)
