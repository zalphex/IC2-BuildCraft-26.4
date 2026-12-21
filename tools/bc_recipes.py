"""Convert included recipes and the runtime registrations in Core, Transport, Energy and Silicon."""
from bc_catalog import *
from ic_recipes import book
from math import gcd

def mc(n):return "minecraft:"+n
def bc(n):
    assert n in BC or n.endswith('_bucket') and n[:-7] in FLUIDS,n
    return 'buildcraft:'+n
ore={
 'chestWood':'#c:chests/wooden','craftingTableWood':mc('crafting_table'),'blockGlassColorless':mc('glass'),
 'cobblestone':'#c:cobblestones/normal','dustRedstone':'#c:dusts/redstone','dyeBlack':[mc('black_dye'),mc('ink_sac')],
 'dyeYellow':mc('yellow_dye'),'gemDiamond':'#c:gems/diamond','gemLapis':'#c:gems/lapis',
 'ingotGold':'#c:ingots/gold','ingotIron':'#c:ingots/iron','plankWood':'#minecraft:planks','stickWood':'#c:rods/wooden',
 'sealant':[mc('green_dye'),mc('slime_ball')]}
for mat in ('wood','stone','iron','gold','diamond'):ore['gear'+mat.title()]='#c:gears/'+mat
def convert(o):
    if 'ore' in o:return ore[o['ore']]
    n=o['item']
    if n.startswith('#'):return ore[n[1:]]
    if n=='forge:bucketfilled':return bc(o['nbt']['FluidName']+'_bucket')
    if n.startswith('buildcraft'):
        k=n+'#'+str(o.get('data',0))
        return bc(aliases[k if k in aliases else n])
    if n=='minecraft:dye':return mc({2:'green_dye',4:'lapis_lazuli'}[o['data']])
    return n

def components(color):return {'minecraft:custom_model_data':{'strings':[color]}} if color else {'!minecraft:custom_model_data':{}}
def pipe_input(n,color):
    return {'neoforge:ingredient_type':'neoforge:components','items':bc(n),'components':components(color)}
def dye_item(c):
    alt={'blue':'lapis_lazuli','brown':'cocoa_beans','black':'ink_sac','white':'bone_meal'}
    return [mc(c+'_dye'),mc(alt[c])] if c in alt else mc(c+'_dye')
