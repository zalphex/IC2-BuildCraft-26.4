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

import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Shaft miner with horizontal branches and the independent area-scanning advanced miner. */
public final class Miner extends IndustrialMachine {
    public static final int DRILL=INPUT,PIPE=SECOND,SCANNER=BLADE,BUFFER=18;
    private static final int[] BASIC_SLOTS=java.util.stream.IntStream.concat(java.util.stream.IntStream.of(DRILL,PIPE,SCANNER),
        java.util.stream.IntStream.range(BUFFER,BUFFER+15)).toArray();
    private static final int[] SCAN_SLOTS={SCANNER};
    private enum Result { CONTINUE, COMPLETE, TEMPORARY, BLOCKED }
    private final boolean advanced;
    private BlockPos liquid,scan,tip,branch,last;
    private int layer=Integer.MIN_VALUE,range;
    private ItemStack lootTool=ItemStack.EMPTY;
    private static final int AIR=2,RETRACT=1;
    public Miner(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        advanced=id.equals("advanced_miner");
        if(advanced){ghostSlots(15);duration=20;}
    }
    public BlockPos liquid(){return liquid;}
    public BlockPos scanPosition(){return scan;}
    public boolean blacklist(){return (mode&1)==0;}
    public boolean silk(){return (mode&2)!=0;}
    @Override public int[] getSlotsForFace(Direction side){return advanced?SCAN_SLOTS:BASIC_SLOTS;}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){
        if(slot>=BUFFER)return true;
        if(!advanced&&isTransferring())return false;
        return slot==SCANNER||!advanced&&(slot==DRILL||slot==PIPE);
    }
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack item,Direction side){
        if(slot>=BUFFER&&side!=null){
            if(side==Direction.UP&&(canPlaceItem(DRILL,item)||canPlaceItem(PIPE,item)))return false;
            if(side==Direction.DOWN&&canPlaceItem(SCANNER,item))return false;
        }
        return canPlaceItem(slot,item);
    }
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(slot==SCANNER)return s.is(ic("scanner"))||s.is(ic("advanced_scanner"));
        if(!advanced){
            if(slot==DRILL)return s.is(ic("drill"))||s.is(ic("diamond_drill"))||s.is(ic("iridium_drill"));
            if(slot==PIPE)return s.getItem() instanceof BlockItem;
            if(slot>=BUFFER)return slot<BUFFER+15;
        }
        return slot>=UPGRADE&&slot<18&&super.canPlaceItem(slot,s);
    }
    @Override public int slotLimit(int slot){return slot==SCANNER||slot==DRILL?1:super.slotLimit(slot);}
    @Override public void action(int event,Player p){
        if(!advanced)return;
        if(event==0)scan=null;
        if(!running()&&(event==1||event==2)){mode^=event;lootTool=ItemStack.EMPTY;}
        setChanged();
    }
    private void power(int slot,int voltage,ServerLevel world){
        int n=Charge.insert(getItem(slot),energy,voltage,false);
        if(n>0){useEnergy(n);active(world);}
    }
    @Override boolean perform(ServerLevel world){
        power(SCANNER,advanced?tier:2,world);
        if(advanced)return scanArea(world);
        power(DRILL,3,world);
        var p=findTip(world);
        liquid=null;
        if(getItem(DRILL).isEmpty())return withdraw(world,p);
        if(p.getY()<world.getMinY())return false;
        boolean oldTip=world.getBlockState(p).getValueOrElse(Mining.Pipe.TIP,false);
        if(oldTip){
            Result status=scanLayer(world,p.getY());
            if(status!=Result.COMPLETE)return status==Result.CONTINUE;
            p=p.below();
        }
        if(!getItem(PIPE).is(ic("mining_pipe"))||p.getY()<world.getMinY())return false;
        Result result=mine(world,p);
        if(result==Result.COMPLETE){
            var pipe=((BlockItem)ic("mining_pipe")).getBlock().defaultBlockState();
            if(world.setBlockAndUpdate(p,pipe.setValue(Mining.Pipe.TIP,true))){
                if(oldTip&&world.getBlockState(p.above()).getBlock() instanceof Mining.Pipe)world.setBlockAndUpdate(p.above(),pipe);
                tip=p;getItem(PIPE).shrink(1);last=branch=null;layer=Integer.MIN_VALUE;
            }
        }
        return result==Result.COMPLETE||result==Result.CONTINUE;
    }
    private BlockPos findTip(ServerLevel world){
        // The tip cache is valid only when the shaft still reaches it.
        if(tip!=null&&world.getGameTime()%20!=0&&world.getBlockState(tip).getValueOrElse(Mining.Pipe.TIP,false))return tip;
        BlockPos p=worldPosition.below();
        while(p.getY()>=world.getMinY()){
            var state=world.getBlockState(p);
            if(!(state.getBlock() instanceof Mining.Pipe)||state.getValue(Mining.Pipe.TIP))break;
            p=p.below();
        }
        return tip=p;
    }
    private void store(ServerLevel world,ItemStack stack){
        if(stack.isEmpty())return;
        if(!output(BUFFER,15,List.of(stack),true))Block.popResource(world,worldPosition,stack);
    }
    private boolean withdraw(ServerLevel world,BlockPos p){
        if(mode!=RETRACT){mode=RETRACT;progress=0;}
        duration=20;demand=3;
        if(p.getY()<world.getMinY()||!world.getBlockState(p).getValueOrElse(Mining.Pipe.TIP,false))p=p.above();
        if(p.getY()>=worldPosition.getY()||energy<3)return false;
        if(progress<duration){useEnergy(3);progress++;return true;}
        var current=world.getBlockState(p);
        if(!(current.getBlock() instanceof Mining.Pipe)||!Mining.permitted(world,p,current)||!world.removeBlock(p,false))return false;
        progress=0;tip=null;layer=Integer.MIN_VALUE;branch=null;
        store(world,new ItemStack(ic("mining_pipe")));
        var filler=getItem(PIPE);
        if(!filler.isEmpty()&&!filler.is(ic("mining_pipe"))&&filler.getItem() instanceof BlockItem item){
            var state=item.getBlock().defaultBlockState();
            if(state.canSurvive(world,p)&&world.setBlockAndUpdate(p,state))filler.shrink(1);
        }
        return true;
    }
    private Result scanLayer(ServerLevel world,int y){
        var scanner=getItem(SCANNER);
        if(scanner.isEmpty())return Result.COMPLETE;
        if(layer!=y){
            boolean high=scanner.is(ic("advanced_scanner"));
            if(!Charge.use(scanner,high?250:50))return Result.TEMPORARY;
            layer=y;range=high?6:3;branch=null;last=null;
        }
        if(branch!=null&&Mining.value(world.getBlockState(branch))>0){
            var status=towards(world,branch);
            if(status!=Result.BLOCKED)return status==Result.COMPLETE?Result.CONTINUE:status;
        }
        BlockPos failed=branch;
        branch=null;
        for(int x=-range;x<=range;x++)for(int z=-range;z<=range;z++){
            var p=new BlockPos(worldPosition.getX()+x,y,worldPosition.getZ()+z);
            if(p.equals(failed)||Mining.value(world.getBlockState(p))<=0)continue;
            var result=towards(world,p);
            if(result==Result.BLOCKED)continue;
            branch=p;
            return result==Result.COMPLETE?Result.CONTINUE:result;
        }
        return Result.COMPLETE;
    }
    private Result towards(ServerLevel world,BlockPos dst) {
        int x=worldPosition.getX(),z=worldPosition.getZ();
        int dx=Math.abs(dst.getX()-x),dz=-Math.abs(dst.getZ()-z),error=dx+dz;
        int sx=Integer.signum(dst.getX()-x),sz=Integer.signum(dst.getZ()-z);
        while(x!=dst.getX()||z!=dst.getZ()){
            boolean follow=last==null?x==worldPosition.getX()&&z==worldPosition.getZ():x==last.getX()&&z==last.getZ();
            if(error*2>dz){error+=dz;x+=sx;}else {error+=dx;z+=sz;}
            var p=new BlockPos(x,dst.getY(),z);
            var state=world.getBlockState(p);
            if(!follow&&(state.isAir()||state.getBlock() instanceof LiquidBlock&&!state.getFluidState().isSource()))continue;
            var ret=mine(world,p);
            if(ret==Result.COMPLETE)last=p;
            return ret;
        }
        last=null;return Result.COMPLETE;
    }
    private Result mine(ServerLevel world,BlockPos p){
        BlockState state=world.getBlockState(p);var drill=getItem(DRILL);
        boolean air=state.isAir();
        if(!air){
            if(state.getBlock() instanceof LiquidBlock&&state.getFluidState().isSource()){
                liquid=p;
                for(var dir:Mining.SIDES){
                    var at=worldPosition.relative(dir);
                    if(world.isLoaded(at)&&world.getBlockEntity(at) instanceof Pump pump&&pump.id.equals("pump"))return Result.TEMPORARY;
                }
                return Result.BLOCKED;
            }
            if(state.getBlock() instanceof Mining.Pipe||state.is(Blocks.CHEST)||state.getDestroySpeed(world,p)<0||
                state.requiresCorrectToolForDrops()&&!drill.isCorrectToolForDrops(state))return Result.BLOCKED;
        }
        int next=air?AIR:drill.is(ic("drill"))?3:drill.is(ic("diamond_drill"))?4:5;
        if(next!=mode){mode=next;progress=0;}
        duration=mode==3?200:mode==4?50:20;
        demand=switch(mode){case AIR->3;case 3->6;case 4->20;default->200;};
        if(progress<duration){
            if(!useEnergy(demand))return Result.TEMPORARY;
            progress++;return Result.CONTINUE;
        }
        if(!air){
            int depth=2*(worldPosition.getY()-p.getY());
            int cost=mode==3?50:mode==4?80:800;
            if(energy<depth||Charge.get(drill)<cost)return Result.TEMPORARY;
            if(!Mining.permitted(world,p,state))return Result.BLOCKED;
            var drops=Mining.drops(world,p,state,Mining.tool(world,mode==5&&PowerTools.silk(world,drill),mode==5?3:0));
            if(!world.removeBlock(p,false))return Result.BLOCKED;
            useEnergy(depth);Charge.use(drill,cost);
            for(var stack:drops)store(world,stack);
        }
        progress=0;return Result.COMPLETE;
    }
    private BlockPos next(int size){
        int x=worldPosition.getX(),z=worldPosition.getZ();
        if(scan==null)return new BlockPos(x-size,worldPosition.getY()-1,z-size);
        if(scan.getX()<x+size)return scan.east();
        if(scan.getZ()<z+size)return new BlockPos(x-size,scan.getY(),scan.getZ()+1);
        return new BlockPos(x-size,scan.getY()-1,z-size);
    }
    private boolean scanArea(ServerLevel world){
        ItemStack scanner=getItem(SCANNER);
        if(energy<512||powered()||scan!=null&&scan.getY()<world.getMinY()||Charge.get(scanner)<64){releaseWorkArea();return false;}
        if(++progress<20)return true;
        progress=0;
        int size=scanner.is(ic("advanced_scanner"))?32:16;
        int left=5*(1+overclockers);
        if(lootTool.isEmpty())lootTool=Mining.tool(world,silk(),0);
        while(left-->0&&Charge.get(scanner)>=64){
            var target=next(size);
            if(target.getY()<world.getMinY()){scan=target;releaseWorkArea();break;}
            if(!world.getWorldBorder().isWithinBounds(target)){scan=target;continue;}
            if(!reach(world,target)){progress=19;return true;}
            scan=target;
            Charge.use(scanner,64);
            var state=world.getBlockState(scan);
            if(state.isAir()||state.getBlock() instanceof LiquidBlock||state.getDestroySpeed(world,scan)<0||state.hasBlockEntity()&&Mining.value(state)==0)continue;
            var drops=Mining.drops(world,scan,state,lootTool);
            if(drops.isEmpty())continue;
            boolean found=false;
            outer:for(int i=0;i<15;i++)if(!ghost(i).isEmpty())for(var stack:drops)if(Upgrade.same(ghost(i),stack)){found=true;break outer;}
            if(found==blacklist()||!Mining.permitted(world,scan,state))continue;
            if(!world.removeBlock(scan,false))continue;
            useEnergy(512);
            for(var stack:drops)Mining.distribute(world,worldPosition,stack);
            break;
        }
        return true;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        var p=in.read("MineTarget",BlockPos.CODEC).orElse(null);
        scan=p!=null&&Math.abs((long)p.getX()-worldPosition.getX())<=32&&Math.abs((long)p.getZ()-worldPosition.getZ())<=32&&p.getY()<worldPosition.getY()?p:null;
        tip=branch=last=liquid=null;layer=Integer.MIN_VALUE;lootTool=ItemStack.EMPTY;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);if(scan!=null)out.store("MineTarget",BlockPos.CODEC,scan);
    }
}
