package industry.buildcraft;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class Settings {
    public record Enabled(String id) implements net.neoforged.neoforge.common.conditions.ICondition {
        public static final com.mojang.serialization.MapCodec<Enabled> CODEC=com.mojang.serialization.Codec.STRING.fieldOf("id").xmap(Enabled::new,Enabled::id);
        public boolean test(IContext context){return Settings.enabled(id);}
        public com.mojang.serialization.MapCodec<Enabled> codec(){return CODEC;}
    }
    private static ModConfigSpec.BooleanValue rf,dynamo,disableRfPipe,oldMj;
    public static boolean rfPipes(){return !disableRfPipe.get();}
    public static boolean oldMjTextures(){return !rfPipes()&&oldMj.get();}
    public enum Celebration {
        DISABLED, DAY_ONLY, MONTH, ENABLED;
        public boolean active(java.time.LocalDate date){
            return switch(this){
                case DISABLED->false;
                case DAY_ONLY->date.getMonthValue()==12&&Math.abs(date.getDayOfMonth()-25)<=1;
                case MONTH->date.getMonthValue()==12;
                case ENABLED->true;
            };
        }
    }
    private static boolean holiday;
    public static boolean chocolate(){return holiday;}
    private static void packs(net.neoforged.neoforge.event.AddPackFindersEvent event){
        var type=event.getPackType();
        if(type==net.minecraft.server.packs.PackType.CLIENT_RESOURCES&&oldMjTextures())
            event.addPackFinders(BuildCraft.key("packs/legacy_mj"),type,net.minecraft.network.chat.Component.literal("BuildCraft classic MJ"),
                net.minecraft.server.packs.repository.PackSource.BUILT_IN,true,net.minecraft.server.packs.repository.Pack.Position.TOP);
        if(type==(holiday?net.minecraft.server.packs.PackType.CLIENT_RESOURCES:net.minecraft.server.packs.PackType.SERVER_DATA))
            event.addPackFinders(BuildCraft.key(holiday?"packs/chocolate":"packs/gases"),type,
                net.minecraft.network.chat.Component.literal(holiday?"BuildCraft Christmas":"BuildCraft gaseous fuels"),
                net.minecraft.server.packs.repository.PackSource.BUILT_IN,true,net.minecraft.server.packs.repository.Pack.Position.TOP);
    }
    public enum PowerMode { MJ_ONLY, MJ_AUTOCONVERT_RF, DISPLAY_RF }
    private static ModConfigSpec.EnumValue<PowerMode> mode;
    private static ModConfigSpec.DoubleValue conversion;
    public static boolean bridge(){return mode.get()!=PowerMode.MJ_ONLY;}
    public static boolean displayRF(){return mode.get()==PowerMode.DISPLAY_RF;}
    public static long microPerRF(){return Math.round(conversion.get()*10000)*100L;}
    public static int rate(Duct.Spec pipe){
        return switch(pipe.flow()){
            case FLUID -> pipe.rate()/10*flowRate.get();
            case POWER -> pipe.rate()/4*powerRate.get();
            case RF -> pipe.rate()/40*rfRate.get();
            default -> 0;
        };
    }
    public static String unit(){return displayRF()?"RF":"MJ";}
    public static long displayedUnit(){return displayRF()?microPerRF():Station.MJ;}
    public static String number(double mj){
        if(!Double.isFinite(mj))return "–";
        if(displayRF())return Long.toString(Math.round(mj*Station.MJ)/microPerRF());
        return java.math.BigDecimal.valueOf(mj).setScale(3,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
    public static String energy(double mj){return number(mj)+" "+unit();}
    static ModConfigSpec.BooleanValue consumeWater,sticky,flammable;
    static ModConfigSpec.BooleanValue fixPolygons,finishChallenges;
    static ModConfigSpec.IntValue frameHeight,quarryTasks,quarryDivisor;
    static ModConfigSpec.DoubleValue quarrySpeed,quarryRate;
    static ModConfigSpec.EnumValue<Load> loading;
    public enum Load {NONE,STRICT_TILES,SELF_TILES,ALL_TILES}
    private static ModConfigSpec.IntValue updates;
    public static int updateFactor(){return updates.get();}
    static ModConfigSpec.IntValue markerDistance,pumpDistance,depth,mjPerItem,mjPerMillibucket,flowRate,powerRate,rfRate;
    static ModConfigSpec.DoubleValue miningMultiplier;
    static ModConfigSpec.BooleanValue worldGen,generateOil,oilOcean,oilDesert,spouts;
    private static ModConfigSpec.BooleanValue biomeBlacklist,dimensionBlacklist;
    private static ModConfigSpec.ConfigValue<java.util.List<? extends String>> dimensions;
    private static boolean allowed(String id,java.util.List<? extends String> list,boolean blacklist){
        return list.contains(id)!=blacklist;
    }
    public static boolean oilInBiome(String id){return allowed(id,excluded.get(),biomeBlacklist.get());}
    public static boolean oilInDimension(String id){
        return worldGen.get()&&generateOil.get()&&oilRate.get()>0&&allowed(id,dimensions.get(),dimensionBlacklist.get());
    }
    static ModConfigSpec.DoubleValue oilRate,lakeChance,mediumChance,largeChance;
    static ModConfigSpec.IntValue shortMin,shortMax,tallMin,tallMax;
    static ModConfigSpec.ConfigValue<java.util.List<? extends String>> surface,excessive,excluded;
    static void register(ModContainer c,net.neoforged.bus.api.IEventBus bus){
        var conditions=net.neoforged.neoforge.registries.DeferredRegister.create(net.neoforged.neoforge.registries.NeoForgeRegistries.Keys.CONDITION_CODECS,BuildCraft.MODID);
        conditions.register("enabled",()->Enabled.CODEC);conditions.register(bus);
        var b=new ModConfigSpec.Builder();
        b.push("general");
        mode=b.comment("MJ_ONLY uses the two optional converter blocks. MJ_AUTOCONVERT_RF also accepts RF at MJ inputs and powers RF receivers. DISPLAY_RF additionally shows MJ values as RF.")
            .defineEnum("powerMode",PowerMode.MJ_ONLY);
        conversion=b.comment("MJ per RF, rounded to the closest 0.0001 MJ as in BuildCraft 8.0.0.")
            .defineInRange("mjPerRf",0.1,0.0001,0.2);
        consumeWater=b.define("pumpsConsumeWater",false);
        updates=b.comment("Ticks between fluid level display updates. Empty/filled transitions and changes of liquid are immediate. Does not affect transfer rates.")
            .defineInRange("updateFactor",10,1,100);
        markerDistance=b.defineInRange("markerMaxDistance",64,16,256);
        pumpDistance=b.defineInRange("pumpMaxDistance",64,16,128);
        depth=b.defineInRange("miningMaxDepth",512,32,4096);
        loading=b.defineEnum("chunkLoadLevel",Load.SELF_TILES);
        finishChallenges=b.comment("Enable callbacks for the challenges which were described but never raised in BuildCraft 8.0.0.").define("completeChallenges",true);
        fixPolygons=b.comment("Complete the octagon and hexagon fill left unfinished in 8.0.0. False restores the old masks, including the empty octagon.").define("completePolygons",true);
        frameHeight=b.defineInRange("quarryFrameMinHeight",4,1,4095);
        quarryTasks=b.defineInRange("quarryMaxTasksPerTick",4,1,20);
        quarryDivisor=b.defineInRange("quarryPowerDivisor",2,0,100);
        quarrySpeed=b.defineInRange("quarryMaxFrameSpeed",0.0,0.0,5120.0);
        quarryRate=b.defineInRange("quarryMaxBlockMineRate",0.0,0.0,1000.0);
        miningMultiplier=b.defineInRange("miningMultiplier",1.0,1.0,200.0);
        b.pop();
        b.push("worldgen");
        worldGen=b.comment("Master switch for BuildCraft oil fields and oil biomes in newly generated terrain.").define("enable",true);
        b.pop();
        b.push("oil");
        generateOil=b.define("enable",true);
        oilOcean=b.define("oilOceanBiome",true);
        oilDesert=b.define("oilDesertBiome",true);
        spouts=b.define("enableSpouts",true);
        oilRate=b.defineInRange("generationRate",1D,0D,100D);
        lakeChance=b.defineInRange("smallPercent",2.0,0.0,100.0);
        mediumChance=b.defineInRange("mediumPercent",.1,0.0,100.0);
        largeChance=b.defineInRange("largePercent",.04,0.0,100.0);
        shortMin=b.defineInRange("smallMinHeight",6,1,128);
        shortMax=b.defineInRange("smallMaxHeight",12,1,128);
        tallMin=b.defineInRange("largeMinHeight",10,1,128);
        tallMax=b.defineInRange("largeMaxHeight",20,1,128);
        java.util.function.Predicate<Object> biome=k->k instanceof String v&&net.minecraft.resources.Identifier.tryParse(v)!=null;
        surface=b.defineListAllowEmpty("surfaceDepositBiomes",java.util.List.<String>of(),()->"minecraft:desert",biome);
        excessive=b.defineListAllowEmpty("excessiveBiomes",java.util.List.of("buildcraft:oil_ocean","buildcraft:oil_desert"),()->"minecraft:ocean",biome);
        excluded=b.comment("Only the biome at the centre of a field is tested. The initial list covers both legacy hell and sky biomes.")
            .defineListAllowEmpty("excludedBiomes",java.util.List.of("minecraft:nether_wastes","minecraft:basalt_deltas","minecraft:soul_sand_valley",
                "minecraft:warped_forest","minecraft:crimson_forest","minecraft:the_end","minecraft:small_end_islands",
                "minecraft:end_highlands","minecraft:end_midlands","minecraft:end_barrens"),()->"minecraft:mushroom_fields",biome);
        biomeBlacklist=b.comment("False limits generation to the listed biomes.").define("excludedBiomesIsBlacklist",true);
        dimensions=b.comment("Dimension identifiers replace the old numerical dimension ids -1 and 1.")
            .defineListAllowEmpty("excludedDimensions",java.util.List.of("minecraft:the_nether","minecraft:the_end"),()->"minecraft:the_nether",biome);
        dimensionBlacklist=b.comment("False limits generation to the listed dimensions.").define("excludedDimensionsIsBlacklist",true);
        b.pop();
        b.push("pipes");
        disableRfPipe=b.comment("Disable all nine RF pipes, including coloured upgrade and downgrade recipes. Previously placed pipes keep their data while disabled.")
            .define("disable_rf_pipe",false);
        oldMj=b.comment("Use the red RF texture set for MJ pipes when RF pipes are disabled.").define("powerUseOldMjTexture",false);
        powerRate=b.defineInRange("basePowerRate",4,1,40);
        rfRate=b.defineInRange("baseRfRate",40,10,4000);
        flowRate=b.defineInRange("baseFluidRate",10,1,40);
        mjPerItem=b.defineInRange("mjPerItem",1_000_000,50_000,Integer.MAX_VALUE);
        mjPerMillibucket=b.defineInRange("mjPerMillibucket",1000,100,Integer.MAX_VALUE);
        b.pop();
        b.push("energy");
        sticky=b.define("oilIsDense",false);
        flammable=b.define("canBurn",true);
        rf=b.comment("Enable the RF to MJ engine. Disabled in 8.0.0 by default.").define("enableRfEngine",false);
        dynamo=b.comment("Enable the MJ to RF dynamo. Disabled in 8.0.0 by default.").define("enableMjDynamo",false);
        b.pop();
        b.push("events");
        var christmas=b.comment("Chocolate oil and fuel. DAY_ONLY runs from December 24 through 26, MONTH in all of December.")
            .defineEnum("christmas_chocolate",Celebration.DAY_ONLY);
        b.pop();
        c.registerConfig(ModConfig.Type.STARTUP,b.build(),"buildcraft.toml");
        holiday=christmas.get().active(java.time.LocalDate.now());
        bus.addListener(Settings::packs);
    }
    public static boolean enabled(String id){
        if(id.endsWith("_rf_pipe"))return rfPipes();
        return switch(id){case "rf_engine"->rf.get();case "mj_dynamo"->dynamo.get();default->true;};
    }
}
