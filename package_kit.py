"""Package the portable IC2 assembler after a local build. Never copy generated IC2 files."""
from pathlib import Path
import hashlib
import shutil
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parent
OUT = Path(sys.argv[1]).resolve()
RUNTIME = Path(sys.argv[2]).resolve() if len(sys.argv) > 2 else None
KIT = OUT / 'builder'
KIT.mkdir(exist_ok=True, parents=True)
if RUNTIME:
    if hashlib.sha256(RUNTIME.read_bytes()).hexdigest() != '8766a8775746235e23cf5aee5027ab1060bb981d93110577adcf3508aa0cbd55':
        raise ValueError('Expected the Python 3.13.13 Windows x64 embedded distribution from python.org')
    with zipfile.ZipFile(RUNTIME) as z:
        z.extractall(KIT / 'runtime')
for folder in ('definitions', 'tools', 'resources/ic2'):
    (KIT / folder).mkdir(parents=True, exist_ok=True)
for path in (ROOT / 'definitions').glob('*.json'):
    if not path.name.startswith('bc_'):
        shutil.copyfile(path, KIT / 'definitions' / path.name)
for pattern in ('ic_*.py', 'catalog.py', 'generate.py', 'OreAtlas.java'):
    for path in (ROOT / 'tools').glob(pattern):
        shutil.copyfile(path, KIT / 'tools' / path.name)
subprocess.run(['javac', '-encoding', 'UTF-8', '--release', '17', '-d', str(KIT / 'tools'),
                str(KIT / 'tools/OreAtlas.java')], check=True)
shutil.copyfile(ROOT / 'resources/ic2/ic2-upgrades.tsv', KIT / 'resources/ic2/ic2-upgrades.tsv')
for file in ('IC2-credits.json','LICENSE.BUILDCRAFT','LICENSE.COMPAT','build_ic2.py','Build-IC2.cmd','INSTALL.txt'):
    shutil.copyfile(ROOT / file, OUT / file)
(OUT / 'mods').mkdir(exist_ok=True)
with zipfile.ZipFile(ROOT / 'mods/IndustrialCraft2-26.4-0.2.1.jar') as old, zipfile.ZipFile(KIT / 'core.zip','w',zipfile.ZIP_DEFLATED) as core:
    for name in old.namelist():
        if name.startswith('industry/ic2/') and name.endswith('.class') or name in {
            'META-INF/MANIFEST.MF', 'pack.mcmeta', 'META-INF/neoforge.mods.toml',
            'ic2.mixins.json', 'ic2-upgrades.tsv', 'data/minecraft/tags/entity_type/boat.json'
        }:
            core.writestr(name, old.read(name))
    if len(core.namelist()) != 315:
        raise ValueError('Unexpected set of compiled port files')
