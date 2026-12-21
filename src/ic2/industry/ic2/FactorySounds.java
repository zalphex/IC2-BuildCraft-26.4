package industry.ic2;

import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class FactorySounds {
    private static final Map<String,Supplier<SoundEvent>> sounds=new HashMap<>();
    private FactorySounds() {}
    static void register(IEventBus bus) {
        var ds=DeferredRegister.create(Registries.SOUND_EVENT,"ic2");
        for(var row:Content.rows(FactorySounds.class,"ic2-sounds.tsv")) {
            String name=row[0];
            sounds.put(name,ds.register(name,()->SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("ic2",name))));
        }
        ds.register(bus);
    }
    public static SoundEvent sound(String name){return sounds.get(name).get();}
    public static void play(ServerLevel level,BlockPos pos,String name) {
        level.playSound(null,pos,sound(name),SoundSource.BLOCKS,1,1);
    }
}
