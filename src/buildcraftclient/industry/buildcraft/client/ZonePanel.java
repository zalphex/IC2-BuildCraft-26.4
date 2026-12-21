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

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent;

/** The map and its selection use the same height buffer. Drag the map or hold a brush on the cursor. */
final class ZonePanel implements AutoCloseable {
    private static ZonePanel open;
    static void register(IEventBus bus){
        bus.addListener((RegisterClientPayloadHandlersEvent e)->e.register(ZoneMap.Tile.ID,(t,ctx)->{
            if(open!=null&&open.menu.containerId==t.menu())open.map.add(t);
        }));
        bus.addListener((RegisterClientPayloadHandlersEvent e)->e.register(ZoneMap.Overlay.ID,(m,ctx)->{
            if(open==null||open.menu.containerId!=m.menu()||m.layer()<0||m.layer()>=16)return;
            open.layers[m.layer()].patch(m.changes());
            open.map.dirty=true;
        }));
    }
    private final FactoryMenu menu;
    private final Relief map;
    private final Zone[] layers=new Zone[16];
    private int cx=Integer.MIN_VALUE,cz=Integer.MIN_VALUE,previous=-2,cap;
    private double velocity,startX,startZ,mx,my;
    private long clock;
    private BlockPos first,last,preview;
    private boolean pan,add;
    ZonePanel(FactoryMenu menu){
        this.menu=menu;map=new Relief(menu.pos);Arrays.setAll(layers,i->new Zone());open=this;request();
    }
    private void request(){
        var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;
        int x=(int)Math.floor(map.x),z=(int)Math.floor(map.z);
        int height=ZoneMap.ceiling(mc.level,mc.player.blockPosition());
        if(cx==x>>4&&cz==z>>4&&height==cap)return;
        if(height!=cap)map.closeMap();
        cap=height;cx=x>>4;cz=z>>4;map.trim(cx,cz);
        ClientPacketDistributor.sendToServer(new ZoneMap.Input(menu.containerId,0,x,z,0,0));
    }
    @Override public void close(){if(open==this)open=null;map.close();}
    private static boolean inside(double x,double y){return x>=8&&x<221&&y>=9&&y<109;}
    boolean click(double x,double y,boolean left){
        if(!inside(x,y))return false;
        int shade=Brush.shade(menu.getCarried());
        if(shade>=0){first=last=map.pick(x-8,y-9);add=left;map.dirty=true;}
        else if(menu.getCarried().isEmpty()){
            pan=true;startX=map.x;startZ=map.z;mx=x;my=y;
        }
        return true;
    }
    boolean drag(double x,double y){
        if(pan){
            map.x=startX-(x-mx)*.3;map.z=startZ-(y-my)*.3;map.dirty=true;request();return true;
        }
        if(first==null)return false;
        var hit=map.pick(x-8,y-9);
        if(hit!=null&&!hit.equals(last)){last=hit;map.dirty=true;}
        return true;
    }
    boolean release(double x,double y){
        if(pan){pan=false;return true;}
        if(first==null)return false;
        drag(x,y);
        if(last!=null&&Brush.shade(menu.getCarried())>=0){
            int x1=last.getX(),z1=last.getZ();if(x1==first.getX())x1++;if(z1==first.getZ())z1++;
            ClientPacketDistributor.sendToServer(new ZoneMap.Input(menu.containerId,add?1:-1,first.getX(),first.getZ(),x1,z1));
        }
        first=last=null;map.dirty=true;return true;
    }
    boolean scroll(double x,double y,double amount){
        if(!inside(x,y))return false;
        velocity-=amount*4;return true;
    }
    void render(BCGui p,int left,int top){
        var mc=Minecraft.getInstance();
        if(mc.level==null||!(mc.level.getBlockEntity(menu.pos) instanceof ZonePlanner zone))return;
        int shade=Brush.shade(menu.getCarried());
        if(previous!=shade){previous=shade;map.dirty=true;}
        if(clock!=mc.level.getGameTime()){
            clock=mc.level.getGameTime();
            if(Math.abs(velocity)>=.03){map.camera+=velocity;velocity*=.7;map.dirty=true;}
            int y=map.height((int)Math.floor(map.x),(int)Math.floor(map.z));
            double limit=y==Short.MIN_VALUE?mc.level.getMinY()+10:y+10;
            var bounded=Math.clamp(map.camera,limit,mc.level.getMaxY()+120.0);
            if(map.camera!=bounded){map.camera=bounded;map.dirty=true;}
            if(clock%20==0)request();
        }
        map.render(menu.pos,layers,shade,first,last,add);map.draw(p.g,8,9);
        var hit=map.pick(p.g.mouseX()-left-8,p.g.mouseY()-top-9);
        if(hit!=null){
            map.highlight(p.g,hit,8,9);
            p.fit("X "+hit.getX()+"  Y "+hit.getY()+"  Z "+hit.getZ(),105,129,142,INK,true);
        }
        if(shade>=0)p.fit(dye(shade)+" × "+menu.data.val(DETAIL+shade),93,113,130,INK,false);
        var d=menu.data;
        p.blit(menu.layout.bg(),44,128,9,228,(int)(28*ratio(d.val(A),200)),9);
        p.blit(menu.layout.bg(),236,45,0,228,9,(int)(28*ratio(d.val(B),200)));
        p.tip(8,9,213,100,hit!=null?"":tr("buildcraft.zone.map"));
        if(p.over(9,112,80,10)||p.over(91,112,125,10))p.tip(9,112,207,10,tr("buildcraft.zone.usage"));
        p.tip(44,125,28,16,tr("buildcraft.zone.read"));
        p.tip(230,44,18,29,tr("buildcraft.zone.write"));
    }
}
