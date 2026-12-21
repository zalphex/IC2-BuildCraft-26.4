"""Convert models and preserve user-supplied artwork. Only referenced legacy models are imported."""
from catalog import *
import collections
lang_fallback={
 'en_us':{'booze_mug':'Booze Mug','crop_seed_bag':'Seed Bag','itemGroup.ic2':'IndustrialCraft 2'},
 'ru_ru':{'booze_mug':'Кружка с напитком','crop_seed_bag':'Пакетик семян','itemGroup.ic2':'IndustrialCraft 2',
 'te.trading_terminal':'Торговый терминал','dust.netherrack':'Адская пыль','dust.ender_pearl':'Пыль жемчуга Эндера',
 'dust.ender_eye':'Пыль ока Эндера','dust.milk':'Сухое молоко','dust.emerald':'Изумрудная пыль',
 'dust.small_emerald':'Крошечная кучка изумрудной пыли','dust.small_diamond':'Крошечная кучка алмазной пыли',
 'crop_res.milk_wart':'Молочный нарост','crop_res.oil_berry':'Нефтяная ягода',
 'crop_res.bobs_yer_uncle_ranks_berry':'Ягода дядюшки Боба','upgrade.remote_interface':'Улучшение «Удалённый интерфейс»'}}
sides=['north','east','south','west','up','down']
def cuboid(lo,hi,texture='#side',tint=False,ends=None):
    return {'from':lo,'to':hi,'faces':{s:{'texture':ends.get(s,texture) if ends else texture,**({'tintindex':0} if tint else {})} for s in sides}}
def conduit(pack,name,diam,texture,cap=None,tint=False,variants=None):
    a=8-diam/2;b=8+diam/2
    tex={'particle':texture,'side':texture}
    if cap:tex['cap']=cap
    multipart=[]
    base='block/links/'+name
    for part in ['body',*sides]:
        lo=[a,a,a];hi=[b,b,b]
        if part!='body':
            axis,sign={'north':(2,-1),'south':(2,1),'east':(0,1),'west':(0,-1),'down':(1,-1),'up':(1,1)}[part]
            if sign<0:lo[axis]=0;hi[axis]=a
            else:lo[axis]=b;hi[axis]=16
        model=base+'_'+part
        element=cuboid(lo,hi,tint=tint,ends={part:'#cap'} if cap else None)
        if part!='body':element['faces'][part]['cullface']=part
        for selector,variant in (variants or {'':texture}).items():
            path=model+('_'+selector.split('=')[1] if selector else '')
            textures=dict(tex,particle=variant,side=variant)
            pack.model(path,{'parent':'minecraft:block/block','textures':textures,'elements':[element]})
            rule={'apply':{'model':pack.mod+':'+path}}
            when=dict([selector.split('=')]) if selector else {}
            if part!='body':when[part]='true'
            if when:rule['when']=when
            multipart.append(rule)
    pack.state(name,{'multipart':multipart})
def model_ref(model,tint=None):
    obj=dict(type='minecraft:model',model=model)
    if tint is not None:obj['tints']=[dict(type='minecraft:constant',value=tint)]
    return obj

