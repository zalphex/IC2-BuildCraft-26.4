"""Block menus from the BuildCraft 8.0.0 container slots, original 256x256 sheets and ledgers."""
from bc_catalog import BC

def generate(pack):
    layouts = {}
    def window(name, sheet, height, inv, width=176, title=True, px=8):
        nonlocal w
        assert name in BC and name not in layouts
        w=layouts[name]=dict(w=width,h=height,bg=sheet,px=px,py=inv,delta=58,title=title,slots=[],draw=[])
    def slot(index,x,y,kind='slot',label=''):
        w['slots'].append(dict(i=index,kind=kind,x=x,y=y,label=label,style=0))
    def grid(x,y,cols,rows,first=0,kind='slot'):
        for i in range(cols*rows):slot(first+i,x+18*(i%cols),y+18*(i//cols),kind)
    def element(kind,x,y,width,height,key='',n=0,u=0,v=0):
        w['draw'].append(dict(kind=kind,x=x,y=y,w=width,h=height,key=key,n=n,u=u,v=v,sw=256,sh=256))
    def button(x,y,width,height,key,n):element('button',x,y,width,height,key,n)
    def tank(x,y,h,n):element('button',x,y,16,h,'vessel',n+100)
    w=None
    window('stirling_engine','energy/gui/steam_engine_gui',166,84)
    slot(0,80,41)
    window('combustion_engine','energy/gui/combustion_engine_gui',177,95)
    for i in range(3):tank(26+54*i,18,60,i)
    for name,x in [('rf_engine',62),('mj_dynamo',44)]:
        window(name,'energy/gui/'+name+'_gui',177,95)
        grid(x,44,4,1)
    window('tank','factory/gui/tank',181,99)
    tank(80,18,64,0)
    window('chute','factory/gui/chute',153,71)
    grid(62,18,3,1)
    slot(3,80,36)
    window('autoworkbench','factory/gui/autobench_item',197,115)
    grid(30,17,3,3,0,'ghost')
    slot(9,124,35)
    slot(9,93,27,'display')
    grid(8,84,9,1)
    for i in range(9):slot(i,-256,0,'display','material')
    window('filtered_buffer','transport/gui/filtered_buffer',169,86)
    grid(8,27,9,1,0,'ghost')
    grid(8,61,9,1)
    for flow in ('transport','fluid'):
        window('diamond_'+flow+'_pipe','transport/gui/filter',225,140,175)
        grid(8,18,9,6,0,'ghost')
        window('diamond_wooden_'+flow+'_pipe','transport/gui/pipe_emerald',161,79,175)
        grid(8,18,9,1,0,'ghost')
        for i in range(3 if flow=='transport' else 2):
            button(7+i*18,41,18,18,'allow',i)
    window('emzuli_transport_pipe','transport/gui/pipe_emzuli',166,84)
    for i in range(4):
        slot(i,25 if i<2 else 134,21+28*(i%2),'ghost')
        x=49 if i<2 else 106
        button(x,19+28*(i%2),20,20,'dye',i)
        button(x,19+28*(i%2),20,20,'dye_rev',i+4)
    window('assembly_table','silicon/gui/assembly_table',220,123)
    grid(8,36,3,4)
    grid(116,36,3,4,0,'display')
    element('gauge',86,36,4,70,'table',0,176,48)
    for i in range(12):button(116+18*(i%3),36+18*(i//3),16,16,'assembly',i)
    for i in range(2):button(115+40*i,16,14,14,'recipes',12+i)
    window('advanced_crafting_table','silicon/gui/advanced_crafting_table',241,153)
    grid(33,16,3,3,0,'ghost')
    slot(0,127,33,'display')
    grid(15,85,5,3)
    grid(109,85,3,3,15)
    element('gauge',164,7,4,70,'table',0,176,0)
    window('integration_table','silicon/gui/integration_table',191,109)
    for i,n in enumerate([1,2,3,4,0,5,6,7,8]):slot(n,19+25*(i%3),24+25*(i//3))
    slot(0,101,36,'display')
    slot(9,138,49)
    element('gauge',164,22,4,70,'table',0,176,0)
    window('filler','builders/gui/filler',241,153)
    grid(8,85,9,3)
    # The statement drawer is positioned by the client according to usable screen height.
    for i in range(19):button(-512,0,1,1,'shape',i)
    for i in range(3):
        button(53+18*i,39,18,18,'param',20+2*i)
        button(53+18*i,39,18,18,'param_rev',21+2*i)
    button(152,40,16,16,'invert',26)
    button(130,40,16,16,'excavate',60)
    window('architect_table','builders/gui/architect',166,84,256,False,88)
    slot(0,135,35)
    slot(1,194,35)
    window('builder','builders/gui/builder',222,140,256,False)
    slot(0,80,27)
    grid(8,72,9,3,1)
    grid(179,18,4,6,0,'display')
    for i in range(4):tank(179+i*18,145,47,i)
    button(7,23,16,16,'excavate',60)
    button(179,3,14,12,'bill',61)
    button(234,3,14,12,'bill',62)
    window('library','builders/gui/electronic_library',220,138,244,False)
    slot(1,175,57)
    slot(0,219,57)
    slot(2,175,79)
    slot(3,219,79)
    window('replacer','builders/gui/replacer',241,159,176,False)
    slot(0,8,115)
    slot(1,8,137)
    slot(2,56,137)
    window('zone_planner','robotics/gui/zone_planner',228,146,256,False,88)
    for x in range(4):
        for y in range(4):slot(x*4+y,8+x*18,146+y*18)
    for i,(x,y) in enumerate([(8,125),(26,125),(74,125),(233,9),(233,27),(233,75)]):
        slot(16+i,x,y)
    pack.write('buildcraft-gui.json',layouts)
    print('BuildCraft layouts',len(layouts))
