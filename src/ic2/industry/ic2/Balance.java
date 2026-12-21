package industry.ic2;

import java.util.List;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.*;

/** World rules shared by dedicated servers, their clients, and single player. */
public final class Balance {
    private static final ModConfigSpec.Builder SPEC=new ModConfigSpec.Builder();
    private static final ModConfigSpec.Builder EARLY=new ModConfigSpec.Builder();
    private static final ModConfigSpec early;
    private static ModConfigSpec config;
    static final BooleanValue WATER_AUTOMATION,INVENTORY_MASS,BC_FUELS,IGNORE_WRENCH;
    static final BooleanValue NUKES,OVERLOAD,MELTDOWN,BURN_SCRAP;
    static final BooleanValue WRENCH_LOG,SPRINT,ROUND_LOSS,COINS,HIDE_SECRETS,NO_ENDER,STRICT_CIRCUITS,SMELT_IC2;
    static final ConfigValue<List<? extends String>> VALUABLES,DISABLED_CROPS,NO_PACK,DISABLED_OUTPUTS,PURGED_OUTPUTS;
    static final DoubleValue NUKE_LIMIT,REACTOR_LIMIT,NUCLEAR,FLUID_REACTOR,CHUNK_COST;
    static final DoubleValue RETAIN,IRIDIUM,SHARD;
    static final DoubleValue GENERATOR,GEOTHERMAL,WATER,SOLAR,WIND,RTG;
    static final DoubleValue STIRLING,KINETIC,UU_ENERGY;
    static final DoubleValue HEAT_SOLID,HEAT_RTG,HEAT_ELECTRIC;
    static final DoubleValue KU_WATER,KU_WIND,KU_MANUAL,KU_STEAM,KU_ELECTRIC;
    static final DoubleValue HX_LAVA,HX_COOLANT,HX_WATER;
    static final IntValue MINER_TIER,MASS_TIER,MATTER_TIER,SCALE_LIMIT,STEAM_RATE,HOT_STEAM_RATE;
    static final IntValue FERMENT_INPUT,FERMENT_OUTPUT,FERMENT_HU,FERTILIZER;
    enum FuelType {
        OIL("Oil"),FUEL("Fuel"),BIOMASS("Biomass"),ETHANOL("Bioethanol"),BIOGAS("Biogas");
        final String key;
        DoubleValue enabled,heat;
        FuelType(String name){key="semiFluid"+name;}
    }
    static final ConfigValue<List<? extends String>> RECYCLER_DENY,RECYCLER_ALLOW;
    static final List<String> BLACKLIST=List.of("minecraft:glass_pane","minecraft:stick","minecraft:snowball","minecraft:snow",
        "minecraft:snow_block","ic2:wood_scaffold","ic2:reinforced_wood_scaffold","ic2:iron_scaffold","ic2:reinforced_iron_scaffold");
    private static DoubleValue multiplier(String name){return SPEC.defineInRange(name,1.0,0.0,1000.0);}
    private static ConfigValue<List<? extends String>> items(String name,List<String> defaults){
        return items(SPEC,name,defaults);
    }
    private static ConfigValue<List<? extends String>> items(ModConfigSpec.Builder target,String name,List<String> defaults){
        return target.defineListAllowEmpty(name,defaults,()->"minecraft:stone",o->o instanceof String s&&IngredientNames.valid(s));
    }
    static {
        SPEC.push("protection");
        WRENCH_LOG=SPEC.define("wrenchLogging",true);
        NUKES=SPEC.define("enableNuke",true);
        NUKE_LIMIT=SPEC.defineInRange("nukeExplosionPowerLimit",60.0,0.0,60.0);
        REACTOR_LIMIT=SPEC.defineInRange("reactorExplosionPowerLimit",45.0,0.0,60.0);
        SPEC.pop();
        SPEC.push("misc");
        ROUND_LOSS=SPEC.define("roundEnetLoss",true);
        SPRINT=SPEC.define("quantumSpeedOnSprint",true);
        VALUABLES=items("additionalValuableOres",List.of());
        BURN_SCRAP=SPEC.comment("Allow scrap and scrap boxes in IC2 fuel slots.").define("allowBurningScrap",true);
        OVERLOAD=SPEC.define("enableEnetExplosions",true);
        MELTDOWN=SPEC.define("enableEnetCableMeltdown",true);
        SPEC.pop();
        SPEC.push("balance");
        MINER_TIER=SPEC.defineInRange("minerDischargeTier",1,1,5);
        MASS_TIER=SPEC.defineInRange("massFabricatorTier",3,1,5);
        MATTER_TIER=SPEC.defineInRange("matterFabricatorTier",3,1,5);
        UU_ENERGY=SPEC.defineInRange("uuEnergyFactor",1.0,1.0e-6,1000.0);
        CHUNK_COST=SPEC.comment("EU/t per selected chunk of the dedicated IC2 chunk loader. Automatic machine tickets are separate.")
            .defineInRange("euPerChunk",1.0,0.0,100.0);
        WATER_AUTOMATION=SPEC.comment("Let hoppers and pipes supply a water mill.").define("watermillAutomation",false);
        INVENTORY_MASS=SPEC.define("teleporterUseInventoryWeight",true);
        RETAIN=SPEC.defineInRange("energyRetainedInStorageBlockDrops",0.8,0.0,1.0);
        IGNORE_WRENCH=SPEC.define("ignoreWrenchRequirement",false);
        RECYCLER_DENY=items("recyclerBlacklist",BLACKLIST);
        RECYCLER_ALLOW=items("recyclerWhitelist",List.of());
        SPEC.push("uuValues");
        IRIDIUM=SPEC.defineInRange("iridiumOre",12000.0,0.0,1.0e12);
        SHARD=SPEC.defineInRange("iridiumShard",1333.0,0.0,1.0e12);
        SPEC.pop();
        SPEC.push("generator");
        GENERATOR=multiplier("generator");
        GEOTHERMAL=multiplier("geothermal");
        WATER=multiplier("water");
        SOLAR=multiplier("solar");
        WIND=multiplier("wind");
        RTG=multiplier("radioisotope");
        NUCLEAR=multiplier("nuclear");
        FLUID_REACTOR=multiplier("fluidReactorOutput");
        STIRLING=multiplier("Stirling");
        KINETIC=multiplier("Kinetic");
        for(var f:FuelType.values()){
            SPEC.comment("Zero disables this fuel in both generators. Any positive value uses the standard EU yield.");
            f.enabled=multiplier(f.key);
        }
        SPEC.pop();
        SPEC.push("heatgenerator");
        HEAT_RTG=multiplier("radioisotope");
        HEAT_ELECTRIC=multiplier("electric");
        HEAT_SOLID=multiplier("solid");
        for(var f:FuelType.values())f.heat=multiplier(f.key);
        SPEC.pop();
        SPEC.push("kineticgenerator");
        KU_WATER=multiplier("water");
        KU_WIND=multiplier("wind");
        KU_ELECTRIC=multiplier("electric");
        KU_MANUAL=multiplier("manual");
        KU_STEAM=multiplier("steam");
        SPEC.pop();
        SPEC.push("fluidconversion");
        HX_LAVA=multiplier("heatExchangerLava");
        HX_COOLANT=multiplier("heatExchangerHotCoolant");
        HX_WATER=multiplier("heatExchangerWater");
        SPEC.pop();
        SPEC.push("steamgenerator");
        SCALE_LIMIT=SPEC.defineInRange("maxcalcification",100000,1,1000000000);
        SPEC.pop();
        SPEC.push("steamRepressurizer");
        STEAM_RATE=SPEC.defineInRange("steamPerSteam",16,1,10000);
        HOT_STEAM_RATE=SPEC.defineInRange("steamPerSuperSteam",32,1,10000);
        SPEC.pop();
        SPEC.push("fermenter");
        FERMENT_INPUT=SPEC.defineInRange("need_amount_biomass_per_run",20,1,10000);
        FERMENT_OUTPUT=SPEC.defineInRange("output_amount_biogas_per_run",400,1,2000);
        FERMENT_HU=SPEC.defineInRange("hU_per_run",4000,1,1000000000);
        FERTILIZER=SPEC.defineInRange("biomass_per_fertilizier",500,1,1000000000);
        SPEC.pop();SPEC.pop();
        SPEC.push("compat");
        BC_FUELS=SPEC.define("enableBuildcraftFuels",true);
        SPEC.pop();
        SPEC.push("recipes");
        // The initial recipe map is built before SYNCED configs load. Apply output filters
        // from the server's LOCAL file while the map and recipe book are being assembled.
        HIDE_SECRETS=EARLY.define("hideSecretRecipes",true);
        NO_ENDER=EARLY.comment("Disable the vanilla ender chest, including existing blocks in loaded chunks. Contents remain in the player's ender inventory.").define("disableEnderChest",false);
        COINS=EARLY.define("allowCoinCrafting",true);
        STRICT_CIRCUITS=EARLY.comment("Require IC2 basic and advanced circuits in IC2 recipes.").define("requireIc2Circuits",false);
        SMELT_IC2=EARLY.comment("Prefer IC2 materials of the same kind for smelting and blasting. Copper stays vanilla.").define("smeltToIc2Items",false);
        NO_PACK=items("jetpackAttachmentBlacklist",List.of());
        DISABLED_OUTPUTS=items(EARLY,"disable",List.of());
        PURGED_OUTPUTS=items(EARLY,"purge",List.of());
        SPEC.pop();
        SPEC.push("agriculture");
        DISABLED_CROPS=SPEC.defineListAllowEmpty("disabledCrops",List.<String>of(),()->"ic2:wheat",o->o instanceof String s&&net.minecraft.resources.Identifier.tryParse(s)!=null);
        SPEC.pop();
        config=SPEC.build();early=EARLY.build();
    }
    static void register(ModContainer container){
        container.registerConfig(ModConfig.Type.SYNCED,config,"ic2.toml");
        container.registerConfig(ModConfig.Type.LOCAL,early,"ic2-recipes.toml");
    }
    public static boolean recyclable(String name){
        return RECYCLER_ALLOW.get().isEmpty()?!IngredientNames.ids(RECYCLER_DENY).contains(name):IngredientNames.ids(RECYCLER_ALLOW).contains(name);
    }
    static int matterCost(){return (int)Math.round(UU_ENERGY.get()*1_000_000);}
    static boolean ready(){return config!=null&&config.isLoaded();}
    static boolean recipeReady(){return early!=null&&early.isLoaded();}
    public static boolean disabled(String output){
        return !COINS.get()&&output.equals("ic2:coin")||IngredientNames.ids(DISABLED_OUTPUTS).contains(output);
    }
    private Balance(){}
}
