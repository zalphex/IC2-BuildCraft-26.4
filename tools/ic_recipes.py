"""Convert IC2's declarative 1.12 Experimental recipe tables to 26.4 resources and machine tables."""
from catalog import *
import collections,ic_dictionary

def ic(name):
    if name not in IC:raise KeyError(name)
    return 'ic2:'+name
def snake(name):return re.sub(r'([a-z])([A-Z])',r'\1_\2',name).lower()
def mc(x):return 'minecraft:'+x
families=definition('item_families')
metadata=families['minecraft']
renamed={'grass':'grass_block','nether_brick':'nether_bricks','netherbrick':'nether_brick','reeds':'sugar_cane','waterlily':'lily_pad',
    'brick_block':'bricks','wooden_door':'oak_door','wooden_pressure_plate':'oak_pressure_plate','trapdoor':'oak_trapdoor',
    'fence':'oak_fence','hardened_clay':'terracotta','yellow_flower':'dandelion','stone_stairs':'cobblestone_stairs',
    'record_13':'music_disc_13','record_cat':'music_disc_cat','snow':'snow_block'}
dict_values={'itemRubber':'rubber','materialScrap':'scrap','itemSlag':'slag','woodRubber':'rubber_wood','circuitBasic':'circuit',
 'circuitAdvanced':'advanced_circuit','craftingToolForgeHammer':'forge_hammer','craftingToolWireCutter':'cutter',
 'gemIridium':'iridium_ore','nuggetIridium':'iridium_shard','dustHydratedCoal':'coal_fuel_dust'}
vanilla_dict={'logWood':'#minecraft:logs','plankWood':'#minecraft:planks','treeLeaves':'#minecraft:leaves','treeSapling':'#minecraft:saplings',
 'stickWood':'minecraft:stick','chestWood':'minecraft:chest','gemEmerald':'minecraft:emerald','enderpearl':'minecraft:ender_pearl'}
for key in ['iron','copper','gold']:
    vanilla_dict['ingot'+key.title()]=mc(key+'_ingot')
    vanilla_dict['block'+key.title()]=mc(key+'_block')
external={'ingotUranium':'c:ingots/uranium','ingotPlutonium':'c:ingots/plutonium','nuggetUranium235':'c:nuggets/uranium_235','oreSilver':'c:ores/silver'}
def readrows(src,section):
    for n,line in enumerate(src.text('assets/ic2/config/'+section+'.ini').splitlines(),1):
        line=line.strip()
        if not line or line.startswith(';'):continue
        if '=' not in line:raise ValueError((section,n,line))
        yield n,*(s.strip() for s in line.split('=',1))
def idcount(token):
    m=re.fullmatch(r'(.+?)\*(\d+)',token)
    return (m[1],int(m[2])) if m else (token,1)
def fluidid(fluid):
    if fluid.startswith('ic2'):return ic_fluid(fluid[3:])
    return mc(fluid)
def ic_fluid(name):return 'ic2:'+name
def cell(fluid):return 'ic2:fluid_cell!'+fluidid(fluid)
def result(token):
    name,count=idcount(token)
    ident=translate(name)
    if isinstance(ident,list):raise ValueError(token)
    return ident,count
