package industry.buildcraft.client;

import static com.mojang.blaze3d.platform.InputConstants.*;

import java.util.*;
import industry.buildcraft.*;
import industry.ic2.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import static industry.buildcraft.client.BCGui.*;
import static industry.ic2.Readings.*;
import static industry.buildcraft.LogicGate.*;
import industry.buildcraft.GateMenu.Pick;

final class GateScreen extends AbstractContainerScreen<GateMenu> {
    private static final String SHEET="silicon/gui/gate_interface",LIST="core/gui/list_new";
    private static final String CORE="core/triggers/",TRANS="transport/triggers/",SILICON="silicon/triggers/";
    private static final String[] HOT={"blue","green","yellow","red","overheat"};
    private static final String[] TIMER={"short","medium","long"};
    private static final String[] LIST_OPTIONS={"nbt","metadata","oredict"};
    private static final String[] PRESETS={"red","blue","green","yellow"};
    private final List<Integer> left=new ArrayList<>(),right=new ArrayList<>();
    private int triggerPage,actionPage,held=-1;
    private net.minecraft.client.gui.components.EditBox label;
    @Override protected void init(){
        super.init();
        if(!menu.list())return;
        var previous=label;
        label=new net.minecraft.client.gui.components.EditBox(font,leftPos+10,topPos+10,156,12,title);
        label.setMaxLength(32);
        label.setValue(previous==null?StockList.label(menu.listStack()):previous.getValue());
        label.setHint(title);
        label.setResponder(text->net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new GateMenu.Rename(menu.containerId,text)));
        addRenderableWidget(label);
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent key){
        if(label!=null&&label.isFocused()&&key.key()!=KEY_ESCAPE){
            if(key.key()==KEY_RETURN||key.key()==KEY_NUMPADENTER){label.setFocused(false);return true;}
            label.keyPressed(key);return true;
        }
        return super.keyPressed(key);
    }
    GateScreen(GateMenu menu,Inventory inv,Component name){
        super(menu,inv,name,176,menu.height);
        for(int i=0;i<menu.choices.size();i++)(menu.choices.get(i).action()?right:left).add(i);
    }
    private static String wire(int value,boolean on){
        return TRANS+"trigger_pipesignal_"+(value==8?"silver":DyeColor.byId(value).getName())+(on?"_active":"_inactive");
    }
    private static String testPic(Test type,int v){
        return switch(type){
            case NONE->"";
            case TRUE->CORE+"trigger_true";
            case WIRE_ON,WIRE_OFF->wire(v,type==Test.WIRE_ON);
            case REDSTONE_ON,REDSTONE_OFF->CORE+"trigger_redstoneinput_"+(type==Test.REDSTONE_ON?"active":"inactive");
            case POWER_REQUESTED->TRANS+"trigger_pipecontents_requestsenergy";
            case ITEMS_TRAVERSING->TRANS+"trigger_pipecontents_containsitems";
            case FLUID_TRAVERSING->TRANS+"trigger_pipecontents_containsfluids";
            case LIGHT_LOW,LIGHT_HIGH->SILICON+"trigger_light_"+(type==Test.LIGHT_HIGH?"bright":"dark");
            case TIMER_5,TIMER_10,TIMER_15->SILICON+"trigger_timer_"+TIMER[type.ordinal()-Test.TIMER_5.ordinal()];
            case ENERGY_HIGH,ENERGY_LOW->CORE+"trigger_energy_storage_"+(type==Test.ENERGY_HIGH?"high":"low");
            case MACHINE_ACTIVE,MACHINE_IDLE->CORE+"trigger_machine_"+(type==Test.MACHINE_ACTIVE?"active":"inactive");
            case ENGINE_STAGE->CORE+"trigger_engineheat_"+HOT[v];
            default->{
                String name=type.name().toLowerCase(Locale.ROOT);
                String kind=name.startsWith("fluid")?"liquidcontainer":"inventory";
                String operation=name.substring(name.indexOf('_')+1);
                yield CORE+"trigger_"+kind+"_"+(Character.isDigit(operation.charAt(0))?"below":"")+operation;
            }
        };
    }
    private static String actionPic(Action action,int v,Direction side){
        return switch(action){
            case NONE,DYE->"";
            case REDSTONE->CORE+"action_redstoneoutput";
            case SIGNAL->wire(v,true);
            case DIRECTION->CORE+"trigger_dir_"+side.getName();
            case PRESET->TRANS+"extraction_preset_"+PRESETS[v];
            case POWER_LIMIT->TRANS+"trigger_limiter_m"+(v==6?0:128>>v);
            case PULSE->SILICON+"action_pulsar_on";
            case SINGLE_PULSE->SILICON+"action_pulsar_single";
            case PATTERN->ShapePlan.Kind.values()[v].icon();
            case MACHINE_OFF,MACHINE_ON,MACHINE_LOOP->CORE+"action_"+action.name().toLowerCase(Locale.ROOT).replace("machine","machinecontrol");
        };
    }
    private static String testTip(Test test,int value){
        String root="gate.trigger.";
        return switch(test){
            case NONE->tr("options.off");
            case TRUE->lang(root+"true");
            case REDSTONE_ON,REDSTONE_OFF->lang(root+"redstone.input."+(test==Test.REDSTONE_ON?"active":"inactive"));
            case WIRE_ON,WIRE_OFF->lang(root+"pipe.wire."+(test==Test.WIRE_ON?"active":"inactive"),dye(value));
            case ITEMS_TRAVERSING->lang(root+"pipe.containsItems");
            case FLUID_TRAVERSING->lang(root+"pipe.containsFluids");
            case POWER_REQUESTED->lang(root+"pipe.requestsEnergy");
            case LIGHT_LOW,LIGHT_HIGH->lang(root+"light."+(test==Test.LIGHT_HIGH?"bright":"dark"));
            case TIMER_5,TIMER_10,TIMER_15->lang(root+"timer",5*(test.ordinal()-Test.TIMER_5.ordinal()+1));
            case ENERGY_HIGH,ENERGY_LOW->lang(root+"machine.energyStored."+(test==Test.ENERGY_HIGH?"high":"low"));
            case MACHINE_ACTIVE,MACHINE_IDLE->lang(root+"machine."+(test==Test.MACHINE_ACTIVE?"scheduled":"done"));
            case ENGINE_STAGE->lang(root+"engine."+HOT[value]);
            default->{
                var pieces=test.name().toLowerCase(Locale.ROOT).split("_");
                if(Character.isDigit(pieces[1].charAt(0)))yield lang(root+pieces[0]+"level.below",Integer.parseInt(pieces[1]));
                yield lang(root+pieces[0]+"."+pieces[1]);
            }
        };
    }
    private String actionTip(Action a,int value,Direction dir){
        String root="gate.action.";
        return switch(a){
            case NONE->tr("options.off");
            case REDSTONE->lang(root+"redstone.signal");
            case SIGNAL->lang(root+"pipe.wire",dye(value));
            case DYE->lang(root+"pipe.item.color",dye(value));
            case PRESET->lang(root+"extraction",tr("color.minecraft."+PRESETS[value]));
            case DIRECTION->lang(root+"pipe.direction",side(dir));
            case POWER_LIMIT->lang(root+"pipe."+(menu.data.flag(52)?"rf":"power")+"_limit",value==6?0:menu.data.val(51)>>value);
            case PULSE->lang(root+"pulsar.constant");
            case SINGLE_PULSE->lang(root+"pulsar.single");
            case PATTERN->ShapePlan.Kind.values()[value].title().getString();
            case MACHINE_ON,MACHINE_OFF,MACHINE_LOOP->lang(root+a.name().replace('_','.').toLowerCase(Locale.ROOT));
        };
    }
    private void draw(BCGui p,Pick pick,int x,int y,boolean selection){
        var side=pick.side();int v=pick.value();
        String path,tip;boolean dir;
        if(pick.action()){
            var a=Action.values()[pick.kind()];
            path=actionPic(a,v,side);tip=actionTip(a,v,side);
            dir=a.sided()&&a!=Action.DIRECTION;
            if(a==Action.DYE)p.tint(x,y,v);
        }else{
            var test=Test.values()[pick.kind()];
            path=testPic(test,v);tip=testTip(test,v);dir=test.sided();
        }
        p.icon(path,x+1,y+1,16);
        if(dir){
            p.g.fill(x+8,y+8,x+17,y+17,0xaa222222);
            p.icon(CORE+"trigger_dir_"+side.getName(),x+9,y+9,8);
            tip+=" · "+side(side);
        }
        if(selection)p.g.outline(x,y,18,18,0xffffee88);
        p.hover(x,y,tip);
    }
    private int rows(){return (menu.height-16)/18;}
    private int cols(){return Math.max(1,Math.min(3,(leftPos-5)/18));}
    private int capacity(){return cols()*rows();}
    private int pages(boolean action){return Math.max(1,((action?right:left).size()+capacity()-1)/capacity());}
    private int sourceX(boolean action,int col){return action?179+18*col:-21-18*col;}
    private void sources(BCGui p,boolean action){
        var choices=action?right:left;
        int n=capacity(),page=action?actionPage:triggerPage;
        for(int i=0;i<n&&i+n*page<choices.size();i++){
            int index=choices.get(i+n*page);
            int x=sourceX(action,i/rows()),y=(i%rows())*18;
            p.well(x,y);
            draw(p,menu.choices.get(index),x,y,held==index);
        }
        if(pages(action)>1)p.button(action?179:-39,18*rows()+1,36,13,false,(page+1)+"/"+pages(action));
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics){
        super.extractBackground(graphics);
        graphics.pose().pushMatrix();graphics.pose().translate(leftPos,topPos);
        var p=new BCGui(graphics,leftPos,topPos);
        if(menu.list()){
            p.blit(LIST,0,0,0,0,176,191);
            for(int i=0;i<2;i++)if((menu.data.val(i)&6)!=0){
                p.blit(LIST,6,30+i*34,0,191,20,20);
                var sample=menu.getSlot(i*9).getItem();
                if(!sample.isEmpty())examples(p,i,sample);
            }
        }else{
            p.blit(SHEET,0,0,0,0,176,16);
            p.blit(SHEET,0,16+18*menu.lines,0,48,176,101);
            for(int i=0;i<menu.lines;i++)p.blit(SHEET,0,16+18*i,0,23,176,18);
        }
        graphics.pose().popMatrix();
    }
    private final ItemStack[] prev={ItemStack.EMPTY,ItemStack.EMPTY};
    private final int[] options={-1,-1};
    private final List<List<ItemStack>> examples=List.of(new ArrayList<>(),new ArrayList<>());
    private void examples(BCGui p,int row,ItemStack sample){
        var items=examples.get(row);int flags=menu.data.val(row);
        if(!ItemStack.matches(sample,prev[row])||options[row]!=flags){
            items.clear();options[row]=flags;prev[row]=sample.copy();
            var search=CreativeModeTabs.searchTab();
            if(search.getSearchTabDisplayItems().isEmpty())
                CreativeModeTabs.tryRebuildTabContents(minecraft.level.enabledFeatures(),false,minecraft.level.registryAccess());
            var matching=StockList.examples(sample,flags,search.getSearchTabDisplayItems());
            if(!matching.isEmpty()){
                Collections.shuffle(matching);
                items.addAll(matching.subList(0,Math.min(matching.size(),8)));
            }
        }
        for(int i=0;i<items.size();i++){
            int x=26+18*i,y=32+34*row;
            p.g.item(items.get(i),x,y);p.g.fill(x,y,x+16,y+16,0x55777777);
            p.tip(x,y,16,16,items.get(i).getHoverName().getString());
        }
    }

    private void args(BCGui p,int i,boolean action,int x,int y){
        int n=action?menu.variant.actions():menu.variant.tests();
        if(n==0)return;
        var pick=menu.chosen(i,action);
        var a=action?Action.values()[pick.kind()]:Action.NONE;
        var test=action?Test.NONE:Test.values()[pick.kind()];
        for(int j=0;j<n;j++,x+=18){
            if(a==Action.PATTERN){
                var pattern=new ShapePlan(ShapePlan.Kind.values()[pick.value()]);
                if(j>=pattern.kind().options().size()){p.blit(SHEET,x,y,176,0,18,18);continue;}
                p.well(x,y);int value=menu.signal(i,true,j);
                var param=pattern.kind().options().get(j);
                p.icon(param.icon(value<0?pattern.parameter(j):value),x+1,y+1,16);continue;
            }
            boolean wire=test.wire()||a==Action.SIGNAL;
            boolean sided=j==0&&(test==Test.REDSTONE_OFF||test==Test.REDSTONE_ON||a==Action.REDSTONE);
            boolean usable=wire||sided||j==0&&test.sample();
            if(!usable){p.blit(SHEET,x,y,176,0,18,18);continue;}
            p.well(x,y);
            if(wire){
                int value=menu.signal(i,action,j);
                if(value>=0)p.icon(wire(value&15,value<16),x+1,y+1,16);
                p.hover(x,y,value<0?tr("options.off"):testTip(value>=16?Test.WIRE_OFF:Test.WIRE_ON,value&15));
            }else if(sided){
                if(menu.specific(i,action))p.icon(CORE+"redstone_gate_side_only",x+1,y+1,16);
                p.hover(x,y,lang("gate.side")+" · "+tr(menu.specific(i,action)?"options.on":"options.off"));
            }
        }
    }
    private int connector(int row){return menu.rowX(row)+18*(1+menu.variant.tests());}
    @Override protected void extractLabels(GuiGraphicsExtractor graphics){
        var p=new BCGui(graphics,leftPos,topPos);
        if(!menu.list())p.fit(title.getString(),5,5,166,INK,true);
        p.text(tr("container.inventory"),6,menu.py-12,INK);
        if(menu.list()){
            for(int i=0;i<6;i++){
                int x=137+i%3*11,y=50+i/3*34;
                boolean active=(menu.data.val(i/3)&(1<<i%3))!=0;
                p.blit(LIST,x,y,176+(active?22:0)+(p.over(x,y,11,11)?11:0),16,11,11);
                p.blit(LIST,x+1,y+1,176+9*(i%3),28,9,9);
                p.tip(x,y,11,11,lang("gui.list."+LIST_OPTIONS[i%3]));
            }
            return;
        }
        sources(p,false);sources(p,true);
        for(int i=0;i<menu.variant.slots();i++){
            int x=menu.rowX(i),y=menu.rowY(i),b=connector(i);
            p.well(x,y);p.well(b+18,y);
            draw(p,menu.chosen(i,false),x,y,false);draw(p,menu.chosen(i,true),b+18,y,false);
            p.blit(SHEET,b,y,176+(menu.high(i,false)?18:0),18,7,18);
            p.blit(SHEET,b+7,y,180+(menu.high(i,true)?18:0),18,4,18);
            p.blit(SHEET,b+11,y,187+(menu.high(i,true)?18:0),18,7,18);
            args(p,i,false,x+18,y);args(p,i,true,b+36,y);
        }
        for(int i=0;i<menu.variant.slots()-1;i++){
            int x=connector(i),y=menu.rowY(i)+9;
            if((i+1)%menu.lines!=0){
                int v=menu.connected(i)?54:36;
                p.blit(SHEET,x,y,176+(menu.high(i,true)?18:0),v,18,9);
                p.blit(SHEET,x,y+9,176+(menu.high(i+1,true)?18:0),v+9,18,9);
                p.hover(x,y,(menu.variant.and()?"AND":"OR")+" · "+tr(menu.connected(i)?"options.on":"options.off"));
            }else{
                p.button(x,y+5,18,10,menu.connected(i),"↔");
            }
        }
    }
    private void send(int id){if(minecraft.gameMode!=null)minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id);}
    private void page(boolean action,int by){
        if(action)actionPage=Math.floorMod(actionPage+by,pages(true));
        else triggerPage=Math.floorMod(triggerPage+by,pages(false));
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(!menu.list()&&(x<leftPos||x>=leftPos+176)&&vertical!=0){
            page(x>=leftPos+176,vertical<0?1:-1);return true;
        }
        return super.mouseScrolled(x,y,horizontal,vertical);
    }
    private boolean over(MouseButtonEvent e,int x,int y,int w,int h){
        return e.x()>=x+leftPos&&e.x()<x+w+leftPos&&e.y()>=y+topPos&&e.y()<y+h+topPos;
    }
    private boolean place(MouseButtonEvent e,int i,boolean action){
        if(!over(e,action?connector(i)+18:menu.rowX(i),menu.rowY(i),18,18))return false;
        int choice=held;
        if(choice<0){
            List<Integer> list=action?right:left;
            int k=list.indexOf(menu.choices.indexOf(menu.chosen(i,action)));
            if(list.isEmpty())return false;
            choice=list.get(Math.floorMod(k+(e.isLeftMouse()?1:-1),list.size()));
        }
        if(menu.choices.get(choice).action()==action)send(menu.select(i,choice));
        held=-1;return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e){
        if(held>=0&&e.isLeftMouse()&&!menu.list())for(int i=0;i<menu.variant.slots();i++)
            if(place(e,i,false)||place(e,i,true))return true;
        return super.mouseReleased(e);
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        if(menu.list()){
            if(label!=null&&!label.isMouseOver(e.x(),e.y()))label.setFocused(false);
            for(int i=0;i<6;i++)if(over(e,137+i%3*11,50+i/3*34,11,11)){send(i);return true;}
            return super.mouseClicked(e,twice);
        }
        for(int k=0;k<2;k++){
            boolean action=k!=0;
            var choices=action?right:left;
            if(pages(action)>1&&over(e,action?179:-39,18*rows()+1,36,13)){page(action,e.isLeftMouse()?1:-1);return true;}
            int page=action?actionPage:triggerPage,base=capacity()*page;
            for(int i=0;i<capacity()&&i+base<choices.size();i++){
                if(over(e,sourceX(action,i/rows()),(i%rows())*18,18,18)){
                    var n=choices.get(base+i);
                    held=n==held||!e.isLeftMouse()?-1:n;
                    return true;
                }
            }
        }
        for(int i=0;i<menu.variant.slots();i++){
            int x=menu.rowX(i),y=menu.rowY(i),b=connector(i);
            if(place(e,i,false)||place(e,i,true))return true;
            if(i+1<menu.variant.slots()&&over(e,b,y+9,18,18)){
                send(menu.button(0,i));return true;
            }
            for(int side=0;side<2;side++){
                boolean action=side!=0;
                var pick=menu.chosen(i,action);
                for(int j=0;j<(action?menu.variant.actions():menu.variant.tests());j++){
                    if(!over(e,(action?b+36:x+18)+18*j,y,18,18))continue;
                    if(action?pick.kind()==Action.SIGNAL.ordinal()||pick.kind()==Action.PATTERN.ordinal():Test.values()[pick.kind()].wire()){
                        send(menu.button((action?9:3)+(e.isLeftMouse()?0:3)+j,i));return true;
                    }
                    if(j==0&&(action?pick.kind()==Action.REDSTONE.ordinal():
                        pick.kind()==Test.REDSTONE_ON.ordinal()||pick.kind()==Test.REDSTONE_OFF.ordinal())){
                        send(menu.button(1+side,i));return true;
                    }
                }
            }
        }
        if(held>=0){held=-1;return true;}
        return super.mouseClicked(e,twice);
    }
}
