from catalog import *
from ic_assets import IndustrialAssets
from ic_recipes import Recipes, resources

def industrial(save=True):
    (ROOT/'verification').mkdir(exist_ok=True)
    src=Legacy('ic2')
    pack=Pack(ROOT/'generated/ic2','ic2')
    resources(pack)
    pack.write(pack.data+'dispense_behavior/fluid_cell.json',[{'type':'neoforge:fluid_container'},{'type':'minecraft:drop_item'}])
    pack.write(pack.data+'dispense_behavior/industrial.json',[{'type':'ic2:industrial'}])
    IndustrialAssets(src,pack).build()
    from ic_gui import gui
    gui(src,pack)
    for cause in ['electricity','radiation','nuke','laser','heat','steam','crop_eating']:
        pack.write(pack.data+'damage_type/'+cause+'.json',
            {'message_id':'ic2.'+cause,'scaling':'never','exhaustion':0.1})
    Recipes(src,pack).build()
    import ic_loot
    ic_loot.generate(src,pack)
    import ic_classic
    ic_classic.generate(src,pack)
    from ic_world import generate
    generate(pack)
    if save:pack.save()
    print('IC2',len(pack.files),'resources')
    return pack.files

if __name__=='__main__':industrial()
