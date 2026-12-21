"""Flatten the Experimental metadata families from the supplied jars into modern registry ids."""
from __future__ import annotations
from dataclasses import dataclass
from pathlib import Path
import collections, hashlib, json, os, re, sys, zipfile

ROOT=Path(__file__).resolve().parents[1]
def definition(name):
    return json.loads((ROOT/'definitions'/(name+'.json')).read_text('utf-8'))

class Legacy:
    def __init__(self,mod):
        name,want={
            'ic2':('industrialcraft-2-2.8.222-ex112.jar','f96b1886b6d060b308fb811029d5c5cc76deb17b835aa368dcb6071f2de290d4'),
            'buildcraft':('buildcraft-all-8.0.0.jar','f617279f8148a9140ab86c0e4aa4c54fe8a94515d2cf487a47cbd928160b88aa')
        }[mod]
        file=Path(os.environ.get('ORIGINAL_MODS',ROOT/'originals'))/name
        if mod=='ic2' and os.environ.get('IC2_ORIGINAL'):file=Path(os.environ['IC2_ORIGINAL'])
        if hashlib.sha256(file.read_bytes()).hexdigest()!=want:raise ValueError('Wrong source: '+str(file))
        self.z=zipfile.ZipFile(file)
        self.names={n.lower():n for n in self.z.namelist() if not n.endswith('/')}
    def read(self,name):return self.z.read(self.names[name.lower()])
    def text(self,name):return self.read(name).decode('utf-8-sig')
    def json(self,name):
        s=self.text(name)
        return json.loads(re.sub(r',\s*([}\]])',r'\1',re.sub(r'(?m)^\s*//.*$', '',s)))
    def langs(self,name):
        lang={}
        for raw in self.text(name).splitlines():
            if raw.lstrip().startswith(('#','!')) or '=' not in raw:continue
            k,v=raw.split('=',1)
            lang[k.strip()]=re.sub(r'\\u([0-9a-fA-F]{4})',lambda m:chr(int(m[1],16)),v.strip().replace('\\n','\n').replace('\\: ',': '))
        return lang

class Pack:
    def __init__(self,path,mod):
        self.path=path
        self.mod=mod
        self.assets='assets/'+mod+'/'
        self.data='data/'+mod+'/'
        self.files={}
    def write(self,name,data):
        if not isinstance(data,(bytes,str)):
            data=json.dumps(data,ensure_ascii=False,indent=2)+'\n'
        if isinstance(data,str): data=data.encode('utf-8')
        assert not name.startswith('/') and '..' not in name
        if name in self.files:assert self.files[name]==data,'Conflicting '+name
        self.files[name]=data
    def save(self):
        for name,data in self.files.items():
            dest=self.path/name
            if dest.is_file() and dest.read_bytes()==data:continue
            dest.parent.mkdir(parents=True,exist_ok=True)
            dest.write_bytes(data)
        # Delete only obsolete resources owned by this generator.
        manifest=self.path.parent/(self.mod+'-generated-files.txt')
        if manifest.is_file():
            for old in manifest.read_text('utf-8').splitlines():
                target=(self.path/old).resolve()
                if old not in self.files and target.is_relative_to(self.path.resolve()) and target.is_file():
                    target.unlink()
        manifest.write_text('\n'.join(sorted(self.files))+'\n','utf-8')
        # Cache the deterministic resources for local compile/test cycles on Windows.
        with zipfile.ZipFile(self.path.parent/(self.mod+'-resources.zip'),'w',zipfile.ZIP_DEFLATED) as z:
            for name in sorted(self.files):z.writestr(name,self.files[name])
    def tsv(self,name,rows):
        self.write(name+'.tsv',''.join('\t'.join(map(str,row))+'\n' for row in rows))
    def model(self,path,body):
        self.write(self.assets+'models/'+path+'.json',body)
    def state(self,name,body):self.write(self.assets+'blockstates/'+name+'.json',body)
    def item_def(self,name,body):
        if isinstance(body,str):body=dict(type='minecraft:model',model=body)
        self.write(self.assets+'items/'+name+'.json',dict(model=body))
    def drops(self,name,item=None,conditions=None,functions=None):
        entry={'type':'minecraft:item','name':item or self.mod+':'+name}
        if functions:entry['functions']=functions
        pool={'rolls':1,'entries':[entry]}
        if conditions is None:pool['condition']={'type':'minecraft:survives_explosion'}
        elif conditions:pool['condition']=conditions
        self.write(self.data+'loot_table/blocks/'+name+'.json',{'type':'minecraft:block','pools':[pool],
            'random_sequence':self.mod+':blocks/'+name})
    def tag(self,kind,name,values):
        ns,path=name.split(':')
        self.write('data/'+ns+'/tags/'+kind+'/'+path+'.json',dict(values=list(dict.fromkeys(values))))
    def rule(self,name,body):
        self.write(self.data+'recipe/'+name+'.json',body)

