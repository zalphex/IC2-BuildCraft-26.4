"""Independent, datapack-adjustable 26.4 distributions, native vanilla ore algorithms."""
from math import sqrt

def rock(metal,deep):
    if deep:return 'ic2:deepslate_'+metal+'_ore'
    return 'ic2:'+metal+('_ore_block' if metal=='iridium' else '_ore')

def targets(metal):
    def tag(name):return {'predicate_type':'minecraft:tag_match','tag':'minecraft:'+name}
    def rule(deep,key):return dict(state=rock(metal,deep),target=key)
    return [rule(False,tag('stone_ore_replaceables')),rule(True,tag('deepslate_ore_replaceables')),
            rule(False,dict(predicate_type='minecraft:all_of',rules=[
                dict(predicate_type='minecraft:height_match',min_inclusive=4,max_inclusive=2031),
                tag('height_specific_ore_replaceables')])),
            rule(True,tag('height_specific_ore_replaceables'))]

def generate(pack):
    def feature(name,config,placement,stage):
        key='ic2:'+name
        pack.write(pack.data+'worldgen/feature/'+name+'.json',config)
        pack.write(pack.data+'worldgen/placed_feature/'+name+'.json',dict(feature=key,placement=placement))
        pack.write(pack.data+'neoforge/biome_modifier/'+name+'.json',dict(
            type='neoforge:add_features',biomes='#minecraft:is_overworld',features=[key],step=stage))
    def modifier(name,**kwargs):return dict(type='minecraft:'+name,**kwargs)
    def ore(name,metal,size,lower,upper,attempts=None,shape='trapezoid'):
        scattered=attempts is None
        config=modifier('scattered_ore' if scattered else 'ore',size=size,targets=targets(metal),
                        discard_chance_on_air_exposure=1.0 if scattered else 0.0)
        height=modifier(shape,min_inclusive={'above_bottom':lower},max_inclusive={'above_bottom':upper})
        placement=[dict(type='ic2:overworld')]
        if not scattered:
            # 1.12 used round(N(n, sqrt(n))). The vanilla count provider floors before clamping.
            count=modifier('clamped_normal',mean=attempts+0.5,deviation=round(sqrt(attempts),6),min_inclusive=0,max_inclusive=256)
            placement.append(modifier('count',count=count))
        placement.extend([modifier('in_square'),modifier('height_range',height=height),modifier('biome')])
        feature(name,config,placement,'underground_ores')
    ore('ore_lead','lead',4,8,88,8)
    ore('ore_tin','tin',6,16,104,25)
    ore('ore_uranium','uranium',3,4,76,20)
    # Anchor both native scattered-ore passes to the Overworld floor. The original Nether
    # generator has depth 128, hence the secondary range ends at 128 - 1 - 8.
    ore('ore_iridium_large','iridium',3,8,24)
    ore('ore_iridium_small','iridium',2,8,119,shape='uniform')
    pack.write(pack.data+'worldgen/feature/rubber_tree.json',dict(type='ic2:rubber_tree'))
    feature('rubber_grove',dict(type='ic2:rubber_grove'),[modifier('biome')],'vegetal_decoration')
