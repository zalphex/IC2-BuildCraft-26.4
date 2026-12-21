package industry.buildcraft.client;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.client.resources.language.I18n;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import industry.buildcraft.*;
import static industry.buildcraft.client.BCGui.lang;

/** Display preferences are local. They never alter recipes, cost, or transport speed. */
public final class ClientOptions {
    private ClientOptions(){}
    public enum Rotation {
        DISABLED,HORIZONTALS_ONLY,ENABLED;
        public Direction apply(Direction d){
            return this==DISABLED||this==HORIZONTALS_ONLY&&d.getAxis().isVertical()?Direction.EAST:d;
        }
    }
    public enum TimeGap {TICKS,SECONDS}
    static ModConfigSpec.BooleanValue labels,contrast,blind,animate,lasers,stencil,border,buckets,perBucket,verbose,detail,hideFluid,hidePower;
    static ModConfigSpec.IntValue resultLimit,itemLimit;
    static ModConfigSpec.EnumValue<Rotation> rotation;
    private static ModConfigSpec.EnumValue<TimeGap> time;
    static void register(ModContainer c,IEventBus bus){
        var b=new ModConfigSpec.Builder();
        b.push("display");
        labels=b.define("useColouredLabels",true);
        contrast=b.define("useHighContrastColouredLabels",false);
        blind=b.define("colourBlindMode",false);
        border=b.define("pipes.fluidColourIsBorder",true);
        lasers=b.define("renderLaserBeams",true);
        stencil=b.comment("Clip the architect scan to visible volume panels. When disabled it is visible through intervening walls.")
            .define("enableStencil",true);
        rotation=b.defineEnum("itemRenderRotation",Rotation.ENABLED);
        time=b.defineEnum("timeGap",TimeGap.SECONDS);
        buckets=b.define("useBucketsStatic",true);
        perBucket=b.define("useBucketsFlow",true);
        verbose=b.define("useLongLocalizedName",true);
        hideFluid=b.define("hideFluidValues",false);
        hidePower=b.define("hidePowerValues",false);
        detail=b.define("guideBookEnableDetail",false);
        b.pop();b.push("performance");
        animate=b.comment("Load animated textures. False loads their original first frame instead.")
            .define("enableAnimatedSprites",true);
        resultLimit=b.defineInRange("maxGuideSearchResults",1200,500,5000);
        itemLimit=b.defineInRange("guideItemSearchLimit",10000,1500,5000000);
        b.pop();
        c.registerConfig(ModConfig.Type.STARTUP,b.build(),"buildcraft-client.toml");
        bus.addListener(ClientOptions::packs);
        NeoForge.EVENT_BUS.addListener(ClientOptions::tooltip);
    }
    private static void packs(AddPackFindersEvent e){
        if(e.getPackType()!=PackType.CLIENT_RESOURCES||animate.get())return;
        for(var name:Settings.chocolate()?List.of("still","still_chocolate"):List.of("still")){
            e.addPackFinders(BuildCraft.key("packs/"+name),PackType.CLIENT_RESOURCES,
                Component.literal("BuildCraft · Static sprites"),PackSource.BUILT_IN,true,Pack.Position.TOP);
        }
    }
    private static String size(){return verbose.get()?"long":"short";}
    private static String numeral(double n){
        if(!Double.isFinite(n))return "–";
        return java.math.BigDecimal.valueOf(n).setScale(3,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
    public static String energy(double mj){
        return hidePower.get()?"":lang("buildcraft."+(Settings.displayRF()?"rf":"mj")+".static."+size(),Settings.number(mj));
    }
    public static String rate(double value,boolean nativeRF){
        if(hidePower.get())return "";
        boolean rf=nativeRF||Settings.displayRF(),seconds=time.get()==TimeGap.SECONDS;
        double n=nativeRF||!rf?value:(long)(Math.round(value*Station.MJ)/Settings.microPerRF());
        return lang("buildcraft."+(rf?"rf":"mj")+".flow."+(seconds?"seconds.":"")+size(),numeral(n*(seconds?20:1)));
    }
    static String fluidRate(int units){
        boolean large=perBucket.get();
        return hideFluid.get()?"":lang("buildcraft.fluid.flow."+(large?"bucket.":"milli.")+size(),numeral(large?units/50d:units));
    }
    static String fluid(int units,int capacity){
        if(hideFluid.get())return "";
        double factor=buckets.get()?1000d:1d;
        String suffix=(buckets.get()?"bucket.":"milli.")+size();
        if(units<=0)return capacity>0?lang("buildcraft.fluid.empty."+suffix,numeral(capacity/factor)):lang("buildcraft.fluid.empty");
        if(units==capacity)return lang("buildcraft.fluid.full."+suffix,numeral(units/factor));
        return lang("buildcraft.fluid.static."+(capacity>0?"cap.":"")+suffix,numeral(units/factor),numeral(capacity/factor));
    }
    static String dye(int n,String label){
        if(!labels.get())return label;
        char c="f6dbead773d96ac7".charAt(n&15);
        return "§"+(c=='9'&&contrast.get()?'b':c)+label+"§r";
    }
    static String direction(Direction dir,String label){
        if(!labels.get())return label;
        char c="7fc9ae".charAt(dir.ordinal());
        return "§"+(c=='9'&&contrast.get()?'b':c)+label+"§r";
    }
    private static void tooltip(ItemTooltipEvent e){
        var stack=e.getItemStack();
        var key=BuiltInRegistries.ITEM.getKey(stack.getItem());
        var player=e.getEntity();
        if(player!=null&&player.containerMenu instanceof GateMenu menu&&menu.accepts(stack))
            e.getToolTip().add(Component.translatable("legacy.buildcraft.tip.list.matches").withStyle(ChatFormatting.GREEN));
        if(!key.getNamespace().equals(BuildCraft.MODID))return;
        if(key.getPath().equals("list")){
            String label=StockList.label(stack);
            if(!label.isEmpty())e.getToolTip().add(Component.literal(label).withStyle(ChatFormatting.ITALIC));
            return;
        }
        if(key.getPath().equals("gate_copier")&&industry.ic2.Stacks.data(stack).contains("Program")){
            e.getToolTip().add(Component.translatable("legacy.buildcraft.buildcraft.item.nonclean.usage"));
            return;
        }
        var spec=Duct.spec(key.getPath());if(spec==null)return;
        var lines=e.getToolTip();
        String tip="buildcraft.tip."+key.getPath();
        if(!tip.equals(I18n.get(tip)))lines.add(Component.translatable(tip).withStyle(ChatFormatting.GRAY));
        int value=Settings.rate(spec);
        String rate=switch(spec.flow()){
            case FLUID->fluidRate(value);
            case POWER->rate(value,false);
            case RF->hidePower.get()?"":value+" RF/t";
            default->"";
        };
        if(!rate.isEmpty())lines.add(Component.literal(rate));
        int color=Brush.color(stack);
        if(color>=0)lines.add(Component.literal(BCGui.dye(color)));
    }
}