class Recipes:
    def __init__(self,src,pack):
        self.src=src;self.pack=pack;self.audit=[];self.assembly=[]
    def recipe(self,key,output,count,ingredients,pattern=None,color=None,source=''):
        result=dict(id=output,count=count)
        if color:result['components']=components(color)
        conditional={}
        if key.startswith('pipes/') and key.split('/')[1].endswith('_rf_pipe'):
            conditional={'neoforge:conditions':[{'type':'buildcraft:enabled','id':key.split('/')[1]}]}
        elif output[11:] in OPTIONAL:
            conditional={'neoforge:conditions':[{'type':'buildcraft:enabled','id':output[11:]}]}
        body=dict(result=result,**conditional)
        if pattern:
            body.update(type=mc('crafting_shaped'),key=ingredients,pattern=pattern)
            first=next(iter(ingredients.values()))
        else:
            body.update(type=mc('crafting_shapeless'),ingredients=ingredients)
            first=ingredients[0]
        if isinstance(first,dict):first=first['items']
        path='crafting/'+key
        if key.startswith("pipes/"):body['group']=output
        self.pack.rule(path,body)
        book(self.pack,path,first,conditional)
        self.audit.append([source or key.split('/')[0],path,output,count,color or '-'])
    def resources(self):
        for k in sorted(self.src.names):
            if '/recipes/' not in k or '/advancements/' in k or not k.endswith('.json') or k.split('/')[-1].startswith('_'):continue
            j=self.src.json(k);res=j['result']
            if res['item']=='buildcraftcore:diamond_shard':
                self.audit.append([k,'inactive:item_exists',res['item'],res.get('count',1),'-'])
                continue
            out=convert(res)
            ingredients={x:convert(v) for x,v in j['key'].items()} if 'key' in j else [convert(v) for v in j['ingredients']]
            self.recipe('included/'+k.split('/')[-1][:-5],out,res.get('count',1),ingredients,j.get('pattern'),source=k)
    def core(self):
        self.recipe('core/paintbrush',bc('paintbrush'),1,dict(i=mc('string'),s=ore['stickWood'],g=ore['gearWood'],w=mc('white_wool')),[' iw',' gi','s  '])
        for c in colors:self.recipe('core/'+c+'_paintbrush',bc(c+'_paintbrush'),1,[bc('paintbrush'),dye_item(c)])
        self.recipe('core/laser_back',bc('laser_back_decoration'),16,dict(s=mc('obsidian'),c=mc('redstone_block')),['sss','scs','sss'])
    def silicon(self):
        for g,mat in (('basic_gate','brick'),('iron_and_gate','iron_ingot'),('nether_brick_and_gate','nether_brick')):
            self.recipe('silicon/'+g,bc(g),1,dict(r=ore['dustRedstone'],b=bc('pipe_plug'),m=mc(mat)),[' m ','mrm',' b '])
        for x,m in (('lapis','lapis_lazuli'),('quartz','quartz')):
            g='iron_and_'+x+'_gate'
            self.recipe('silicon/'+g,bc(g),1,dict(g=bc('iron_and_gate'),m=mc(m)),[' m ','mgm',' m '])
        for name,(mat,logic,mod,*other) in gates.items():
            if name=='basic_gate':continue
            inverse=name.replace('_'+logic+'_','_'+('or' if logic=='and' else 'and')+'_')
            self.recipe('silicon/switch_'+name,bc(name),1,dict(i=bc(inverse)),['i'])
    def pipes(self):
        pairs={'wood':ore['plankWood'],'cobblestone':ore['cobblestone'],'stone':mc('stone'),'quartz':mc('quartz_block'),
            'iron':ore['ingotIron'],'gold':ore['ingotGold'],'clay':mc('clay'),
            'sandstone':[mc('sandstone'),mc('chiseled_sandstone'),mc('cut_sandstone')],
            'void':(ore['dyeBlack'],ore['dustRedstone']),'obsidian':mc('obsidian'),'diamond':mc('diamond'),
            'lapis':mc('lapis_block'),'daizuli':(mc('lapis_block'),mc('diamond')),'diamond_wood':(ore['plankWood'],mc('diamond')),
            'stripes':ore['gearGold']}
        by={(v['kind'],v['material']):n for n,v in pipes.items()}
        for name,v in pipes.items():
            kind=v['kind'];m=v['material']
            if kind=='structure' or kind=='rf' and m not in ('wood','cobblestone','stone'):continue
            for color in [None]+colors:
                key='pipes/'+name+'/'+(color or 'colorless')
                if kind=='item' and m!='emzuli':
                    pair=pairs[m]
                    left,right=pair if isinstance(pair,tuple) else (pair,pair)
                    glass=mc(color+'_stained_glass') if color else ore['blockGlassColorless']
                    self.recipe(key,bc(name),8,dict(l=left,g=glass,r=right),['lgr'],color);continue
                if m=='emzuli':base=by['item','diamond_wood'];agent=mc('lapis_block')
                else:
                    base=by['power' if kind=='rf' else 'item',m]
                    agent=bc('pipe_sealant') if kind=='fluid' else ore['dustRedstone']
                self.recipe(key,bc(name),1,[pipe_input(base,color),agent],color=color)
                self.recipe(key+'_undo',bc(base),1,[pipe_input(name,color)],color=color)
    def assembly_recipes(self):
        def add(mj,out,*args,count=1):
            self.assembly.append([bc(out),count,mj,*args])
        for c in colors:add(10000,c+'_wire',ore['dustRedstone'],'#c:dyes/'+c,count=8)
        add(1000,'pulsar',bc('redstone_engine'),'2*'+ore['ingotIron'])
        add(500,'light_sensor',mc('daylight_detector'));add(500,'timer',mc('clock'))
        for c in colors+['clear']:
            glass=mc('glass' if c=='clear' else c+'_stained_glass')
            add(500,c+'_lens',glass)
            add(500,c+'_filter',glass,mc('iron_bars'))
        for mj,name,extra in [(10000,'redstone',[]),(20000,'iron',[ore['ingotIron']]),(40000,'gold',[ore['ingotGold']]),
                             (60000,'quartz',['#c:gems/quartz']),(80000,'diamond',[ore['gemDiamond']])]:
            add(mj,name+'_chipset',ore['dustRedstone'],*extra)
        add(500,'gate_copier',bc('wrench'),bc('iron_chipset'))
        for mat,base,cost in [('iron',20000,[40000,60000,80000]),('nether_brick',40000,[80000,100000,120000]),('gold',80000,[100000,140000,180000])]:
            for logic in ('and','or'):
                stem=mat+'_'+logic+'_'
                extra=[mc('nether_bricks')] if mat=='nether_brick' else []
                add(base,stem+'gate',bc(('gold' if mat=='gold' else 'iron')+'_chipset'),*extra)
                for price,mod,ing in zip(cost,['lapis','quartz','diamond'],[ore['gemLapis'],bc('quartz_chipset'),bc('diamond_chipset')]):
                    add(price,stem+mod+'_gate',bc(stem+'gate'),ing)
        self.pack.tsv('buildcraft-assembly',self.assembly)
        for out,n,mj,*items in self.assembly:
            ingredients=[]
            for item in items:
                qty,sep,key=item.partition('*')
                ingredients.append(dict(ingredient=key if sep else item,count=int(qty) if sep else 1))
            self.pack.rule('assembly/'+out.split(':')[1],dict(type='buildcraft:assembly',energy_mj=mj,
                result=dict(id=out,count=n),ingredients=ingredients))
    def generate(self):
        ref=definition('bc_refinery')
        self.pack.tsv('buildcraft-fuels',[['buildcraft:'+key,*value] for key,value in ref['fuels'].items()])
        self.pack.tsv('buildcraft-distill',ref['distill'])
        def liquid_id(path):return 'buildcraft:'+path
        for key,(power,ticks,amount) in ref['fuels'].items():
            rule=dict(type='buildcraft:combustion',input=liquid_id(key),mj_per_tick=power,ticks_per_bucket=ticks)
            if amount:rule.update(residue=liquid_id('oil_residue'),residue_mb=amount)
            self.pack.rule('combustion/'+key,rule)
        for src,n,gas,top,liquid,bottom,cost in ref['distill']:
            assert cost%1000000==0
            self.pack.rule('distilling/'+src.split(':')[1],dict(type='buildcraft:distilling',input=src,amount=n,
                gas=gas,upper=top,liquid=liquid,lower=bottom,energy_mj=cost//1000000))
        def temperature(kind,src,dest,n,before,after):
            rule=dict(type=liquid_id(kind),input=src,amount=n,before=before,after=after)
            if dest:rule['output']=dest
            self.pack.rule(kind+'/'+src.split(':')[1],rule)
        for key,oil in definition('bc_fluids').items():
            index=oil['heat']
            def at(temp):return liquid_id(oil['base']+('_heat_'+str(temp) if temp else ''))
            if index<2:temperature('heating',liquid_id(key),at(index+1),10,index,index+1)
            if index>0:temperature('cooling',liquid_id(key),at(index-1),10,index,index-1)
        temperature('heating','minecraft:water','',10,0,1)
        temperature('cooling','minecraft:lava','',5,4,2)
        self.resources();self.core();self.silicon();self.pipes();self.assembly_recipes()
        audit=ROOT/'verification/buildcraft-recipe-map.tsv'
        audit.parent.mkdir(parents=True,exist_ok=True)
        audit.write_text('\n'.join('\t'.join(map(str,row)) for row in self.audit)+'\n','utf-8')
        print('BuildCraft crafting',len(self.audit)-1,'assembly',len(self.assembly))
