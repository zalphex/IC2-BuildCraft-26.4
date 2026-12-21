"""Map the article names as written in the archive, including differing spellings in guide.txt and article files."""
from bc_catalog import aliases,BC,re
fix={
    'buildcraftcore:marker_land':'landmark','buildcraftcore:box_volume':'volume_box',
    'buildcraftcore:engine_wood':'redstone_engine','buildcraftenergy:engine_stone':'stirling_engine',
    'buildcraftenergy:engine_iron':'combustion_engine','buildcraftfactory:auto_workbench':'autoworkbench',
    'buildcraftsilicon:plug_filter':'black_filter',
    'buildcrafttransport:pipe_cobble_item':'cobblestone_transport_pipe',
    'buildcrafttransport:pipe_cobble_fluid':'cobblestone_fluid_pipe',
}
links={**aliases,**fix}
def generate(pack,guide):
    rows=[]
    for module,path in guide:
        kind,stem=path.split('/')[2:]
        name=stem.split('.')[0]
        id='buildcraft'+module+':'+kind+'/'+name
        old='buildcraft'+module+':'+('pipe_' if kind=='pipe' else '')+name
        item=links.get(old,'-')
        if kind in ('pipe','item','block') and name!='engine_basics':assert item in BC,(id,item)
        rows.append((module,path,id,kind,item))
    pack.tsv('buildcraft-guide',rows)
    pack.tsv('buildcraft-guide-links',sorted(links.items()))
def language(ru,result):
    for k,en,russian in [
        ('all','Contents','Содержание'),('find','Search…','Поиск…'),
        ('catalog','Item index','Указатель предметов'),('cut','Stonecutting','Камнерез'),('smith','Smithing','Кузница'),
        ('campfire','Campfire','Костёр'),('smoker','Smoking','Копчение'),('blast','Blasting','Плавильная печь'),
        ('variants','Variants','Варианты'),('also','See also','Смотри также'),
        ('item','Items','Предметы'),('block','Machines','Механизмы'),('pipe','Pipes','Трубы'),
        ('action','Actions','Действия'),('trigger','Triggers','Условия'),('config','Resource packs','Ресурспаки'),
        ('recipes','Recipes','Рецепты'),('usages','Uses','Применение'),('lore','Story','История'),
        ('plain','Information','Информация'),('detail','Details','Подробности'),('brief','Summary','Кратко'),
        ('order','Alphabetical','По алфавиту'),('type','By category','По разделам'),('back','Back','Назад'),
        ('open','Open the guide','Открыть справочник'),('note','Note','Заметка'),
        ('book','BuildCraft Guide','Справочник BuildCraft'),
        ('craft','Crafting','Верстак'),('smelt','Smelting','Переплавка'),('laser','Assembly','Сборка'),
        ('empty','No matching articles','Нет подходящих статей'),('previous','Previous spread','Предыдущий разворот'),
        ('next','Next spread','Следующий разворот'),('chapters','Chapters','Главы'),
        ('change','Click to cycle through recipes','Нажми для смены рецепта'),
        ('engine_basics','Engine basics','Основы двигателей'),('json_insn_format','JSON instructions','Инструкции JSON'),
        ('guide_page_format','Writing guide pages','Страницы справочника'),('registry_overview','Registry overview','Обзор реестра'),
        ('redstone','Redstone signal','Сигнал редстоуна'),('machine_control_loop','Machine cycle','Цикл механизма'),
        ('machine_control_off','Switch off','Выключение'),('machine_control_on','Switch on','Включение'),
        ('pulsar_constant','Continuous pulsar','Непрерывный пульсар'),('pulsar_single','Single pulse','Одиночный импульс'),
        ('extraction_preset','Extraction preset','Шаблон извлечения'),('pipe_colour','Item colour','Цвет предмета'),
        ('pipe_signal_active','Pipe signal on','Есть сигнал трубы'),('pipe_signal_inactive','Pipe signal off','Нет сигнала трубы'),
        ('always_on','Always on','Всегда включено'),('engine_overheat','Overheating','Перегрев'),
        ('light_low','Darkness','Темнота'),('light_high','Bright light','Яркий свет'),
        ('machine_active','Work scheduled','Есть работа'),('machine_inactive','Work completed','Работа завершена'),
        ('redstone_active','Redstone on','Есть сигнал редстоуна'),('redstone_inactive','Redstone off','Нет сигнала редстоуна'),
        ('fluids_traversing','Fluids in transit','Транспорт жидкости'),('items_traversing','Items in transit','Транспорт предметов'),
        ('pipe_empty','Empty pipe','Пустая труба'),
    ]:result['buildcraft.manual.'+k]=russian if ru else en
    for target,label in [('fluid','Резервуар'),('inventory','Инвентарь')]:
        for condition,meaning in [('empty','пуст'),('contains','не пуст'),('full','полон'),('space','есть место')]+[
                ('below_'+str(n),'ниже '+str(n)+'%') for n in (25,50,75)]:
            k=target+'_'+condition
            result['buildcraft.manual.'+k]=label+' • '+meaning if ru else k.replace('_',' ').capitalize()
    for c,label in [('blue','Синий'),('green','Зелёный'),('red','Красный'),('yellow','Жёлтый')]:
        result['buildcraft.manual.engine_'+c]=label+' двигатель' if ru else c.capitalize()+' engine'
    for d,label in [('above','вверх'),('below','вниз'),('north','на север'),('south','на юг'),('east','на восток'),('west','на запад')]:
        result['buildcraft.manual.pipe_direction_'+d]='Поток '+label if ru else 'Pipe direction '+d
