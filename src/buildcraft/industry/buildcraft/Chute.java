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

import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;

public final class Chute extends Powered {
    private final Direction[] shuffle=Direction.values();
    private boolean refresh=true;
    Chute(BlockPos p,BlockState s){super(p,s,4,MJ);duration=100000;}
    @Override public boolean canTakeItemThroughFace(int i,ItemStack item,Direction side){return false;}
    @Override public boolean wrench(Player player,BlockHitResult hit){turn(next(facing()));refresh=true;return true;}
    @Override public void neighbor(Block b){refresh=true;}
    public boolean outlet(Direction side){return getBlockState().getValue(StationBlock.SIDES.get(side));}
    private void updateOutlets(ServerLevel world,Direction input){
        refresh=false;
        var state=getBlockState();
        for(var side:shuffle){
            var other=worldPosition.relative(side);
            boolean linked=side!=input&&world.isLoaded(other)&&
                (world.getBlockEntity(other) instanceof ItemDuct pipe?pipe.connected(side.getOpposite()):
                    Transport.items(world,other,side.getOpposite())!=null);
            state=state.setValue(StationBlock.SIDES.get(side),linked);
        }
        if(state!=getBlockState())world.setBlock(worldPosition,state,Block.UPDATE_CLIENTS);
    }
    private boolean collect(ServerLevel w,Direction side){
        var box=new AABB(worldPosition);
        double x=side.getStepX(),y=side.getStepY(),z=side.getStepZ();
        var reach=box.move(x,y,z);
        var zone=new AABB(reach.minX+(x<0?.75:0),reach.minY+(y<0?.75:0),reach.minZ+(z<0?.75:0),
            reach.maxX-(x>0?.75:0),reach.maxY-(y>0?.75:0),reach.maxZ-(z>0?.75:0));
        int left=3;
        for(var entity:w.getEntitiesOfClass(ItemEntity.class,zone,e->e.isAlive())){
            var held=entity.getItem();
            int n=Transport.insert(itemHandler(side),held,left,false);
            if(n<=0)continue;
            if(n==held.getCount())entity.discard();else entity.setItem(held.copyWithCount(held.getCount()-n));
            if((left-=n)==0)break;
        }
        return left<3;
    }
    private boolean send(ResourceHandler<ItemResource> to){
        if(to==null)return false;
        for(int slot=0;slot<4;slot++){
            var s=getItem(slot);
            if(s.isEmpty()||Transport.insert(to,s,1,false)<=0)continue;
            s.shrink(1);Milestones.grant(this,"retired_hopper");return true;
        }
        return false;
    }
    @Override protected boolean work(ServerLevel world){
        Direction side=facing();
        if(refresh||((world.getGameTime()+worldPosition.hashCode())&63)==0)updateOutlets(world,side);
        if(side==Direction.UP)progress+=1000;
        long cost=Math.clamp(micro,0L,(long)Math.max(0,duration-progress));
        progress+=cost;micro-=cost;
        boolean did=false;
        if(progress>=duration){progress=0;did=collect(world,side);}
        if(!isEmpty()){
            for(int i=5;i>0;i--){
                int j=world.getRandom().nextInt(i+1);var d=shuffle[i];shuffle[i]=shuffle[j];shuffle[j]=d;
            }
            for(var d:shuffle){
                if(d!=side)did|=send(Transport.items(world,worldPosition.relative(d),d.getOpposite()));
                if(isEmpty())break;
            }
            if(!isEmpty())for(var d:shuffle)if(d!=side){
                for(var e:world.getEntities((net.minecraft.world.entity.Entity)null,new AABB(worldPosition.relative(d)),e->!(e instanceof net.minecraft.world.entity.LivingEntity)&&e.isAlive()))
                    did|=send(e.getCapability(Capabilities.Item.ENTITY));
                if(isEmpty())break;
            }
        }
        if(did||cost>0)active(world);
        return did;
    }
}
