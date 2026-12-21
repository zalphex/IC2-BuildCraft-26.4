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


final class WorkshopPanel {
    private static String label(String key){return tr("buildcraft.blueprint."+key);}
    private static final int ROWS=12;
    private static void dimensions(BCGui p,Readings d,int x,int y,int width){
        if(d.val(E)==0)return;
        p.fit(d.val(E)+" × "+d.val(F)+" × "+d.val(G),x,y,width,INK,true);
    }
    private int scroll,revision;
    private long deleting;
    void init(){
        BlueprintClient.openLibrary();scroll=0;revision=BlueprintClient.revision();
    }
    boolean scroll(double amount){
        scroll=Math.clamp(scroll-(int)Math.signum(amount),0,Math.max(0,BlueprintClient.local.size()-ROWS));return true;
    }
    boolean click(FactoryMenu m,double x,double y){
        if(x>=7&&x<163&&y>=21&&y<131){
            int index=scroll+(int)(y-22)/9;
            if(index<BlueprintClient.local.size())BlueprintClient.select(m.containerId,BlueprintClient.local.get(index));
            else BlueprintClient.select(m.containerId,null);
            deleting=0;return true;
        }
        if(x>=174&&x<236&&y>=109&&y<129&&BlueprintClient.selected()!=null){
            if(System.nanoTime()<deleting){BlueprintClient.delete(m.containerId);deleting=0;}
            else deleting=System.nanoTime()+2_500_000_000L;
            return true;
        }
        return false;
    }
    private void library(BCGui p,FactoryMenu menu){
        if(revision!=BlueprintClient.revision()){revision=BlueprintClient.revision();scroll(0);}
        var d=menu.data;
        String t=menu.layout.bg();
        int n=(int)(22*ratio(d.val(A),50));p.blit(t,216-n,58,256-n,240,n,16);
        p.blit(t,194,79,234,224,(int)(22*ratio(d.val(B),50)),16);
        p.fit(label("library"),8,8,154,INK,true);
        p.fit(label("down"),171,43,69,INK,true);
        p.fit(label("up"),171,98,69,INK,true);
        p.tip(171,43,69,32,label("copy"));p.tip(171,77,69,20,label("write"));
        var selected=BlueprintClient.selected();boolean confirm=System.nanoTime()<deleting;
        for(int i=0;i<ROWS&&i+scroll<BlueprintClient.local.size();i++){
            var entry=BlueprintClient.local.get(scroll+i);
            int y=22+i*9;boolean chosen=selected!=null&&entry.key().equals(selected.key());
            if(chosen||p.over(8,y,154,9))p.g.fill(8,y,162,y+9,chosen?0xff555555:0xff737373);
            p.fit(entry.title().getString(),10,y+1,150,chosen?0xffffffa0:0xfff0f0f0,false);
            p.tip(8,y,154,9,entry.time()+" · "+entry.author());
        }
        if(BlueprintClient.local.size()>ROWS){
            int y=22+(int)(96*ratio(scroll,BlueprintClient.local.size()-ROWS));p.g.fill(163,y,166,y+12,0xff484848);
        }
        if(selected!=null){
            p.fit(selected.title().getString(),172,10,66,INK,true);p.fit(selected.author(),172,21,66,INK,true);
            p.button(174,109,62,18,confirm,label(confirm?"again":"delete"));
        }
        if(d.val(C)!=0)p.fit(label("failed"),169,32,70,0xff812110,true);
    }
    void background(BCGui p,FactoryMenu menu,String id,Component title){
        var d=menu.data;String tex=menu.layout.bg();
        switch(id){
            case "library"->library(p,menu);
            case "architect_table"->{
                int progress=(int)(24*ratio(d.val(PROGRESS),d.val(DURATION)));
                if(!menu.getSlot(1).getItem().isEmpty())progress=24;
                p.blit(tex,159,34,0,166,progress,17);
                p.fit(title.getString(),8,8,240,INK,true);
                p.fit(label("size"),10,31,76,INK,true);dimensions(p,d,10,44,76);
                p.fit(label("name"),8,63,76,INK,true);
                if(d.flag(B))p.fit(label("failed"),90,19,155,0xff912319,true);
            }
            case "builder"->{
                p.blit("builders/gui/builder_blueprint",169,0,169,0,87,222);
                p.fit(title.getString(),8,7,152,INK,true);
                if(d.val(DETAIL+1)<=1)p.fit(label("materials"),177,6,74,INK,true);
                else{
                    p.button(179,3,14,12,false,"<");p.button(234,3,14,12,false,">");
                    p.fit((d.val(DETAIL)+1)+"/"+d.val(DETAIL+1),194,5,39,INK,true);
                }
                p.button(7,23,16,16,d.flag(A),d.flag(A)?"✓":"–");
                p.tip(7,23,16,16,lang(d.flag(A)?"tile.architect.excavate":"tile.architect.noexcavate"));
                dimensions(p,d,96,23,73);
                if(d.val(L)>1)p.fit(label("route")+" "+(d.val(K)+1)+"/"+d.val(L),96,36,73,INK,true);
                p.fit(industry.buildcraft.Settings.energy(d.decimal(DETAIL+18)),6,47,70,INK,true);
                if(d.val(DETAIL+2)<0)p.fit(label("failed"),78,47,89,0xff971110,true);
                else if(d.flag(D))p.fit(label("complete"),78,47,89,0xff295823,true);
                else if(d.val(DETAIL+2)>0)p.fit("− "+d.val(B)+"   + "+d.val(C),78,47,89,INK,true);
                p.fit(tr("container.inventory"),7,129,160,INK,false);
                p.tip(78,47,89,10,label("excavate")+" "+d.val(B)+" · "+label("construct")+" "+d.val(C));
            }
            case "replacer"->{
                var s=menu.getSlot(0).getItem();var h=Card.header(s);
                if(h!=null)p.fit(h.title().getString(),30,118,138,INK,false);
                else p.fit(title.getString(),10,50,154,INK,true);
            }
        }
    }
    void preview(GuiGraphicsExtractor graphics,FactoryMenu menu,int x,int y){
        var s=menu.getSlot(0).getItem();if(Card.header(s)==null)return;
        var scene=BlueprintClient.view(s,menu.containerId,0);
        if(scene!=null)scene.draw(graphics,x+8,y+9,160,100);
    }
}
