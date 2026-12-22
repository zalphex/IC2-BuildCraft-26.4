# Разработка

Для игры используй готовые файлы в [mods](mods/). Для разработки под Windows нужны JDK 25, Python 3.13 и доступ к сети при первом запуске.

```powershell
python -B build.py --full --test
```

Скрипт компилирует исходники из `src`, добавляет ресурсы из `resources` и берёт модели, текстуры, звуки, таблицы и рецепты из готовых JAR версии 0.2.2 в `mods`. Результат записывается отдельно в `build/mods`. Тесты запускаются в `.dev/server`.

Для компиляции используется минимальная поддерживаемая версия NeoForge 26.4.0.34-beta, чтобы сохранить совместимость с Minecraft 26.4. Диапазон версий при запуске задаётся в файлах `neoforge.mods.toml` обоих модов.

Код BuildCraft находится в `src/buildcraft`, `src/buildcraftclient` и `src/overlay`. На BuildCraft распространяется лицензия [MMPL 1.0.1](LICENSE.BUILDCRAFT). См. также [LICENSE.COMPAT](LICENSE.COMPAT).
