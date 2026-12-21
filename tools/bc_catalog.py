"""Registry conversion for the component modules in buildcraft-all 8.0.0."""
from catalog import Entry,definition,colors,Legacy,Pack,ROOT,re,json,collections
PIPES=definition('bc_pipes')
FLUIDS=definition('bc_fluids')
BC={}
aliases={}
gates={}
pipes={}
def add(kind,name,module,old,lang='',model=''):
    assert name not in BC,name
    key='buildcraft'+module+':'+old
    if key not in aliases:aliases[key]=name
    if '#' in key:aliases.setdefault(key.split('#')[0],name)
    if lang and not lang.startswith(('@','tile.','item.','gate.')):lang=('item.' if kind in ('item','pipe') else 'tile.')+lang+'.name'
    BC[name]=Entry(kind,name,key,lang,model)
def items(module,rows):
    for name,old,lang,model in rows:add('item',name,module,old,lang,module+'/item/'+model if model else '')
def machines(module,rows):
    for name,old,lang,model in rows:add('machine',name,module,old,lang,module+'/block/'+model)
def dye(c):return 'silver' if c=='light_gray' else c
machines('core',[
 ('landmark','marker_volume','markerBlock','marker_volume'),
 ('path_marker','marker_path','pathMarkerBlock','marker_path'),
 ('water_spring','spring#0','spring.water','spring'),
 ('oil_spring','spring#1','spring.oil','spring')])
for i,name in enumerate(('destroy','blueprint','template','paper','leather','laser_back')):
    add('decoration',name+'_decoration','core','decorated#'+str(i),'decorated.'+name,'core/block/decorated/'+name)
for i,(kind,engine) in enumerate(zip(('wood','stone','iron','creative','rf'),('redstone','stirling','combustion','creative','rf'))):
    add('engine',engine+'_engine','core','engine#'+str(i),'engine'+('Rf' if kind=='rf' else kind.title()),'core/block/engine/'+kind)
items('core',[
    ('wrench','wrench','wrenchItem','wrench'),('list','list','list','list_clean'),
    ('map_location','map_location','mapLocation','map_location/clean'),('marker_connector','marker_connector','markerConnector','marker_connector'),
    ('volume_box','volume_box','@volume_box','volume_box'),('fragile_fluid_shard','fragile_fluid_shard','fragile_fluid_shard','')])
for gear in ('wood','stone','iron','gold','diamond'):
    mat='wooden' if gear=='wood' else gear
    items('core',[(mat+'_gear','gear_'+gear,mat+'GearItem','gears/'+gear)])
for i,c in enumerate(colors+['clean']):
    items('core',[(('' if i==16 else c+'_')+'paintbrush','paintbrush#'+str((i+1)%17),'paintbrush','paintbrush/'+dye(c))])
aliases['buildcraftcore:paintbrush']='paintbrush'
items('lib',[('guide','guide','buildcraft.guide','guide'),('guide_note','guide_note','buildcraft.guide_note','guide_note'),('debugger','debugger','debugger','debugger')])
items('energy',[('oil_glob','glob_oil','@oil_glob','glob_oil')])
machines('energy',[('mj_dynamo','mj_dynamo','mjDynamo','mj_dynamo')])
items('builders',[('template','snapshot#0','templateItem','snapshot/template_clean'),('blueprint','snapshot#2','blueprintItem','snapshot/blueprint_clean'),
    ('single_schematic','schematic_single','schematicSingle','schematic_single/clean'),('filler_planner','filler_planner','buildcraft.filler_planner','filler_planner')])
aliases.update({'buildcraftbuilders:snapshot#1':'template','buildcraftbuilders:snapshot#3':'blueprint'})
machines('builders',[
    ('filler','filler','fillerBlock','filler/main'),('builder','builder','builderBlock','builder/main'),
    ('architect_table','architect','architectBlock','architect_off'),('library','library','libraryBlock','library'),
    ('replacer','replacer','@replacer','replacer'),('quarry','quarry','quarryBlock','quarry')])
