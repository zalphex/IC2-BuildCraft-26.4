"""The supplied Classic profile shares survival IDs but replaces six recipe files."""
from catalog import *
import ic_recipes as rules
import xml.etree.ElementTree as ET

class Source:
    def __init__(self,src):
        self.src=src
        root=ET.fromstring(src.text('ic2/profiles/classic/profile.xml'))
        assert root.find('style').get('type')=='OLD'
        self.tables={p.get("path") for p in root.iter('file')}
        assert self.tables=={key+'.ini' for key in ('shaped_recipes','shapeless_recipes','furnace','compressor','extractor','macerator')}
    def text(self,path):
        name=path.split('/')[-1]
        return self.src.text('ic2/profiles/classic/'+name) if name in self.tables else ''

class ClassicRules(rules.Recipes):
    def key(self,prefix,output):
        return super().key('classic/'+prefix,output)
    def build(self):
        for section in ['shaped_recipes','shapeless_recipes']:
            for n,left,right in rules.readrows(self.src,section):
                try:self.crafting(section,n,left,right)
                except Exception:
                    print('Failed',section,n,left,right)
                    raise
        self.furnace()
        self.tables()
        (ROOT/'verification/ic2-classic-recipe-map.tsv').write_text('source\tline\tresult\tinput\tconverted\n'+
            ''.join('\t'.join(map(str,row))+'\n' for row in self.audit),'utf-8')
        print('Classic',len(self.audit),'config lines',dict(self.counts))

def recipes(legacy,pack):
    tmp=Pack(pack.path,'ic2')
    # The Uranium ingot is available in Classic. The unqualified Ore Dictionary
    # mapping in Experimental must still resolve exclusively to external ingots.
    external=rules.external.pop('ingotUranium')
    rules.external['dropUranium']='c:drops/uranium'
    try:ClassicRules(Source(legacy),tmp).build()
    finally:
        rules.external['ingotUranium']=external
        rules.external.pop('dropUranium')
    for key,body in tmp.files.items():
        if key in pack.files and key.startswith('data/ic2/tags/'):
            assert pack.files[key]==body
            continue
        pack.write('ic2-processing-classic.tsv' if key=='ic2-processing.tsv' else key,body)
    for path in list(pack.files):
        if not path.startswith(('data/ic2/recipe/','data/ic2/advancement/recipes/')) or path.endswith('craft/special.json'):continue
        condition={'type':'ic2:classic'}
        if '/classic/' not in path:condition={'type':'neoforge:not','value':condition}
        data=json.loads(pack.files.pop(path))
        data.setdefault('neoforge:conditions',[]).insert(0,condition)
        pack.write(path,data)

if __name__=='__main__':
    recipes(Legacy('ic2'),Pack(ROOT/'generated/ic2','ic2'))

def generate(legacy,pack):
    recipes(legacy,pack)
    flags=definition('classic')
    assert set(flags['only'])==set(classic_only)
    pack.tsv('ic2-profiles',((name,key) for key in ('only','experimental') for name in flags[key]))
    # Add a built-in asset pack. The base path is always preserved.
    mount='packs/classic/'
    pack.write(mount+'pack.mcmeta',{'pack':{'description':'IndustrialCraft 2 Classic','min_format':104,'max_format':129}})
    prefix='ic2/profiles/classic/ic2/textures/'
    translated=[]
    for path in sorted(legacy.names):
        if not path.startswith(prefix):continue
        rel=path[len(prefix):]
        if rel.startswith('armor/'):
            main,index=rel.split('/')[1].removesuffix('.png').rsplit('_',1)
            rel='entity/equipment/'+('humanoid' if index=='1' else 'humanoid_leggings')+'/'+main+'.png'
        elif rel.startswith('blocks/'):rel='block/'+rel[7:]
        elif rel.startswith('items/'):rel='item/'+rel[6:]
        target='assets/ic2/textures/'+rel
        if target.removesuffix('.mcmeta') not in pack.files:continue
        pack.write(mount+target,legacy.read(path))
        translated.append((path,target))
    print('Classic overrides',len(translated))
    (ROOT/'verification/ic2-classic-assets.tsv').write_text('legacy\tresource\n'+''.join(a+'\t'+b+'\n' for a,b in translated),'utf-8')
