"""Translate named ore dictionary entries to tag ingredients without broadening explicit stacks."""
from catalog import *
def snake(name):return re.sub(r'([a-z0-9])([A-Z])',r'\1_\2',name).lower()

def common(key):
    special={
        'itemRubber':'rubbers','materialRubber':'rubbers','itemResin':'resins','materialResin':'resins',
        'itemSlag':'slags','itemScrap':'scrap','materialScrap':'scrap','itemFertilizer':'fertilizers',
        'materialUUMatter':'uu_matter','itemUUMatter':'uu_matter','fuelCoke':'fuels/coke',
        'craftingToolForgeHammer':'tools/forge_hammers','craftingToolWireCutter':'tools/wire_cutters',
        'stickWood':'rods/wooden','chestWood':'chests/wooden','enderpearl':'ender_pearls',
        'plateadvancedAlloy':'plates/advanced_alloy','powderMilk':'dusts/milk'}
    if key in special:return 'c:'+special[key]
    for prefix,family in [
        ('crushedPurified','purified_ores'),('crushed','crushed_ores'),('plateDense','dense_plates'),
        ('dustTiny','tiny_dusts'),('dust','dusts'),('plate','plates'),('ingot','ingots'),
        ('block','storage_blocks'),('ore','ores'),('gem','gems'),('nugget','nuggets'),
        ('dye','dyes'),('circuit','circuits')]:
        if key.startswith(prefix):return 'c:'+family+'/'+snake(key[len(prefix):])
    return None

registered=definition('dictionary')
def ingredient(token,existing,external):
    if not token.startswith('OreDict:'):return existing
    key=token[8:].removesuffix('@*')
    if '|' in key:
        assert key in ('dustTin|ic2:crushed#tin|ic2:purified#tin','dustCopper|ic2:crushed#copper|ic2:purified#copper')
        return ['#ic2:dictionary/bronze_'+snake(key.split('|')[0][4:])]
    if key in external:return existing
    if key in ('logWood','plankWood','treeLeaves','treeSapling'):return existing
    return ['#ic2:dictionary/'+snake(key)]

def generate(pack,inputs,tags):
    rows=[]
    inputs.setdefault('OreDict:ingotGold','minecraft:gold_ingot')
    for name,value in registered.items():
        inputs.setdefault('OreDict:'+name,value)
    for entry,original in list(inputs.items()):
        if not entry.startswith('OreDict:'):continue
        name=entry[8:];key=common(name)
        values=original.split('|')
        if name in registered and key:
            item=registered[name]
            if item[4:] in classic_only:
                # The two original single-profile ingots must not be craftable in Experimental.
                pack.write('packs/classic/data/c/tags/item/'+key[2:]+'.json',{'values':[item]})
            else:
                tags['item',key].append(item)
        result=original
        if original.startswith('#c:'):
            # No internal fallback for recipes which actually require another mod.
            result=original
        elif not original.startswith('#minecraft:'):
            if name in registered and registered[name][4:] in classic_only:
                values=['#'+key]
            elif key:values.append('#'+key)
            if name.startswith('ore'):
                values.append('#c:raw_materials/'+snake(name[3:]))
            path='dictionary/'+snake(name)
            content=[{'id':v,'required':False} if v.startswith('#') else v for v in dict.fromkeys(values)]
            pack.write(pack.data+'tags/item/'+path+'.json',{'values':content})
            result='#ic2:'+path
        inputs[entry]=result
        rows.append((entry,result,key or '',registered.get(name,'')))
    # IC2 ItemWrapper.isMetalArmor handled only registered armor and IMetalArmor.
    metal=['advanced_batpack','alloy_chestplate','batpack','cf_pack','energy_pack','jetpack',
           'jetpack_electric','lappack','nightvision_goggles','solar_helmet','static_boots']
    metal += [base+'_'+part for base in ('bronze','nano','quantum') for part in ('helmet','chestplate','leggings','boots')]
    pack.tag('item','ic2:metal_armor',['ic2:'+name for name in metal])
    # Vanilla's enchantment registry tests item tags as well as enchantability.
    for family,item in [('axes','axe'),('pickaxes','pickaxe'),('shovels','shovel'),('swords','sword'),('hoes','hoe')]:
        pack.tag('item','minecraft:'+family,['ic2:bronze_'+item])
    for part,item in [('head','helmet'),('chest','chestplate'),('leg','leggings'),('foot','boots')]:
        pack.tag('item','minecraft:'+part+'_armor',['ic2:bronze_'+item]+(['ic2:alloy_chestplate'] if part=='chest' else []))
    # Powered tools count for transport filters without accepting repair or enchantment recipes.
    drills=['drill','diamond_drill','iridium_drill']
    for family,names in [('axes',['chainsaw']),('pickaxes',drills),('shovels',drills),('swords',['chainsaw','nano_saber']),
                         ('shear',['chainsaw']),('hoes',['electric_hoe']),('wrench',['wrench','wrench_new','electric_wrench']),
                         ('mining_tool',drills+['bronze_pickaxe']),('melee_weapon',['chainsaw','nano_saber','bronze_sword','bronze_axe'])]:
        pack.tag('item','c:tools/'+family,['ic2:'+name for name in names])
    # Classic obtains an IC2 uranium ingot from the profile's tag pack.
    if 'data/ic2/tags/item/dictionary/ingot_uranium.json' not in pack.files:
        pack.write(pack.data+'tags/item/dictionary/ingot_uranium.json',{'values':[{'id':'#c:ingots/uranium','required':False}]})
    for metal in ('tin','copper'):
        pack.tag('item','ic2:dictionary/bronze_'+metal,['#ic2:dictionary/dust_'+metal,'ic2:crushed_'+metal,'ic2:purified_'+metal])
    (ROOT/'verification/ic2-dictionary.tsv').write_text('legacy\tingredient\tshared tag\tregistered item\n'+
        ''.join('\t'.join(row)+'\n' for row in sorted(rows)),encoding='utf-8')