add('frame','frame','builders','frame','frameBlock','builders/block/frame/base')
machines('factory',[
    ('autoworkbench','autoworkbench_item','autoWorkbenchBlock','autoworkbench_item'),('mining_well','mining_well','miningWellBlock','mining_well'),
    ('pump','pump','pumpBlock','pump'),('flood_gate','flood_gate','floodGateBlock','flood_gate'),
    ('tank','tank','tankBlock','tank'),('chute','chute','chuteBlock','chute'),('distiller','distiller','distiller','distiller'),
    ('heat_exchanger','heat_exchange','heat_exchange','heat_exchange_joiner')])
add('technical','mining_tube','factory','tube','plainPipeBlock','factory/block/tube')
add('technical','water_gel','factory','water_gel','waterGel','factory/block/water_gel')
items('factory',[('water_gelifier','water_gel_spawn','waterGel','water_gel'),('gelled_water','gel','gel','gel')])
machines('transport',[('filtered_buffer','filtered_buffer','filteredBufferBlock','filtered_buffer')])
items('transport',[('pipe_sealant','waterproof','pipeWaterproof','waterproof'),
    ('pipe_plug','plug_blocker','PipePlug',''),('power_adapter','plug_power_adaptor','PipePowerAdapter','')])
for tex,p in PIPES.items():
    material,kind=p['material'],p['kind']
    mat={'wood':'wooden','diamond_wood':'diamond_wooden'}.get(material,material)
    name='structure_pipe' if kind=='structure' else mat+'_'+('transport' if kind=='item' else kind)+'_pipe'
    k={'item':'Items','fluid':'Fluids','power':'Power','rf':'RedstoneFlux','structure':'Structure'}[kind]
    m={'diamond_wood':'WoodenDiamond','structure':'Cobblestone'}.get(material,material.title())
    add('pipe',name,'transport','pipe_'+tex,'Pipe'+k+m,tex)
    pipes[name]=p
for i,c in enumerate(colors):
    items('transport',[(c+'_wire','wire#'+str(i),'pipeWire','wire/'+dye(c))])
machines('silicon',[('laser','laser','laserBlock','laser'),('assembly_table','assembly_table','assemblyTableBlock','table/assembly'),
    ('advanced_crafting_table','advanced_crafting_table','assemblyWorkbenchBlock','table/advanced_crafting'),
    ('integration_table','integration_table','integrationTableBlock','table/integration')])
items('silicon',[('gate_copier','gate_copier','gateCopier','gatecopier_empty'),('pulsar','plug_pulsar','pulsar',''),
    ('light_sensor','plug_light_sensor','light_sensor',''),('timer','plug_timer','timer','')])
for i,c in enumerate(('red','iron','gold','quartz','diamond')):
    items('silicon',[(('redstone' if c=='red' else c)+'_chipset','redstone_chipset#'+str(i),'redstone_'+c+'_chipset','redstone_chipset/'+c)])
for i in range(34):
    colour=colors[15-(i%16)] if i<32 else 'clear'
    kind='filter' if 16<=i<32 or i==33 else 'lens'
    items('silicon',[(colour+'_'+kind,'plug_lens#'+str(i),kind.title(),'')])
for material,rows in [('clay_brick',1),('iron',2),('nether_brick',4),('gold',8)]:
    for logic in ('and','or') if rows>1 else ('and',):
        for modifier,a,b,n in [('none',0,0,1),('lapis',1,0,1),('quartz',1,1,2),('diamond',3,3,2)]:
            if rows==1 and modifier!='none':continue
            name='basic_gate' if rows==1 else material+'_'+logic+'_'+('' if modifier=='none' else modifier+'_')+'gate'
            add('item',name,'silicon','plug_gate#'+str(len(gates)),'gate.name.basic' if rows==1 else 'gate.name')
            gates[name]=(material,logic,modifier,rows,a,b,n)
machines('robotics',[('zone_planner','zone_planner','zonePlannerBlock','zone_planner')])
OPTIONAL={'mj_dynamo','rf_engine'}
assert len(gates)==25 and len(pipes)==46
if __name__=='__main__':
    print(len(BC),collections.Counter(x.kind for x in BC.values()))
    for locale in ('en_us','ru_ru'):
        raw=Legacy('buildcraft').langs('assets/buildcraft/lang/'+locale+'.lang')
        print(locale,[v.lang for v in BC.values() if v.lang not in raw and not v.lang.startswith('@')][:45])
