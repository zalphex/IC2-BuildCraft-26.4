package industry.buildcraft.client;

import java.util.*;
import industry.buildcraft.BuildCraft;
import industry.ic2.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import static industry.buildcraft.client.BCGui.*;

/** Ownership and contextual help tabs. Hovering a different region replaces the explanation. */
final class Ledger {
    private static boolean ownerOpen,helpOpen;
    private static final Identifier HELP=BuildCraft.key("textures/block/lib/icons/help.png");
    private static final Identifier SPLIT=BuildCraft.key("textures/block/lib/icons/help_split.png");
    private record Region(int x,int y,int w,int h,String key){}
    private final List<Region> regions=new ArrayList<>();
    private final String id;
    private final FactoryMenu menu;
    private final boolean ownership,rightHelp;
    private Region chosen;
    private int ownerY,ownerW,ownerH,hx,hy,hw,hh;
    private String viewed;
    private int lineWidth;
    private List<net.minecraft.util.FormattedCharSequence> lines=List.of();
    Ledger(FactoryMenu menu,String id){
        this.id=id;this.menu=menu;
        ownership=!id.endsWith("_pipe");
        rightHelp=id.equals("autoworkbench")||id.equals("advanced_crafting_table");
        if(id.equals("stirling_engine"))add(80,24,16,16,"flame");
        if(id.equals("rf_engine")||id.equals("mj_dynamo"))add(id.equals("rf_engine")?31:139,18,6,60,"rf");
        if(id.equals("filler"))add(5,5,165,32,"shape");
        for(var e:menu.layout.draw()){
            String key=switch(e.key()){
                case "vessel"->id.equals("combustion_engine")?switch(e.n()){case 100->"petrol";case 101->"coolant";default->"residue";}:"vessel";
                case "table"->"laser";
                case "allow","dye"->e.key();
                case "excavate"->"dig";
                case "bill"->"bill";
                default->"";
            };
            if(!key.isEmpty())add(e.x(),e.y(),e.w(),e.h(),key);
        }
        for(var cell:menu.layout.slots()){
            int i=cell.i();
            String key=switch(id){
                case "stirling_engine"->"fuel";
                case "rf_engine","mj_dynamo"->"gear";
                case "chute"->"chute";
                case "filtered_buffer"->cell.display()?"filter":"filter_slot";
                case "diamond_transport_pipe","diamond_fluid_pipe"->"pipe_filter";
                case "diamond_wooden_transport_pipe","diamond_wooden_fluid_pipe","emzuli_transport_pipe"->"filter";
                case "assembly_table"->cell.display()?"assembly":"input";
                case "integration_table"->cell.display()?"preview":i==9?"output":"input";
                case "autoworkbench","advanced_crafting_table"->cell.kind().equals("ghost")?"grid":cell.display()?"preview":
                    i>=(id.equals("autoworkbench")?9:15)?"output":"input";
                case "architect_table"->i==0?"scan":"output";
                case "builder"->cell.display()?"bill":i==0?"card":"input";
                case "replacer"->i==0?"card":"replace";
                case "library"->"archive";
                case "zone_planner"->i<16?"palette":i<19?"read":"write";
                default->"input";
            };
            if(cell.x()>=0)add(cell.x(),cell.y(),16,16,key);
        }
    }
    void occupied(int left,int top,List<net.minecraft.client.renderer.Rect2i> areas){
        if(ownership&&ownerW>0)areas.add(new net.minecraft.client.renderer.Rect2i(
            left+menu.layout.w()-2,top+ownerY,ownerW,ownerH));
        if(hw>0&&hh>0)areas.add(new net.minecraft.client.renderer.Rect2i(left+hx,top+hy,hw,hh));
    }
    private void add(int x,int y,int w,int h,String key){
        regions.add(new Region(x-1,y-1,w+2,h+2,key));
    }
    private static String text(String key){return tr("buildcraft.ledger."+key);}
    private static void box(BCGui p,int x,int y,int w,int h,int fill){
        p.g.fill(x,y+2,x+w,y+h-2,0xff1a1519);
        p.g.fill(x+2,y,x+w-2,y+h,0xff1a1519);
        p.g.fill(x+1,y+2,x+w-1,y+h-2,0xffac99b7);
        p.g.fill(x+2,y+1,x+w-2,y+h-3,-1);
        p.g.fill(x+2,y+3,x+w-3,y+h-3,fill);
    }
    private static void mark(BCGui p,Region r,boolean hover,boolean picked){
        int u=hover?8:0,v=picked?8:0;
        int color=hover?0xffffffff:picked?0xff80fc9f:0xffaeb9fd;
        for(int i=0;i<3;i++)for(int j=0;j<3;j++){
            if(i==1&&j==1)continue;
            int x=i==0?0:i==1?2:r.w-2,y=j==0?0:j==1?2:r.h-2;
            int w=i==1?r.w-4:2,h=j==1?r.h-4:2;
            p.g.blit(GuiPipeline.TEXTURED,SPLIT,r.x+x,r.y+y,u+(i==2?6:i*2),v+(j==2?6:j*2),w,h,i==1?4:2,j==1?4:2,16,16,color);
        }
    }
    void render(BCGui p,int availableRight,int availableLeft,int startY,int maxY){
        int attachment=menu.layout.w()-2;
        ownerY=startY;
        if(ownership){
            String name=menu.owner.isBlank()?text("none"):menu.owner;
            String title=lang("gui.ledger.ownership");
            ownerW=ownerOpen&&availableRight>=68?Math.min(126,availableRight):24;
            ownerH=ownerW>24?41:24;
            box(p,attachment,startY,ownerW,ownerH,0xffe0f0ff);
            var connection=Minecraft.getInstance().getConnection();
            var info=connection==null||menu.owner.isBlank()?null:connection.getPlayerInfo(menu.owner);
            PlayerFaceExtractor.extractRenderState(p.g,info==null?DefaultPlayerSkin.getDefaultSkin():info.getSkin(),attachment+4,startY+4,16);
            if(ownerW>24){
                p.fit(title,attachment+22,startY+7,ownerW-26,INK,false);
                p.fit(name,attachment+5,startY+25,ownerW-10,INK,false);
            }else p.tip(attachment,startY,24,24,title+"  "+name);
        }
        if(regions.isEmpty())return;
        int room=rightHelp?availableRight:availableLeft;
        boolean expanded=helpOpen&&room>=74;
        hw=expanded?Math.min(room,138):24;
        hx=rightHelp?attachment:2-hw;
        hy=rightHelp?startY+ownerH+2:id.equals("filler")?78:8;
        String help=lang("gui.ledger.help");
        if(helpOpen){
            Region hovered=null;
            for(var r:regions)if(p.over(r.x,r.y,r.w,r.h)){hovered=r;chosen=r;break;}
            for(var r:regions)mark(p,r,r==hovered,r==chosen);
        }
        String title=chosen==null?help:text(chosen.key+".title");
        String desc=chosen==null?text("pick"):text(chosen.key+".description");
        if(expanded&&(!desc.equals(viewed)||lineWidth!=hw-12)){
            lineWidth=hw-12;viewed=desc;
            lines=p.font.split(Component.literal(desc),lineWidth);
        }
        int count=Math.max(0,Math.min(lines.size(),(maxY-hy-28)/10));
        hh=expanded?29+count*10:24;
        box(p,hx,hy,hw,hh,0xffcc99ff);
        int iconX=rightHelp?hx+4:hx+hw-20;
        p.g.blit(GuiPipeline.TEXTURED,HELP,iconX,hy+4,0,0,16,16,16,16);
        if(expanded){
            p.fit(title,rightHelp?hx+23:hx+6,hy+7,hw-29,0xff251337,false);
            for(int j=0;j<count;j++)p.g.text(p.font,lines.get(j),hx+6,hy+23+10*j,0xff271d39,false);
            if(count<lines.size())p.tip(hx,hy,hw,hh,desc);
        }else p.tip(hx,hy,hw,hh,helpOpen?desc:help);
    }
    boolean click(double x,double y){
        int start=menu.layout.w()-2;
        if(ownership&&x>=start&&x<start+ownerW&&y>=ownerY&&y<ownerY+ownerH){
            ownerOpen=!ownerOpen;return true;
        }
        if(x>=hx&&x<hx+hw&&y>=hy&&y<hy+hh){
            helpOpen=!helpOpen;chosen=null;return true;
        }
        return false;
    }
}
