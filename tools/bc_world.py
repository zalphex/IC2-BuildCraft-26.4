from catalog import definition,collections

def generate(pack):
    fields=definition('bc_terrain')
    pack.tsv('buildcraft-simplex',[fields['permutation']])
    tags=collections.defaultdict(list)
    for name in ('ocean','desert'):
        data=fields[name]
        hot=name=='desert'
        spawn={}
        for group,entries in data['mobs'].items():
            spawn[group]=[dict(type='minecraft:'+mob,weight=weight,count=lo if lo==hi else
                dict(type='minecraft:uniform',min_inclusive=lo,max_inclusive=hi)) for mob,lo,hi,weight in entries]
        attributes={
            'minecraft:gameplay/natural_mob_spawns':{'modifier':'overlay','argument':{'spawn_costs':{},'spawns_by_category':spawn}},
            'minecraft:visual/sky_color':'#6eb1ff' if hot else '#7ba4ff',
        }
        def music(key):return dict(sound='minecraft:music.'+key,min_delay=12000,max_delay=24000)
        if hot:
            attributes['minecraft:gameplay/snow_golem_melts']=True
            attributes['minecraft:audio/background_music']={'default':music('overworld.desert')}
        else:attributes['minecraft:audio/background_music']={'default':music('game'),'creative':music('creative'),'underwater':music('under_water')}
        biome=dict(attributes=attributes,has_precipitation=not hot,temperature=2.0 if hot else .5,downfall=0.0 if hot else .5,
            effects=dict(water_color='#3f76e4'),carvers=['minecraft:cave','minecraft:cave_extra_underground','minecraft:canyon'],
            features=[['minecraft:'+ref for ref in step] for step in data['features']])
        pack.write(pack.data+'worldgen/biome/oil_'+name+'.json',biome)
        for tag in data['tags']:tags['minecraft:'+tag].append('buildcraft:oil_'+name)
    for tag in ['is_hot/overworld','is_dry/overworld','is_desert','is_sandy']:
        tags['c:'+tag].append('buildcraft:oil_desert')
    tags['c:is_aquatic'].append('buildcraft:oil_ocean')
    for key,vals in tags.items():
        mod,path=key.split(':')
        pack.write('data/'+mod+'/tags/worldgen/biome/'+path+'.json',dict(values=vals))
    pack.write(pack.data+'worldgen/feature/oil_fields.json',dict(type='buildcraft:oil_fields'))
    pack.write(pack.data+'worldgen/placed_feature/oil_fields.json',dict(feature='buildcraft:oil_fields',placement=[]))
    pack.write(pack.data+'neoforge/biome_modifier/oil_fields.json',
               dict(type='neoforge:add_features',biomes={'type':'neoforge:any'},features=['buildcraft:oil_fields'],step='lakes'))
