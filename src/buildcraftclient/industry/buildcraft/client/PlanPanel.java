package industry.buildcraft.client;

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

final class PlanPanel {
    private static final String SHEET="builders/gui/filler";
    private static String label(ShapePlan.Parameter p,int i){
        var icon=p.icons.get(i);
        return switch(p){
            case UP -> lang("direction."+(i==0?"up":"down"));
            case CENTER -> lang("direction.center."+icon.substring(7));
            case SIDE -> lang("direction."+List.of("east","south","west","north").get(i));
            case AXIS -> icon.substring(5).toUpperCase(Locale.ROOT);
            case HOLLOW -> lang("fillerpattern.parameter."+(i==0?"filled":icon));
            case TURN -> (90*i)+"°";
            case FACE -> lang("direction."+icon.substring(5));
        };
    }
    private static void toggle(BCGui p,int x,int u,boolean value,String name){
        p.blit(SHEET,x,40,u+(value?16:0),p.over(x,40,16,16)?16:0,16,16);
        p.tip(x,40,16,16,lang("tip.filler."+name+"."+(value?"on":"off")));
    }
    private static int sx(int i){return -39+i%2*18;}
    private static int sy(int i,boolean planner){return (planner?-50:4)+18*(i/2);}
    static void draw(BCGui p,Readings data,boolean planner){
        var plan=ShapePlan.decode(data.val(planner?0:K));
        var selected=plan.kind();int pos=planner?1:E;
        boolean locked=!planner&&data.flag(L);
        int start=sy(0,planner);
        p.g.fill(-41,start-2,-1,start+182,0xff353535);
        p.g.fill(-40,start-1,-2,start+181,0xffbababa);
        for(var kind:ShapePlan.Kind.values()){
            int x=sx(kind.ordinal()),y=sy(kind.ordinal(),planner);
            p.well(x,y);
            if(kind==selected)p.glow(x,y,0xff60ae47);
            p.icon(kind.icon(),x+1,y+1,16);p.hover(x,y,kind.title().getString());
        }
        p.icon(selected.icon(),12,32,32);p.tip(12,32,32,32,selected.title().getString());
        for(int i=0;i<selected.options().size();i++){
            int n=plan.parameter(i);var parameter=selected.options().get(i);int x=53+18*i;
            p.icon(parameter.icon(n),x+1,40,16);p.hover(x,39,label(parameter,n));
        }
        toggle(p,152,224,plan.inverted(),"invert");
        p.fit(selected.title().getString(),50,22,116,INK,true);
        p.fit(data.val(pos)+" × "+data.val(pos+1)+" × "+data.val(pos+2),50,61,116,INK,true);
        if(planner)return;
        toggle(p,130,192,data.flag(A),"excavate");
        p.fit(lang("gui.filling.resources"),7,74,158,INK,false);
        if(locked)p.g.blit(GuiPipeline.TEXTURED,BuildCraft.key("textures/block/lib/icons/lock.png"),12,15,0,0,16,16,16,16);
        if(data.val(H)==1||data.val(H)==3)p.icon("core/triggers/action_machinecontrol_"+(data.val(H)==1?"off":"loop"),30,15,16);
    }
    static void progress(BCGui p,Readings data,boolean expanded,int max){
        int w=expanded&&max>=52?Math.min(max,105):24,x=174,y=8,ht=w>24?75:24;
        p.g.fill(x,y,x+w-2,y+ht,0xff203820);
        p.g.fill(x,y+2,x+w,y+ht-2,0xff203820);
        p.g.fill(x,y+1,x+w-2,y+ht-2,0xffb0ef72);
        p.g.fill(x,y+3,x+w-1,y+ht-3,0xff6cd41f);
        p.g.item(new ItemStack(data.flag(D)?Items.EMERALD:Items.IRON_INGOT),x+4,y+4);
        if(w==24){
            p.tip(x,y,24,24,lang("gui.leftToBreak")+" "+data.val(B)+" · "+lang("gui.leftToPlace")+" "+data.val(C));return;
        }
        p.fit(lang("gui.progress"),x+21,y+7,w-26,0xff204510,false);
        for(int i=0;i<2;i++){
            int pos=y+22+18*i;
            p.g.item(new ItemStack(i==0?Items.IRON_PICKAXE:Items.BRICKS),x+4,pos);
            p.fit(Integer.toString(data.val(i==0?B:C)),x+24,pos+4,w-27,0xff203515,false);
            p.tip(x,pos,w,18,lang(i==0?"gui.leftToBreak":"gui.leftToPlace"));
        }
        p.fit(industry.buildcraft.Settings.energy(data.decimal(DETAIL+18)),x+5,y+59,w-8,0xff203515,false);
    }
    static int choose(double x,double y,boolean forward,boolean planner,Readings data){
        if(!planner&&x>=130&&x<146&&y>=40&&y<56)return 60;
        if(!planner&&data.flag(L))return -1;
        if(x>=152&&x<168&&y>=40&&y<56)return 26;
        var kind=ShapePlan.decode(data.val(planner?0:K)).kind();
        if(x>=12&&x<44&&y>=32&&y<64)return Math.floorMod(kind.ordinal()+(forward?1:-1),ShapePlan.Kind.values().length);
        for(int i=0;i<kind.options().size();i++)if(x>=53+i*18&&x<71+i*18&&y>=39&&y<57)return 20+2*i+(forward?0:1);
        for(int i=0;i<ShapePlan.Kind.values().length;i++)
            if(x>=sx(i)&&x<sx(i)+18&&y>=sy(i,planner)&&y<sy(i,planner)+18)return i;
        return -1;
    }
    static final class Planner extends AbstractContainerScreen<PlannerMenu> {
        Planner(PlannerMenu menu,Inventory inv,Component name){super(menu,inv,name,176,81);}
        @Override public void extractBackground(GuiGraphicsExtractor graphics){
            super.extractBackground(graphics);graphics.pose().pushMatrix();graphics.pose().translate(leftPos,topPos);
            var p=new BCGui(graphics,leftPos,topPos);
            p.blit("builders/gui/filler_planner",0,0,0,0,176,81);
            draw(p,menu.data,true);graphics.pose().popMatrix();
        }
        @Override protected void extractLabels(GuiGraphicsExtractor graphics){
            new BCGui(graphics,leftPos,topPos).fit(title.getString(),5,6,166,INK,true);
        }
        @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
            int event=choose(e.x()-leftPos,e.y()-topPos,e.isLeftMouse(),true,menu.data);
            if(event>=0&&minecraft.gameMode!=null){minecraft.gameMode.handleInventoryButtonClick(menu.containerId,event);return true;}
            return super.mouseClicked(e,twice);
        }
    }
}
