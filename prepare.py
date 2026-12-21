"""Recreate resources for a full source build of 0.2.1."""
from pathlib import Path
import hashlib
import os
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parent
ORIGINALS = Path(os.environ.get('ORIGINAL_MODS', ROOT / 'originals')).resolve()
tools = ROOT / 'tools'
sys.path.insert(0, str(tools))
from catalog import Pack
from generate import industrial

def prepare_buildcraft():
    # For a source checkout,
    # use the original 8.0.0 or import the resource portion of our published JAR.
    bc = ROOT / 'generated/buildcraft'
    if (bc / 'buildcraft-registry.tsv').exists() and len([p for p in bc.rglob('*') if p.is_file()]) == 5301:
        print('Using prepared BuildCraft resources')
        return
    if (ORIGINALS / 'buildcraft-all-8.0.0.jar').is_file():
        subprocess.run([sys.executable, '-B', tools / 'generate_bc.py'], cwd=ROOT, check=True)
        return
    jar = ORIGINALS / 'BuildCraft-26.4-0.2.1.jar'
    if not jar.is_file() or hashlib.sha256(jar.read_bytes()).hexdigest() != '0563749ef235d393c36fac4be32b0750b411bb9d999a8b6d707e592eb6b1341f':
        raise ValueError('Place BuildCraft-26.4-0.2.1.jar from the release in originals/ or supply buildcraft-all-8.0.0.jar.')
    pack = Pack(bc, 'buildcraft')
    with zipfile.ZipFile(jar) as archive:
        for name in archive.namelist():
            if name in ('META-INF/MANIFEST.MF','pack.mcmeta') or name.endswith('.class'):
                continue
            if (ROOT / 'resources/buildcraft' / name).is_file():
                continue
            pack.write(name, archive.read(name))
    if len(pack.files) != 5301:
        raise ValueError('Incomplete BuildCraft resources')
    pack.save()

if __name__ == '__main__':
    os.chdir(ROOT)
    (ROOT / '.dev').mkdir(exist_ok=True)
    (ROOT / 'verification').mkdir(exist_ok=True)
    os.environ['ORIGINAL_MODS'] = str(ORIGINALS)
    industrial()
    prepare_buildcraft()