@dataclass(frozen=True)
class Entry:
    kind:str
    name:str
    key:str
    lang:str
    model:str=''

colors='white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black'.split()
machines=definition('te')
variants=definition('variants')
cables=definition('cables')
items=definition('items')
batteries=definition('batteries')
IC={}
aliases={}
def add(kind,name,key='',lang='',model=''):
    key=key or name
    assert name not in IC and key not in aliases,(name,key,IC.get(name),aliases.get(key))
    assert re.fullmatch('[a-z0-9_]+',name)
    IC[name]=Entry(kind,name,key,lang or key.replace('#','.'),model)
    aliases[key]=name

te_rename={'solar_generator':'solar_panel','geo_generator':'geothermal_generator','scanner':'scanner_machine',
           'centrifuge':'thermal_centrifuge'}
for key,info in machines.items():
    if info['metadata']<=0:continue
    add('machine',te_rename.get(key,key),'te#'+key,model=key)
vanilla_resources={'resource#copper_ore':'copper_ore','resource#copper_block':'copper_block','ingot#copper':'copper_ingot'}
for key in 'basalt lead_ore tin_ore uranium_ore bronze_block lead_block silver_block steel_block tin_block uranium_block reinforced_stone machine advanced_machine reactor_vessel'.split():
    add('ore' if key.endswith('_ore') else 'block',key+'_casing' if key in ['machine','advanced_machine'] else key,'resource#'+key,model=key)
# The 1.12 material ic2:iridium_ore is used as an ingredient and has its own icon.
# Keep its ID distinct from the new placeable host rock.
add('ore','iridium_ore_block',model='iridium_ore_block')
for ore in ['tin','lead','uranium','iridium']:
    name='deepslate_'+ore+'_ore'
    add('ore',name,model=name)
for key in ['rubber_wood','reinforced_door','refractory_bricks']:
    add('block',key,model=key)
for key in ['leaves','sapling']:add('block','rubber_'+key,key+'#rubber',model='rubber_'+key)
for key in 'wood iron reinforced_wood reinforced_iron'.split():add('block',key+'_scaffold','scaffold#'+key,model=key+'_scaffold')
for key in ['normal','reinforced']:add('block','foam' if key=='normal' else 'reinforced_foam','foam#'+key,model='foam' if key=='normal' else 'reinforced_foam')
for key in ['rubber','resin','wool']:add('block',key+'_sheet','sheet#'+key,model=key+'_sheet')
for key in ['pipe','tip']:add('block','mining_pipe'+('_tip' if key=='tip' else ''),'mining_pipe#'+key,model='mining_pipe' if key=='pipe' else 'mining_pipe_tip')
add('block','iron_fence','fence#iron',model='iron_fence')
add('block','reinforced_glass','glass#reinforced',model='reinforced_glass')
for key in colors:add('block',key+'_wall','wall#'+key,model='wall_'+key)
add('machine','barrel','barrel','item.EmptyBoozeBarrel','barrel')
add('machine','crop_stick','crop_stick','crop_stick','crop')
wire_data={}
for mat,(maximum,color_min,width,loss,cap) in cables.items():
    for layers in range(maximum+1):
        variant=mat+'_cable'+('_'+str(layers) if maximum else '')
        base='glass_fibre' if mat=='glass' else mat
        name=base+'_cable'
        if maximum and layers==0:name='bare_'+name
        elif layers>=2:name=base+'_cable_'+str(layers)+'x'
        key='cable#type:'+mat+',insulation:'+str(layers)
        add('cable',name,key,'cable.'+variant,variant)
        wire_data[name]=[mat,layers,int(width*16)+2*layers,loss,cap,int(layers>=color_min)]
        if layers==0:aliases['cable#type:'+mat]=name
pipe_data={}
for mat in ['bronze','steel']:
    for size in ['tiny','small','medium','large']:
        key=mat+'_pipe_'+size
        add('pipe',key,'pipe#type:'+mat+',size:'+size,'pipe.'+key,key)
        pipe_data[key]=(mat,size)
