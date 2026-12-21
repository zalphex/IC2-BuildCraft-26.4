package industry.ic2;

import java.util.*;
import com.mojang.serialization.MapCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.conditions.ICondition;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Both built-in IC2 profiles keep the same save IDs. The choice is fixed for
 * the life of this game process, before registry suppliers run. */
public final class IC2Profile {
    public enum Style {EXPERIMENTAL,CLASSIC}
    private static ModConfigSpec.EnumValue<Style> style;
    private static volatile boolean classicResistance;
    public static boolean legacyBlastResistance(){return classicResistance;}
    private static final Set<String> OLD=new HashSet<>(),NEW=new HashSet<>();
    private IC2Profile(){}
    public record Classic() implements ICondition {
        static final MapCodec<Classic> CODEC=MapCodec.unit(new Classic());
        @Override public boolean test(IContext context){return classic();}
        @Override public MapCodec<Classic> codec(){return CODEC;}
    }
    static void register(IEventBus bus,ModContainer container){
        var config=new ModConfigSpec.Builder();
        style=config.comment("IC2 profile. Set the same value on the server and on each client before launch.",
            "EXPERIMENTAL is the supplied default. CLASSIC uses the original Classic textures, recipes and mechanics.")
            .defineEnum("profile",Style.EXPERIMENTAL);
        var blast=config.comment("Apply IC2 2.8.222 resistance to obsidian, anvils, enchanting tables, ender chests, water and lava sources.",
            "Set false for vanilla resistance. Match this option on client and server before launch.")
            .define("legacyBlastResistance",true);
        container.registerConfig(ModConfig.Type.STARTUP,config.build(),"ic2-profile.toml");
        classicResistance=blast.get();
        for(var row:Content.rows(IC2Profile.class,"ic2-profiles.tsv"))(row[1].equals("only")?OLD:NEW).add(row[0]);
        var conditions=DeferredRegister.create(NeoForgeRegistries.Keys.CONDITION_CODECS,"ic2");
        conditions.register("classic",()->Classic.CODEC);
        conditions.register(bus);
        bus.addListener(IC2Profile::packs);
    }
    public static boolean classic(){return style!=null&&style.get()==Style.CLASSIC;}
    public static boolean visible(String id){return classic()?!NEW.contains(id):!OLD.contains(id);}
    static String protocol(){return classic()?"classic-2":"experimental-2";}
    private static void packs(AddPackFindersEvent event){
        if(classic()){
            event.addPackFinders(Identifier.fromNamespaceAndPath("ic2","packs/classic"),event.getPackType(),
                Component.literal("IndustrialCraft 2 Classic"),PackSource.BUILT_IN,true,Pack.Position.TOP);
        }
    }
}