def translate(token):
    category,raw=token.split(':',1)
    sub,sep,meta=raw.partition('@')
    if category=='minecraft':
        if sub=='wool' and meta=='*':return '#minecraft:wool'
        if sub=='tallgrass' and meta=='*':return list(map(mc,['short_grass','fern','dead_bush']))
        if sub=='trapdoor' and meta=='*':return '#minecraft:wooden_trapdoors'
        if sub=='stone' and meta=='*':return list(map(mc,metadata['stone']))
        if sub=='sand' and meta=='*':return [mc('sand'),mc('red_sand')]
        if sub=='dirt' and meta=='*':return list(map(mc,metadata['dirt']))
        if sub in metadata:
            return mc(metadata[sub][int(meta) if meta not in ('','*') else 0])
        return mc(renamed.get(sub,sub))
    if category=='ic2':
        if sub in vanilla_resources:return mc(vanilla_resources[sub])
        if sub.startswith('fluid_cell#'):return cell(sub.split('#')[1])
        if sub=='tfbp' and meta=='*':return [ic(v) for k,v in aliases.items() if k.startswith('tfbp#') and k!='tfbp#blank']
        if sub=='painter' and meta=='*':return [ic(c+'_painter') for c in colors]
        return ic(aliases[sub])
    if category=='Fluid':return '^'+fluidid(sub)
    if category=='OreDict':
        raw=sub
        if raw in external:return '#'+external[raw]
        if raw=='gemDiamond':return [mc('diamond'),ic('industrial_diamond')]
        if raw in dict_values:return ic(dict_values[raw])
        if raw.startswith('dye'):
            color=snake(raw[3:]);out=[mc(color+'_dye')]
            dye={'blue':'lapis_lazuli','brown':'cocoa_beans','white':'bone_meal','black':'ink_sac'}.get(color)
            if dye:out.append(mc(dye))
            return out
        if raw.startswith('ore'):
            mat=snake(raw[3:])
            out=[]
            if mat in ['iron','copper','gold']:out+=[mc(mat+'_ore'),mc('deepslate_'+mat+'_ore'),mc('raw_'+mat)]
            for name in (mat+'_ore','deepslate_'+mat+'_ore'):
                if name in IC and IC[name].kind=='ore':out.append(ic(name))
            return out
        for pref,fmt in [('crushedPurified','purified_{}'),('crushed','crushed_{}'),('plate','{}_plate'),
                         ('dust','{}_dust'),('ingot','{}_ingot'),('block','{}_block')]:
            if raw.startswith(pref):
                item=fmt.format(snake(raw[len(pref):]))
                if item in IC:
                    return [ic(item),vanilla_dict[raw]] if raw in vanilla_dict else ic(item)
        if raw in vanilla_dict:return vanilla_dict[raw]
    raise ValueError(token)
def choices(token):
    ids=[]
    for part in token.split('|'):
        obj=translate(part)
        ids.extend(obj if isinstance(obj,list) else [obj])
        if part in ('ic2:resource#tin_ore','ic2:resource#lead_ore','ic2:resource#uranium_ore'):
            ids.append(ic('deepslate_'+part.split('#')[1]))
        elif part=='ic2:resource#copper_ore':
            ids.extend([mc('deepslate_copper_ore'),mc('raw_copper')])
    return list(dict.fromkeys(ids))
def output_data(ident,count):
    ident,sep,fluid=ident.partition('!')
    data=dict(id=ident,count=count)
    if fluid:
        # SNBT keeps the amount as an int. JSON narrows 1000 to a short, which prevents stacking.
        data['components']={'minecraft:custom_data':'{ic2_fluid:"'+fluid+'",ic2_amount:1000}',
                            'minecraft:custom_model_data':{'strings':[fluid]}}
        if fluid=='minecraft:lava':
            data['components']['minecraft:cooking_fuel']={'burn_time':20000,'speed_multiplier':1.0}
    return data

def options(text):
    flags={};tokens=[]
    for tok in text.split():
        if tok.startswith('@'):
            k,sep,v=tok[1:].partition(':')
            flags[k]=v or True
        else:tokens.append(tok)
    return tokens,flags

