"""Convert assets from the user-supplied BuildCraft archive. Complex states are flattened at build time."""
from bc_catalog import *
import bc_guide
from pathlib import Path
import tempfile,subprocess,itertools,copy
# ChristmasHandler.fmlPreInit, light and dark endpoints. All three heat
# states of a fraction share the endpoints but use distinct heat strips.
CHOCOLATE={
    'oil':(12612916,5905676), 'oil_residue':(13926969,14187827),
    'oil_heavy':(13926969,5905676), 'oil_dense':(13926969,3149317),
    'oil_distilled':(12612916,9059612), 'fuel_dense':(5190447,3149317),
    'fuel_mixed_heavy':(8930349,5905676), 'fuel_light':(10182969,9722161),
    'fuel_mixed_light':(12612916,11757612),'fuel_gaseous':(14076304,13614990)}
SIDES=['down','up','north','south','west','east']
horizontal={'north':0,'east':90,'south':180,'west':270}
dye_rgb=dict(zip(colors,[0xf9fffe,0xf9801d,0xc74ebd,0x3ab3da,0xfed83d,0x80c71f,0xf38baa,0x474f52,0x9d9d97,0x169c9c,0x8932b8,0x3c44aa,0x835432,0x5e7c16,0xb02e26,0x1d1d21]))
ru_colors='Белый Оранжевый Пурпурный Голубой Жёлтый Лаймовый Розовый Серый Светло-серый Бирюзовый Фиолетовый Синий Коричневый Зелёный Красный Чёрный'.split()
extra={
    '@oil_glob':('Glob of Oil','Сгусток нефти'),'@volume_box':('Volume box','Рамка объёма'),'@replacer':('Replacer','Заменитель'),
    'tile.decorated.destroy.name':('Destroy (Decoration)','Разрушение (декорация)'),
    'tile.decorated.leather.name':('Leather (Decoration)','Кожа (декорация)'),
    'tile.decorated.paper.name':('Paper (Decoration)','Бумага (декорация)'),'tile.waterGel.name':('Water gel','Водяной гель'),
    'item.PipeRedstoneFluxSandstone.name':('Sandstone RF Pipe','Песчаниковая RF-труба'),
    'item.PipeItemsWoodenDiamond.name':('Wooden Diamond Transport Pipe','Деревянно-алмазная транспортная труба'),
    'item.PipeFluidsWoodenDiamond.name':('Wooden Diamond Fluid Pipe','Деревянно-алмазная жидкостная труба'),
    'item.PipePowerWoodenDiamond.name':('Wooden Diamond Kinesis Pipe','Деревянно-алмазная кинетическая труба'),
    'tile.engineRf.name':('RF Engine','RF-двигатель'),'tile.mjDynamo.name':('MJ Dynamo','Динамо MJ'),
    'item.timer.name':('Timer','Таймер'),'tile.zonePlannerBlock.name':('Zone Planner','Планировщик зон'),
    'item.fragile_fluid_shard.name':('Fragile fluid shard','Хрупкий осколок с жидкостью')}
for mat,word in zip(('Wood','Stone','Cobblestone','Quartz','Gold','Iron','Diamond','WoodenDiamond','Sandstone'),
        ('Деревянная','Каменная','Булыжниковая','Кварцевая','Золотая','Железная','Алмазная','Деревянно-алмазная','Песчаниковая')):
    extra['item.PipeRedstoneFlux'+mat+'.name']=(mat+' RF Pipe',word+' RF-труба')
def tex_path(mod,path):
    path=path.lower()
    if path.startswith('blocks/'):return 'block/'+mod+'/'+path[7:]
    if path.startswith('items/'):return 'item/'+mod+'/'+path[6:]
    if path.startswith(('gui/','model/','models/','filler/','filling/','entities/','triggers/','station/','lasers_old/')):return 'legacy/'+mod+'/'+path
    return 'block/'+mod+'/'+path
def identifier(s):return 'buildcraft:'+s
def json_item(s,tint=None):
    v={'type':'minecraft:model','model':s}
    if tint is not None:v['tints']=[{'type':'minecraft:constant','value':tint}]
    return v
def cube(a,b,texture='#all',ends=None,tint=None):
    return {'from':a,'to':b,'faces':{d:{'texture':(ends or {}).get(d,texture),**({'tintindex':tint} if tint!=None else {})} for d in SIDES}}
def rot(model,x=0,y=0):
    return {'model':model,**({'x':x%360} if x%360 else {}),**({'y':y%360} if y%360 else {})}
def facing(model,d,up=False):
    if up:return rot(model,0 if d=='up' else 180 if d=='down' else 90,horizontal.get(d,0))
    return rot(model,270 if d=='up' else 90 if d=='down' else 0,horizontal.get(d,0))
