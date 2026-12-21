"""Translate the original dynamic GUI definitions and map the fixed container coordinates to flat slot IDs."""
import math, struct, xml.etree.ElementTree as ET
from catalog import *

UPGRADES={r[0]:int(r[1]) for line in (ROOT/'resources/ic2/ic2-upgrades.tsv').read_text('utf-8').splitlines() if (r:=line.split('\t'))}
# Logical slots in IndustrialMachine. Templates, previews and locked customer views are separate slot types.
IN,SECOND,BLADE,FLUID,EMPTY,CAN,FILLED,FUEL,OUT,UP,DRAIN,CHARGE=0,1,2,3,4,5,6,8,9,12,16,17
def slotdef(name,field):
    if field=='upgrade':return UP,UPGRADES[name]
    if field in ('content','inventory'):
        return 0,dict(wooden_storage_box=27,iron_storage_box=45,bronze_storage_box=45,steel_storage_box=63,iridium_storage_box=126,
                      personal_chest=54,coke_kiln_hatch=1)[name]
    if field=='input' and name.startswith('rci_'):return IN,9
    if field=='fuel':return (FUEL if name=='iron_furnace' else IN),6 if name=='rt_generator' else 1
    if field=='output':return OUT,{'ore_washing_plant':3,'thermal_centrifuge':3,'blast_furnace':2}.get(name,1)
    if field=='buffer':return IN,9
    return dict(input=IN,inputA=IN,inputB=SECOND,outputA=OUT,outputB=OUT+1,charge=CHARGE,discharge=DRAIN,
                cutterInputSlot=BLADE,fluid=FLUID,cell=EMPTY,cellInput=FLUID,cellOutput=EMPTY,canInput=SECOND,
                scrap=IN,fluidSlot=IN,insideSlot=SECOND,outsideSlot=IN)[field],1