def resources(pack):
    pack.tsv('ic2-registry',((e.kind,e.name) for e in IC.values()))
    variants=definition('variants')
    meta=[]
    for e in IC.values():
        group,_,variant=e.key.partition('#')
        number=variants.get(group,{}).get(variant,[])
        if e.name in classic_only and variant:number=[classic_only[e.name]]
        if group=='te' and e.model in machines:number=[machines[e.model]['metadata']]
        if group in families['ic2']:
            key=variant.split(',',1)[0].removeprefix('type:')
            number=[families['ic2'][group].index(key)]
        if number:meta.append((e.name,group,number[0]))
    rows=[(ic(name),'ic2:'+group,n,int(group in ('cable','pipe'))) for name,group,n in meta]
    for k,target in vanilla_resources.items():
        group,key=k.split('#')
        n=variants[group][key][0] if group in variants else families['ic2'][group].index(key)
        rows.append((mc(target),'ic2:'+group,n,0))
    for group,names in metadata.items():
        rows.extend((mc(item),mc(group),n,0) for n,item in enumerate(names))
    assert len({r[0] for r in rows})==len(rows)
    pack.tsv('ic2-variants',rows)
    # Command completion and legacy identifiers share the same conversion rules as crafting.
    inputs={'ic2:'+e.key:'ic2:'+e.name for e in IC.values()}
    for key,name in aliases.items():inputs.setdefault('ic2:'+key,ic(name))
    for key,name in vanilla_resources.items():inputs['ic2:'+key]=mc(name)
    for item,family,n,embedded in rows:
        if family.startswith('ic2:'):inputs.setdefault(f'{family}@{n}',item)
    for key,items in metadata.items():
        for i,name in enumerate(items):inputs[mc(key)+'@'+str(i)]=mc(name)
        inputs[mc(key)+'@*']='|'.join(map(mc,items))
    for k,name in renamed.items():inputs[mc(k)+'@0']=mc(name)
    src=Legacy('ic2')
    for f in sorted(src.names):
        if f.startswith('assets/ic2/config/') and f.endswith('.ini'):
            for line in src.text(f).splitlines():
                if line.strip().startswith(';'):continue
                for token in re.findall(r'(?:OreDict|Fluid):\w+',line):
                    inputs[token]='|'.join(choices(token))

    pack.tsv('ic2-machines',((e.name,e.model,*machines[e.model].values()) for e in IC.values() if e.kind=='machine'))
    for table in ['reactor','batteries','fluids','rotors']:
        pack.tsv('ic2-'+table,((k,*v) for k,v in definition(table).items()))
    pack.tsv('ic2-radioactive',[(aliases['nuclear#'+k],*v[1:]) for k,v in variants['nuclear'].items()]+[('near_depleted_uranium',15,100),('re_enriched_uranium',30,100)])
    pack.tsv('ic2-cables',((k,*v) for k,v in wire_data.items()))
    pack.tsv('ic2-pipes',((k,*v) for k,v in pipe_data.items()))
    pack.tsv('ic2-scrap',((mc('copper_ore') if k=='ic2:copper_ore' else k,v) for k,v in definition('scrap').items()))
    material={aliases['resource#'+k]:v for k,v in definition('resources').items() if 'resource#'+k in aliases}
    material['iridium_ore_block']=[30,1200,False]
    for k in ('tin','lead','uranium','iridium'):
        hard,res,metal=material[k+'_ore' if k!='iridium' else 'iridium_ore_block']
        material['deepslate_'+k+'_ore']=[hard+(1.5 if k!='iridium' else 0),res,metal]
    pack.tsv('ic2-resources',((k,*v) for k,v in material.items()))
    tags=collections.defaultdict(list)
    for name,e in IC.items():
        kind=e.kind
        if kind!='item':
            harvest='pickaxe'
            drop='Self'
            if kind=='machine':
                block=machines[e.model]
                if block['tool']=='Axe':harvest='axe'
                drop=block['drop']
            if name in ['rubber_wood','wood_scaffold','reinforced_wood_scaffold']:harvest='axe'
            if name=='rubber_leaves':harvest='hoe'
            if name=='rubber_sapling':harvest=None
            if harvest:tags['block','minecraft:mineable/'+harvest].append(ic(name))
            if kind=='ore' or name=='reinforced_stone':
                level='diamond' if 'iridium' in name else 'iron' if name.endswith('uranium_ore') or name=='reinforced_stone' else 'stone'
                tags['block','minecraft:needs_'+level+'_tool'].append(ic(name))
            if kind=='ore':
                metal=name.removeprefix('deepslate_').split('_')[0]
                rock='deepslate' if name.startswith('deepslate_') else 'stone'
                for key in ('block','item'):
                    for tag in ['ores','ores/'+metal,'ores_in_ground/'+rock]:
                        tags[key,'c:'+tag].append(ic(name))
            if kind=='ore' and 'iridium' in name:
                children=[{'type':'minecraft:item','name':ic(name),'condition':'minecraft:tool/can_silk_touch'},
                          {'type':'minecraft:item','name':'ic2:iridium_ore','modifier':[{'type':'minecraft:explosion_decay'}]}]
                pack.write(pack.data+'loot_table/blocks/'+name+'.json',{'type':'minecraft:block','pools':[
                          {'rolls':1,'entries':[{'type':'minecraft:alternatives','children':children}]}]})
            elif name=='rubber_leaves':
                data=definition('rubber_leaves_loot')
                pack.write(pack.data+'loot_table/blocks/rubber_leaves.json',data)
                pack.write('data/neoforge/data_maps/block/flammable.json',{'values':{
                    'ic2:rubber_leaves':{'ignite_odds':30,'burn_odds':20},
                    'ic2:rubber_wood':{'ignite_odds':4,'burn_odds':20}}})
            elif name=='reinforced_door':
                pack.write(pack.data+'loot_table/blocks/reinforced_door.json',definition('reinforced_door_loot'))
            elif name=='foam':pack.write(pack.data+'loot_table/blocks/foam.json',{'type':'minecraft:block','pools':[]})
            elif name=='reinforced_foam':pack.drops(name,'ic2:iron_scaffold')
            elif name=='resin_sheet':pack.drops(name,'ic2:resin',{'type':'minecraft:random_chance','chance':0.8})
            elif name in ['reinforced_iron_scaffold','reinforced_wood_scaffold']:
                iron='iron' in name
                material={'type':'minecraft:item','name':'ic2:iron_fence' if iron else 'minecraft:stick'}
                if not iron:material['modifier']={'type':'minecraft:set_count','count':2}
                entries=[{'type':'minecraft:item','name':ic(name.removeprefix('reinforced_'))},material]
                pack.write(pack.data+'loot_table/blocks/'+name+'.json',{'type':'minecraft:block','pools':[
                    {'rolls':1,'condition':{'type':'minecraft:survives_explosion'},'entries':[entry]} for entry in entries]})
            elif drop!='None':
                pack.drops(name,ic({'Machine':'machine_casing','AdvMachine':'advanced_machine_casing','Generator':'generator'}.get(drop,name)))
        for suffix,tag in [('_ingot','ingots'),('_plate','plates'),('_dust','dusts'),('_block','storage_blocks')]:
            if name not in classic_only and name.endswith(suffix) and not name.startswith(('small_','dense_','coal_','iridium_','jetpack_')):
                tags['item','c:'+tag+'/'+name.removesuffix(suffix)].append(ic(name))
                tags['item','c:'+tag].append(ic(name))
    for k in ['block','item']:
        for tag,item in [('leaves','rubber_leaves'),('saplings','rubber_sapling'),('logs','rubber_wood'),('fences','iron_fence')]:
            tags[k,'minecraft:'+tag].append(ic(item))
    tags['block','minecraft:overworld_natural_logs'].append(ic('rubber_wood'))
    tags['item','ic2:alloy_repair'].append(ic('alloy'))
    for tag,item in [('gems/diamond','industrial_diamond'),('rubbers','rubber'),('resins','resin'),('gems/iridium','iridium_ore')]:
        tags['item','c:'+tag].append(ic(item))
    ic_dictionary.generate(pack,inputs,tags)
    pack.tsv('ic2-ingredients',inputs.items())
    for (kind,name),ids in tags.items():pack.tag(kind,name,ids)

