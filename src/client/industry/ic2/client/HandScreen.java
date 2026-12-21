package industry.ic2.client;

import static com.mojang.blaze3d.platform.InputConstants.*;

import java.util.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.input.KeyEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import industry.ic2.*;
import static industry.ic2.Readings.*;
import static industry.ic2.client.Panels.*;

public final class HandScreen extends AbstractContainerScreen<Handheld> {
    private static final String[] MODES={"EnergyIn","EnergyOut","EnergyGain","Voltage"};
    private static final String[] OPTIONS={"meta","energy","nbt"};
    private static final int[] ANGLES={0,40,120,80};
    private final Handheld.Device kind;
    private final Readings d;
    public HandScreen(Handheld menu,Inventory inv,Component name){
        super(menu,inv,name,176,menu.device.height);
        kind=menu.device;d=menu.data;
    }
    private static final String[] COMPARISONS={"ignored","direct","comparison","range"};
    private static final String[] SIGNS={"≤","<",">","≥"};
    private static final String FILTER="ic2.upgrade.advancedGUI.";
    private int editing=-1,rule,op,op2;
    private EditBox low,high;
    private final SlotWidget[] samples=new SlotWidget[9];
    private int v(int i){return d.val(i);}
    @Override protected void updateSlotWidgets(){
        if(kind!=Handheld.Device.FILTER){super.updateSlotWidgets();return;}
        var widgets=new ArrayList<SlotWidget>();
        for(var slot:menu.slots){
            var widget=new SlotWidget(slot,minecraft,imageWidth,leftPos,topPos,SlotWidget.defaultTooltip(minecraft));
            widgets.add(widget);
            if(slot.index<9)samples[slot.index]=widget;
        }
        setSlotWidgets(widgets);
    }
    private static int number(String text){
        if(text.isEmpty()||!text.chars().allMatch(c->c>='0'&&c<='9'))return -1;
        try{return Integer.parseInt(text);}catch(NumberFormatException e){return -1;}
    }
    private EditBox input(int x,EditBox old){
        var box=new EditBox(font,leftPos+x,topPos+43,52,16,title);
        box.setMaxLength(32);
        box.setResponder(s->box.setTextColor(number(s)<0?0xffff6666:0xffe0e0e0));
        if(old!=null)box.setValue(old.getValue());
        return addRenderableWidget(box);
    }
    @Override protected void init(){
        super.init();
        if(kind!=Handheld.Device.FILTER)return;
        low=input(7,low);high=input(117,high);moveInputs();
    }
    private void moveInputs(){
        low.setVisible(editing>=0&&rule>=2);
        high.setVisible(editing>=0&&rule==3);
        for(int i=0;i<9;i++){
            int x=editing>=0?8+18*i:98+i%3*18;
            int y=editing>=0?7:21+i/3*18;
            samples[i].setPosition(leftPos+x-1,topPos+y-1);
        }
        if(!low.isVisible())low.setFocused(false);
        if(!high.isVisible())high.setFocused(false);
    }
    private void edit(int channel){
        editing=channel;
        int offset=D+4*channel;
        low.setValue(""+v(offset));high.setValue(""+v(offset+2));
        op=v(offset+1)&3;op2=v(offset+3)&3;
        rule=v(A+channel)&3;moveInputs();
    }
    private void finish(boolean save){
        if(save){
            int left=number(low.getValue()),right=number(high.getValue());
            if(rule>=2&&left<0||rule==3&&right<0)return;
            var value=new Upgrade.Setting(rule,Math.max(0,left),op,Math.max(0,right),op2);
            ClientPacketDistributor.sendToServer(new Handheld.Filter(menu.containerId,editing,value));
        }
        editing=-1;setFocused(null);moveInputs();
    }
    private void values(Panels p){
        var label=tr(FILTER+OPTIONS[editing]);
        p.button(7,25,84,16,true,tr(FILTER+COMPARISONS[rule]));
        p.tip(7,25,84,16,tr(FILTER+COMPARISONS[rule]+".desc",label));
        p.fit(label,95,29,74,INK,true);
        if(rule>=2){
            p.button(60,43,16,16,false,SIGNS[op]);
            p.fit(editing==1?"EU":"ID",77,47,22,INK,true);
            if(rule==3)p.button(100,43,16,16,false,SIGNS[op2]);
        }else p.fit(tr(FILTER+COMPARISONS[rule]+".desc",label),8,48,160,INK,true);
        p.button(7,62,54,16,false,tr("gui.cancel"));
        boolean valid=(rule<2||number(low.getValue())>=0)&&(rule<3||number(high.getValue())>=0);
        p.button(115,62,54,16,valid,tr("gui.done"));
        if(!valid)p.tip(115,62,54,16,"0 … 2 147 483 647");
        for(int i=0;i<9;i++){
            var stack=menu.getSlot(i).getItem();if(stack.isEmpty())continue;
            String value=editing==0?Integer.toString(Upgrade.meta(stack)):Charge.spec(stack)==null?"—":Integer.toString(Charge.get(stack));
            p.fit(value,64,66,48,INK,true);
            p.tip(64,62,48,16,tr("ic2.panel.filter_value",value));
            break;
        }
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics){
        super.extractBackground(graphics);
        graphics.pose().pushMatrix();graphics.pose().translate(leftPos,topPos);
        var p=new Panels(graphics,leftPos,topPos);
        if(kind==Handheld.Device.FILTER){
            p.panel(176,166);p.player(8,84,58);
            for(int i=0;i<9;i++)p.slot(editing<0?98+i%3*18:8+i*18,editing<0?21+i/3*18:7,18);
        }else p.image(tex(kind.texture),0,0,0,0,176,kind.height);
        if(kind==Handheld.Device.METER)p.image(tex(kind.texture),112,55,176,ANGLES[v(MODE)&3],40,40);
        graphics.pose().popMatrix();
    }
    private static String sample(double n){return String.format(Locale.ROOT,"%.6g",n).replaceFirst("(\\.\\d*?)0+$","$1").replaceFirst("\\.$","");}
    private String meter(int i){return tr("ic2.itemToolMEter.mode."+MODES[i]);}
    private void meter(Panels p){
        int mode=v(MODE)&3;
        String unit=" "+tr(mode==3?"ic2.generic.text.v":"ic2.generic.text.EUt");
        p.fit(tr("ic2.itemToolMEter.mode"),105,43,54,GREEN,true);
        p.fit(tr("ic2.itemToolMEter.avg"),15,41,79,GREEN,false);
        p.fit(sample(d.decimal(D))+unit,15,51,79,GREEN,false);
        p.fit(tr("ic2.itemToolMEter.max/min"),15,64,79,GREEN,false);
        p.fit(v(C)+unit,15,74,79,GREEN,false);
        p.fit(v(B)+unit,15,84,79,GREEN,false);
        p.fit(tr("ic2.itemToolMEter.cycle",v(A)/20),15,100,79,GREEN,false);
        p.fit(tr("ic2.itemToolMEter.mode.reset"),27,114,56,GREEN,true);
        p.fit(meter(mode),104,100,54,GREEN,true);
        for(int i=0;i<4;i++)p.tip(112+(i&1)*20,55+(i>>>1)*20,20,20,meter(i));
    }
    private void analyze(Panels p){
        var seed=CropCard.Seed.from(menu.getSlot(1).getItem());
        int level=seed==null?0:seed.scan();
        p.fit(title.getString(),63,10,81,INK,true);
        p.tip(62,7,82,17,v(ENERGY)+" / 100000 EU");
        p.g.fill(63,20,63+(int)(v(ENERGY)*.00081),22,0xffcf393b);
        p.fit(level<1?tr("ic2.crop.unknown"):seed.card().label().getString(),8,37,105,-1,false);
        if(level>=2){
            p.fit(tr("ic2.panel.tier",seed.card().tier),8,50,105,-1,false);
            p.fit(tr("ic2.panel.author"),8,73,105,-1,false);
            p.fit(seed.card().author,8,86,105,-1,false);
        }
        if(level>=3){
            var traits=seed.card().traits;
            int boundary=(traits.size()+1)/2;
            p.fit(String.join(", ",traits.subList(0,boundary)),8,109,105,-1,false);
            p.fit(String.join(", ",traits.subList(boundary,traits.size())),8,122,105,-1,false);
        }
        if(level>=4){
            p.fit(tr("ic2.panel.growth"),118,37,50,0xffadff2f,false);
            p.text(""+seed.growth(),118,50,0xffadff2f);
            p.fit(tr("ic2.panel.gain"),118,73,50,0xffeeca00,false);
            p.text(""+seed.gain(),118,86,0xffeeca00);
            p.fit(tr("ic2.panel.resistance"),118,109,50,0xff00ced1,false);
            p.text(""+seed.resistance(),118,122,0xff00ced1);
        }
    }
    private void results(Panels p){
        p.fit(tr("ic2.itemScanner.found"),10,20,153,GREEN,false);
        for(int i=0;i<Math.min(10,v(A));i++){
            var item=BuiltInRegistries.ITEM.byId(v(2*i));
            if(item==null||item==Items.AIR)continue;
            var stack=new ItemStack(item);
            p.fit(v(2*i+1)+"× "+stack.getHoverName().getString(),10,34+i*11,122,0xff57c4da,false);
            p.g.item(stack,135+(i&1)*15,28+11*i);
        }
    }
    private void filters(Panels p){
        for(int i=0;i<3;i++){
            int y=18+i*22,setting=v(A+i);
            p.button(10,y,50,20,setting>0,tr("ic2.upgrade.advancedGUI."+OPTIONS[i]));
            p.common(65,y+3,setting==0?192:206,62,14,14);
            if(i<2){
                int offset=D+i*4;
                String value=i==1?"EU":"ID";
                var expression=setting>=2?v(offset)+" "+SIGNS[v(offset+1)&3]+" "+value+
                    (setting==3?" "+SIGNS[v(offset+3)&3]+" "+v(offset+2):""):tr(FILTER+COMPARISONS[setting&3]);
                p.button(81,y+3,13,14,setting>=2,i==0?"M":"E");
                p.tip(10,y,84,20,expression+" · "+tr("ic2.panel.filter_right"));
            }else{
                if(setting==2)p.text("=",81,y+5,INK);
                p.tip(10,y,70,20,tr("ic2.panel.nbt"+setting));
            }
        }
    }
    @Override protected void extractLabels(GuiGraphicsExtractor g){
        var p=new Panels(g,leftPos,topPos);
        if(editing>=0){values(p);return;}
        if(kind!=Handheld.Device.CROPS)p.fit(title.getString(),8,6,160,INK,true);
        switch(kind){
            case CROPS->analyze(p);
            case METER->meter(p);
            case FILTER->filters(p);
            case SCAN->results(p);
        }
    }
    @Override public boolean keyPressed(KeyEvent key){
        if(editing>=0){
            if(key.key()==KEY_ESCAPE){finish(false);return true;}
            if(key.key()==KEY_RETURN||key.key()==KEY_NUMPADENTER){finish(true);return true;}
            if(key.key()==KEY_TAB&&high.isVisible()){setFocused(low.isFocused()?high:low);return true;}
            var field=low.isFocused()?low:high.isFocused()?high:null;
            if(field!=null){field.keyPressed(key);return true;}
        }
        return super.keyPressed(key);
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        if(editing>=0){
            int delta=e.isRightMouse()?3:1;
            if(e.isLeftMouse()||e.isRightMouse()){
                if(isHovering(7,25,84,16,e.x(),e.y())){rule=(rule+delta)&3;moveInputs();return true;}
                if(rule>=2&&isHovering(60,43,16,16,e.x(),e.y())){op=(op+delta)&3;return true;}
                if(rule==3&&isHovering(100,43,16,16,e.x(),e.y())){op2=(op2+delta)&3;return true;}
                if(isHovering(7,62,54,16,e.x(),e.y())){finish(false);return true;}
                if(isHovering(115,62,54,16,e.x(),e.y())){finish(true);return true;}
            }
            return super.mouseClicked(e,twice);
        }
        if(kind==Handheld.Device.FILTER&&(e.isRightMouse()||e.isLeftMouse()))
            for(int i=0;i<2;i++)if(isHovering(e.isRightMouse()?10:81,18+22*i,e.isRightMouse()?84:13,20,e.x(),e.y())){edit(i);return true;}
        int n=-1;
        if(e.isLeftMouse()&&minecraft.gameMode!=null){
            if(kind==Handheld.Device.METER){
                for(int i=0;i<4;i++)if(isHovering(112+(i&1)*20,55+(i>>>1)*20,20,20,e.x(),e.y()))n=i;
                if(isHovering(26,111,58,13,e.x(),e.y()))n=4;
            }else if(kind==Handheld.Device.FILTER){
                for(int i=0;i<3;i++)if(isHovering(10,18+22*i,50,20,e.x(),e.y()))n=i;
            }
        }
        if(n>=0){minecraft.gameMode.handleInventoryButtonClick(menu.containerId,n);return true;}
        return super.mouseClicked(e,twice);
    }
}
