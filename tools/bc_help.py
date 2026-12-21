"""Context-sensitive entries for the original BuildCraft side tabs."""
def language(ru,lang):
    def entry(key,en,ru_text):
        lang['buildcraft.ledger.'+key]=ru_text if ru else en
    entry('none','Unclaimed','Нет владельца')
    entry('pick','Point at a highlighted area for help.','Наведи курсор на выделенную область.')
    def area(key,et,rt,ed,rd):
        entry(key+'.title',et,rt)
        entry(key+'.description',ed,rd)
    area('fuel','Fuel','Топливо','Insert furnace fuel. A redstone signal starts the engine.',
        'Положи топливо для печи. Подай сигнал красного камня для запуска.')
    area('flame','Burn time','Горение','The flame shows the remaining burn time of the current piece of fuel.',
        'Высота пламени показывает, сколько ещё будет гореть порция топлива.')
    area('vessel','Fluid','Жидкость','Click with a container to transfer fluid. An empty container draws fluid out.',
        'Нажми ёмкостью на бак для переливания. Пустая ёмкость забирает жидкость.')
    area('petrol','Fuel tank','Бак топлива','Use a fuel container or a pipe to feed this engine.',
        'Подай жидкое топливо по трубе или нажми ёмкостью на бак.')
    area('coolant','Cooling','Охлаждение','Keep the engine cool with water. Ice can be used on the engine.',
        'Подавай воду для охлаждения. К самому двигателю можно приложить лёд.')
    area('residue','Residue','Остаток','Raw fuels can leave residue. Drain it to keep the engine running.',
        'От сырого топлива остаётся осадок. Отводи его, чтобы двигатель не остановился.')
    area('gear','Gears','Шестерни','Each iron gear adds 2 MJ/t to the limit. Each gold gear adds 3 MJ/t.',
        'Железная шестерня повышает предел на 2 MJ/т, золотая на 3 MJ/т.')
    area('rf','RF storage','Запас RF','The gauge shows the internal buffer of 10,000 RF.',
        'Полоса показывает заряд внутреннего буфера на 10 000 RF.')
    area('grid','Pattern','Образец','Click with an ingredient or select a recipe in the book. This does not consume any items.',
        'Нажми ингредиентом на ячейку или выбери рецепт в книге. Предметы сохранятся.')
    area('preview','Result','Результат','This is a preview. Supply ingredients to craft the item.',
        'Это образец результата. Для изготовления подай ингредиенты.')
    area('input','Materials','Материалы','Supply the actual ingredients here, by hand or through pipes.',
        'Подай сюда сами материалы вручную или по трубам.')
    area('output','Output','Выход','Take the finished items here or extract them with a pipe.',
        'Забирай готовые предметы вручную или через трубу.')
    area('assembly','Assembly','Сборка','Click a product to select it. Click again to remove it from the queue.',
        'Нажми на изделие для запуска сборки. Повторный клик убирает его из очереди.')
    area('laser','Laser power','Лазер','The table needs a laser within range. Feed MJ to the laser.',
        'Стол получает энергию от лазера поблизости. Подай MJ на лазер.')
    area('filter','Filter','Фильтр','Click with an example item. An empty hand clears the example.',
        'Нажми предметом для задания образца. Пустая рука стирает образец.')
    area('filter_slot','Buffer','Буфер','Only items matching the sample above are accepted. Empty samples lock the slot.',
        'Ячейка принимает предметы по образцу сверху. Без образца она закрыта.')
    area('pipe_filter','Routing','Сортировка','Each row controls the pipe end marked with the same colour. Repeat an item to increase its weight.',
        'Цвет ряда соответствует выходу трубы. Повтор образца увеличивает его вес.')
    area('allow','Extraction','Извлечение','Use the buttons to change how the sample list controls extraction.',
        'Кнопки задают, какие предметы или жидкости извлекаются по образцам.')
    area('dye','Paint','Окраска','Use the left or right mouse button to cycle through pipe colours.',
        'Левая и правая кнопки мыши листают цвета в разных направлениях.')
    area('shape','Pattern','Фигура','Pick a shape and change its parameters. The preview shows the selected volume.',
        'Выбери фигуру и настрой её параметры. В мире появится проекция объёма.')
    area('dig','Excavate','Расчистка','Toggle removal of blocks that obstruct the build.',
        'Разреши или запрети удалять блоки, которые мешают постройке.')
    area('card','Blueprint','Чертёж','Insert a blueprint or template. The selected area and orientation define the build.',
        'Вставь чертёж или шаблон. Размещение зависит от области и ориентации.')
    area('scan','Recording','Запись','Provide an empty blueprint or template and mark the volume to scan.',
        'Вставь чистый чертёж или шаблон и разметь область для записи.')
    area('bill','Required','Требуется','These are the missing materials. The arrows turn the page.',
        'Здесь показаны недостающие материалы. Стрелки переключают страницы.')
    area('archive','Library','Библиотека','The upper row stores a plan. The lower row copies the selected plan to a card.',
        'Верхний ряд сохраняет чертёж. Нижний копирует выбранную запись на носитель.')
    area('replace','Replace','Замена','Place the original block on the left and its replacement on the right.',
        'Положи исходный блок слева, новый справа.')
    area('palette','Layer','Слой','Use a coloured brush to select a map layer. Paint with the left button and erase with the right.',
        'Цвет кисти выбирает слой карты. Левая кнопка рисует, правая стирает.')
    area('read','Read map','Чтение карты','Use a brush and a marked map to load a zone into its colour layer.',
        'Кисть и карта с разметкой загружают зону в слой выбранного цвета.')
    area('write','Write map','Запись карты','Use a brush and a blank map to save its colour layer.',
        'Вставь кисть и пустую карту, чтобы записать слой выбранного цвета.')
    area('chute','Collection','Сбор','The chute collects nearby dropped items. MJ speeds up collection.',
        'Воронка собирает выпавшие рядом предметы. Подача MJ ускоряет сбор.')
