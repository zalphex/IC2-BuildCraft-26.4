package industry.ic2.client;

import java.util.*;
import net.minecraft.client.gui.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.*;
import industry.ic2.*;
import static industry.ic2.Readings.*;
import static industry.ic2.client.Panels.*;

public final class MachineScreen extends AbstractContainerScreen<FactoryMenu> {
    @FunctionalInterface public interface Provider{
        AbstractContainerScreen<FactoryMenu> screen(FactoryMenu menu,Inventory inventory,Component title);
    }
    private static final Map<String,Provider> screens=new java.util.concurrent.ConcurrentHashMap<>();
    public static void register(String namespace,Provider provider){screens.put(namespace,provider);}
    public static AbstractContainerScreen<FactoryMenu> create(FactoryMenu menu,Inventory inventory,Component title){
        Provider provider=screens.get(Identifier.parse(menu.key).getNamespace());
        return provider!=null?provider.screen(menu,inventory,title):new MachineScreen(menu,inventory,title);
    }
    private PixelMap map;
    private long redrawAt;
    @Override public void removed(){
        if(map!=null){map.close();map=null;}
        super.removed();
    }
    private void terrain(Panels p,int x,int y){
        if(minecraft.level==null)return;
        long tick=minecraft.level.getGameTime();
        if(map==null||tick>=redrawAt){
            if(map==null)map=new PixelMap(144,144);
            var pos=new net.minecraft.core.BlockPos.MutableBlockPos();
            for(int z=0;z<9;z++)for(int col=0;col<9;col++){
                int cx=(menu.pos.getX()>>4)+col-4,cz=(menu.pos.getZ()>>4)+z-4;
                var chunk=minecraft.level.hasChunk(cx,cz)?minecraft.level.getChunk(cx,cz):null;
                for(int i=0;i<16;i++)for(int j=0;j<16;j++){
                    int rgb=0x303030;
                    if(chunk!=null){
                        int height=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,i,j);
                        for(int py=height;py>=chunk.getMinY();py--){
                            pos.set(cx*16+i,py,cz*16+j);
                            var color=chunk.getBlockState(pos).getMapColor(chunk,pos);
                            if(color.col!=0){rgb=color.col;break;}
                        }
                    }
                    map.pixel(16*col+i,16*z+j,0xff000000|rgb);
                }
            }
            map.update();redrawAt=tick+20;
        }
        map.draw(p.g,x,y,144,144);
    }
    private final Layout l;
    private final Readings d;
    private final String id;
    private static final String[] METAL={"Extruding","Rolling","Cutting"};
    private static final String[] CANNER={"BottleSolid","EmptyLiquid","BottleLiquid","EnrichLiquid"};
    private static final String[] SCAN={"idle","info1","info4","info6","info2","info3","info7","info8"};
    private static final int[] COSTS={-100000,-10000,-1000,-100,100000,10000,1000,100};
    private static final String[] DIR={"down","up","north","south","west","east"};

    public MachineScreen(FactoryMenu menu,Inventory inv,Component name){
        super(menu,inv,name,menu.layout.w(),menu.layout.h());
        this.l=menu.layout;this.d=menu.data;
        this.id=menu.key.startsWith("ic2:")?menu.key.substring(4):menu.key;
    }
    private int v(int i){return d.val(i);}
    private int mode(){return v(MODE);}
    private int percent(int a,int b){return (int)(ratio(v(a),v(b))*100);}
    private int pixels(int length){return (int)Math.round(length*ratio(v(PROGRESS),v(DURATION)));}
    private static String volume(double value){
        return java.math.BigDecimal.valueOf(value*1000).round(new java.math.MathContext(6)).stripTrailingZeros().toPlainString()+" mB";
    }
    private String experienceTip(){
        double xp=d.decimal(DETAIL);
        if(!Double.isFinite(xp)||xp==v(XP))return v(XP)+" XP";
        return "≈ "+java.math.BigDecimal.valueOf(xp).round(new java.math.MathContext(7)).stripTrailingZeros().toPlainString()+" XP";
    }
    private static int packet(int tier){return tier>=14?Integer.MAX_VALUE:8<<Math.max(0,2*tier);}
    private Identifier background(){return tex(id.equals("nuclear_reactor")&&d.flag(B)?"guinuclearreactorfluid":l.bg());}
    @Override public void extractBackground(GuiGraphicsExtractor graphics){
        super.extractBackground(graphics);
        graphics.pose().pushMatrix();graphics.pose().translate(leftPos,topPos);
        var p=new Panels(graphics,leftPos,topPos);
        if(l.bg().equals("common")){
            p.panel(l.w(),l.h());if(l.py()>=0)p.player(l.px(),l.py(),l.delta());
        }else p.image(background(),0,0,0,0,l.w(),l.h());
        for(var e:l.draw())if(e.kind().equals("image")&&(e.n()==0||d.flag(K))){
            graphics.blit(GuiPipeline.TEXTURED,tex(e.key()),e.x(),e.y(),e.u(),e.v(),e.w(),e.h(),e.sw(),e.sh());
        }
        for(var c:l.slots())p.slot(c.x(),c.y(),c.style());
        if(id.equals("nuclear_reactor")){
            for(int y=0;y<6;y++)for(int x=v(A);x<9;x++)p.image(background(),26+18*x,25+18*y,213,1,16,16);
            if(d.flag(B)){
                int n=(int)(160*ratio(v(HEAT),v(TARGET)));
                for(int y=23;y<=131;y+=18)p.image(background(),186-n,y,0,243,n,2);
            }
        }
        if(id.equals("canner")){
            if(mode()==0||mode()==1)p.image(background(),59,53,3,4,9,18);
            if(mode()==0||mode()==2)p.image(background(),99,53,3,4,18,23);
            if(mode()==1||mode()==2)p.image(background(),71,43,196,0,26,18);
            p.image(background(),74,22,233,0,pixels(23),14);
        }
        for(var e:l.draw())switch(e.kind()){
            case "gauge"->p.gauge(e,d);
            case "tank"->p.tank(e,d);
        }
        graphics.pose().popMatrix();
    }
    private void label(Panels p,Layout.Element e){
        int x=e.x(),y=e.y(),w=e.w(),h=e.h();
        var key=e.key();
        String text=switch(key){
            case "Heat","{ic2.generic.text.heat}"->tr("ic2.generic.text.heat");
            case "%base.getHeat()%"->percent(HEAT,TARGET)+"%";
            case "%base.getOutput()%"->v(PRODUCTION)+" / "+v(TARGET)+" HU";
            case "{ic2.KineticGenerator.gui.Bandwidth,%base.getMaxProduction()%}"->tr("ic2.KineticGenerator.gui.Bandwidth",v(PRODUCTION));
            case "{ic2.KineticGenerator.gui.Output,%base.getProduction()%}"->tr("ic2.KineticGenerator.gui.Output",v(SENT));
            case "{ic2.MassFabricator.gui.energy,%base.getEnergyProgress()%}"->tr("ic2.MassFabricator.gui.energy",percent(ENERGY,CAPACITY));
            case "{ic2.MassFabricator.gui.scrap,%base.getScrapProgress()%}"->tr("ic2.MassFabricator.gui.scrap",v(B));
            case "{%base.getScrap()%}","{%base.scrap%}"->String.valueOf(v(A));
            case "{%base.getProgressAsString()%}"->percent(ENERGY,CAPACITY)+"%";
            default -> key.startsWith("{")?tr(key.substring(1,key.length()-1)):tr(key);
        };
        p.fit(text,x,y+Math.max(0,(h-8)/2),w>0?w:l.w()-x-4,0xff000000|e.n(),x==0||w>0);
    }
    private static String side(int i){return i>=0&&i<6?tr("ic2.panel."+DIR[i]):"";}
    private String buttonTip(Layout.Element e){
        int n=e.n();
        return switch(e.key()){
            case "xp"->experienceTip();
            case "metal"->tr("ic2.MetalFormer.gui.switch."+METAL[Math.floorMod(mode(),3)]);
            case "canner"->tr("ic2.Canner.gui.switch."+CANNER[mode()&3]);
            case "swap"->tr("ic2.Canner.gui.switchTanks");
            case "redstone"->tr("ic2."+(id.startsWith("chargepad")?"blockChargepad":"EUStorage")+".gui.mod.redstone"+mode());
            case "transformer"->tr("ic2.Transformer.gui.switch.mode"+n);
            case "next","prev","stop","single","repeat","export","import"->tr("ic2."+(id.equals("pattern_storage")?"PatternStorage":"Replicator")+".gui.info."+
                (e.key().equals("prev")?"last":e.key().equals("stop")?"Stop":e.key()));
            case "filter"->tr("ic2.AdvMiner.gui.switch.mode");
            case "reset"->tr(id.equals("advanced_miner")?"ic2.AdvMiner.gui.switch.reset":"ic2.panel.clear");
            case "silk"->tr("ic2.AdvMiner.gui.switch.silktouch",(mode()&2)!=0?tr("options.on"):tr("options.off"));
            case "direction"->tr("ic2.SortingMachine.default")+" — "+side(n);
            case "priority"->side(n%10);
            case "balance"->tr("ic2.FluidDistributor.gui.mode."+(mode()==0?"distribute":"concentrate"));
            case "price"->(COSTS[n]>0?"+":"")+COSTS[n]+" EU";
            case "unit"->n==1001?"mB/t":"mB/s";
            case "regulate","feed"->(n>0?"+":"")+n+" mB";
            case "pressure"->(n>0?"+":"−")+(Math.abs(n)-2000)+" bar";
            case "chunk"->((menu.pos.getX()>>4)+(n&15)-8)+" / "+((menu.pos.getZ()>>4)+(n>>>4)-8);
            case "page"->(v(A)+1)+" / "+v(B);
            default->tr("ic2.panel."+e.key());
        };
    }
    private void button(Panels p,Layout.Element e){
        int x=e.x(),y=e.y(),w=e.w(),h=e.h(),n=e.n();
        String tip=buttonTip(e);
        switch(e.key()){
            case "chunk"->{
                if(n==68)terrain(p,x,y);
                if(d.selected(n))p.g.fill(x,y,x+w,y+h,0x6800ff00);
                p.g.outline(x,y,w,h,n==136?0xffef4025:0x66000000);
            }
            case "metal","redstone","xp"->{
                p.button(x,y,w,h,false,"");
                var item=switch(e.key()){
                    case "metal"->Stacks.ic(switch(mode()){case 1->"forge_hammer";case 2->"cutter";default->"bare_copper_cable";});
                    case "redstone"->Items.REDSTONE;
                    default->Items.EXPERIENCE_BOTTLE;
                };
                p.g.item(new ItemStack(item),x+(w-16)/2,y+(h-16)/2);
            }
            case "transformer"->p.button(x,y,w,h,mode()==n-1,tip);
            case "priority"->{
                int row=n/10,face=n%10;
                if(row>0&&d.priority(row-1)<0)return;
                if(face==v(FACING))return;
                if(face==0)p.fit(side(d.priority(row)),7,y+4,53,INK,false);
                p.button(x,y,w,h,d.priority(row)==face,side(face).substring(0,1).toUpperCase(Locale.ROOT));
            }
            case "direction"->{
                p.image(background(),x,y,230,mode()==n?33:15,w,h);
                p.image(background(),60,y,212,(v(G)&1<<n)!=0?15:33,w,h);
                p.tip(60,y,18,18,side(n));
            }
            case "price"->p.button(x,y,w,h,false,(n<4?"−":"+")+switch(n%4){case 0->"100k";case 1->"10k";case 2->"1k";default->"100";});
            case "page"->p.button(x,y,w,h,false,n<0?"<":">");
            case "infinite"->p.button(x,y,w,h,d.flag(C),"∞");
            case "clear","refill"->p.button(x,y,w,h,false,n==0?"↓":"↑");
            case "canner"->p.image(background(),x,y,176,18+14*(mode()&3),50,14);
            case "save"->p.image(background(),x,y,176,69,w,h);
            case "reset"->{if(id.equals("scanner_machine"))p.image(background(),x,y,176,57,w,h);}
            case "single","repeat"->{if(mode()==n-3)p.g.outline(x,y,w,h,0xff00c85a);}
            case "silk"->{if((mode()&2)!=0)p.g.outline(x,y,w,h,0xff009fd5);}
        }
        if(p.over(x,y,w,h))p.g.fill(x,y,x+w,y+h,0x45ffffff);
        p.tip(x,y,w,h,tip);
    }

    private void trade(Panels p){
        boolean own=id.endsWith("_owner"),electric=id.startsWith("energy");
        if(!menu.owner.isBlank())p.fit(menu.owner,8,6,137,INK,true);
        String want=tr("ic2.container.personalTrader.want"),sell=tr("ic2.container.personalTrader.offer");
        if(own&&electric){
            p.fit(sell,101,58,68,INK,false);p.fit(v(D)+" EU",101,69,68,INK,false);
        }else if(electric){
            p.fit(want,7,21,42,INK,false);p.fit(v(D)+" EU",70,22,68,INK,false);
            p.fit(tr("ic2.container.personalTraderEnergy.paidFor",v(E)),8,42,128,INK,false);
            p.fit(tr("ic2.container.personalTraderEnergy.energyBuffer")+" "+v(ENERGY)+" EU",8,58,128,INK,false);
        }else{
            p.fit(want,6,21,42,INK,false);p.fit(sell,6,own?56:42,42,INK,false);
            int x=own?100:70,w=own?68:67;
            p.fit(tr("ic2.container.personalTrader.stock"),x,26,w,INK,false);
            p.fit(d.flag(C)?"∞":""+v(A),x,36,w,INK,false);
            p.fit(tr("ic2.container.personalTrader.totalTrades0")+" "+tr("ic2.container.personalTrader.totalTrades1"),x,49,w,INK,false);
            p.fit(""+v(B),x,60,w,INK,false);
        }
    }
    private void info(Panels p){
        if(id.matches("(chargepad_)?(batbox|cesu|mfe|mfsu)")){
            if(!id.startsWith("chargepad"))p.fit(tr("ic2.EUStorage.gui.info.armor"),8,l.h()-123,65,INK,false);
            p.fit(tr("ic2.EUStorage.gui.info.level"),79,25,92,INK,false);
            p.text(" "+v(ENERGY),110,35,INK);p.text("/"+v(CAPACITY),110,45,INK);
            p.fit(tr("ic2.EUStorage.gui.info.output",packet(v(OUT_TIER))),85,60,85,INK,false);
        }else if(id.endsWith("_transformer")){
            p.fit(tr("ic2.Transformer.gui.Output"),6,30,39,INK,false);p.fit(tr("ic2.Transformer.gui.Input"),6,43,39,INK,false);
            p.text(packet(v(OUT_TIER))+" EU/t",52,30,GREEN);p.text(packet(v(TIER))+" EU/t",52,44,GREEN);
        }
        switch(id){
            case "nuclear_reactor"->p.fit(d.flag(B)?v(D)+" HU/t":(v(E)/100f)+" EU/t",111,139,92,0xff57c4d2,false);
            case "chunk_loader"->p.fit(v(E)+"/"+v(D)+" • "+v(D)+" EU/t",2,4,46,INK,false);
            case "advanced_miner"->{
                p.fit(tr("ic2.AdvMiner.gui.mode."+((mode()&1)==0?"blacklist":"whitelist")),37,31,83,GREEN,true);
                if(d.flag(A))p.fit(tr("ic2.AdvMiner.gui.info.minelevel",v(B),v(D),v(C)),10,105,117,GREEN,false);
            }
            case "scanner_machine"->{
                p.fit(tr("ic2.Scanner.gui.info5"),103,6,65,INK,false);
                p.fit(tr("ic2.Scanner.gui."+SCAN[Math.clamp(v(C),0,7)]),10,69,113,v(C)>2?RED:GREEN,false);
                p.text(percent(PROGRESS,DURATION)+"%",125,69,GREEN);
                if(v(C)==2)p.fit(volume(d.decimal(D)),104,25,61,GREEN,true);
                if(v(C)==1||v(C)==2)p.image(background(),34,21,176,15,62,42);
            }
            case "replicator","pattern_storage"->{
                boolean rep=id.equals("replicator");
                int x=rep?50:9;
                p.fit((v(B)==0?0:v(A)+1)+" / "+v(B)+(v(B)==0?"":"    "+volume(d.decimal(D))),x,rep?40:48,rep?93:157,GREEN,true);
                if(rep&&v(B)>0&&d.decimal(D)>0){
                    int w=(int)Math.round(95*ratio(d.decimal(F),d.decimal(D)));p.g.fill(49,50,49+w,52,0xff6faaff);
                    p.tip(49,36,95,16,volume(d.decimal(F))+" / "+volume(d.decimal(D)));
                }
                if(!rep&&v(B)>0)p.fit(menu.getSlot(1).getItem().getHoverName().getString(),10,62,155,GREEN,true);
            }
            case "matter_generator"->{
                p.fit(tr("ic2.Matter.gui.info.progress"),8,22,83,INK,false);
                p.text(percent(ENERGY,CAPACITY)+"%",18,31,INK);
                p.fit(tr("ic2.Matter.gui.info.amplifier"),8,46,61,INK,false);p.text(""+v(A),8,58,INK);
            }
            case "steam_generator"->{
                p.fit(tr("ic2.SteamGenerator.gui.pressurevalve",v(A)),67,28,76,GREEN,true);
                p.fit(tr("ic2.SteamGenerator.gui.heatInput",v(D)),30,44,114,GREEN,true);
                p.fit(tr("ic2.SteamGenerator.gui.systemheat",v(HEAT)/100f),31,136,109,GREEN,true);
                p.fit(v(B)+" mB/t",93,174,56,GREEN,true);
                p.tip(92,161,56,35,v(PRODUCTION)+" mB/t");
            }
            case "wind_kinetic_generator","water_kinetic_generator"->{
                var rotor=menu.getSlot(0).getItem();
                String key=rotor.isEmpty()?"rotormiss":d.flag(D)?"rotorspace":"output";
                p.fit(tr("ic2.WindKineticGenerator.gui."+key,v(PRODUCTION)),18,52,141,rotor.isEmpty()||d.flag(D)?RED:GREEN,true);
                if(!rotor.isEmpty())p.fit(tr("ic2.WindKineticGenerator.gui.rotorhealth",100-(int)(100*ratio(rotor.getDamageValue(),rotor.getMaxDamage()))+"%"),18,69,141,GREEN,true);
            }
            case "steam_kinetic_generator"->{
                p.fit(v(G)+" kU/t",9,53,158,GREEN,true);
                p.fit(d.amount(0)+" mB",9,70,158,d.flag(F)?RED:GREEN,true);
            }
            case "fluid_heat_generator"->{
                p.fit(v(PRODUCTION)+" HU/t",95,32,72,GREEN,true);
                p.fit(v(TARGET)+" HU/t",95,51,72,GREEN,true);
            }
            case "electric_heat_generator","electric_kinetic_generator","rt_heat_generator"->
                p.fit(v(PRODUCTION)+" / "+v(TARGET)+(id.equals("electric_kinetic_generator")?" kU":" HU"),35,69,106,GREEN,true);
            case "fluid_regulator"->{
                p.fit(v(F)+" mB",103,57,38,GREEN,true);p.text(mode()==0?"/s":"/t",145,57,GREEN);
            }
            case "fluid_distributor"->{
                p.fit(tr("ic2.FluidDistributor.gui.mode.info"),106,47,40,GREEN,true);
                p.fit(tr("ic2.FluidDistributor.gui.mode."+(mode()==0?"distribute":"concentrate")),94,71,64,GREEN,true);
            }
            case "trade_o_mat","trade_o_mat_owner","energy_o_mat","energy_o_mat_owner"->trade(p);
            case "trading_terminal"->{
                for(int i=0;i<5;i++){
                    if(!menu.getSlot(1+i*2).hasItem())continue;
                    int y=19+i*20,idx=DETAIL+i*4;
                    p.text("→",26,y+4,INK);
                    p.fit(v(idx)+"  "+v(idx+1)+"  "+v(idx+2),57,y+4,79,INK,false);
                    p.fit(v(idx+3)<0?"∞":""+v(idx+3),137,y+4,28,INK,true);
                }
                p.text((v(A)+1)+" / "+v(B),53,126,INK);
            }
        }
    }
    @Override protected void extractLabels(GuiGraphicsExtractor graphics){
        var p=new Panels(graphics,leftPos,topPos);
        if(l.title()&&!id.startsWith("energy_o_mat")&&!id.startsWith("trade_o_mat")){
            int left=id.equals("scanner_machine")?6:id.equals("chunk_loader")?48:6;
            int width=l.w()-left-6;
            if(id.equals("scanner_machine"))width=90;
            else if(id.equals("chunk_loader"))width=120;
            else for(var c:l.slots())if(c.x()>l.w()/2&&c.y()<16)width=Math.min(width,c.x()-left-4);
            p.fit(title.getString(),left,6,width,INK,true);
        }
        for(var e:l.draw())if(e.kind().equals("text"))label(p,e);
        info(p);
        for(var b:menu.buttons)button(p,b);
    }
    @Override public boolean mouseClicked(MouseButtonEvent event,boolean twice){
        if(event.isLeftMouse()&&minecraft.gameMode!=null){
            for(int i=0;i<menu.buttons.size();i++){
                var b=menu.buttons.get(i);
                if(isHovering(b.x(),b.y(),b.w(),b.h(),event.x(),event.y())){
                    minecraft.gameMode.handleInventoryButtonClick(menu.containerId,i);
                    return true;
                }
            }
        }
        return super.mouseClicked(event,twice);
    }
}
