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

/** State common to builders, engines, pipes and the factory. Power is counted in microjoules. */
public class Station extends Machine {
    public static final long MJ=1_000_000L;
    protected long micro,limit;
    protected UUID owner;
    protected String placedBy="";
    @Override public String ownerName(){
        if(owner==null)return "";
        if(level instanceof ServerLevel w){
            var player=w.getServer().getPlayerList().getPlayer(owner);
            if(player!=null)return player.getGameProfile().name();
        }
        return placedBy;
    }
    Set<String> earned;
    protected int control;
    private long controlUntil;
    public Station(BlockPos p,BlockState s,int slots){super(TYPE.get(),p,s,slots);}
    @Override public String unit(){return "MJ";}
    static final List<Direction> ORDER=List.of(Direction.EAST,Direction.SOUTH,Direction.DOWN,Direction.WEST,Direction.NORTH,Direction.UP);
    static Direction next(Direction side){return ORDER.get((ORDER.indexOf(side==null?Direction.DOWN:side)+1)%6);}
    public Boolean hasWork(){
        return switch(this){
            case LaserTable table->table.target()>0;
            case Distiller d->d.ready();
            case AutoBench b->b.ready();
            case Bore b->b.isPump()?null:Boolean.valueOf(!b.complete());
            default->null;
        };
    }
    @Override public void action(int event,Player p){
        if(event>=100&&event<100+tanks.size()&&p.containerMenu instanceof FactoryMenu menu&&menu.pos.equals(worldPosition)
                &&!menu.getCarried().isEmpty()&&menu.stillValid(p))VesselClick.transfer(this,event-100,p,menu);
    }
    public boolean providesItems(Direction side){return false;}
    public Joules receiver(Direction d){return null;}
    public net.neoforged.neoforge.transfer.energy.EnergyHandler rf(Direction d){return null;}
    private Flux[] converted;
    private Flux.Battery fluxBattery;
    final net.neoforged.neoforge.transfer.energy.EnergyHandler energyPort(Direction d){
        var nativePort=rf(d);
        if(nativePort!=null||!Settings.bridge()||!(this instanceof Powered||this instanceof ResourceDuct)
            ||receiver(d)!=this)return nativePort;
        if(converted==null){converted=new Flux[7];fluxBattery=new Flux.Battery(this);}
        int i=d==null?6:d.ordinal();
        if(converted[i]==null)converted[i]=new Flux(fluxBattery,d);
        return converted[i];
    }
    public long micro(){return micro;}
    public long limit(){return limit;}
    @Override public int energy(){return (int)Math.min(Integer.MAX_VALUE,micro/MJ);}
    @Override public int energyCapacity(){return (int)Math.min(Integer.MAX_VALUE,limit/MJ);}
    @Override public Component status(){
        var line=super.status().copy();
        if(limit>0)line.append("  "+Settings.number(micro/(double)MJ)+"/"+Settings.energy(limit/(double)MJ));
        return line;
    }
    public void control(int value){if(this instanceof Filler&&value==3&&control()!=3&&Milestones.extra())Milestones.grant(this,"building_for_the_future");control=value;controlUntil=level.getGameTime()+2;}
    public int control(){return level!=null&&controlUntil>=level.getGameTime()?control:0;}
    @Override public int comparator(){return duration==0&&limit==0&&getContainerSize()==0?0:super.comparator();}
    @Override public void placed(net.minecraft.world.entity.LivingEntity placer,ItemStack item){
        if(placer!=null){
            owner=placer.getUUID();
            placedBy=placer instanceof Player p?p.getGameProfile().name():placer.getName().getString();
            setChanged();
        }
        if(placer instanceof Player p)Milestones.placed(p,this);
        neighbor(null);
    }
    public void neighbor(Block changed){}
    public void addDrops(List<ItemStack> drops){
        for(var t:tanks)Shard.add(drops,t.fluid(),t.amount());
    }
    protected void spill(){
        if(!(level instanceof ServerLevel world))return;
        var drops=new ArrayList<ItemStack>();addDrops(drops);
        for(var item:drops)Block.popResource(world,worldPosition,item);
        for(var t:tanks)t.drain(t.amount(),true);
    }
    protected int autoOutput(int i,Direction side,int rate){
        if(!(level instanceof ServerLevel w)||tank(i).amount()==0)return 0;
        var t=tank(i);
        int n=Liquids.insert(w,worldPosition.relative(side),side.getOpposite(),t.fluid(),Math.min(t.amount(),rate),false);
        if(n>0)t.drain(n,true);
        return n;
    }
    public boolean wrench(Player player,BlockHitResult hit){
        var side=facing();
        if(!getBlockState().hasProperty(BlockStateProperties.FACING))return false;
        if(side.getAxis().isVertical())side=Direction.NORTH;
        else side=side.getClockWise();
        turn(side);return true;
    }
    protected void turn(Direction side){
        if(side!=facing()){
            level.setBlockAndUpdate(worldPosition,getBlockState().setValue(BlockStateProperties.FACING,side));
            invalidateCapabilities();changed();
        }
    }
    public InteractionResult interact(Player user,InteractionHand hand,BlockHitResult hit){
        var s=user.getItemInHand(hand);
        if(s.getItem() instanceof Shard)return InteractionResult.PASS;
        if(s.is(item("wrench"))){
            if(!level.isClientSide()&&wrench(user,hit))Milestones.grant(user,"wrenched");
            return InteractionResult.SUCCESS;
        }
        if(s.is(item("debugger"))){
            if(!level.isClientSide())user.sendOverlayMessage(status());
            return InteractionResult.SUCCESS;
        }
        if(s.is(Items.BUCKET)||Stacks.volume(s)>0||FluidGear.container(s)){
            var target=fluidEndpoint();
            if(target!=null&&!target.tanks().isEmpty()){
                if(level.isClientSide())return InteractionResult.SUCCESS;
                if(FluidGear.container(s)?FluidCell.exchange(user,hand,level,worldPosition,hit.getDirection()):target.interactFluid(user,hand,s,hit.getDirection()))
                    return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }
    public boolean open(Player user,BlockHitResult hit){
        var machine=endpoint();
        if(machine!=null&&machine.access(user)&&Layout.get(machine.panel(user))!=null){
            if(!level.isClientSide())user.openMenu(machine);
            return true;
        }
        return false;
    }
    @Override public Machine inventoryEndpoint(){return getContainerSize()>0?this:null;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){return slot>=0&&slot<getContainerSize();}
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side){return true;}
    @Override protected boolean work(ServerLevel world){return false;}
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        micro=Math.clamp(in.getLongOr("StoredMJ",0),0L,limit);
        owner=in.read("Owner",net.minecraft.core.UUIDUtil.CODEC).orElse(null);
        placedBy=in.getStringOr("PlacedBy","");
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putLong("StoredMJ",micro);
        if(owner!=null){out.store("Owner",net.minecraft.core.UUIDUtil.CODEC,owner);if(!placedBy.isBlank())out.putString("PlacedBy",placedBy);}
    }
    private long updates;
    /** Number of block display invalidations requested since load, before chunk packet coalescing. */
    public final long displayUpdates(){return updates;}
    protected void sync(){
        if(level!=null&&!level.isClientSide()){
            updates++;BlockState s=getBlockState();level.sendBlockUpdated(worldPosition,s,s,Block.UPDATE_CLIENTS);
        }
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public CompoundTag getUpdateTag(HolderGetter.Provider registries){
        var tag=new CompoundTag();writeDisplay(tag,registries);return tag;
    }
    private int[] previousFluid;
    private String[] previousNames;
    private long nextFluidSync;
    protected final boolean fluidChanged(Level world,int interval){
        if(tanks.isEmpty())return false;
        int n=tanks.size();
        if(previousFluid==null){previousFluid=new int[n];previousNames=new String[n];Arrays.fill(previousNames,"");}
        boolean scheduled=world.getGameTime()>=nextFluidSync;
        for(int i=0;i<n;i++){
            if(!previousNames[i].equals(tank(i).fluid())||scheduled&&previousFluid[i]!=tank(i).amount()){
                for(int j=0;j<n;j++){
                    previousNames[j]=tank(j).fluid();previousFluid[j]=tank(j).amount();
                }
                nextFluidSync=world.getGameTime()+interval;
                return true;
            }
        }
        return false;
    }
    protected void writeDisplay(CompoundTag tag,HolderGetter.Provider registries){
        for(int i=0;i<tanks.size();i++){
            var t=tank(i);if(t.amount()==0)continue;
            tag.putString("VisFluid"+i,t.fluid());tag.putInt("VisAmount"+i,t.amount());
        }
    }
    @Override public void handleUpdateTag(ValueInput in){
        for(int i=0;i<tanks.size();i++){
            var t=tank(i);t.drain(t.amount(),true);t.fill(in.getStringOr("VisFluid"+i,""),in.getIntOr("VisAmount"+i,0),true);
        }
    }
    @Override public void onDataPacket(net.minecraft.network.Connection connection,ValueInput in){handleUpdateTag(in);}
}
