# Сборка из исходников

Для разработки на Windows понадобятся JDK 25 и Python 3.13. Для установки игроком достаточно [готового комплекта](README.md).

1. Создай каталог `originals` в корне этого репозитория и помести туда [industrialcraft-2-2.8.222-ex112.jar](https://www.curseforge.com/minecraft/mc-mods/industrial-craft/files/3838713).
2. В тот же каталог положи оригинальный `buildcraft-all-8.0.0.jar` или [BuildCraft-26.4-0.2.1.jar](https://github.com/zalphex/IC2-BuildCraft-26.4/releases/download/v0.2.1/BuildCraft-26.4-0.2.1.jar). Во втором случае скрипт возьмёт только ресурсы. Все классы обоих модов компилируются из исходников.
3. Выполни команды в PowerShell из корня проекта.

```powershell
python -B prepare.py
python -B build.py --full --test
```

Первая команда формирует ресурсы в `generated/`. Вторая загружает зависимости в `.dev/`, собирает оба JAR в `mods/` и запускает игровые тесты. Игровые миры и конфигурация лаунчера не используются.

Чтобы собрать отдельный ZIP для игроков, передай `package_kit.py` путь к новому пустому каталогу и [встраиваемый Python 3.13.13 для Windows x64](https://www.python.org/downloads/release/python-31313/). Упакуй содержимое созданного каталога. Готовый BuildCraft публикуется отдельно.

```powershell
python -B package_kit.py kit python-3.13.13-embed-amd64.zip
```

Исходники BuildCraft находятся в `src/buildcraft`, `src/buildcraftclient` и `src/overlay`. Конвертеры и таблицы переноса лежат в `tools` и `definitions`. Для BuildCraft действуют [LICENSE.BUILDCRAFT](LICENSE.BUILDCRAFT) и [LICENSE.COMPAT](LICENSE.COMPAT). Права на исходные материалы IC2 принадлежат их авторам.
