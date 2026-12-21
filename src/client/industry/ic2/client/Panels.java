package industry.ic2.client;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.*;
import net.minecraft.core.registries.BuiltInRegistries;
import industry.ic2.*;
import static industry.ic2.Readings.*;

/** The legacy artwork uses 256 x 256 source coordinates. Keep the texture regions in one place. */
public class Panels {
    public static final int INK=0xff404040,GREEN=0xff20eb3e,RED=0xffe05532;
    static final Identifier COMMON=texture("common");
    static final Map<String,Identifier> textures=new HashMap<>();
    static Identifier texture(String name){
        if(name.contains(":"))return Identifier.parse(name);
        return Identifier.fromNamespaceAndPath("ic2","textures/gui/"+name+".png");
    }
    static Identifier tex(String name){return textures.computeIfAbsent(name,Panels::texture);}
    public static String tr(String key,Object... values){return Component.translatable(key,values).getString();}
    public static double ratio(double now,double max){return max>0?Math.clamp(now/max,0d,1d):0;}
    public final GuiGraphicsExtractor g;
    public final Font font;
    public final int left,top;
    final Minecraft mc;
    public Panels(GuiGraphicsExtractor graphics,int left,int top){
        this.left=left;this.top=top;this.g=graphics;
        mc=Minecraft.getInstance();font=mc.font;
    }
    public void image(Identifier tex,int x,int y,int u,int v,int w,int h){
        if(w>0&&h>0)g.blit(GuiPipeline.TEXTURED,tex,x,y,u,v,w,h,256,256);
    }
    void common(int x,int y,int u,int v,int w,int h){image(COMMON,x,y,u,v,w,h);}
    public void panel(int width,int height){
        for(int y=-16;y<height+16;){
            int h=y<0||y==height-16?32:Math.min(32,height-16-y);
            int v=y<0?0:y==height-16?64:32;
            for(int x=-16;x<width+16;){
                int w=x<0||x==width-16?32:Math.min(32,width-16-x);
                common(x,y,x<0?0:x==width-16?64:32,v,w,h);
                x+=w;
            }
            y+=h;
        }
    }
    public void slot(int x,int y,int style){
        if(style==26)common(x-5,y-5,99,35,26,26);
        else if(style==18)common(x-1,y-1,103,7,18,18);
    }
    public void player(int x,int y,int delta){
        for(int row=0;row<4;row++)for(int col=0;col<9;col++)slot(x+18*col,y+(row<3?18*row:delta),18);
    }
    public boolean over(int x,int y,int w,int h){
        int mx=g.mouseX()-left,my=g.mouseY()-top;
        return mx>=x&&mx<x+w&&my>=y&&my<y+h;
    }
    public void tip(int x,int y,int w,int h,String label){
        if(!label.isEmpty()&&over(x,y,w,h))g.setTooltipForNextFrame(Component.literal(label),g.mouseX(),g.mouseY());
    }
    public void text(String s,int x,int y,int color){g.text(font,s,x,y,color,false);}
    public void fit(String s,int x,int y,int width,int color,boolean center){
        if(s.isEmpty()||width<=0)return;
        int w=font.width(s);
        if(w>width){
            float scale=Math.max(.65f,width/(float)w);
            if(width/scale<w){tip(x,y,width,10,s);s=font.plainSubstrByWidth(s,(int)(width/scale)-font.width("…"))+"…";}
            g.pose().pushMatrix();g.pose().translate(x,y+(1-scale)*4).scale(scale,scale);
            text(s,0,0,color);g.pose().popMatrix();
        }else text(s,center?x+(width-w)/2:x,y,color);
    }
    public void button(int x,int y,int width,int height,boolean down,String label){
        boolean over=over(x,y,width,height);
        g.fill(x,y,x+width,y+height,over?0xffffffff:0xff363636);
        g.fill(x+1,y+1,x+width-1,y+height-1,down?0xff393939:0xffd5d5d5);
        g.fill(x+2,y+2,x+width-1,y+height-1,down?0xff888888:0xff555555);
        g.fill(x+2,y+2,x+width-2,y+height-2,down?0xff48604a:over?0xff8389a1:0xff777777);
        fit(label,x+2,y+(height-8)/2,width-4,0xffffffff,true);
    }
    record Meter(int u,int v,int w,int h,boolean up,int[] bg,String texture){
        Meter(int u,int v,int w,int h,boolean up,int... bg){this(u,v,w,h,up,bg,"common");}
        Meter(String tex,int u,int v,int w,int h,boolean up,int... bg){this(u,v,w,h,up,bg,tex);}
    }
    private static final Map<String,Meter> GAUGES=Map.ofEntries(
        Map.entry("bar",new Meter(132,43,24,9,false,-4,-11,32,32,128,0)),
        Map.entry("bolt",new Meter(116,65,7,13,true,-4,-1,16,16,96,64)),
        Map.entry("fuel",new Meter(112,80,13,13,true,0,0,16,16,96,80)),
        Map.entry("bucket",new Meter(110,111,14,16,true,0,0,14,16,96,111)),
        Map.entry("progresswind",new Meter(242,91,13,13,true,0,0,13,13,242,63)),
        Map.entry("progressarrow",new Meter(165,16,22,15,false,-5,0,32,16,160,0)),
        Map.entry("progresscrush",new Meter(165,52,21,11,false,-5,-3,32,16,160,32)),
        Map.entry("progresstriangle",new Meter(165,80,22,15,false,-5,0,32,16,160,64)),
        Map.entry("progressdrop",new Meter(165,112,22,15,false,-5,0,32,16,160,96)),
        Map.entry("progressrecycler",new Meter(133,80,18,15,false,-5,0,32,16,128,64)),
        Map.entry("progressmetalformer",new Meter(200,19,46,9,false,-8,-3,64,16,192,0)),
        Map.entry("progresscentrifuge",new Meter(252,33,3,28,true,-1,-1,5,30,246,32)),
        Map.entry("heatcentrifuge",new Meter(225,54,20,4,false,-1,-1,22,6,224,47)),
        Map.entry("heatnuclearreactor",new Meter("guinuclearreactor",0,243,100,13,false)),
        Map.entry("heatsteamgenerator",new Meter("guisteamgenerator",177,1,7,76,true)),
        Map.entry("calcificationsteamgenerator",new Meter("guisteamgenerator",187,1,7,58,true)),
        Map.entry("progresscondenser",new Meter("guicondenser",1,185,82,7,false)),
        Map.entry("heatfermenter",new Meter("guifermenter",177,10,40,3,false)),
        Map.entry("progressfermenter",new Meter("guifermenter",177,1,40,7,false)),
        Map.entry("progressorewasher",new Meter("guiorewashingplant",177,118,18,18,false,-1,-1,20,19,102,38)),
        Map.entry("progresslongarrow",new Meter("gui_canner_classic",176,15,34,13,false,0,0,34,13,74,36)),
        Map.entry("progressblockcutter",new Meter("guiblockcutter",176,15,46,17,false,0,0,46,17,55,33)));
    public static net.minecraft.client.renderer.Rect2i indicator(Layout.Element e){
        var m=GAUGES.get(e.key());
        return m==null?null:new net.minecraft.client.renderer.Rect2i(e.x(),e.y(),m.w(),m.h());
    }
    void gauge(Layout.Element e,Readings d){
        int x=e.x(),y=e.y();String key=e.key();var m=GAUGES.get(key);
        if(m==null)return;
        var id=tex(m.texture);
        int[] b=m.bg;
        if(b.length==6)image(id,x+b[0],y+b[1],b[4],b[5],b[2],b[3]);
        int now=d.val(PROGRESS),max=d.val(DURATION);
        String unit=" t";
        switch(key){
            case "bar","bolt"->{now=d.val(ENERGY);max=d.val(CAPACITY);unit=" EU";}
            case "fuel","bucket"->{now=d.val(BURN);max=d.val(FUEL);}
            case "progresswind"->{now=d.val(L);max=1000;}
            case "calcificationsteamgenerator"->{now=d.val(C);max=d.val(H);unit=" mB";}
            case "heatcentrifuge","heatfermenter","heatnuclearreactor","heatsteamgenerator"->{now=d.val(HEAT);max=d.val(TARGET);unit=" HU";}
        }
        double pct=ratio(now,max);
        int w=m.up?m.w:(int)Math.round(m.w*pct),h=m.up?(int)Math.round(m.h*pct):m.h;
        image(id,x,y+m.h-h,m.u,m.v+m.h-h,w,h);
        String label=key.equals("heatsteamgenerator")?now/100f+" °C":now+" / "+max+unit;
        if(key.equals("progresswind"))label=d.val(K)/1000f+" EU/t";
        if(max>0)tip(x-1,y-1,m.w+2,m.h+2,label);
    }
    void tank(Layout.Element e,Readings d){
        int i=e.n(),x=e.x(),y=e.y(),w=e.w(),h=e.h(),amount=d.amount(i),capacity=d.capacity(i);
        boolean normal=e.key().equals("normal"),slot=e.key().equals("slot"),reactor=e.key().equals("core");
        if(reactor&&!d.flag(B))return;
        if(normal)common(x,y,amount>0?6:70,100,w,h);
        if(slot)slot(x+1,y+1,18);
        int inset=normal?4:slot?1:0;
        int width=w-inset*2,height=h-inset*2;
        String label="";
        if(amount>0&&capacity>0){
            Fluid f=d.fluid(i);
            if(f!=null&&f!=Fluids.EMPTY){
                var model=mc.getModelManager().getFluidStateModelSet().get(f.defaultFluidState());
                int tint=f==Fluids.WATER?0xff3f76e4:0xffffffff;
                var sprite=model.stillMaterial().sprite();
                int filled=slot?height:Math.max(1,(int)Math.round(height*ratio(amount,capacity)));
                int start=y+h-inset-filled;
                g.enableScissor(x+inset,start,x+w-inset,y+h-inset);
                for(int yy=y+h-inset-16;yy>=start-15;yy-=16)for(int xx=x+inset;xx<x+w-inset;xx+=16)
                    g.blitSprite(GuiPipeline.TEXTURED,sprite,xx,yy,16,16,tint);
                g.disableScissor();
                label=tr(BuiltInRegistries.FLUID.getKey(f).toLanguageKey("fluid"))+"  ";
            }
            if(normal||reactor)common(x+inset-4,y+inset-4,38,100,20,55);
        }
        tip(x,y,w,h,label+amount+" / "+capacity+" mB");
    }
}
