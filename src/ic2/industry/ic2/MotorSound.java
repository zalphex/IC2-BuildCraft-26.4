package industry.ic2;

import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;

/** Synchronize sound and particle bands, never the contents of either inventory. */
public abstract class MotorSound extends IndustrialMachine {
    private int band,visualHeat;
    protected MotorSound(BlockEntityType<Machine> type,BlockPos pos,BlockState state){super(type,pos,state);}
    public int soundBand(){return band;}
    int heatBand(){return 0;}
    final int visibleHeat(){return visualHeat;}
    abstract int band(boolean active);
    @Override protected boolean work(ServerLevel server){
        boolean result=super.work(server);int current=band(result);
        int nextHeat=heatBand();
        if((current!=band||nextHeat!=visualHeat)&&!isRemoved()){
            band=current;
            visualHeat=nextHeat;
            server.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
        }
        return result;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries){
        var tag=new CompoundTag();tag.putInt("Band",band);
        if(visualHeat!=0)tag.putInt("HeatBand",visualHeat);
        return tag;
    }
    @Override public void handleUpdateTag(ValueInput in){
        band=in.getIntOr("Band",0);visualHeat=Math.clamp(in.getIntOr("HeatBand",0),0,Reactor.MAX_HEAT_BAND);
    }
    @Override public void onDataPacket(Connection connection,ValueInput in){handleUpdateTag(in);}
}
