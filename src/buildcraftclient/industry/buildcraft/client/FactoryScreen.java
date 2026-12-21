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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.Fluids;
import industry.ic2.client.MachineScreen;

public class FactoryScreen extends AbstractContainerScreen<FactoryMenu> {
    private static final String[] ALLOW={"whitelist","blacklist","roundrobin"};
    private static final String[] PHASES={"inactive","active","warm","warm","overheat","active"};
    private static final Set<String> ENGINES=Set.of("stirling_engine","combustion_engine","rf_engine","mj_dynamo");
    private static final Set<String> TABLES=Set.of("assembly_table","integration_table","advanced_crafting_table");
    private static boolean engineOpen,tableOpen,workOpen;
    private ZonePanel zone;
    private final Ledger info;
    private final WorkshopPanel workshop=new WorkshopPanel();
    private net.minecraft.client.gui.components.EditBox planName;
    private final String id;
    private final Layout l;
    private final Readings data;
    private final boolean table,engine;
    static void register(){MachineScreen.register("buildcraft",(menu,inv,title)->switch(menu.key){
            case "buildcraft:autoworkbench","buildcraft:advanced_crafting_table"->new PatternScreen(menu,inv,title);
            default->new FactoryScreen(menu,inv,title);
        });}
    FactoryScreen(FactoryMenu menu,Inventory inv,Component name){
        super(menu,inv,name,menu.layout.w(),menu.layout.h());
        id=Identifier.parse(menu.key).getPath();l=menu.layout;data=menu.data;
        table=TABLES.contains(id);engine=ENGINES.contains(id);
        info=new Ledger(menu,id);
    }
    @Override protected void init(){
        super.init();
        if(id.equals("library"))workshop.init();
        if(id.equals("zone_planner")&&zone==null)zone=new ZonePanel(menu);
        if(id.equals("architect_table")){
            var old=planName;
            planName=new net.minecraft.client.gui.components.EditBox(font,leftPos+90,topPos+60,156,14,Component.translatable("buildcraft.blueprint.name"));
            planName.setMaxLength(64);
            if(old!=null)planName.setValue(old.getValue());
            else if(minecraft.level!=null&&minecraft.level.getBlockEntity(menu.pos) instanceof Architect a)planName.setValue(a.title());
            planName.setResponder(s->BlueprintClient.rename(menu.containerId,s));
            addRenderableWidget(planName);setInitialFocus(planName);
        }
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent key){
        if(planName!=null&&planName.isFocused()&&key.key()!=KEY_ESCAPE){
            if(key.key()==KEY_RETURN||key.key()==KEY_NUMPADENTER){planName.setFocused(false);return true;}
            planName.keyPressed(key);return true;
        }
        return super.keyPressed(key);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy){
        if(zone!=null&&zone.scroll(x-leftPos,y-topPos,dy))return true;
        if(id.equals("library")&&x-leftPos<166&&y-topPos<132)return workshop.scroll(dy);
        return super.mouseScrolled(x,y,dx,dy);
    }
    private int v(int i){return data.val(i);}
    private String amount(int i){return number(data.decimal(i));}
    private static String number(double n){
        if(!Double.isFinite(n))return "–";
        return java.math.BigDecimal.valueOf(n).setScale(3,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
    private void fluid(BCGui p,Layout.Element e){
        int index=e.n()-100,x=e.x(),y=e.y(),w=e.w(),h=e.h(),amount=data.amount(index),cap=data.capacity(index);
        var f=data.fluid(index);
        String fluid="";
        if(amount>0&&f!=null&&f!=Fluids.EMPTY){
            var model=minecraft.getModelManager().getFluidStateModelSet().get(f.defaultFluidState());
            int tint=f==Fluids.WATER?0xff3f76e4:model.fluidTintSource()==null?-1:model.fluidTintSource().color(f.defaultFluidState())|0xff000000;
            int units=(int)Math.ceil(h*ratio(amount,cap));
            var name=BuiltInRegistries.FLUID.getKey(f);
            boolean gas=Tank.gaseous(name.toString());
            int start=gas?y:y+h-units;
            p.g.enableScissor(x,start,x+w,start+units);
            for(int j=y;j<y+h;j+=16)p.g.blitSprite(GuiPipeline.TEXTURED,model.stillMaterial().sprite(),x,j,16,16,tint);
            p.g.disableScissor();
            fluid=tr(name.toLanguageKey("fluid"))+"  ";
        }
        if(id.equals("builder"))p.blit("builders/gui/builder_blueprint",x,y,0,54,w,h);
        else p.blit(l.bg(),x,y,176,0,w,h);
        if(!ClientOptions.hideFluid.get()||!fluid.isBlank())p.tip(x,y,w,h,fluid+ClientOptions.fluid(amount,cap));
    }
    private void decorations(BCGui p,Layout.Element e){
        int x=e.x(),y=e.y(),n=e.n();
        switch(e.key()){
            case "allow"->{
                String texture="transport/gui/pipe_emerald_button";
                p.blit(texture,x,y,(v(MODE)==n?3:p.over(x,y,18,18)?2:1)*18,0,18,18);
                p.blit(texture,x+1,y+1,19+18*n,19,16,16);
                p.tip(x,y,18,18,lang("tip.PipeItemsEmerald."+ALLOW[n]));
            }
            case "assembly"->{
                int state=v(DETAIL+n);
                if(state>0&&state<=3)p.blit(l.bg(),x,y,176,(state-1)*16,16,16);
            }
            case "recipes"->{if(v(B)>1)p.button(x,y,14,14,false,n==12?"<":">");}
            case "table"->{
                int h=(int)Math.ceil(70*ratio(data.decimal(I),data.decimal(K)));
                p.blit(l.bg(),x,y+70-h,e.u(),e.v()+70-h,4,h);
                if(!ClientOptions.hidePower.get())p.tip(x-1,y-1,6,72,Settings.number(data.decimal(I))+" / "+ClientOptions.energy(data.decimal(K)));
            }
            case "dye"->{
                p.blit(l.bg(),x,y,176,p.over(x,y,20,20)?20:0,20,20);
                int color=v(C+n);
                if(color<0)p.blit(l.bg(),x+2,y+2,176,40,16,16);
                else p.g.fill(x+2,y+2,x+18,y+18,0xff000000|PipeModel.LIGHT[color&15]);
                p.tip(x,y,20,20,color<0?tr("options.off"):dye(color));
                int sx=n<2?24:133;
                if((v(B)&1<<n)!=0)p.g.outline(sx,y+1,18,18,v(A)==n?0xffdcff76:0xff55945c);
            }
            case "vessel"->fluid(p,e);
        }
    }
    private void engine(BCGui p){
        if(id.equals("stirling_engine")){
            int height=(int)Math.ceil(14*ratio(v(BURN),v(FUEL)));
            if(height>0)p.blit(l.bg(),81,39-height,176,14-height,14,height+2);
            p.tip(80,24,16,16,v(BURN)+" / "+v(FUEL)+" t");
        }else if(!id.equals("combustion_engine")){
            int x=id.equals("rf_engine")?31:139;
            int h=(int)Math.ceil(60*ratio(v(G),10000));
            p.blit(l.bg(),x,78-h,176,60-h,6,h);
            p.tip(x-1,17,8,62,v(G)+" / 10000 RF");
            int icons=id.equals("rf_engine")?62:44;
            for(int i=0;i<2;i++){
                p.g.item(BuildCraft.stack(i==0?"iron_gear":"gold_gear"),icons+i*18,22);
                p.tip(icons+i*18,22,16,16,"+"+Settings.energy(i+2)+"/t");
            }
            p.fit(Settings.energy(data.decimal(H))+"/t",icons+36,26,38,INK,true);
        }
    }
    private void pattern(BCGui p){
        int length=(int)Math.ceil(23*ratio(v(PROGRESS),v(DURATION)));
        p.blit(l.bg(),90,47,176,0,length,10);
        p.tip(90,47,23,10,Settings.number(data.decimal(DETAIL+18))+" / "+Settings.energy(40));
        for(int i=0;i<9;i++){
            int x=8+i*18;var filter=menu.getSlot(i+20).getItem();var actual=menu.getSlot(i+11).getItem();
            if(!filter.isEmpty()){
                if(actual.isEmpty()){
                    p.g.item(filter,x,84);p.g.fill(x,84,x+16,100,0x998b8b8b);
                    p.tip(x,84,16,16,filter.getHoverName().getString());
                }else p.blit("lib/gui/misc_slots",x-1,83,ItemStack.isSameItemSameComponents(filter,actual)?54:72,0,18,18);
            }
        }
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics){
        super.extractBackground(graphics);
        graphics.pose().pushMatrix();graphics.pose().translate(leftPos,topPos);
        var p=new BCGui(graphics,leftPos,topPos);
        p.blit(l.bg().equals("transport/gui/filter")&&ClientOptions.blind.get()?l.bg()+"_cb":l.bg(),0,0,0,0,id.equals("builder")?176:l.w(),l.h());
        workshop.background(p,menu,id,title);
        if(zone!=null)zone.render(p,leftPos,topPos);
        if(engine)engine(p);
        if(id.equals("filler"))PlanPanel.draw(p,data,false);
        if(id.equals("autoworkbench"))pattern(p);
        if(id.equals("filtered_buffer")){
            for(int i=0;i<9;i++){
                var filter=menu.getSlot(i).getItem();
                if(filter.isEmpty())p.icon("transport/gui/empty_filtered_buffer_slot",8+18*i,27,16);
                if(filter.isEmpty()&&menu.getSlot(9+i).getItem().isEmpty())p.icon("transport/gui/nothing_filtered_buffer_slot",8+18*i,61,16);
            }
        }
        if(id.equals("diamond_wooden_transport_pipe")&&v(MODE)==2)
            p.blit(l.bg(),6+18*Math.clamp(v(A),0,8),16,176,0,20,20);
        for(var e:l.draw())decorations(p,e);
        graphics.pose().popMatrix();
        if(id.equals("replacer"))workshop.preview(graphics,menu,leftPos,topPos);
    }
    public List<net.minecraft.client.renderer.Rect2i> occupied(){
        List<net.minecraft.client.renderer.Rect2i> result=new ArrayList<>(5);
        info.occupied(leftPos,topPos,result);
        if(table||engine){
            boolean open=expanded()&&ledgerWidth()>55;
            result.add(new net.minecraft.client.renderer.Rect2i(leftPos+l.w()-2,topPos+8,
                open?ledgerWidth():24,open?91:24));
        }else if(id.equals("filler")){
            result.add(new net.minecraft.client.renderer.Rect2i(leftPos+174,topPos+8,workOpen?ledgerWidth():24,workOpen?75:24));
            result.add(new net.minecraft.client.renderer.Rect2i(leftPos-42,topPos+5,42,66));
        }
        return result;
    }
    private int ledgerWidth(){return Math.clamp(width-leftPos-l.w()-4,24,115);}
    private boolean expanded(){return engine?engineOpen:tableOpen;}
    private void ledger(BCGui p){
        boolean open=expanded()&&ledgerWidth()>55;
        int x=l.w()-2,y=8,w=open?ledgerWidth():24,h=open?91:24;
        int color=0xffd46c1f;
        p.g.fill(x,y,x+w-2,y+h,0xff291b13);
        p.g.fill(x,y+2,x+w,y+h-2,0xff291b13);
        p.g.fill(x,y+1,x+w-2,y+h-2,0xfff4a54b);
        p.g.fill(x,y+3,x+w-1,y+h-3,color);
        String sprite=table?v(PRODUCTION)>0?"active":"inactive":v(E)<=1&&data.flag(RUNNING)?"active":PHASES[Math.clamp(v(E),0,5)];
        var icon=BuildCraft.key("textures/block/lib/icons/engine_"+sprite+".png");
        p.g.blit(GuiPipeline.TEXTURED,icon,x+4,y+4,0,0,16,16,16,16);
        String[] labels=table?new String[]{"assemblyCurrentRequired","stored","assemblyRate"}:new String[]{"currentOutput","stored","heat"};
        String[] values=table?new String[]{ClientOptions.energy(data.decimal(K)),ClientOptions.energy(data.decimal(I)),ClientOptions.rate(v(PRODUCTION)/10d,false)}:
            new String[]{ClientOptions.rate(data.decimal(C),id.equals("mj_dynamo")),ClientOptions.energy(data.decimal(DETAIL+18)),amount(A)+" °C"};
        if(open){
            p.fit(lang("gui.power"),x+22,y+7,w-26,0xffffeeaa,false);
            for(int i=0;i<3;i++){
                p.fit(lang("gui."+labels[i]),x+5,y+23+21*i,w-9,0xfffff2cb,false);
                p.fit(values[i],x+5,y+33+21*i,w-9,0xff261600,false);
            }
        }else p.tip(x,y,w,h,lang("gui.power")+"  "+String.join(" · ",values));
    }
    @Override protected void extractLabels(GuiGraphicsExtractor graphics){
        var p=new BCGui(graphics,leftPos,topPos);
        if(l.title())p.fit(title.getString(),5,id.equals("integration_table")?10:5,l.w()-10,INK,true);
        if(l.py()>0&&l.title()&&!id.equals("filtered_buffer"))p.fit(tr("container.inventory"),7,l.py()-12,160,INK,false);
        if(id.equals("assembly_table")&&v(B)>1)p.fit((v(A)+1)+"/"+v(B),129,19,26,INK,true);
        if(engine||table)ledger(p);
        int start=engine||table?expanded()&&ledgerWidth()>55?101:34:id.equals("filler")?workOpen?86:34:8;
        info.render(p,width-leftPos-l.w()-3,leftPos-3,start,height-topPos-3);
        if(id.equals("filler"))PlanPanel.progress(p,data,workOpen,ledgerWidth());
    }
    @Override public void removed(){
        if(zone!=null){zone.close();zone=null;}
        super.removed();
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){
        if(zone!=null&&zone.drag(e.x()-leftPos,e.y()-topPos))return true;
        return super.mouseDragged(e,dx,dy);
    }
    @Override public boolean mouseReleased(MouseButtonEvent e){
        if(zone!=null&&zone.release(e.x()-leftPos,e.y()-topPos))return true;
        return super.mouseReleased(e);
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        if(info.click(e.x()-leftPos,e.y()-topPos))return true;
        if(zone!=null&&zone.click(e.x()-leftPos,e.y()-topPos,e.isLeftMouse()))return true;
        if(id.equals("library")&&workshop.click(menu,e.x()-leftPos,e.y()-topPos))return true;
        if(id.equals("filler")){
            if(e.x()>=leftPos+174&&e.x()<leftPos+174+(workOpen?ledgerWidth():24)
                    &&e.y()>=topPos+8&&e.y()<topPos+(workOpen?83:32)){workOpen=!workOpen;return true;}
            int event=PlanPanel.choose(e.x()-leftPos,e.y()-topPos,e.isLeftMouse(),false,data);
            if(event>=0&&minecraft.gameMode!=null)for(int i=0;i<menu.buttons.size();i++)if(menu.buttons.get(i).n()==event){
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId,i);return true;
            }
            if(e.x()>=leftPos-42&&e.x()<leftPos+176&&e.y()<topPos+71)return true;
        }
        if((engine||table)&&e.x()>=leftPos+l.w()-2&&e.x()<leftPos+l.w()+(expanded()?ledgerWidth():24)
                &&e.y()>=topPos+8&&e.y()<topPos+(expanded()?99:32)){
            if(engine)engineOpen=!engineOpen;else tableOpen=!tableOpen;
            return true;
        }
        if(minecraft.gameMode!=null)for(int i=0;i<menu.buttons.size();i++){
            var b=menu.buttons.get(i);
            if(!isHovering(b.x(),b.y(),b.w(),b.h(),e.x(),e.y()))continue;
            if(b.key().equals("recipes")&&v(B)<=1||e.isLeftMouse()==b.key().endsWith("_rev"))continue;
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId,i);return true;
        }
        return super.mouseClicked(e,twice);
    }
}
