package industry.buildcraft;

import industry.ic2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import static industry.buildcraft.BuildCraft.*;

import net.neoforged.neoforge.capabilities.*;

/** Sided BuildCraft MJ receiver. Values are micro-MJ, and accept returns the part actually accepted. */
public interface Joules {
    BlockCapability<Joules,Direction> BLOCK=BlockCapability.createSided(BuildCraft.key("mj"),Joules.class);
    default boolean fromRedstone(){return false;}
    default boolean fromEngine(){return true;}
    long demand();
    long accept(long offered,boolean simulate);
    static Joules at(Level world,BlockPos pos,Direction face){
        if(!world.isLoaded(pos))return null;
        Joules nativePort=world.getCapability(BLOCK,pos,face);
        if(nativePort!=null||!Settings.bridge())return nativePort;
        var storage=world.getCapability(Capabilities.Energy.BLOCK,pos,face);
        return storage==null||storage instanceof Flux?null:new Flux.Sink(storage);
    }
    static void register(RegisterCapabilitiesEvent e,BlockEntityType<Machine> type){
        e.registerBlockEntity(BLOCK,type,(m,d)->((Station)m).receiver(d));
        e.registerBlockEntity(Capabilities.Energy.BLOCK,type,(m,d)->((Station)m).energyPort(d));
    }
}
