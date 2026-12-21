"""Convert the twelve extra pools installed by Ic2Loot into additive 26.4 loot modifiers."""
from catalog import IC,ROOT

# The old village smithy with the lava forge survives as the weaponsmith.
# Only this smithy gets the original pool, not all three modern smiths.
RENAMED = {"village_blacksmith": "village/village_weaponsmith"}
FLAT = {
    ("ic2:ingot", 1):"bronze_ingot",
    ("ic2:ingot", 2):"copper_ingot",
    ("ic2:ingot", 6):"tin_ingot",
    ("ic2:misc_resource", 1):"iridium_ore",
    ("ic2:misc_resource", 2):"iridium_shard",
    ("ic2:sapling", 0):"rubber_sapling"
}

def scalar(value):
    if isinstance(value, int):
        return value
    assert set(value)=={'min','max'} and value['max']>=value['min']>=0
    return {'type':'minecraft:uniform',**value}

def entry(original):
    out={'type':'minecraft:'+original['type'],'weight':original['weight']}
    if original['type']=='empty':
        return out
    assert original['type']=='item'
    item=original['name']
    meta=0
    for func in original.get('functions',[]):
        if func['function']=='set_count':
            out['modifier']={'type':'minecraft:set_count','count':scalar(func['count'])}
        elif func['function']=='set_data':
            meta=func['data']
        else:
            raise ValueError(func)
    if 'entryName' in original:
        name=FLAT[item,meta]
        assert original['entryName']==name
        item='minecraft:copper_ingot' if name=='copper_ingot' else 'ic2:'+name
    assert item=='minecraft:copper_ingot' or item.startswith('ic2:') and item[4:] in IC
    out['name']=item
    return out

def generate(legacy,pack):
    root='assets/ic2/loot_tables/chests/'
    paths=sorted(n for n in legacy.names if n.startswith(root) and n.endswith('.json'))
    assert len(paths)==12
    lines=['source\ttarget\trolls\titem\tweight\tcount']
    for path in paths:
        name=path[len(root):-5]
        table='chests/'+RENAMED.get(name,name)
        pool,=legacy.json(path)['pools']
        assert pool['name']=='ic2' and not pool.get('conditions')
        entries=[entry(e) for e in pool['entries']]
        rolls=scalar(pool['rolls'])
        pack.write(pack.data+'loot_table/'+table+'.json',{'type':'minecraft:chest',
            'pools':[{'rolls':rolls,'entries':entries}]})
        pack.write(pack.data+'loot_modifiers/'+table+'.json',{'type':'neoforge:add_table',
            'condition':{'type':'neoforge:loot_table_id','loot_table_id':'minecraft:'+table},
            'table':'ic2:'+table})
        def bounds(value):
            if isinstance(value,int):return str(value)
            return str(value['min'])+'..'+str(value['max'])
        for e in entries:
            lines.append('\t'.join([name,table,bounds(rolls),e.get('name','(empty)'),str(e['weight']),
                bounds(e.get('modifier',{}).get('count',1 if 'name' in e else 0))]))
    (ROOT/'verification/ic2-chest-pools.tsv').write_text('\n'.join(lines)+'\n',encoding='utf-8')
