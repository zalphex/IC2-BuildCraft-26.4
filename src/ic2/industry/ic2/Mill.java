package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static industry.ic2.Stacks.*;

import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.Connection;
import net.minecraft.nbt.CompoundTag;

/** The small electric mills have permanent iron rotors. No inventory is sent with the speed. */
public final class Mill extends IndustrialMachine {
    private int rotation;
    Mill(BlockEntityType<Machine> type,BlockPos pos,BlockState state){super(type,pos,state);}
    public float degreesPerTick(){return rotation*.8F;}
    @Override protected boolean work(ServerLevel server){
        boolean generating=super.work(server);
        int next=id.equals("wind_generator")?(freeOutput>0?25:0):burn>0?25:aux;
        if(next!=rotation&&!isRemoved()){
            rotation=next;
            server.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
        }
        return generating||rotation>0;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries){
        var tag=new CompoundTag();tag.putInt("MillSpeed",rotation);return tag;
    }
    @Override public void handleUpdateTag(ValueInput in){rotation=Math.clamp(in.getIntOr("MillSpeed",0),0,26);}
    @Override public void onDataPacket(Connection connection,ValueInput in){handleUpdateTag(in);}
}