MACHINES=['blast_furnace','block_cutter','block_cutter_late','compressor','extractor','macerator',
    'metal_former_cutting','metal_former_extruding','metal_former_rolling','ore_washer','thermal_centrifuge']
def item_json(ids):
    if len(ids)==1 and ids[0].startswith('^'):
        return {'neoforge:ingredient_type':'ic2:fluid','fluid':ids[0][1:]}
    arg=[]
    for ident in ids:
        if ident.startswith('^'):
            if ident in ('^minecraft:water','^minecraft:lava'):arg.append(ident[1:]+'_bucket')
            arg.append('ic2:fluid_cell')
        elif ident in ('#ic2:dictionary/circuit_basic','#ic2:dictionary/circuit_advanced'):
            assert len(ids)==1
            return {'neoforge:ingredient_type':'ic2:circuit','advanced':ident.endswith('_advanced')}
        else:arg.append(ident.split('!')[0])
    if len(arg)==1:return arg[0]
    assert all(not x.startswith('#') for x in arg),arg
    return arg
def book(pack,path,item,extra):
    name=pack.mod+':'+path
    if isinstance(item,dict) and item['neoforge:ingredient_type']=='ic2:fluid':
        item=[item['fluid']+'_bucket','ic2:fluid_cell']
    if isinstance(item,dict) and item['neoforge:ingredient_type']=='ic2:circuit':
        item='#ic2:dictionary/circuit_'+('advanced' if item['advanced'] else 'basic')
    group=[{'items':item}] if isinstance(item,str) else [{'items':item[0]}]
    pack.write(pack.data+'advancement/recipes/'+path+'.json',{'parent':'minecraft:recipes/root',
        'criteria':{'material':{'trigger':'minecraft:inventory_changed','conditions':{'items':group}},
                    'unlocked':{'trigger':'minecraft:recipe_unlocked','conditions':{'recipes':name}}},
        'requirements':[['material','unlocked']],'rewards':{'recipes':[name]},**extra})

