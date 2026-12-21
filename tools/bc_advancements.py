"""Convert the award graph in the supplied BuildCraft bundle, including the three recipe unlocks."""
import copy
from bc_catalog import aliases,BC,pipes,colors

def convert(name,variant=None):
    if name.startswith('minecraft:'):return name
    if name=='buildcraftenergy:glob_of_oil':return 'buildcraft:oil_glob'
    item=aliases.get(f'{name}#{variant}',aliases.get(name))
    assert item in BC,name
    return 'buildcraft:'+item

def generate(src,pack):
    count=0
    for path in sorted(src.names):
        if '/advancements/' not in path or not path.endswith('.json'):continue
        name=path.rsplit('/',1)[1][:-5]
        obj=copy.deepcopy(src.json(path))
        if name=='goggles':continue # dev-only item with no trigger or language entries in this jar
        if 'display' in obj:
            display=obj['display']
            icon=display['icon']
            item=convert(icon['item'],icon.get('data'))
            if name=='extended_logic':item='buildcraft:gold_or_diamond_gate'
            display['icon']={'id':item}
            for field in ('title','description'):
                display[field]['translate']='legacy.buildcraft.'+display[field]['translate']
            if 'background' in display:display['background']='minecraft:gui/advancements/backgrounds/adventure'
        if 'parent' in obj and not obj['parent'].startswith('minecraft:'):obj['parent']='buildcraft:'+obj['parent'].split(':')[1]
        if 'rewards' in obj:
            obj['rewards']['recipes']=['buildcraft:crafting/included/'+k.split(':')[-1] for k in obj['rewards']['recipes']]
        for key,c in obj['criteria'].items():
            if c['trigger']=='minecraft:inventory_changed':
                for i in c['conditions']['items']:
                    i['items']=convert(i.pop('item'),i.pop('data',None))
            elif c['trigger']=='minecraft:location':
                biome=c['conditions']['biome'].split(':')[-1]
                c['conditions']={'player':{'type':'minecraft:entity_properties','entity':'this',
                    'predicate':{'minecraft:location':{'biomes':'#buildcraft:is_'+biome}}}}
                pack.write('data/buildcraft/tags/worldgen/biome/is_'+biome+'.json',{'values':[{'id':'buildcraft:'+biome,'required':False}]})
            elif c['trigger']=='minecraft:enter_block':
                c['conditions']={'blocks':'buildcraft:oil'}
        # Criteria below express the descriptions of optional challenges that lacked callbacks in 8.0.0.
        challenge={
            'pipe_diversification':['item','fluid','power','structure'],
            'pipe_fanatic':list(pipes),
            'colorful_electricial':[color+'_'+str(i) for color in colors for i in range(16)],
            'all_plugged_up':['pipe_plug','gate','lens','filter','pulsar','light_sensor','timer','power_adapter'],
            'refine_and_redefine':['oil','oil_dense','oil_distilled','oil_residue','oil_heavy','fuel_dense','fuel_light',
                                  'fuel_mixed_light','fuel_mixed_heavy','fuel_gaseous'],
        }.get(name)
        if challenge:obj['criteria']={k:{'trigger':'minecraft:impossible'} for k in challenge}
        pack.write('data/buildcraft/advancement/'+name+'.json',obj)
        count+=1
    print('BuildCraft advancements',count)