for family,vs in variants.items():
    for sub in vs:
        key=family+'#'+sub
        if key in vanilla_resources:continue
        model='resource/'+family+'/'+sub
        if family in ['plate','casing','ingot','dust']:name=sub+'_'+family
        elif family in ['crushed','purified']:name=family+'_'+sub
        elif family=='nuclear':name=sub+'_fuel_rod' if sub.startswith('depleted') else sub
        elif family in ['misc_resource','crafting','crop_res']:
            name={'crafting#coal_block':'compressed_coal_ball'}.get(key,sub)
            model={'crafting':'crafting','misc_resource':'resource','crop_res':'crop'}[family]+'/'+sub
        elif family in ['block_cutting_blade','upgrade_kit']:
            name=sub+'_'+family
            model='crafting/'+name
        else:raise KeyError(family)
        add('item',name,key,model=model)
for key in 'overclocker transformer energy_storage redstone_inverter ejector advanced_ejector pulling advanced_pulling fluid_ejector fluid_pulling remote_interface'.split():
    add('item',key+'_upgrade','upgrade#'+key,model='upgrade/'+key)
for key in 'blank cultivation irrigation desertification chilling flatification mushroom'.split():
    add('item',key+'_tfbp','tfbp#'+key,model='tfbp/'+key)
for key in 'carbon rubber broken_rubber electric'.split():add('item',key+'_boat','boat#'+key,model='boat/'+key+'_boat')
for key in 'empty cold_coffee dark_coffee coffee'.split():add('item',key+'_mug','mug#'+key,model='brewing/mug_'+key)
for key in colors:add('item',key+'_painter','painter#'+key,model='tool/painter/painter_'+key)
for key in 'lv mv'.split():add('item','pump_'+key,'cover#pump_'+key,model='pipe/cover/pump')
# Both profiles share stable IDs in a save. Filter the creative inventory at runtime.
classic_cells='empty water lava air electrolyzed_water biofuel coalfuel bio hydrated_coal weed_ex hydration'.split()
classic_only={}
def classic_variant(key,name,model,meta=0):
    add('item',name,key,model=model)
    classic_only[name]=meta
for i,name in enumerate(classic_cells):
    classic_variant('cell#'+name,name+'_cell','cell/'+name+'_cell',i)
for name,meta in [('compressed_plants',39),('compressed_hydrated_coal',22),('pellet',26),('empty_fuel_can',40)]:
    classic_variant('crafting#'+name,name,'crafting/'+name,meta)
for name,meta in [('refined_iron',7),('uranium',8)]:
    classic_variant('ingot#'+name,name+'_ingot','resource/ingot/'+name,meta)
for name,meta in [('near_depleted_uranium',17),('re_enriched_uranium',18)]:
    classic_variant('nuclear#'+name,name,'resource/nuclear/'+name,meta)
for name,path in [('heatpack','reactor/heatpack'),('depleted_isotope_fuel_rod','reactor/fuel_rod/depleted_isotope'),('lappack','armor/lappack')]:
    classic_variant(name,name,path)
# Stand-alone items created by BlocksItems.
omit=set(variants)|{'cell','cable','mug','pipe','boat','item_pipe','cover','extractor_cover','lappack','heatpack',
                    'tfbp','upgrade','barrel','crop_stick','plasma_launcher','test_pick','ingot2','depleted_isotope_fuel_rod'}
for key,folder in items.items():
    if key in omit:continue
    folder={'root':'','reactorFuelRod':'reactor/fuel_rod','toolElectric':'tool/electric','toolPainter':'tool/painter'}.get(folder,folder)
    model=key
    if key.endswith('_fuel_rod'):model=key.removesuffix('_fuel_rod')
    if key in batteries:model+='_0'
    if key=='fluid_cell':model='fluid_cell_case'
    if key=='obscurator':model='obscurator_raw'
    if key=='booze_mug':model='booze_mug_beer_brew'
    add('item',key,lang='itemTritiumCell' if key=='tritium_fuel_rod' else key,model=(folder+'/' if folder else '')+model)
aliases.update({'leaves':'rubber_leaves','sapling':'rubber_sapling','fence':'iron_fence','glass':'reinforced_glass',
                'mining_pipe':'mining_pipe','tfbp':'blank_tfbp','te#crop':'crop_stick','te#barrel':'barrel'})
if __name__=='__main__':
    old=Legacy('ic2')
    print(collections.Counter(e.kind for e in IC.values()))
    for locale in ['en_us','ru_ru']:
        lang=old.langs('assets/ic2/lang_ic2/'+locale+'.properties')
        print(locale,'missing:',*[e.lang for e in IC.values() if e.lang not in lang])
    print('models not directly named:',*[e.model for e in IC.values() if e.kind=='item' and 'assets/ic2/models/item/'+e.model+'.json' not in old.names])
    print('before:',*[l.split('\t')[-1] for l in (ROOT/'industrial-content/resources/ic2-registry.tsv').read_text('utf-8').splitlines() if l.split('\t')[-1] not in IC])
