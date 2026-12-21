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

import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.transfer.transaction.Transaction;

public final class Pump extends IndustrialMachine {
    private static final Direction[] LATERAL={Direction.WEST,Direction.SOUTH,Direction.NORTH,Direction.EAST};
    private final boolean electrolysis;
    private BlockPos selected;
    private int retry;

    Pump(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        electrolysis=id.equals("electrolyzer");
        if(electrolysis){duration=200;demand=32;}
    }
    private static int decay(ServerLevel world,BlockPos p) {
        if(!world.isLoaded(p))return -1;
        var state=world.getBlockState(p);
        if(!(state.getBlock() instanceof LiquidBlock))return -1;
        return state.getFluidState().isSource()?0:state.getValue(LiquidBlock.LEVEL);
    }
    /** Follow the gradient upstream, then walk the free surface. A simulation must not drain flowing blocks. */
    static BlockPos source(ServerLevel world,BlockPos p){
        int depth=decay(world,p);
        for(int i=0;i<64;i++){
            BlockPos next=null;
            var up=p.above();
            if(decay(world,up)>=0)next=up;
            else for(var d:Direction.Plane.HORIZONTAL){
                if(decay(world,up.relative(d))>=0){next=up.relative(d);break;}
            }
            if(next==null&&depth>0)for(var d:LATERAL){
                var test=p.relative(d);int level=decay(world,test);
                if(level>=0&&level<depth){next=test;break;}
            }
            if(next==null)break;
            p=next;depth=decay(world,p);
        }
        var seen=new HashSet<BlockPos>();
        for(int i=0;i<64;i++){
            seen.add(p);
            BlockPos next=null;
            for(var d:LATERAL){
                var test=p.relative(d);if(seen.contains(test))continue;
                int level=decay(world,test);
                if(level==0)return test;
                if(level>0){next=test;break;}
            }
            if(next==null)break;
            p=next;
        }
        for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++){
            var test=p.offset(x,0,z);if(decay(world,test)==0)return test;
        }
        return null;
    }
    private boolean pump(ServerLevel world,boolean commit){
        var tank=tank(0);
        if(tank.space()<=0)return false;
        BlockPos p=worldPosition.relative(facing());
        boolean joined=false;
        for(var dir:Mining.SIDES){
            if(dir==Direction.UP)continue;
            var at=worldPosition.relative(dir);
            if(world.isLoaded(at)&&world.getBlockEntity(at) instanceof Miner miner&&miner.id.equals("miner")){
                joined=true;p=miner.liquid();
                if(p==null)return false;
                break;
            }
        }
        if(!joined){
            var from=Transport.fluids(world,p,facing().getOpposite());
            if(from!=null) {
                for(int slot=0;slot<from.size();slot++){
                    var resource=from.getResource(slot);
                    if(resource.isEmpty()||!resource.isComponentsPatchEmpty())continue;
                    var name=Transport.id(resource);
                    if(tank.fill(name,1000,false)==0)continue;
                    try(var tx=Transaction.openRoot()){
                        int n=from.extract(slot,resource,Math.min(1000,tank.space()),tx);
                        if(n<=0)continue;
                        if(commit){
                            tank.updateSnapshots(tx);
                            if(tank.fill(name,n,true)!=n)return false;
                            tx.commit();
                        }
                        return true;
                    }
                }
                return false;
            }
        }
        if(tank.space()<1000)return false;
        if(joined)selected=p;
        else if(selected==null||decay(world,selected)!=0)selected=source(world,p);
        if(selected==null||decay(world,selected)!=0)return false;
        var fluid=BuiltInRegistries.FLUID.getKey(world.getFluidState(selected).getType()).toString();
        if(tank.fill(fluid,1000,false)!=1000)return false;
        if(!commit)return true;
        var current=world.getBlockState(selected);
        if(!Mining.permitted(world,selected,current)||!world.setBlockAndUpdate(selected,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()))return false;
        selected=null;tank.fill(fluid,1000,true);return true;
    }
    private boolean split(ServerLevel world){
        if(tank(0).available("minecraft:water")<40||energy<32){progress=0;return false;}
        var down=worldPosition.below();var up=worldPosition.above();
        if(!(world.getBlockEntity(down) instanceof IndustrialMachine hydrogen)||!hydrogen.id.equals("tank")
            ||!(world.getBlockEntity(up) instanceof IndustrialMachine oxygen)||!oxygen.id.equals("tank")
            ||hydrogen.tank(0).fill("ic2:hydrogen",26,false)!=26||oxygen.tank(0).fill("ic2:oxygen",13,false)!=13){
            progress=0;return false;
        }
        useEnergy(32);
        if(++progress==duration){
            hydrogen.tank(0).fill("ic2:hydrogen",26,true);oxygen.tank(0).fill("ic2:oxygen",13,true);
            tank(0).drain(40,true);progress=0;
        }
        return true;
    }
    @Override boolean perform(ServerLevel world){
        if(electrolysis)return split(world);
        boolean on=false;
        if(retry>0)retry--;
        else if(energy>=(long)demand*duration){
            if(progress>=duration){
                if(pump(world,true)){progress=0;on=true;}else retry=3;
            }else if(pump(world,false)){progress++;useEnergy(demand);on=true;}
            else if(progress==0)retry=3;
        }
        if(unloadTank(INPUT,OUT,0))active(world);
        return on;
    }
    static boolean snow(ServerLevel world,IndustrialMachine target){
        var drop=List.of(new ItemStack(Items.SNOWBALL));
        if(!target.output(OUT,1,drop,false)||water(world,target,false)<1000){target.progress=0;return false;}
        if(!target.useEnergy(target.demand))return false;
        if(++target.progress>=target.duration){
            target.progress=0;
            for(int i=0;i<target.operations&&target.output(OUT,1,drop,false)&&water(world,target,false)>=1000;i++){
                water(world,target,true);target.output(OUT,1,drop,true);
            }
        }
        return true;
    }
    private static int water(ServerLevel world,IndustrialMachine target,boolean drain) {
        int n=0;
        for(var side:Mining.SIDES) {
            var p=target.getBlockPos().relative(side);
            if(world.isLoaded(p)&&world.getBlockEntity(p) instanceof Pump pump&&!pump.electrolysis){
                int available=pump.tank(0).available("minecraft:water");
                n+=pump.tank(0).drain(Math.min(1000-n,available),drain);
                if(n==1000)break;
            }
        }
        return n;
    }
}
