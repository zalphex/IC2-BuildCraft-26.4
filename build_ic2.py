"""Assemble the IC2 port from a local, unmodified IC2 Experimental archive.
The original JAR is opened only as a ZIP file. Its code is never executed.
"""
from pathlib import Path, PureWindowsPath
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parent
KIT = ROOT / 'builder'
ORIGINAL = 'industrialcraft-2-2.8.222-ex112.jar'
ORIGINAL_HASH = 'f96b1886b6d060b308fb811029d5c5cc76deb17b835aa368dcb6071f2de290d4'
OUTPUT = 'IndustrialCraft2-26.4-0.2.1.jar'
REFERENCE = '65529909dc69b2245cd01eb9034990738f7251670b69957249f041366aac563c'
PAGE = 'https://www.curseforge.com/minecraft/mc-mods/industrial-craft/files/3838713'


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def source():
    if len(sys.argv) > 2:
        raise ValueError('Нужен один путь к оригинальному JAR.')
    if len(sys.argv) == 2:
        return Path(sys.argv[1]).expanduser().resolve()
    path = ROOT / ORIGINAL
    if path.is_file():
        return path
    print('Нужен оригинальный файл', ORIGINAL)
    print(PAGE)
    print('Положите файл рядом с build_ic2.py и нажмите Enter.')
    print('Можно также вставить путь к JAR или перетащить его в это окно.')
    value = input('> ').strip().strip('"').strip("'")
    return Path(value).expanduser().resolve() if value else path


def java_path():
    import re
    options = []
    if os.environ.get('JAVA_HOME'):
        options.append(Path(os.environ['JAVA_HOME']) / 'bin' / ('java.exe' if os.name == 'nt' else 'java'))
    current = shutil.which('java')
    if current:
        options.append(Path(current))
    if os.name == 'nt':
        for vendor in ('Java', 'Eclipse Adoptium', 'Microsoft', 'BellSoft'):
            base = Path(os.environ.get('ProgramFiles', 'C:/Program Files')) / vendor
            if base.is_dir():
                options.extend(sorted(base.glob('*/bin/java.exe'), reverse=True))
    for exe in dict.fromkeys(options):
        if not exe.is_file():
            continue
        try:
            r = subprocess.run([str(exe), '-version'], capture_output=True, timeout=12)
            version = re.search(rb'version "(\d+)', r.stderr + r.stdout)
            if r.returncode == 0 and version and int(version[1]) >= 17:
                return str(exe)
        except (OSError, subprocess.TimeoutExpired):
            pass
    raise RuntimeError('Не найдена Java 17 или новее. Для игры установите Java 25 и добавьте её в PATH или задайте JAVA_HOME.')


def build(path):
    if not path.is_file():
        raise FileNotFoundError('Файл не найден. Скачайте ' + ORIGINAL + ' и повторите запуск.\n' + PAGE)
    if sha(path) != ORIGINAL_HASH:
        raise ValueError('Файл не совпадает с оригиналом IC2 2.8.222-ex112. Проверьте версию и загрузку.\n' + PAGE)
    target = ROOT / 'mods' / OUTPUT
    if target.exists():
        if target.is_file() and sha(target) == REFERENCE:
            print('Проверенный файл уже собран:', target)
            return
        raise FileExistsError('Другой файл уже существует. Переместите его перед сборкой:\n' + str(target))
    os.environ['IC2_ORIGINAL'] = str(path)
    os.environ['IC2_JAVA'] = java_path()
    sys.path.insert(0, str(KIT / 'tools'))
    print('Оригинал проверен. Подготовка ресурсов IC2…')
    import generate
    files = generate.industrial(save=False)
    if len(files) != 7077:
        raise ValueError('Неожиданное число ресурсов. Получите целый архив сборщика из релиза.')
    target.parent.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent) as tmp:
        result = Path(tmp) / OUTPUT
        with zipfile.ZipFile(KIT / 'core.zip') as core, zipfile.ZipFile(result, 'x') as out:
            def add(name, data):
                info = zipfile.ZipInfo(name, (2026, 12, 8, 0, 0, 0))
                out.writestr(info, data, zipfile.ZIP_DEFLATED, compresslevel=9)
            for name in core.namelist():
                add(name, core.read(name))
            for name in sorted(files, key=PureWindowsPath):
                add(name, files[name])
        with zipfile.ZipFile(result) as check:
            if check.testzip() is not None or len(set(check.namelist())) != 7392:
                raise ValueError('Ошибка проверки JAR.')
        digest = sha(result)
        with result.open('rb') as src, target.open('xb') as dest:
            shutil.copyfileobj(src, dest)
    print('Готово:', target)
    print('SHA-256', digest)
    if digest == REFERENCE:
        print('Файл полностью совпадает с проверенной сборкой 0.2.1.')
    else:
        print('Контрольная сумма отличается от эталона. На других версиях Java или Python сжатие может отличаться.')
    print('Для игры скопируйте новые JAR из папки mods. Оригинальный файл 1.12.2 в игру 26.4 не добавляйте.')


if __name__ == '__main__':
    try:
        build(source())
    except (Exception, KeyboardInterrupt) as error:
        print('Сборка остановлена.', str(error) or type(error).__name__, file=sys.stderr)
        sys.exit(1)