class IndustrialAssets:
    def __init__(self,src,pack):
        self.src=src;self.pack=pack
        self.imported=set()
        self.blocks={Path(f).stem:f.removeprefix('assets/ic2/models/block/').removesuffix('.json') for f in src.names if f.startswith('assets/ic2/models/block/') and f.endswith('.json')}
        self.te=self.src.json('assets/ic2/blockstates/te.json')['variants']
        self.van=set(definition('minecraft_ids'))
        self.used=set()
    def texture(self,texture):
        if texture.startswith('#'):return texture
        if ':' not in texture:texture='minecraft:'+texture
        texture=texture.lower().replace(':blocks/',':block/').replace(':items/',':item/').replace('wool_colored_white','white_wool')
        ns,n=texture.split(':')
        if ns=='ic2':
            raw='assets/ic2/textures/'+n.replace('block/','blocks/',1).replace('item/','items/',1)+'.png'
            self.load_texture(raw,texture)
        elif ns=='minecraft':
            assert 'assets/minecraft/textures/'+n+'.png' in self.van,texture
        return texture
    def load_texture(self,raw,texture):
        target='assets/ic2/textures/'+texture.split(':')[-1]+'.png'
        if target in self.pack.files:return
        if raw not in self.src.names:raise FileNotFoundError(raw)
        self.pack.write(target,self.src.read(raw))
        if raw+'.mcmeta' in self.src.names:self.pack.write(target+'.mcmeta',self.src.json(raw+'.mcmeta'))
        self.used.add(raw)
    def import_model(self,path):
        if path in self.imported:return 'ic2:'+path
        self.imported.add(path)
        doc=self.src.json('assets/ic2/models/'+path+'.json')
        if 'parent' in doc:
            p=doc['parent']
            if p=='block/torch_wall':p='block/template_torch_wall'
            elif p=='block/torch':p='block/template_torch'
            if p.startswith('ic2:'):self.import_model(p[4:])
            elif ':' not in p:doc['parent']='minecraft:'+p
        if path=='block/crop/crop':doc['textures']={'crop':'ic2:blocks/crop/stick'}
        if 'textures' in doc:doc['textures']={k:self.texture(v) for k,v in doc['textures'].items()}
        self.pack.model(path,doc)
        return 'ic2:'+path
    def item(self,e):
        name=e.name
        model=self.import_model('item/'+e.model)
        body=model_ref(model)
        if name=='booze_mug':
            choices=['beer_brew','beer_youngster','beer_beer','beer_ale','beer_dragon_blood','beer_black_stuff','rum']
            body={'type':'minecraft:select','property':'minecraft:custom_model_data','index':0,'fallback':body,
                   'cases':[{'when':v,'model':model_ref(self.import_model('item/brewing/booze_mug_'+v))} for v in choices]}
        if name in batteries:
            body={'type':'minecraft:range_dispatch','property':'minecraft:custom_model_data','index':0,
               'entries':[{'threshold':v,'model':model_ref(self.import_model('item/'+e.model[:-1]+str(i)))}
                           for i,v in enumerate([0,0.125,0.375,0.625,0.875])]}
        if name in ['nano_saber','tool_box']:
            alt=self.import_model('item/'+e.model+('_active' if name=='nano_saber' else '_open'))
            body={'type':'minecraft:condition','property':'minecraft:custom_model_data','index':0,'on_true':model_ref(alt),'on_false':body}
        if name.startswith('pump_'):
            body['tints']=[{'type':'minecraft:constant','value':v} for v in [0xffffff,{'pump_lv':0x00ff00,'pump_mv':0xffff00}[name]]]
        if name=='fluid_cell':
            self.import_model('item/cell/fluid_cell_window')
            body=dict(type='neoforge:fluid_container',fluid='minecraft:empty',
                textures=dict(base='ic2:item/cell/fluid_cell',fluid='ic2:item/cell/fluid_cell_window'))
        if name=='obscurator':body=dict(type='ic2:obscurator')
        self.pack.item_def(name,body)
    def wire(self,e):
        name=e.name
        if e.kind=='cable':
            mat,layers,width,loss,cap,colored=wire_data[name]
            tex=self.texture('ic2:blocks/wiring/cable/'+e.model+('_black' if colored else ''))
            variants=None
            if colored:
                variants={'color='+color:self.texture('ic2:blocks/wiring/cable/'+e.model+'_'+color) for color in colors}
            if name in ['splitter_cable','detector_cable']:
                variants={'powered=false':tex,'powered=true':self.texture('ic2:blocks/wiring/cable/'+e.model+'_active')}
            conduit(self.pack,name,width,tex,variants=variants)
            self.pack.item_def(name,self.import_model('item/cable/'+e.model))
        else:
            mat,size=pipe_data[name]
            conduit(self.pack,name,dict(tiny=4,small=6,medium=8,large=10)[size],
                self.texture('ic2:blocks/transport/pipe_side'),self.texture('ic2:blocks/transport/pipe_'+size),True)
            self.pack.item_def(name,model_ref(self.import_model('item/pipe/pipe_'+size),0xae5111 if mat=='bronze' else 0x808080))
    def crops(self,e):
        table=[]
        models=['stick','stick_upgraded']
        for name,c in definition('crops').items():
            table.append([name,c['group'],c['author'],*c['properties'],','.join(c['traits']),c['max'],c['product'],
                          c['after'],c['harvest'],c['speed'],','.join(c['special']),c['root'],len(models)])
            models.extend(name+'_'+str(i) for i in range(1,c['max']+1))
        self.pack.tsv('ic2-crops',table)
        self.pack.tsv('ic2-seeds',([k,*v] for k,v in definition('seeds').items()))
        states={}
        for i,name in enumerate(models):
            crop=self.texture('ic2:blocks/crop/'+name)
            self.pack.model('block/crop/'+name,{'parent':'minecraft:block/crop','textures':{'crop':crop,'particle':crop}})
            states['plant='+str(i)]={'model':'ic2:block/crop/'+name}
        self.pack.state(e.name,{'variants':states})
        self.pack.item_def(e.name,model_ref(self.import_model('item/crop/crop_stick')))
    def machine(self,e):
        if e.name=='crop_stick':return self.crops(e)
        states={}
        base=e.model
        for on in (False,True):
            source=base+'_active' if on and base+'_active' in self.te['type'] else base
            legacy=self.te['type'][source]
            name=legacy['model'].removeprefix('ic2:')
            m=self.import_model('block/'+name)
            for direction in sides:
                obj={'model':m}
                if machines[base]['facings'] not in ['noFacings','onlyNorth']:
                    obj.update({k:v for k,v in self.te['facing'][direction].items() if k in ['x','y']})
                if legacy.get('uvlock'):obj['uvlock']=True
                states['facing='+direction+',lit='+str(on).lower()]=obj
        self.pack.state(e.name,{'variants':states})
        tint={'wooden_storage_box':0xb6905c,'iron_storage_box':0xe1e1e1,'bronze_storage_box':0xcb7d45,'steel_storage_box':0x838794}.get(e.name)
        model=states['facing=north,lit=false']['model']
        if e.name in ['barrel','crop_stick']:model=self.import_model('item/'+('brewing/barrel' if e.name=='barrel' else 'crop/crop_stick'))
        self.pack.item_def(e.name,model_ref(model,tint))
    def ore_art(self):
        import tempfile,subprocess
        sheets=[]
        for meta in sorted(self.src.names):
            if not meta.startswith('assets/ic2/textures/blocks/fluid/') or not meta.endswith('.png.mcmeta'):continue
            frames=self.src.json(meta)['animation'].get('frames',[])
            if not frames:continue
            last=max(f if isinstance(f,int) else f['index'] for f in frames)
            sheets.extend([self.src.names[meta[:-7]],str(last+1)])
        with tempfile.TemporaryDirectory() as folder:
            java=os.environ.get('IC2_JAVA','java')
            tools=ROOT/'tools'
            command=['-cp',str(tools),'OreAtlas'] if (tools/'OreAtlas.class').exists() else [str(tools/'OreAtlas.java')]
            subprocess.run([java,'-Djava.awt.headless=true',*command,self.src.z.filename,folder,*sheets],check=True)
            for path in (Path(folder)/'frames').glob('*.png'):
                target='assets/ic2/textures/block/fluid/'+path.name
                self.used.add('assets/ic2/textures/blocks/fluid/'+path.name)
                self.pack.write(target,path.read_bytes())
                self.pack.write(target+'.mcmeta',self.src.json('assets/ic2/textures/blocks/fluid/'+path.name+'.mcmeta'))
            for path in Path(folder).glob('*.png'):
                self.pack.write('assets/ic2/textures/block/resource/'+path.name,path.read_bytes())
    def block(self,e):
        pack=self.pack;name=e.name
        if e.kind=='ore' and (name.startswith('deepslate_') or name=='iridium_ore_block'):
            path='block/resource/'+name
            pack.model(path,{'parent':'minecraft:block/cube_all','textures':{'all':'ic2:'+path}})
            pack.state(name,{'variants':{'':{'model':'ic2:'+path}}})
            pack.item_def(name,'ic2:'+path)
            return
        if name=='reinforced_door':
            door=definition('reinforced_door_states')
            bottom=self.texture('ic2:blocks/reinforced_door_bottom')
            top=self.texture('ic2:blocks/reinforced_door_top')
            for variant in door['variants'].values():
                path=variant['model'].split('/')[-1].replace('reinforced_door_','door_')
                new='block/reinforced_'+path
                pack.model(new,{'parent':'minecraft:block/'+path,'textures':{'bottom':bottom,'top':top}})
                variant['model']='ic2:'+new
            pack.state(name,door);pack.item_def(name,self.import_model('item/reinforced_door'))
            return
        if name=='iron_fence':
            multipart=[{'apply':{'model':self.import_model('block/fence/iron_post')}}]
            for i,side in enumerate(sides[:4]):
                multipart.append({'when':{side:'true'},'apply':{'model':self.import_model('block/fence/iron_side'),'y':i*90,'uvlock':True}})
            pack.state(name,{'multipart':multipart})
            pack.item_def(name,self.import_model('item/fence/iron'))
            return
        if name=='rubber_leaves':model='minecraft:block/birch_leaves'
        else:model=self.import_model('block/'+self.blocks[e.model])
        if name=='mining_pipe':
            tip=self.import_model('block/machine/resource/mining_pipe_tip')
            pack.state(name,{'variants':{'tip=false':{'model':model},'tip=true':{'model':tip}}})
        elif name=='rubber_wood':
            states={}
            for key,variant in self.src.json('assets/ic2/blockstates/rubber_wood.json')['variants']['state'].items():
                variant['model']=self.import_model('block/'+variant['model'][4:])
                states['resin='+key]=variant
            pack.state(name,{'variants':states})
        else:pack.state(name,{'variants':{'':{'model':model}}})
        pack.item_def(name,model_ref(model,0x80a755 if name=='rubber_leaves' else None))
    def languages(self):
        for locale,defaults in lang_fallback.items():
            raw=self.src.langs('assets/ic2/lang_ic2/'+locale+'.properties')
            raw.update(defaults)
            raw['iridium_ore_block']='Иридиевая руда в камне' if locale=='ru_ru' else 'Iridium Ore Block'
            for metal in ('lead','tin','uranium','iridium'):
                ore=raw[('misc_resource.' if metal=='iridium' else 'resource.')+metal+'_ore']
                raw['deepslate_'+metal+'_ore']=('Глубинная '+ore.lower() if locale=='ru_ru' else 'Deepslate '+ore)
            lang={'ic2.'+k:v for k,v in raw.items()}
            lang['itemGroup.ic2']=defaults['itemGroup.ic2']
            lang['effect.ic2.radiation']=raw.get('potion.radiation','Радиация' if locale=='ru_ru' else 'Radiation')
            lang['entity.ic2.dynamite']=lang['block.ic2.dynamite']='Динамит' if locale=='ru_ru' else 'Dynamite'
            lang['entity.ic2.explosive']='Промышленная взрывчатка' if locale=='ru_ru' else 'Industrial explosive'
            lang['ic2.safe.owner']='Владелец сейфа — %s' if locale=='ru_ru' else 'Safe owned by %s'
            ru=locale=='ru_ru'
            lang['key.category.ic2.controls']='IndustrialCraft 2'
            for name,en,rus in (
                ('foreign','Hold an IndustrialCraft item.','Возьми в руку предмет IndustrialCraft.'),
                ('empty','The selected slot must be empty.','Выбери пустую ячейку на панели быстрого доступа.'),
                ('crop','Unknown crop.','Такой культуры нет или она отключена.'),
                ('missing','No matching ingredient.','Подходящий ингредиент не найден.'),
                ('client','Use the local client command /ic2c dumpTextures <name> <size>.','Для экспорта на своём компьютере используй /ic2c dumpTextures <имя> <размер>.'),
                ('texture','Expected an item pattern and a pixel size.','Укажи название или маску предмета и размер в пикселях.'),
                ('pixels','Choose a size from 1 to 4096 pixels.','Укажи размер от 1 до 4096 пикселей.'),
                ('busy','A world survey is already running.','Анализ мира уже запущен. Для проверки введи /ic2 uu-world-scan status.')):
                lang['ic2.commands.'+name]=rus if ru else en
            lang['ic2.hud.upgrade']='Улучшение механизма' if ru else 'Machine Upgrade'
            for key,labels in {'alt':('Дополнительное действие','Alt'), 'boost':('Ускорение','Boost'),
                'mode':('Смена режима','Mode switch'),'side':('Боковой инвентарь','Side inventory'),
                'info':('Подробности на визоре','Expand HUD')}.items():
                lang['key.ic2.'+key]=labels[0 if ru else 1]
            lang['item.ic2.empty_fuel_can']='Пустая канистра' if ru else 'Empty Fuel Can'
            lang['block.ic2.printed_wall']='Маскированная стена' if ru else 'Obscured wall'
            lang['block.ic2.printed_cable']='Маскированный кабель' if ru else 'Obscured cable'
            lang['block.ic2.covered_cable']='Кабель в строительной пене' if ru else 'Foamed cable'
            for index,desc in enumerate([('Заряжать панель быстрого доступа','Charge hotbar'),('Зарядка отключена','Charging off'),('Заряжать всё, кроме предмета в руке','Skip selected item')]):
                lang['ic2.battery.mode.'+str(index)]=desc[0 if ru else 1]
            lang['death.attack.ic2.crop_eating']=raw['death.attack.cropEating']
            for cause,desc in {'electricity':('%1$s погиб от удара током','%1$s was electrocuted'),
                'radiation':('%1$s погиб от радиации','%1$s died of radiation poisoning'),
                'nuke':('%1$s попал в эпицентр ядерного взрыва','%1$s was caught in a nuclear blast'),
                'laser':('%1$s попал под луч лазера','%1$s was hit by a mining laser'),
                'heat':('%1$s не выдержал жара','%1$s overheated'),'steam':('%1$s обварился паром','%1$s was scalded by steam')}.items():
                lang['death.attack.ic2.'+cause]=desc[0 if ru else 1]
            for k,desc in {'set':('Частотный передатчик привязан к телепорту','Frequency transmitter linked to teleporter'),
                'self':('Нельзя связать телепорт с самим собой','Cannot link a teleporter to itself'),
                'linked':('Связь между телепортами установлена','Teleportation link established'),
                'cleared':('Привязка передатчика удалена','Frequency transmitter unlinked'),
                'missing':('Телепорт не найден','Teleporter not found')}.items():
                lang['ic2.link.'+k]=desc[0 if ru else 1]
            for name in definition('fluids'):
                label=raw.get(name,'Молоко' if locale=='ru_ru' else 'Milk')
                lang['block.ic2.'+name]=lang['fluid.ic2.'+name]=label
                lang['item.ic2.'+name+'_bucket']='Ведро — '+label if locale=='ru_ru' else label+' Bucket'
            lang['fluid.minecraft.water']='Вода' if locale=='ru_ru' else 'Water'
            lang['fluid.minecraft.lava']='Лава' if locale=='ru_ru' else 'Lava'
            for name,e in IC.items():
                key=('item.' if e.kind=='item' else 'block.')+'ic2.'+name
                lang[key]=raw[e.lang]
            lang['ic2.laser.steep']='Слишком крутой угол наведения лазера' if ru else 'Mining laser aiming angle too steep'
            for material in ('rubber','carbon','electric'):
                lang[f'entity.ic2.{material}_boat']=lang[f'item.ic2.{material}_boat']
            lang['entity.ic2.mining_laser']=lang['entity.ic2.laser']='Луч шахтёрского лазера' if ru else 'Mining laser beam'
            lang['entity.ic2.itnt']=lang['block.ic2.itnt']
            lang['entity.ic2.nuke']=lang['block.ic2.nuke']
            lang['entity.ic2.particle']='Тепловая частица' if ru else 'Heat particle'
            lang['entity.ic2.sticky_dynamite']=lang['item.ic2.dynamite_sticky']
            lang['entity.ic2.fireproof_item']='Огнестойкий предмет' if ru else 'Fireproof item'
            lang['ic2.suit.night']='Ночное зрение — %s' if ru else 'Night vision — %s'
            lang['ic2.suit.hover']='Зависание — %s' if ru else 'Hover — %s'
            labels={'down':('Down','Вниз'),'up':('Up','Вверх'),'north':('North','Север'),'south':('South','Юг'),
                    'east':('East','Восток'),'west':('West','Запад'),'clear':('Clear','Очистить'),
                    'refill':('Refill','Пополнить'),'save':('Save','Сохранить'),'infinite':('Unlimited','Бесконечный запас')}
            labels.update({'no_energy':('Not connected to an EU network','Этот блок не подключается к сети EU'),
                'tier':('Tier %s','Уровень %s'),'author':('Discovered by','Автор'),
                'growth':('Growth','Рост'),'gain':('Gain','Урожайность'),'resistance':('Resistance','Стойкость'),
                'nbt0':('Ignore item data','Не учитывать данные предмета'),'nbt1':('Match item properties','Сравнивать свойства'),
                'nbt2':('Exact match','Полное совпадение'),
                'filter_right':('Right-click for comparisons and ranges','ПКМ открывает сравнение и диапазон'),
                'filter_meta':('Variant','Вариант'),
                'filter_energy':('Charge','Заряд'),
                'filter_value':('The first example has value %s','Значение первого образца — %s'),
                'check_crop':('%s (%s)  %s/%s\nNutrients %s/100   Water %s/200   Weed-Ex %s/100\nGrowth %s/%s',
                              '%s (%s)  %s/%s\nПитание %s/100   Вода %s/200   Гербицид %s/100\nРост %s/%s')})
            for key,values in labels.items():lang['ic2.panel.'+key]=values[int(ru)]
            for key,pair in {
                'metal_former_extruding':('Metal Former · Extruding','Металлоформовщик · Выдавливание'),
                'metal_former_rolling':('Metal Former · Rolling','Металлоформовщик · Прокатка'),
                'metal_former_cutting':('Metal Former · Cutting','Металлоформовщик · Резка'),
                'enrichment':('Fluid Enrichment','Обогащение жидкостей'),
                'heat':('Heat required · %s','Минимальный нагрев · %s'),
                'blade':('Minimum blade hardness · %s','Твёрдость лезвия от %s'),
                'water':('Water · %s mB','Вода · %s мБ'),
                'blast':('%s ticks · preheat first','%s тактов после прогрева'),
                'fuel':('%s burn ticks','Горение · %s тактов'),
                'electrodes':('Hydrogen below, oxygen above','Водород снизу, кислород сверху')
            }.items():lang['ic2.jei.'+key]=pair[int(ru)]
            details={
                'rate':["Transfer rate: %s mB/s","Перекачка: %s мВ/с"],
                'inner':["Internal capacity: %s mB","Внутренняя ёмкость: %s мВ"],
                'connect':["Use a wrench to connect pipes","Соединяйте трубы гаечным ключом"],
                'attach':["Transfer rate as a cover: %s mB/s","Перекачка на трубе: %s мВ/с"],
                'linked':["Linked dynamite charges: %s","Привязано зарядов динамита: %s"],
                'carry':["Keeps contents when picked up","При снятии сохраняет содержимое"],
                'slots':["Slots: %s","Ячеек: %s"],
                'amount':["%s mB","%s мВ"],
                'gas':["Gas","Газ"],
                'liquid':["Liquid","Жидкость"],
                'kilnBase':["Bottom: 3×3 refractory blocks with a central grate","Низ — 3×3 огнеупорных блока, в центре решётка"],
                'kilnCenter':["Middle: hollow ring, kiln at the centre of one side","Середина — кольцо 3×3, печь по центру одной из сторон"],
                'kilnTop':["Top: 3×3 refractory blocks with a central hatch","Верх — 3×3 огнеупорных блока, в центре люк"],
                'crowbar':["%s  Remove attachments","%s  Снять модули"],
                'mine':["%s  Dismantle an IC2 machine intact","%s  Снять механизм IC2 целиком"],
                'rotate':["%s  Rotate machines and connect pipes","%s  Повернуть механизм или соединить трубы"],
                'replica':["See also %s","См. также %s"],
            }
            lang.update({'ic2.spec.'+key:text[1 if ru else 0] for key,text in details.items()})
            self.pack.write('assets/ic2/lang/'+locale+'.json',lang)
    def extra(self):
        sounds={}
        for name,props in definition('fluids').items():
            fluid='ic2:'+name
            self.pack.model('block/fluid/'+name,{'textures':{'particle':'ic2:block/fluid/'+name+'_still'}})
            self.pack.state(name,{'variants':{'':{'model':'ic2:block/fluid/'+name}}})
            self.pack.item_def(name+'_bucket',dict(type='neoforge:fluid_container',fluid=fluid,flip_gas=True,
                textures=dict(base='minecraft:item/bucket',fluid='neoforge:item/mask/bucket_fluid')))
        self.pack.tag('fluid','c:lighter_than_air',['ic2:'+k for k,v in definition('fluids').items() if v[1]<0])
        for name in ['wood','bronze','iron','steel','carbon']:
            self.texture('ic2:items/rotor/'+name+'_rotor_model')
        for material in ['advbatpack','alloy','batpack','bronze','energypack','hazmat','jetpack','lappack','nano','nightvision','quantum','rubber','solar']:
            layers={}
            for idx,kind in [('1','humanoid'),('2','humanoid_leggings')]:
                for suffix in ['', '_overlay']:
                    path=f'assets/ic2/textures/armor/{material}_{idx}{suffix}.png'
                    if path not in self.src.names:continue
                    tex=material+suffix
                    self.pack.write(f'assets/ic2/textures/entity/equipment/{kind}/{tex}.png',self.src.read(path))
                    layer={'texture':'ic2:'+tex}
                    if material=='quantum' and not suffix:layer['dyeable']={'color_when_undyed':-1}
                    layers.setdefault(kind,[]).append(layer)
            self.pack.write('assets/ic2/equipment/'+material+'.json',{'layers':layers})
        for path in self.src.names:
            if path.startswith('ic2/sounds/') and path.endswith('.ogg'):
                stem=Path(path).stem
                sounds[stem]=dict(sounds=['ic2:'+stem])
                self.pack.write('assets/ic2/sounds/'+stem+'.ogg',self.src.read(path))
            if path.startswith(('assets/ic2/textures/gui/','assets/ic2/textures/models/')) and path.endswith(('.png','.png.mcmeta')):
                self.pack.write(path,self.src.read(path))
            if path.startswith(('assets/ic2/textures/blocks/fluid/','assets/ic2/textures/blocks/crop/','assets/ic2/textures/items/upgrade/')) and path.endswith('.png'):
                self.texture('ic2:'+path[len('assets/ic2/textures/'):-4])
        self.pack.write('assets/ic2/sounds.json',sounds)
        self.pack.tsv('ic2-sounds',[(k,) for k in sorted(sounds)])
    def build(self):
        self.ore_art()
        self.languages()
        self.extra()
        explosive=self.src.json('assets/ic2/blockstates/dynamite.json')
        for v in explosive['variants'].values():v['model']=self.import_model('block/'+v['model'][4:])
        self.pack.state('dynamite',explosive)
        self.pack.write('assets/ic2/textures/mob_effect/radiation.png',self.src.read('assets/ic2/textures/items/resource/nuclear/uranium_pellet.png'))
        for e in IC.values():
            if e.kind=='item':self.item(e)
            elif e.kind in ['pipe','cable']:self.wire(e)
            elif e.kind=='machine':self.machine(e)
            else:self.block(e)
        coats={}
        for i,name in enumerate([c+'_wall' for c in colors]+['foam']):
            coats['finish='+str(i)]=json.loads(self.pack.files['assets/ic2/blockstates/'+name+'.json'])['variants']['']
        self.pack.state('covered_cable',{'variants':coats})
        self.pack.state('printed_cable',{'variants':coats})
        self.pack.state('printed_wall',{'variants':{k:v for k,v in coats.items() if k!='finish=16'}})
        print('IC2',len(self.imported),'original models,',len(self.used),'original sprites')
if __name__=='__main__':
    pack=Pack(ROOT/'generated/ic2','ic2')
    IndustrialAssets(Legacy('ic2'),pack).build()
