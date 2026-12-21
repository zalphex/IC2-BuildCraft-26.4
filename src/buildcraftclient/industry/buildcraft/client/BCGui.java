package industry.buildcraft.client;

import java.util.*;
import industry.buildcraft.*;
import industry.ic2.client.Panels;
import net.minecraft.client.gui.*;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;

final class BCGui extends Panels {
    private static final Map<String,Identifier> textures=new HashMap<>();
    static Identifier asset(String id){return textures.computeIfAbsent(id,k->BuildCraft.key("textures/legacy/"+k+".png"));}
    static String lang(String key,Object... values){return tr("legacy.buildcraft."+key,values);}
    static String dye(int n){return ClientOptions.dye(n,tr("color.minecraft."+DyeColor.byId(n&15).getName()));}
    static String side(Direction dir){return ClientOptions.direction(dir,tr("ic2.panel."+dir.getName()));}
    BCGui(GuiGraphicsExtractor g,int left,int top){super(g,left,top);}
    void blit(String tex,int x,int y,int u,int v,int w,int h){image(asset(tex),x,y,u,v,w,h);}
    void icon(String path,int x,int y,int size){
        if(!path.isEmpty())g.blit(GuiPipeline.TEXTURED,asset(path),x,y,0,0,size,size,size,size);
    }
    void tray(int x,int y,int style){blit("silicon/gui/gate_interface",x,y,176,72+18*style,18,18);}
    void well(int x,int y){
        g.fill(x,y,x+18,y+18,-1);
        g.fill(x,y,x+17,y+17,0xff373737);
        g.fill(x+1,y+1,x+17,y+17,0xff8b8b8b);
    }
    void glow(int x,int y,int color){g.fill(x+1,y+1,x+17,y+17,color);}
    void tint(int x,int y,int dye){
        well(x,y);
        if(dye>=0)glow(x,y,0xff000000|PipeModel.LIGHT[dye&15]);
    }
    void arrow(int x,int y,Direction d){
        icon("core/triggers/trigger_dir_"+d.getName(),x,y,16);
    }
    void hover(int x,int y,String label){
        if(over(x,y,18,18)){
            glow(x,y,0x55ffffff);tip(x,y,18,18,label);
        }
    }
}