class Assets:
    def __init__(self,src,pack):
        self.src=src;self.pack=pack;self.imported=set();self.tex=set()
    def raw(self,key):
        m,name=key.split('/',1)
        return self.src.json(f'assets/buildcraft{m}/models/{name}.json')
    def sprite(self,old):
        if old.startswith('#'):return old
        mod,path=old.split(':',1) if ':' in old else ('minecraft',old)
        if mod=='minecraft':
            path=path.replace('blocks/','block/').replace('items/','item/')
            paths={'block/brick':'block/bricks','block/nether_brick':'block/nether_bricks','block/iron_bars':'block/iron_bars',
                'block/planks_oak':'block/oak_planks','block/log_oak':'block/oak_log','block/glass_silver':'block/light_gray_stained_glass'}
            return 'minecraft:'+paths.get(path,path)
        assert mod.startswith('buildcraft'),old
        key=f'assets/{mod}/textures/{path}.png'.lower()
        assert key in self.src.names,key
        self.tex.add(key)
        return identifier(tex_path(mod[10:],path))
    def copy_textures(self):
        for name in sorted(self.src.names):
            if not name.startswith('assets/buildcraft') or '/textures/' not in name or not name.endswith(('.png','.png.mcmeta')):continue
            ns,path=name[7:].split('/textures/',1)
            if '/' in ns:continue
            module=ns[10:] or 'base'
            if module=='compat':continue
            if 'facade' in path:continue
            loc=tex_path(module,path)
            if not re.fullmatch('[a-z0-9_./-]+',loc):continue
            if name not in self.sheets:self.pack.write(self.pack.assets+'textures/'+loc,self.src.read(name))
    def imported_model(self,key):
        m,path=key.split('/',1)
        category,original=path.split('/',1)
        target=f'{category}/{m}/{original}'.lower()
        result=identifier(target)
        if key in self.imported:return result
        self.imported.add(key)
        obj=self.raw(key)
        parent=obj.get('parent','')
        textures=obj.get('textures',{})
        if set(SIDES).issubset(textures) and not obj.get('elements'):parent='block/cube'
        if parent.startswith('buildcraft'):
            module,p=parent.split(':');parent=self.imported_model(module[10:]+'/'+p)
        elif parent:
            parent='minecraft:'+parent.removeprefix('minecraft:')
        else:parent='minecraft:block/block'
        out={'parent':parent,'textures':{k:self.sprite(v) for k,v in textures.items()}}
        if 'particle' not in textures and textures and not any(k.startswith('layer') for k in textures):
            out['textures']['particle']='#'+next(iter(textures))
        for k in ('elements','display','ambientocclusion','gui_light'):
            if k in obj:out[k]=obj[k]
        for el in out.get('elements',[]):
            for face in el.get('faces',{}).values():
                if 'texture' in face:face['texture']=self.sprite(face['texture'])
        self.pack.model(target,out)
        return result
    def model(self,name,textures,elements,category='block',**settings):
        target=category+'/generated/'+name
        if not textures.get('particle'):textures['particle']='#'+next(iter(textures))
        self.pack.model(target,dict(parent='minecraft:block/block',textures=textures,elements=elements,**settings))
        return identifier(target)
    def fluid_atlas(self):
        rows=[];chocolate=[]
        for base,label in [('chocolate','BuildCraft · Christmas'),('gases','BuildCraft · Gaseous fuels')]:
            self.pack.write(f'packs/{base}/pack.mcmeta',dict(pack=dict(description=label,min_format=104,max_format=129)))
        with tempfile.TemporaryDirectory(dir=ROOT/'.dev') as tmp:
            directory=Path(tmp)
            strips=[]
            for n,v in FLUIDS.items():
                light,dark=CHOCOLATE[v['base']]
                strips.append(f"{n}\t{v['heat']}\t{v['dark']}\t{v['light']}\n")
                strips.append(f"chocolate_{n}\t{v['heat']}\t{dark}\t{light}\n")
            (directory/'list.tsv').write_text(''.join(strips),'utf-8')
            sheets=[]
            for i,(name,loc) in enumerate(self.sheets.items()):
                frames=self.src.json(name+'.mcmeta')['animation']['frames'] if name+'.mcmeta' in self.src.names else [0]
                sheets.append(f'{self.src.names[name]}\t{max(frames)+1}\t{i}\n')
            (directory/'sheets.tsv').write_text(''.join(sheets),'utf-8')
            subprocess.run(['java','-Djava.awt.headless=true',str(ROOT/'tools/BcFluidAtlas.java'),self.src.z.filename,tmp],check=True)
            for i,loc in enumerate(self.sheets.values()):
                self.pack.write(self.pack.assets+'textures/'+loc,(directory/f'sheet-{i}.png').read_bytes())
            for name,defn in FLUIDS.items():
                rows.append([name,defn['light'],defn['density'],defn['viscosity'],0,defn['temperature'],str(defn['gas']).lower(),
                    'buildcraft:block/fluid/'+name+'_still','buildcraft:block/fluid/'+name+'_flow'])
                light,dark=CHOCOLATE[defn['base']]
                chocolate.append([name,light,abs(defn['density']),defn['viscosity'],0,defn['temperature'],'false',*rows[-1][-2:]])
                for part in ('still','flow'):
                    out=self.pack.assets+'textures/block/fluid/'+name+'_'+part+'.png'
                    self.pack.write(out,(directory/(name+'_'+part+'.png')).read_bytes())
                    self.pack.write(out+'.mcmeta',self.src.read(f"assets/buildcraftenergy/textures/blocks/fluids/heat_{defn['heat']}_{part}.png.mcmeta"))
                    self.pack.write('packs/chocolate/'+out,(directory/('chocolate_'+name+'_'+part+'.png')).read_bytes())
                    self.pack.write('packs/chocolate/'+out+'.mcmeta',self.pack.files[out+'.mcmeta'])
                self.pack.model('block/fluid/'+name,{'textures':{'particle':identifier('block/fluid/'+name+'_still')}})
                self.pack.state(name,{'variants':{'':{'model':identifier('block/fluid/'+name)}}})
                self.pack.item_def(name+'_bucket',dict(type='neoforge:fluid_container',fluid='buildcraft:'+name,flip_gas=True,
                    textures={'base':'minecraft:item/bucket','fluid':'neoforge:item/mask/bucket_fluid'}))
        self.pack.write('packs/gases/data/c/tags/fluid/lighter_than_air.json',{'values':[identifier(n) for n,v in FLUIDS.items() if v['gas']]})
        self.pack.tsv('buildcraft-chocolate',chocolate)
        self.pack.tsv('buildcraft-fluids',rows)
        self.pack.tsv('buildcraft-oil',[[name,v['base'],v['heat'],v['quanta'],int(v['sticky']),int(v['flammable']),v['dark'],CHOCOLATE[v['base']][1]] for name,v in FLUIDS.items()])

    def plugs(self,e):
        name=e.name
        base={'pipe_plug':'transport/blocker','power_adapter':'transport/power_adapter','timer':'silicon/timer',
            'pulsar':'silicon/pulsar_static','light_sensor':'silicon/light_sensor'}
        arg={}
        if name in gates:
            keys=['silicon/gate','silicon/gate_dynamic']
            material,logic,modifier=gates[name][:3]
            arg={"'#logic_' + logic":'#logic_'+logic,"'#material_' + material":'#material_'+material,
                "'#modifier_' + modifier":'#modifier_'+modifier,"'#gate_' + on":'#gate_false'}
        elif name.endswith(('_lens','_filter')):
            color=name.rsplit('_',1)[0];keys=['silicon/lens']
            if name.endswith('_filter'):keys.append('silicon/filter')
            arg={'translucent_tex':'#lens' if color!='clear' else '#water_flowing'}
        elif name in base:keys=[base[name]]
        elif name=='fragile_fluid_shard':
            self.pack.item_def(name,dict(type='neoforge:fluid_container',fluid='minecraft:empty',
                    textures=dict(base=identifier('item/core/fragile_fluid_shard_base'),fluid=identifier('item/core/fragile_fluid_shard_fluid'))))
            return
        else:raise ValueError(name)
        textures={};elements=[]
        for key in keys:
            module,what=key.split('/')
            obj=self.raw(module+'/plugs/'+what)
            for k,v in obj.get('textures',{}).items():
                if k!='particle':textures[k.lstrip('#')]=self.sprite(v)
            for kind in ('elements','cutout','translucent'):
                for element in obj.get(kind,[]):
                    visible=element.pop('visible','')
                    if visible.startswith('material') and material=='clay_brick':continue
                    if visible.startswith('modifier') and modifier=='none':continue
                    if visible.startswith('!isFilter') and name=='clear_filter':continue
                    element.pop('light',None)
                    tint=element.pop('colour',None)
                    for face in element['faces'].values():
                        text=face['texture']
                        face['texture']=arg.get(text,text.strip("'"))
                        if 'rotation' in face and face['rotation'] in (1,2,3):face['rotation']*=90
                        if tint and color!='clear':face['tintindex']=0
                    elements.append(element)
        lens=name.endswith(('_lens','_filter'))
        scale=1.18 if name in gates or name in ('pulsar','light_sensor','timer') else .95
        # The attachment lies on the west face of a pipe, with no translation in display context NONE.
        gui={'rotation':[18,-67.5,0],'scale':[scale]*3,'translation':[2.3,-1.3,0]}
        model=self.model('plug/'+name,textures,elements,'item',display={'gui':gui,
                    'firstperson_righthand':{'rotation':[0,-90,0],'scale':[.8]*3,'translation':[0,0,-3]},
                    'firstperson_lefthand':{'rotation':[0,-90,0],'scale':[.8]*3,'translation':[0,0,-3]}})
        self.pack.item_def(name,json_item(model,dye_rgb.get(color) if lens else None))
    def item(self,e):
        if not e.model:return self.plugs(e)
        name=e.name
        model=self.imported_model(e.model)
        body=json_item(model)
        variants={'list':'core/item/list_used','gate_copier':'silicon/item/gatecopier_full','blueprint':'builders/item/snapshot/blueprint_used',
                  'template':'builders/item/snapshot/template_used','single_schematic':'builders/item/schematic_single/used'}
        if name in variants:
            body=dict(type='minecraft:condition',property='minecraft:custom_model_data',index=0,on_false=body,on_true=json_item(self.imported_model(variants[name])))
        if name=='map_location':
            body=dict(type='minecraft:select',property='minecraft:custom_model_data',index=0,fallback=body,
                cases=[{'when':v,'model':json_item(self.imported_model('core/item/map_location/'+v))} for v in ('spot','area','zone','path','path_repeating')])
        self.pack.item_def(name,body)
    def engine(self,e):
        dyn=e.name=='mj_dynamo'
        source=self.raw('energy/block/mj_dynamo' if dyn else 'lib/block/engine_base')
        textures={k.lstrip('#'):self.sprite(v) for k,v in source['textures'].items() if not v.startswith('_ABSTRACT')}
        if not dyn:
            kind=e.model.split('/')[-1]
            module='core' if kind in ('creative','wood') else 'energy'
            for part in ('back','side'):textures[part]=self.sprite('buildcraft'+module+':blocks/engine/'+kind+'/'+part)
        poses=[]
        for element in source['elements']:
            if element['name']=='chamber':continue
            element={k:v for k,v in element.items() if k in ('from','to','faces')}
            for key in ('from','to'):
                element[key]=[int(x.split()[0]) if isinstance(x,str) else x for x in element[key]]
            for face in element['faces'].values():
                face['texture']='#trunk_blue' if face['texture']=='trunk_tex' else face['texture'].strip("'")
                if face.get('rotation',0) in (1,2,3):face['rotation']*=90
                if 'uv' in face:face['uv']=[0 if isinstance(x,str) else x for x in face['uv']]
            poses.append(element)
        textures['particle']='#back'
        base=self.model(e.name,dict(textures),poses[:1])
        self.pack.state(e.name,{'variants':{'facing='+d:facing(base,d,True) for d in SIDES}})
        self.pack.item_def(e.name,self.model(e.name,dict(textures),poses,'item'))
    def pipe(self,e):
        mat=pipes[e.name]['material'];kind=pipes[e.name]['kind']
        texture='buildcrafttransport:pipes/'+e.model
        center=texture
        end=texture
        if mat in ('wood','diamond_wood','emzuli') or (mat=='iron' and kind in ('item','fluid')):
            center+='_clear';end+='_filled'
        elif mat in ('iron','diamond') and kind in ('power','rf'):center+='_m128';end=center
        elif mat in ('lapis','daizuli'):
            center+='_white';end=texture+'_filled' if mat=='daizuli' else center
        arm=mat=='diamond' and kind in ('item','fluid')
        if arm:end+='_itemstack'
        textures={'main':self.sprite(center),'particle':'#main'}
        single=self.model('pipe/'+e.name,dict(textures),[cube([4]*3,[12]*3,'#main')])
        parts=[dict(apply=rot(single))]
        for i,d in enumerate(SIDES):
            side=texture+'_'+d if arm else center
            a=[4,4,4];b=[12,12,12];axis=[1,1,2,2,0,0][i]
            a[axis],b[axis]=(12,16) if i%2 else (0,4)
            box=cube(a,b)
            del box['faces'][SIDES[i^1]]
            branch=self.model('pipe/'+e.name+'_'+d,{'all':self.sprite(side)},[box])
            parts.append({'when':{d:'true'},'apply':rot(branch)})
        self.pack.state(e.name,{'multipart':parts})
        textures['end']=self.sprite(end)
        if arm:textures['main']=textures['end']
        blocks=[]
        for y,Y,tex in ((0,4,'#end'),(4,12,'#main'),(12,16,'#main')):
            body=cube([4,y,4],[12,Y,12],tex)
            if y:body['faces'].pop('down')
            if Y<16:body['faces'].pop('up')
            blocks.append(body)
        base=json_item(self.model('pipe/'+e.name,textures,blocks,'item'))
        border='colour_border_outer' if kind=='structure' else 'colour_border_inner' if kind=='fluid' else 'overlay_stained'
        stain=cube([3.99,-.01,3.99],[12.01,16.01,12.01],tint=0)
        for side,face in stain['faces'].items():face['uv']=[4,4,12,12] if side in ('up','down') else [4,0,12,16]
        tint=self.model('pipe/coat_'+border,{'all':self.sprite('buildcrafttransport:pipes/'+border)},[stain],'item')
        self.pack.item_def(e.name,dict(type='minecraft:select',property='minecraft:custom_model_data',index=0,fallback=base,
            cases=[{'when':c,'model':dict(type='minecraft:composite',models=[base,json_item(tint,dye_rgb[c])])} for c in colors]))
    def block(self,e):
        key=e.model;name=e.name;single=None;icon=None;variants=None;multipart=None
        if e.kind=='pipe':return self.pipe(e)
        if e.kind=='engine' or name=='mj_dynamo':return self.engine(e)
        if name.endswith('_spring'):
            single='minecraft:block/bedrock'
            icon=self.imported_model('core/item/spring')
        elif name=='mining_tube':
            shape=cube([7,0,7],[9,16,9])
            for side,f in shape['faces'].items():
                f['uv']=[0,8,8,16] if side in ('up','down') else [0,0,16,8]
                if side not in ('up','down'):f['rotation']=90
            single=self.model('tube',{'all':self.sprite('buildcraftfactory:blocks/mining_well/tube')},[shape])
        elif name=='water_gel':
            stages=self.src.json('assets/buildcraftfactory/blockstates/water_gel.json')['variants']['stage']
            variants={}
            for st,v in stages.items():
                model=self.model('gel/'+st,{'all':self.sprite(v['textures']['all'])},[cube([0]*3,[16]*3)])
                variants['stage='+st]=rot(model)
        elif name=='heat_exchanger':
            raw=self.raw('factory/tiles/heat_exchange_static')
            tx={k.strip('#'):self.sprite(v) for k,v in raw['textures'].items()}
            variants={}
            for mode in range(6):
                elements=[]
                for element in copy.deepcopy(raw['elements']):
                    clause=element.get('visible','')
                    if clause and ('START','MIDDLE','END','MIDDLE','MIDDLE','MIDDLE')[mode] not in clause:continue
                    if 'connected_left' in clause and mode in (3,4):continue
                    if 'connected_right' in clause and mode in (4,5):continue
                    for face in element['faces'].values():
                        if 'rotation' in face:face['rotation']*=90
                    elements.append({k:v for k,v in element.items() if k in ('from','to','faces')})
                model=self.model('heat/'+str(mode),dict(tx),elements)
                if mode==1:icon=model
                for d in SIDES:variants[f'facing={d},part={mode}']=facing(model,d)
        elif name=='distiller':
            raw=self.raw(key)
            defaults=self.src.json('assets/buildcraftfactory/blockstates/distiller.json')['defaults']
            single=self.model('distiller',{k:self.sprite(v) for k,v in defaults['textures'].items()},raw['elements'])
            variants={'facing='+d:rot(single,0,horizontal.get(d,0)+90) for d in SIDES}
        elif name=='flood_gate':
            multipart=[]
            for d in SIDES:
                for opened in ((False,True) if d!='up' else (True,)):
                    tex='top' if d=='up' else 'open' if opened else 'closed'
                    model=self.model(f'flood/{d}_{tex}',{'all':self.sprite('buildcraftfactory:blocks/flood_gate/'+tex)},
                        [{'from':[0]*3,'to':[16]*3,'faces':{d:{'texture':'#all','cullface':d}}}])
                    multipart.append({'apply':rot(model),**({'when':{d:str(opened).lower()}} if d!='up' else {})})
            icon=self.imported_model(key)
        else:
            single=self.imported_model(key)
            if name=='chute':
                parts=self.src.json('assets/buildcraftfactory/blockstates/chute.json')['variants']
                branch=self.imported_model('factory/block/chute_connected')
                multipart=[]
                for d in SIDES:
                    main=parts['facing'][d]['submodel']['main']
                    joint='connected_'+d
                    outlet=parts[joint]['true']['submodel'][joint]
                    multipart.append({'when':{'facing':d},'apply':rot(single,main['x'],main['y'])})
                    multipart.append({'when':{d:'true'},'apply':rot(branch,outlet['x'],outlet['y'])})
            elif name in ('laser','landmark','path_marker'):
                variants={'facing='+d:facing(single,d,True) for d in SIDES}
                if name in ('landmark','path_marker'):icon=self.imported_model('core/item/'+('marker_volume' if name=='landmark' else 'marker_path'))
            elif name=='frame':
                branch=self.imported_model('builders/block/frame/connection')
                multipart=[dict(apply=rot(single))]+[{'when':{d:'true'},'apply':facing(branch,d)} for d in SIDES]
            elif name=='tank':
                variants={'joined=false':rot(single),'joined=true':rot(self.imported_model('factory/block/tank_joined_below'))}
            elif name=='architect_table':
                variants={'facing='+d+',lit='+str(active).lower():facing(self.imported_model('builders/block/architect_on') if active else single,d)
                    for d in SIDES for active in (False,True)}
            elif name in ('filler','builder'):
                multipart=[]
                values=['none','fill','box','frame','clear','flatten','pyramid','stairs','cylinder','horizon'] if name=='filler' else ['empty','blueprint','template']
                for d in SIDES:
                    multipart.append({'when':{'facing':d},'apply':facing(single,d)})
                    for mode,value in enumerate(values):
                        overlay=self.imported_model('builders/block/'+name+('/pattern_' if name=='filler' else '/slot_')+value)
                        multipart.append({'when':{'facing':d,'part':str(mode)},'apply':facing(overlay,d)})
            elif e.kind=='machine':
                variants={'facing='+d:facing(single,d) for d in SIDES}
        self.pack.state(name,{'multipart':multipart} if multipart else {'variants':variants or {'':rot(single)}})
        if e.kind!='technical':self.pack.item_def(name,icon or single)
    def lang(self,locale):
        raw=self.src.langs('assets/buildcraft/lang/'+locale+'.lang')
        backup=self.src.langs('assets/buildcraft/lang/en_us.lang')
        ru=locale=='ru_ru'
        result={'itemGroup.buildcraft':'BuildCraft','itemGroup.buildcraft.pipes':'BuildCraft | '+('Трубы' if ru else 'Pipes'),
            'itemGroup.buildcraft.silicon':'BuildCraft | '+('Логика' if ru else 'Silicon')}
        for key,pair in {
            'heating':('Heat Exchanger · Heating','Теплообменник · Нагрев'),
            'cooling':('Heat Exchanger · Cooling','Теплообменник · Охлаждение'),
            'temperature':('Temperature level %s → %s','Ступень нагрева %s → %s'),
            'distill':('Gas above, liquid below','Газ сверху, жидкость снизу'),
            'waste':('Consumed during exchange','Расходуется при теплообмене'),
            'fuel':('%s/t for %s ticks','%s/т в течение %s тактов'),
            'residue':('Residue · %s mB','Остаток · %s мБ'),
            'assembly':('Requires a powered laser','Нужен лазер с питанием')
        }.items():result['buildcraft.jei.'+key]=pair[int(ru)]
        for key,pair in {
            'makes':('Making','Результат'),'using':('From','Материалы'),'none':('No recipe','Рецепт не выбран'),
            'laser':('Laser energy needed','Нужно от лазера')
        }.items():result['buildcraft.overlay.'+key]=pair[int(ru)]
        result['config.jade.plugin_buildcraft.production']='Производство BuildCraft' if ru else 'BuildCraft production'
        result['buildcraft.commands.changes']=('BuildCraft %s · Механизмы и трубы версии 8, нефтяные биомы, топливо для IC2, работа ниже Y 0 и прогрузка чанков вокруг механизмов.'
            if ru else 'BuildCraft %s · v8 machines and pipes, oil biomes, IC2 fuel support, dimensions below Y 0 and automatic loading of work sites.')
        for k,v in {**backup,**raw}.items():
            result['legacy.buildcraft.'+k]=v
        cols=dict(zip(colors,ru_colors if ru else (n.replace('_',' ').title() for n in colors)))
        cols['clear']='Прозрачный' if ru else 'Clear'
        if ru:
            for k,v in {'static.long':'%s единиц RF','static.short':'%s RF','flow.long':'%s единиц RF за такт','flow.short':'%s RF/т',
                        'flow.seconds.long':'%s единиц RF за секунду','flow.seconds.short':'%s RF/с'}.items():
                result['legacy.buildcraft.buildcraft.rf.'+k]=v
        for name,e in BC.items():
            if e.kind=='pipe':
                key='tip.'+e.lang.removeprefix('item.').removesuffix('.name')
                if key in raw or key in backup:result['buildcraft.tip.'+name]=raw.get(key) or backup[key]
            value=raw.get(e.lang) or (extra[e.lang][int(ru)] if e.lang in extra else backup[e.lang])
            if name in gates and name!='basic_gate':
                material,logic,modifier=gates[name][:3]
                value=value%(raw['gate.material.'+material],raw['gate.logic.'+logic])
                if modifier!='none':
                    value+=' ('+({'lapis':'Лазурит','diamond':'Алмаз','quartz':'Кварц'}[modifier] if ru else modifier.title())+')'
            if name.endswith(('_paintbrush','_wire','_lens','_filter')):
                color=cols[name.rsplit('_',1)[0]]
                value=(value+' ('+color.lower()+')') if ru else color+' '+value
            result[('item.' if e.kind=='item' else 'block.')+'buildcraft.'+name]=value
        for name,v in FLUIDS.items():
            base=raw['fluid.'+v['base']]
            value=re.sub('§.', '',raw['buildcraft.fluid.heat_'+str(v['heat'])]%base)
            result['fluid.buildcraft.'+name]=result['block.buildcraft.'+name]=value
            result['item.buildcraft.'+name+'_bucket']=('Ведро — '+value if ru else value+' Bucket')
        for k,en,russian in [
            ('need','Materials needed','Потребуется'),
            ('library','Local blueprints','Личные чертежи'),
            ('failed','File unavailable','Чертёж недоступен'),
            ('delete','Delete','Удалить'),
            ('again','Confirm','Точно?'),
            ('materials','Materials','Материалы'),
            ('copy','Copy to the library','Скопировать в библиотеку'),
            ('down','Read card','С карты'),('up','Write card','На карту'),
            ('write','Write the selected plan to a card','Записать выбранный план на карту'),
            ('name','Plan name','Название плана'),
            ('route','Waypoint','Точка пути'),
            ('saved','Saved in the library','Чертёж сохранён в библиотеке'),
            ('complete','Complete','Готово'),
            ('construct','Place','Установить'),
            ('excavate','Break','Убрать'),
            ('size','Size','Размер'),
        ]:result['buildcraft.blueprint.'+k]=russian if ru else en
        for k,en,russian in [
            ('usage','Drag to pan. Scroll to zoom. Hold a coloured brush and drag to mark or right-drag to erase.',
              'Тяни карту мышью. Колесо меняет масштаб. С кистью ЛКМ выделяет, ПКМ стирает.'),
            ('read','Load the card into the selected colour','Загрузить карту в слой выбранного цвета'),
            ('write','Write the selected layer to a card','Записать слой выбранного цвета на карту'),
            ('map','Reading the terrain…','Загрузка рельефа…'),
        ]:result['buildcraft.zone.'+k]=russian if ru else en
        result['biome.buildcraft.oil_desert']='Нефтяная пустыня' if ru else 'Desert Oil Field'
        result['biome.buildcraft.oil_ocean']='Нефтяной океан' if ru else 'Ocean Oil Field'
        result['debug_screen_entry.buildcraft.machine']='Диагностика BuildCraft' if ru else 'BuildCraft diagnostics'
        bc_guide.language(ru,result)
        import bc_help
        bc_help.language(ru,result)
        result={k:v for k,v in result.items() if not re.search('facade|фасад',k+' '+v,re.I)}
        self.pack.write(self.pack.assets+'lang/'+locale+'.json',result)
        prefix='buildcraft.christmas.'
        alternate={k.removeprefix(prefix):v for k,v in {**backup,**raw}.items() if k.startswith(prefix)}
        season={'legacy.buildcraft.'+k:v for k,v in alternate.items()}
        season['block.buildcraft.combustion_engine']=alternate['tile.engineIron.name']
        for name,v in FLUIDS.items():
            value=re.sub('§.', '',alternate['buildcraft.fluid.heat_'+str(v['heat'])]%alternate['fluid.'+v['base']])
            season['fluid.buildcraft.'+name]=season['block.buildcraft.'+name]=value
            season['item.buildcraft.'+name+'_bucket']='Ведро — '+value if ru else value+' Bucket'
        self.pack.write('packs/chocolate/'+self.pack.assets+'lang/'+locale+'.json',season)
    def stills(self):
        # The first frame of each animated texture. Only activated by the client option.
        with tempfile.TemporaryDirectory(dir=ROOT/'.dev') as tmp:
            directory=Path(tmp)
            frames=[]
            for path,sheet in self.pack.files.items():
                if not path.endswith('.png.mcmeta'):continue
                meta=json.loads(sheet)
                if 'animation' not in meta:continue
                assert meta['animation'].get('frames',[0])[0]==0
                name=path.removesuffix('.mcmeta')
                leaf=name.removeprefix('packs/chocolate/')
                folder='still_chocolate' if name!=leaf else 'still'
                frames.append('packs/'+folder+'/'+leaf)
                (directory/f'{len(frames)}.png').write_bytes(self.pack.files[name])
            subprocess.run(['java','-Djava.awt.headless=true',str(ROOT/'tools/BcFluidAtlas.java'),'frames',tmp],check=True)
            for i,name in enumerate(frames,1):
                self.pack.write(name,(directory/f'{i}.png').read_bytes())
                self.pack.write(name+'.mcmeta',{})
            for folder in ('still','still_chocolate'):
                self.pack.write('packs/'+folder+'/pack.mcmeta',dict(pack=dict(description='BuildCraft · Static sprites',min_format=104,max_format=129)))
    def generate(self):
        self.sheets={f'assets/buildcraftenergy/textures/blocks/fluids/{s}_still.png':f'block/energy/fluids/{s}_still.png' for s in ('fuel','oil_heat_0','redplasma')}
        for family in ('tube','plain_pipe'):
            self.sheets[f'assets/buildcraftfactory/textures/blocks/{family}/end.png']=f'block/factory/{family}/end.png'
        self.copy_textures()
        self.fluid_atlas()
        self.stills()
        # The legacy switch uses _rf in place of _power on all MJ pipe models.
        # A built-in pack applies to baked, held and placed models identically.
        legacy='packs/legacy_mj/'
        swaps=[path for path in self.pack.files if '/textures/block/transport/pipes/' in path and '_rf' in path]
        assert len(swaps)>=30
        for path in swaps:
            target=path.replace('_rf','_power')
            assert target in self.pack.files
            self.pack.write(legacy+target,self.pack.files[path])
        self.pack.write(legacy+'pack.mcmeta',dict(pack=dict(description='BuildCraft · Classic kinesis pipes',min_format=104,max_format=129)))
        for name,e in BC.items():
            if e.kind=='item':self.item(e)
            else:
                self.block(e)
                if e.kind not in ('technical','frame') and not name.endswith('_spring'):
                    self.pack.drops(name)
        for locale in ('en_us','ru_ru'):self.lang(locale)
        self.pack.tsv('buildcraft-registry',[(e.kind,e.name,e.key) for e in BC.values()])
        # Gate variants are encoded in NBT, not metadata. Each pipe has its own identity.
        variants=[]
        for e in BC.values():
            family,sep,key=e.key.partition('#')
            if not sep and e.kind!='pipe':continue
            gate=family=='buildcraftsilicon:plug_gate'
            variants.append(('buildcraft:'+e.name,family,int(key) if sep and not gate else 0,int(gate)))
        self.pack.tsv('buildcraft-variants',variants)
        self.pack.tsv('buildcraft-pipes',[(name,v['kind'],v['material'],v['rate'],v['parameter'],int(v['receive'])) for name,v in pipes.items()])
        self.pack.tsv('buildcraft-gates',[(name,*v) for name,v in gates.items()])
        self.pack.tag('block','minecraft:mineable/pickaxe',[identifier(n) for n,e in BC.items() if e.kind not in ('technical','item') and not n.endswith('_spring')])
        self.pack.tag('item','c:tools/wrench',['buildcraft:wrench'])
        for mat in ('wood','stone','iron','gold','diamond'):
            gear=identifier(('wooden' if mat=='wood' else mat)+'_gear')
            self.pack.tag('item','c:gears/'+mat,[gear])
        for kind,names in itertools.groupby(sorted(pipes,key=lambda n:pipes[n]['kind']),key=lambda n:pipes[n]['kind']):
            self.pack.tag('item','buildcraft:pipes/'+kind,[identifier(n) for n in names])
        for key in ('license.buildcraft','license.compat'):
            self.pack.write(key.upper(),self.src.read(key))
        guide=[]
        for key in self.src.names:
            if '/compat/buildcraft/guide/' not in key or not key.endswith('.md'):continue
            module=key.split('/')[1][10:]
            if key.endswith('/plug_facade.md'):continue
            path=module+'/'+key.split('/guide/')[1]
            self.pack.write(self.pack.assets+'guide/'+path,self.src.read(key))
            guide.append((module,path))
        bc_guide.generate(self.pack,guide)
        print('BuildCraft',len(BC),'entries,',len(FLUIDS),'fluids,',len(self.imported),'imported models,',len(guide),'articles')