class Panel:
    def __init__(self,id,bg='common',h=166,w=176,inv=True):
        self.id=id
        self.cells=[];self.paint=[]
        self.data=dict(w=w,h=h,bg=bg.lower(),px=8,py=h-82 if inv else -1,delta=58,title=True,slots=self.cells,draw=self.paint)
    def slot(self,i,x,y,kind='slot',label='',style=0):
        self.cells.append(dict(kind=kind,i=i,x=x,y=y,label=label,style=style))
    def grid(self,i,x,y,cols,rows,kind='slot',label='',step=18,dy=18,style=0):
        for j in range(cols*rows):self.slot(i+j,x+(j%cols)*step,y+(j//cols)*dy,kind,label,style)
    def draw(self,t,x,y,w=0,h=0,key='',n=0,u=0,v=0,sw=256,sh=256):
        self.paint.append(dict(kind=t,x=x,y=y,w=w,h=h,key=key,n=n,u=u,v=v,sw=sw,sh=sh))
    def button(self,x,y,w,h,action,key=''):
        self.draw('button',x,y,w,h,key,action)
    def gauge(self,x,y,key):self.draw('gauge',x,y,key=key)
    def tank(self,x,y,i=0,w=20,h=55,style='normal'):self.draw('tank',x,y,w,h,style,i)
    def energy(self,x,y,bar=False):self.gauge(x,y,'bar' if bar else 'bolt')
    def upgrade(self,x=152,y=8,dx=0,dy=18):
        for i in range(UPGRADES[self.id]):self.slot(UP+i,x+i*dx,y+i*dy,'slot','upgrade')
    def dynamic(self,src,node,path=''):
        t=node.tag.lower();name=node.get('name','')
        if t=='environment' and name!='game':return
        if t=='only':
            path=node.get('if','')
            if path=='dev':return
        style=node.get('style','normal').lower()
        x=int(node.get('x','0'));y=int(node.get('y','0'))
        w=int(node.get('width','0'));h=int(node.get('height','0'))
        if t=='playerinventory':
            self.data.update(px=x+1,py=y+1,delta=int(node.get('hotbaroffset','58')))
        elif t in ('slot','slotgrid'):
            idx,count=slotdef(self.id,name)
            if t=='slot':count=1;idx+=int(node.get('index','0'))
            dim={'normal':18,'large':26,'plain':16}[style]
            spacing=int(node.get('spacing','0'))
            cols=int(node.get('cols','0')) or math.ceil(count/int(node.get('rows','1')))
            rows=int(node.get('rows','0')) or math.ceil(count/cols)
            for i in range(count):
                col,row=(i//rows,i%rows) if node.get('vertical')=='true' else (i%cols,i//cols)
                dx,dy=x+col*(dim+spacing)+(dim-16)//2,y+row*(dim+spacing)+(dim-16)//2
                self.slot(idx+i,dx,dy,'mirror' if name=='outsideSlot' and any(c['label']==name for c in self.cells) else 'slot',name,dim)
        elif t=='energygauge':self.energy(x,y,style=='bar')
        elif t=='gauge':self.gauge(x,y,style)
        elif t=='fluidtank':self.tank(x,y,1 if name=='output' else 0,w or 20,h or 55,node.get('type','normal'))
        elif t=='fluidslot':self.tank(x,y,0,18,18,'slot')
        elif t=='text':
            if node.text=='%name%':self.data['title']=True
            elif node.text and node.text.strip():self.draw('text',x,y,w,h,node.text.strip(),int(node.get('color','0x404040'),0))
        elif t=='button' and node.get('type')!='recipe':self.button(x,y,w,h,int(node.get('event','0')),'xp')
        elif t=='image':
            image=node.get('src').lower().removeprefix('ic2:').removeprefix('textures/gui/').removesuffix('.png')
            raw=src.read('assets/ic2/textures/gui/'+image+'.png')
            sw,sh=struct.unpack('>II',raw[16:24])
            u=int(node.get('u','0'));v=int(node.get('v','0'))
            condition={'sunlight':1,'isBladeTooWeak':2}.get(path,0)
            self.draw('image',x,y,w or min(sw,self.data['w']-x),h or min(sh,self.data['h']-y),image,condition,u,v,sw,sh)
        for child in node:self.dynamic(src,child,path)

def make(src):
    result={}
    def new(id,bg,h=166,w=176,inv=True):
        panel=Panel(id,bg,h,w,inv)
        result[id]=panel.data
        return panel
    for e in IC.values():
        if e.kind!='machine' or e.name in ['electrolyzer','metal_former']:continue
        resource='assets/ic2/guidef/'+e.model+'.xml'
        if resource not in src.names:continue
        root=ET.fromstring(src.read(resource))
        p=new(e.name,'common',int(root.get('height')),int(root.get('width')))
        p.data['title']=False
        p.dynamic(src,root)
        if e.name=='induction_furnace':p.button(84,55,20,20,0,'xp')
    for id in ['batbox','cesu','mfe','mfsu']:
        for pad in [False,True]:
            p=new('chargepad_'+id if pad else id,'guichargepadblock' if pad else 'guielectricblock',161 if pad else 196)
            p.slot(CHARGE,56,17);p.slot(DRAIN,56,53);p.energy(79,38,True)
            p.button(152,4,20,20,0,'redstone')
            if not pad:
                for i in range(4):p.slot(39-i,8+i*18,84,'armor')
    for prefix in ['lv','mv','hv','ev']:
        p=new(prefix+'_transformer','guitransfomer',219)
        for idx in range(3):p.button(7,65+idx*20,144,20,idx+1,'transformer')
    for a in ['electric_heat_generator','electric_kinetic_generator','rt_heat_generator']:
        p=new(a,'gui'+a.replace('_',''))
        if a.startswith('rt'):p.grid(0,62,27,3,2)
        else:
            p.grid(0,44,27,5,2,style=18);p.slot(DRAIN,8,62);p.energy(12,44)
    p=new('fluid_heat_generator','guifluidheatgenerator')
    p.slot(0,27,21);p.slot(OUT,27,54);p.tank(70,20)
    for kind in ['water','wind']:
        p=new(kind+'_kinetic_generator','gui'+kind+'kineticgenerator')
        p.slot(0,80,26)
    p=new('steam_kinetic_generator','guisteamkineticgenerator')
    p.slot(0,80,26);p.upgrade(152,26);p.tank(75,21,1,26,26,'plain')
    for hot in [False,True]:
        p=new('liquid_heat_exchanger' if hot else 'stirling_kinetic_generator','guiheatsourcefluid' if hot else 'guistirlingkineticgenerator',204)
        p.slot(FLUID,8,103);p.slot(EMPTY,26,103);p.slot(CAN,134,103);p.slot(FILLED,152,103)
        p.upgrade(62,103,18,0);p.tank(19,47,0,12,44,'plain');p.tank(145,47,1,12,44,'plain')
        if hot:p.grid(18,46,50,5,2,step=17,dy=22)
    p=new('nuclear_reactor','guinuclearreactor',243,212)
    p.data.update(px=26)
    p.grid(0,26,25,9,6,'core')
    for idx,(x,y) in enumerate([(8,25),(8,115),(188,25),(188,115)]):p.slot(54+idx,x,y,'coolant')
    for i,x in enumerate([10,190]):p.tank(x,54,i,12,47,'core')
    p.gauge(7,136,'heatnuclearreactor')
    p=new('condenser','guicondenser',184)
    p.slot(DRAIN,8,44);p.energy(12,26);p.slot(CAN,26,73);p.slot(FILLED,134,73);p.upgrade(152,73)
    p.grid(0,26,26,2,2,step=108,style=18)
    p.tank(46,27,0,84,33,'plain');p.tank(46,74,1,84,15,'plain');p.gauge(47,63,'progresscondenser')
    p=new('solar_distiller','guisolardestiller',184)
    p.slot(FLUID,17,27);p.slot(EMPTY,17,45);p.slot(CAN,136,64);p.slot(FILLED,136,82);p.upgrade()
    p.tank(37,43,0,53,18,'plain');p.tank(115,55,1,17,43,'plain')
    p=new('steam_generator','guisteamgenerator',220,inv=False)
    p.tank(10,155,0,75,47,'plain');p.gauge(13,70,'heatsteamgenerator');p.gauge(155,61,'calcificationsteamgenerator')
    for i in range(4):
        for sign in [1,-1]:
            p.button(92+10*i,162 if sign>0 else 186,9,9,sign*10**(3-i),'feed')
            if i<3:p.button(23+10*i,25 if sign>0 else 49,9,9,sign*(2000+10**(2-i)),'pressure')
    p=new('fluid_bottler','guibottler',184)
    p.slot(0,44,35);p.slot(1,44,72);p.slot(OUT,117,53);p.slot(DRAIN,8,53);p.upgrade(152,26);p.energy(12,35);p.tank(78,34)
    p=new('fluid_distributor','guifluiddistributor',184)
    p.slot(FLUID,9,54);p.slot(EMPTY,9,72);p.tank(29,38,0,55,47,'plain');p.button(117,58,18,9,1,'balance')
    p=new('fluid_regulator','guifluidregulator',184)
    p.slot(DRAIN,8,57);p.slot(FLUID,58,53);p.slot(EMPTY,58,71);p.energy(12,39);p.tank(78,34)
    for i in range(4):
        for sign in [1,-1]:p.button(102+10*i,44 if sign>0 else 68,9,9,sign*10**(3-i),'regulate')
    p.button(151,44,11,9,1001,'unit');p.button(151,68,11,9,1002,'unit')
    p=new('item_buffer','guiitembuffer',232)
    p.grid(18,8,18,4,6);p.grid(42,98,18,4,6);p.upgrade(35,128,90,0)
    p=new('magnetizer','guimagnetizer');p.slot(DRAIN,8,44);p.upgrade();p.energy(11,28)
    p=new('sorting_machine','guisortingmachine',243,212)
    p.slot(DRAIN,188,219);p.energy(174,220);p.upgrade(188,161);p.grid(0,8,141,11,1)
    p.grid(0,80,19,7,6,'ghost',dy=20)
    for i in range(6):p.button(42,18+20*i,18,18,i,'direction')
    p=new('classic_mass_fabricator','common')
    p.dynamic(src,ET.fromstring(src.read('assets/ic2/guidef/mass_fabricator_classic.xml')))
    p=new('classic_canner','gui_canner_classic')
    p.slot(DRAIN,30,45);p.slot(SECOND,69,17);p.slot(OUT,119,35);p.slot(IN,69,53)
    p.gauge(74,36,'progresslongarrow');p.energy(34,28)
    p=new('classic_cropmatron','gui_cropmatron_classic')
    p.grid(18,62,20,1,3);p.grid(21,98,20,1,3);p.grid(24,134,20,1,3);p.energy(29,39)
    p=new('classic_electrolyzer','common')
    p.slot(IN,54,35,style=18);p.slot(SECOND,112,35,style=18);p.energy(79,38,True)
    p=new('canner','guicanner',184)
    p.slot(0,80,44);p.slot(1,41,17);p.slot(OUT,119,17);p.slot(DRAIN,8,80);p.upgrade(152,26)
    p.energy(12,62);p.tank(39,42,0);p.tank(117,42,1);p.button(63,81,50,14,0,'canner');p.button(77,64,22,13,5,'swap')
    p=new('metal_former','guimetalformer')
    p.slot(0,17,17);p.slot(OUT,116,35);p.slot(DRAIN,17,53);p.upgrade()
    p.energy(20,37);p.gauge(52,39,'progressmetalformer');p.button(65,53,20,20,0,'metal')
    p=new('fermenter','guifermenter',184)
    p.slot(FLUID,14,46);p.slot(EMPTY,14,64);p.slot(CAN,148,43);p.slot(FILLED,148,61);p.slot(OUT,86,83)
    p.upgrade(125,83,18,0);p.tank(38,49,0,48,30,'plain');p.tank(125,22,1)
    p.gauge(42,41,'heatfermenter');p.gauge(38,88,'progressfermenter')

    p=new('advanced_miner','guiadvminer',203)
    p.slot(2,8,26);p.slot(DRAIN,8,80);p.upgrade(152,26);p.energy(12,55);p.grid(0,36,44,5,3,'ghost')
    p.button(133,101,14,14,0,'reset');p.button(123,27,22,12,1,'filter');p.button(129,45,11,11,2,'silk')
    p=new('miner','guiminer')
    p.slot(IN,8,22);p.slot(1,8,40);p.slot(2,8,58);p.slot(DRAIN,152,58);p.upgrade(152,22)
    p.energy(155,41);p.grid(18,44,22,5,3)
    p=new('crop_harvester','guicropharvester')
    p.grid(18,48,17,5,3);p.upgrade();p.slot(DRAIN,16,53);p.energy(19,37)
    p=new('cropmatron','guicropmatron',192)
    p.grid(18,8,80,7,1);p.slot(DRAIN,134,80);p.energy(138,82);p.upgrade(152,26)
    p.slot(CAN,49,27);p.slot(FILLED,67,27);p.slot(FLUID,57,56);p.slot(EMPTY,75,56)
    p.tank(11,26,0,24,47,'plain');p.tank(105,26,1,24,47,'plain')
    p=new('matter_generator','guimatter')
    p.slot(IN,72,40);p.slot(OUT,125,59);p.slot(FLUID,125,23);p.upgrade();p.tank(96,22)
    p=new('pattern_storage','guipatternstorage')
    p.slot(SECOND,18,20);p.slot(0,152,29,'pattern')
    for i,(x,y,w,h,key) in enumerate([(7,19,9,18,'prev'),(36,19,9,18,'next'),(10,37,16,8,'export'),(26,37,16,8,'import')]):
        p.button(x,y,w,h,i,key)
    p=new('replicator','guireplicator',184)
    p.slot(OUT,90,59);p.slot(FLUID,8,27);p.slot(EMPTY,8,72);p.slot(DRAIN,152,83);p.upgrade();p.energy(136,84);p.tank(27,30)
    p.slot(0,91,17,'pattern')
    p.button(80,16,9,18,0,'prev');p.button(109,16,9,18,1,'next')
    for idx,kind in enumerate(['stop','single','repeat']):p.button(75+idx*17,82,16,16,3+idx,kind)
    p=new('scanner_machine','guiscanner')
    p.slot(0,55,35);p.slot(SECOND,152,65);p.slot(DRAIN,8,43);p.energy(12,25)
    p.button(102,49,12,12,0,'reset');p.button(143,49,24,12,1,'save')
    for electric in [False,True]:
        id='energy_o_mat' if electric else 'trade_o_mat'
        for owner in [False,True]:
            p=new(id+('_owner' if owner else ''),'gui'+('energy' if electric else 'trade')+'omat'+('open' if owner else 'closed'))
            role='slot' if owner else 'locked'
            if electric:
                p.slot(1,24 if owner else 50,17,role);p.slot(0,60 if owner else 143,17);p.slot(CHARGE,60 if owner else 143,53)
                if owner:
                    p.slot(UP,24,53)
                    for i in range(8):p.button(102+(i//4)*32,16+(i%4)*10,32,10,i,'price')
            else:
                p.slot(1,50,19,role);p.slot(2,50,53 if owner else 38,role)
                p.slot(0,80 if owner else 143,19 if owner else 17);p.slot(OUT,80 if owner else 143,53)
                if owner:p.button(152,4,16,16,0,'infinite')
    p=new('trading_terminal','gui_trading_terminal',227)
    p.slot(UP,152,122,style=18);p.button(8,121,16,16,-1,'page');p.button(26,121,16,16,1,'page')
    for i in range(5):p.slot(i*2,9,19+i*20,'offer');p.slot(i*2+1,36,19+i*20,'offer')
    p=new('electrolyzer','guielectrolyzer')
    p.slot(DRAIN,8,62);p.upgrade();p.energy(12,44);p.tank(36,18,0,102,17,'plain')
    p=new('chunk_loader','guichunkloader',250)
    p.slot(DRAIN,8,143);p.energy(12,125);p.upgrade(8,44)
    for dz in range(-4,5):
        for dx in range(-4,5):p.button(89+16*dx,80+16*dz,16,16,(dx+8)|((dz+8)<<4),'chunk')
    for liquid in [False,True]:
        p=new('weighted_fluid_distributor' if liquid else 'weighted_item_distributor',
              'guiweightedfluiddistributor' if liquid else 'guiweighteditemdistributor',211)
        if liquid:
            p.slot(FLUID,8,108);p.slot(EMPTY,152,108);p.tank(33,111,0,110,10,'plain')
        else:p.grid(0,8,108,9,1)
        for row in range(5):
            for col in range(6):p.button(63+col*18,17+row*18,16,16,row*10+col,'priority')
    p=new('industrial_workbench','guiindustrialworkbench',228,194)
    p.grid(0,30,43,3,3);p.grid(9,8,106,9,2)
    for i,x in enumerate([7,25,91,109]):p.slot(27+i,x,17)
    for i,(x,y) in enumerate([(124,61),(69,17),(153,17)]):p.slot(i,x,y,'craft')
    p.button(93,42,16,16,0,'clear');p.button(93,80,16,16,1,'refill')
    for id in ['uu_assembly_bench','batch_crafter']:
        p=new(id,'guibatchcrafter',206)
        p.grid(0,30,17,3,3,'ghost');p.slot(OUT,124,35);p.grid(0,8,84,9,1);p.grid(18,8,102,9,1)
        p.slot(DRAIN,8,62);p.upgrade();p.energy(12,45);p.gauge(90,35,'progressarrow')
    return result

def gui(src,pack):
    layouts=make(src)
    no_ui={'itnt','reactor_access_hatch','reactor_chamber','reactor_redstone_port','manual_kinetic_generator','luminator_flat',
           'teleporter','terraformer','tesla_coil','barrel','crop_stick','creative_generator'}
    absent={e.name for e in IC.values() if e.kind=='machine'}-set(layouts)-no_ui
    assert not absent,absent
    for name,p in layouts.items():
        assert 'assets/ic2/textures/gui/'+p['bg']+'.png' in src.names,p['bg']
        for cell in p['slots']:
            assert 0<=cell['x']<=p['w']-16 and 0<=cell['y']<=p['h']-16,(name,cell)
        for draw in p['draw']:
            if draw['kind']=='image':assert 'assets/ic2/textures/gui/'+draw['key']+'.png' in src.names,draw['key']
    pack.write('ic2-gui.json',layouts)
    print('IC2 panels',len(layouts),'slot positions',sum(len(p['slots']) for p in layouts.values()))