class Recipes:
    def __init__(self,src,pack):
        self.src=src;self.pack=pack;self.counts=collections.Counter();self.audit=[]
        self.paths=set();self.van=set(definition('minecraft_ids'))
        self.used=set()
    def note(self,section,n,identifier,inputs,extra):
        self.audit.append([section,n,identifier,inputs,extra])
        self.counts[section]+=1
    def key(self,prefix,output):
        root=prefix+output.split('!')[0].split(':')[1]
        name=root;n=1
        while name in self.paths:
            n+=1;name=root+'_'+str(n)
        self.paths.add(name)
        return name
    def validate(self,ids):
        for item in ids:
            self.used.add(item)
            if item.startswith('minecraft:'):
                assert 'assets/minecraft/items/'+item.split(':')[1]+'.json' in self.van,item
            if item.startswith('#minecraft:'):
                assert 'data/minecraft/tags/item/'+item.split(':')[1]+'.json' in self.van,item
    def crafting(self,section,n,left,right):
        shaped=left.startswith('"')
        out,flags=options(right)
        assert len(out)==1
        identifier,count=result(out[0])
        if identifier in ('minecraft:copper_block','minecraft:copper_ingot') and section=='shaped_recipes':
            assert (identifier.endswith('block') and count==1 and 'OreDict:ingotCopper' in left) or (count==9 and 'resource#copper_block' in left)
            self.note(section,n,identifier,left,'vanilla/'+identifier.split(':')[1])
            return
        body={'result':output_data(identifier,count)}
        self.validate([identifier])
        flagspec=[key for key in flags if key in ['hidden','consuming']]
        if '@filler' in left:
            mat,filler=left.split()
            self.note(section,n,identifier,left,'gradual')
            return
        if shaped:
            _,pattern,rest=left.split('"')
            keys={};used=set(pattern)-{'|',' '}
            for tok in rest.split():
                key,value=tok.split(':',1)
                if key in used:keys[key]=value
            assert set(keys)==used,(left,keys)
            pattern=pattern.rstrip('|').split('|')
            assert len(set(map(len,pattern)))==1,left
            if flags.get('fixed'):
                assert len(pattern)==3 and len(pattern[0])==3 and used=={'U'} and keys['U']=='ic2:misc_resource#matter',left
                flagspec.append('fixed='+''.join(pattern).replace('U','1').replace(' ','0'))
            body['pattern']=pattern
            tokens=list(keys.values())
        else:tokens=left.split()
        ingredients=[ic_dictionary.ingredient(tok,choices(tok),external) for tok in tokens]
        for tok,ids in zip(tokens,ingredients):
            self.validate(ids)
            if tok.endswith('@0'):flagspec.append('fresh='+ids[0])
            if tok=='ic2:fluid_cell':flagspec.append('empty')
            if tok.startswith('Fluid:'):flagspec.append('drain='+ids[0][1:])
        if section=='uu_recipes':
            self.note(section,n,identifier,left,'fixed')
            return ('/'.join(pattern).replace('U','1').replace(' ','0'),identifier,count)
        if shaped:body['key']={k:item_json(v) for k,v in zip(keys,ingredients)}
        else:body['ingredients']=[item_json(i) for i in ingredients]
        body['type']='ic2:advanced_'+('shaped' if shaped else 'shapeless')
        if flagspec:body['rules']=','.join(flagspec)
        path=self.key('craft/',identifier)
        extra={}
        required=sorted({v[1:] for group in ingredients for v in group if v.startswith('#c:')})
        if required:
            extra['neoforge:conditions']=[{'type':'neoforge:not','value':{'type':'neoforge:tag_empty','tag':v}} for v in required]
        self.pack.rule(path,{**body,**extra})
        if 'hidden' not in flags:book(self.pack,path,item_json(ingredients[0]),extra)
        self.note(section,n,identifier,left,path)
    def furnace(self):
        # Legacy dust and processed ore recipes omit XP. Use the metal's
        # smelting rate per operation, including in the Classic data pack.
        rates={'minecraft:iron_ingot':0.7,'minecraft:copper_ingot':0.7,'minecraft:gold_ingot':1.0,
               'ic2:bronze_ingot':0.5,'ic2:lead_ingot':0.5,'ic2:tin_ingot':0.5,'ic2:silver_ingot':0.5}
        for n,left,right in readrows(self.src,'furnace'):
            out,flags=options(right)
            ident,count=result(out[0])
            ing=choices(left)
            self.validate([*ing,ident])
            if left=='ic2:resource#copper_ore':
                assert ident==mc('copper_ingot') and count==1
                self.note('furnace',n,ident,left,'vanilla/copper_ingot_from_smelting_copper_ore')
                continue
            path=self.key('smelt/',ident)
            body=dict(type='minecraft:smelting',cookingtime=200,experience=float(flags.get('xp',rates.get(ident,0.1))),
                      ingredient=item_json(ing),result=output_data(ident,count))
            self.pack.rule(path,body)
            book(self.pack,path,item_json(ing),{})
            self.note('furnace',n,ident,left,path)
    def tables(self):
        recipes=[]
        for section in MACHINES:
            for n,left,right in readrows(self.src,section):
                inp,extra=options(left);out,flags=options(right)
                assert len(inp)==1 and set(extra).issubset({'exact'}),left
                ingredient,needed=idcount(inp[0])
                # The supplied compressor file uses @9 in place of *9 for the nine U-235 pieces.
                if ingredient=='ic2:nuclear#small_uranium_235@9':needed=9
                ids=ic_dictionary.ingredient(ingredient,choices(ingredient),external)
                if ingredient=='minecraft:iron_ore' and section=='blast_furnace':ids+=['minecraft:deepslate_iron_ore','minecraft:raw_iron']
                products=[result(tok) for tok in out]
                self.validate([*ids,*(v for v,c in products)])
                assert set(flags).issubset({'heat','hardness','fluid','duration','ignoreSameInputOutput'}),flags
                mode={'ore_washer':'ore_washing_plant','block_cutter_late':'block_cutter'}.get(section,section)
                encoded=','.join(f'{v}*{c}' for v,c in products)
                recipes.append((mode,needed,'|'.join(ids),encoded,*[flags.get(k,0) for k in ['duration','fluid','heat','hardness']],
                    int('exact' in extra),int('ignoreSameInputOutput' in flags)))
                self.note(section,n,encoded,left,mode)
        # Silk Touch carries host rock. Separating it grants the same single IC2 material as mining.
        recipes.append(('macerator',1,'ic2:iridium_ore_block|ic2:deepslate_iridium_ore','ic2:iridium_ore*1',0,0,0,0,0,0))
        # A read-only import manifest for comparison by the test server.
        self.pack.tsv('ic2-processing',recipes)
        # Native recipes are the authority at run time, including on /reload.
        for mode,needed,names,outputs,duration,fluid,heat,hardness,exact,different in recipes:
            ids=names.split('|')
            entry=item_json(ids)
            priority=0
            if names.startswith('#'):
                priority=-200 if names.startswith('#minecraft:') else -100
                if names.startswith('#c:'):
                    # Keep the optional rule discoverable if the pack has no supplier.
                    tag='dictionary/optional_'+names[3:].replace('/','_')
                    self.pack.write('data/ic2/tags/item/'+tag+'.json',
                        {'values':[{'id':names,'required':False}]})
                    entry='#ic2:'+tag
            elif names.startswith('^'):priority=-300
            elif '!' in names:
                assert len(ids)==1
                entry={'neoforge:ingredient_type':'neoforge:components','items':names.partition('!')[0],
                       'components':{'minecraft:custom_data':output_data(names,1)['components']['minecraft:custom_data']}}
            results=[]
            for item in outputs.split(','):
                ident,amount=item.rsplit('*',1)
                count=int(amount)
                while count:
                    results.append(output_data(ident,min(64,count)))
                    count-=min(64,count)
            body=dict(type='ic2:processing',machine=mode,ingredient=entry,results=results)
            if needed!=1:body['count']=needed
            if exact:body['exact']=True
            if different:body['ignore_same_output']=True
            for key,number in zip(('duration','fluid','heat','hardness','priority'),(duration,fluid,heat,hardness,priority)):
                if int(number):body[key]=int(number)
            self.pack.rule(self.key('machines/'+mode+'/',results[0]['id']),body)
    def build(self):
        self.pack.rule('craft/special',{'type':'ic2:special'})
        for section in ['shaped_recipes','shapeless_recipes']:
            for n,left,right in readrows(self.src,section):self.crafting(section,n,left,right)
        self.furnace()
        self.tables()
        self.pack.tsv('ic2-uu-crafting',(self.crafting('uu_recipes',n,l,r) for n,l,r in readrows(self.src,'uu_recipes')))
        scan=[]
        for n,l,r in readrows(self.src,'uu_scan_values'):
            vals=choices(l)
            self.validate(vals)
            scan.append(('|'.join(vals),float(r)))
            self.note('uu_scan_values',n,r,l,'scan')
        self.pack.tsv('ic2-uu-scan',scan)
        assert len(self.audit)==sum(self.counts.values())
        print('IC2: converted',len(self.audit),'config lines',dict(self.counts))
        path=ROOT/'verification'
        path.mkdir(exist_ok=True)
        (path/'ic2-recipe-map.tsv').write_text('source\tline\tresult\tinput\tconverted\n'+
            ''.join('\t'.join(map(str,row))+'\n' for row in self.audit),'utf-8')
if __name__=='__main__':
    pack=Pack(ROOT/'generated/ic2','ic2')
    resources(pack)
    Recipes(Legacy('ic2'),pack).build()
