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

/** Metered input for BuildCraft machines with a local MJ battery. */
public abstract class Powered extends Station implements Joules {
    protected Powered(BlockPos p,BlockState s,int slots,long capacity){
        super(p,s,slots);limit=capacity;
    }
    @Override public Joules receiver(Direction d){return this;}
    @Override public long demand(){return Math.max(0,limit-micro);}
    @Override public long accept(long offered,boolean simulate){
        long n=Math.clamp(offered,0L,demand());
        if(!simulate&&n>0){micro+=n;changed();}
        return n;
    }
    protected final boolean use(long amount){
        if(amount<0||amount>micro)return false;
        micro-=amount;changed();return true;
    }
    @Override public int comparator(){
        if(duration>0||limit<=0)return super.comparator();
        return Math.clamp(micro*15/limit,0,15);
    }
    @Override public void readings(Readings data){
        data.put(Readings.ENERGY,energy());data.put(Readings.CAPACITY,energyCapacity());
        data.putDouble(Readings.DETAIL+18,micro/(double)MJ);
    }
}
