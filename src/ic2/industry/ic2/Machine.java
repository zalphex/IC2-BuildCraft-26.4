package industry.ic2;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;

/** Shared inventory, persistence and work tickets. Power systems are supplied by each mod. */
public abstract class Machine extends BaseContainerBlockEntity implements WorldlyContainer,FluidPort {
    public static volatile java.util.function.Consumer<Machine> clientLoaded;
    @Override public void onLoad(){
        super.onLoad();
        if(level!=null&&level.isClientSide()&&clientLoaded!=null)clientLoaded.accept(this);
    }
    public final String id;
    protected int energy,burn,progress,cursor,maxEnergy,mode,heat,totalBurn,duration,signal;
    protected int water,lava;
    protected final List<Reservoir> tanks=new ArrayList<>();
    private NonNullList<ItemStack> slots;
    private NonNullList<ItemStack> ghosts=NonNullList.create();
    protected void ghostSlots(int n){ghosts=NonNullList.withSize(n,ItemStack.EMPTY);}
    public int ghostCount(){return ghosts.size();}
    /** Templates are never handed out by a slot, exposed by a capability or dropped when broken. */
    public ItemStack ghost(int i){return i>=0&&i<ghosts.size()?ghosts.get(i):ItemStack.EMPTY;}
    public void template(int i,ItemStack stack){
        if(i<0||i>=ghosts.size())return;
        ghosts.set(i,stack.isEmpty()?ItemStack.EMPTY:stack.copyWithCount(Math.min(stack.getCount(),stack.getMaxStackSize())));
        setChanged();
    }
    private final int[] inventory;
    private boolean dirty;
    private int observedOutput=-1;

    protected Machine(BlockEntityType<Machine> type,BlockPos pos,BlockState state){this(type,pos,state,18);}
    protected Machine(BlockEntityType<Machine> type,BlockPos pos,BlockState state,int count) {
        super(type,pos,state);
        id=Content.id(state);
        slots=NonNullList.withSize(count,ItemStack.EMPTY);
        inventory=IntStream.range(0,count).toArray();
    }
    protected Component getDefaultName(){return Component.translatable(getBlockState().getBlock().getDescriptionId());}
    public Component status() {
        var line=getName().copy();
        if(maxEnergy>0)line.append("  "+energy+"/"+maxEnergy+" "+unit());
        for(var t:tanks)line.append("  "+t.fluid()+" "+t.amount()+"/"+t.capacity()+" mB");
        if(duration>0)line.append("  "+progress+"/"+duration+" t");
        return line;
    }
    public String unit(){return "EU";}
    public void placed(net.minecraft.world.entity.LivingEntity placer,ItemStack item){}
    public void adjustDrop(ItemStack item,boolean wrench){}
    protected boolean packedInventory(){return false;}
    public Machine endpoint(){return this;}
    public Machine fluidEndpoint(){return this;}
    public Machine inventoryEndpoint(){return this;}
    public boolean mayFill(int index,Direction side){return tank(index).input;}
    public boolean mayDrain(int index,Direction side){return tank(index).output;}
    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.fluid.FluidResource> fluidHandler(Direction side){
        Machine machine=fluidEndpoint();
        return machine==null||machine.tanks.isEmpty()?null:new Transport.Tanks(machine,side);
    }
    public net.neoforged.neoforge.transfer.ResourceHandler<net.neoforged.neoforge.transfer.item.ItemResource> itemHandler(Direction side){
        Machine machine=inventoryEndpoint();
        return machine==null?null:new Transport.Items(machine,side);
    }
    public int energy(){return energy;}
    public int energyCapacity(){return maxEnergy;}
    public int mode(){return mode;}
    public int heat(){return heat;}
    public int duration(){return duration;}
    public int progress(){return progress;}
    public int fuelRemaining(){return burn;}
    public int fuelMax(){return totalBurn;}
    public int redstoneOutput(){return signal;}
    public int comparator(){return duration>0 ? Math.clamp((long)progress*15/duration,0,15):
        maxEnergy>0 ? Math.clamp((long)energy*15/maxEnergy,0,15):AbstractContainerMenu.getRedstoneSignalFromContainer(this);}
    public final int analogSignal(){return observedOutput=comparator();}
    public int progressPercent(){return duration>0?Math.clamp((long)progress*100/duration,0,100):-1;}
    public Direction facing(){return getBlockState().hasProperty(BlockStateProperties.FACING)?getBlockState().getValue(BlockStateProperties.FACING):Direction.NORTH;}
    public boolean running(){return getBlockState().hasProperty(BlockStateProperties.LIT)&&getBlockState().getValue(BlockStateProperties.LIT);}
    public boolean powered(){return level!=null && level.hasNeighborSignal(worldPosition);}
    public void action(int event,Player player){}
    public boolean activate(Player player){return false;}
    public int getContainerSize(){return slots.size();}
    protected NonNullList<ItemStack> getItems(){return slots;}
    protected void setItems(NonNullList<ItemStack> items){slots=items;}
    public int[] getSlotsForFace(Direction side){return inventory;}
    public boolean canPlaceItemThroughFace(int slot,ItemStack stack,Direction side){return canPlaceItem(slot,stack);}
    public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side){return slot>=9 && slot<17;}
    public boolean canPlaceItem(int slot,ItemStack stack){return slot>=0&&slot<9;}
    public int slotLimit(int slot){return 64;}
    public String ownerName(){return "";}
    public String panel(Player p){
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(getBlockState().getBlock()).toString();
    }
    public void readings(Readings data){}
    public ItemStack panelItem(int i){return ItemStack.EMPTY;}
    public boolean access(Player p){return true;}
    protected AbstractContainerMenu createMenu(int window,Inventory bag) {
        return FactoryMenu.open(window,bag,this);
    }
    @Override public void writeClientSideData(net.minecraft.server.level.ServerPlayer player,AbstractContainerMenu menu,
            net.minecraft.network.RegistryFriendlyByteBuf out){
        if(menu instanceof FactoryMenu ui)ui.write(out);
    }
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        slots=NonNullList.withSize(inventory.length,ItemStack.EMPTY);
        ContainerHelper.loadAllItems(in,slots);
        if(!ghosts.isEmpty())ContainerHelper.loadAllItems(in.childOrEmpty("Patterns"),ghosts);
        energy=Math.max(0,in.getIntOr("EU",0));
        burn=Math.max(0,in.getIntOr("Burn",0));
        totalBurn=Math.max(burn,in.getIntOr("TotalBurn",0));
        progress=Math.max(0,in.getIntOr("Ticks",0));
        cursor=Math.max(0,in.getIntOr("Cursor",0));
        mode=in.getIntOr("Mode",0);
        heat=in.getIntOr("Heat",0);
        signal=Math.clamp(in.getIntOr("Signal",0),0,15);
        for(var t:tanks)t.load(in.childOrEmpty("Tanks"));
        water=Math.max(0,in.getIntOr("Water",0));
        lava=Math.max(0,in.getIntOr("Lava",0));
        if(!tanks.isEmpty()&&tanks.getFirst().amount()==0) {
            tanks.getFirst().fill("minecraft:water",water,true);
            tanks.getFirst().fill("minecraft:lava",lava,true);
            water=lava=0;
        }
    }
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out,slots);
        if(!ghosts.isEmpty())ContainerHelper.saveAllItems(out.child("Patterns"),ghosts);
        out.putInt("EU",energy);
        out.putInt("Burn",burn);
        out.putInt("TotalBurn",totalBurn);
        out.putInt("Ticks",progress);
        out.putInt("Cursor",cursor);
        out.putInt("Mode",mode);
        out.putInt("Heat",heat);
        out.putInt("Signal",signal);
        if(!tanks.isEmpty()) {
            var group=out.child("Tanks");for(var t:tanks)t.save(group);
        }
        if(water>0)out.putInt("Water",water);
        if(lava>0)out.putInt("Lava",lava);
    }
    public void preRemoveSideEffects(BlockPos pos,BlockState state) {
        if(level!=null)ActiveChunks.removed(level,worldPosition);
        releaseWorkArea();
        if(!packedInventory())super.preRemoveSideEffects(pos,state);
    }
    public final void changed(){dirty=true;}
    private long lastRenew=Long.MIN_VALUE;
    private WorkArea front;
    protected void renew(ServerLevel level){
        long now=level.getGameTime();
        if(lastRenew!=now){lastRenew=now;ActiveChunks.working(level,worldPosition);}
    }
    protected final boolean reach(ServerLevel w,BlockPos target){
        long k=ChunkPos.pack(target);
        if(w.isPositionTickingWithEntitiesLoaded(k)&&(front==null||!front.contains(k)))return true;
        if(!ActiveChunks.enabled())return false;
        if(front==null)front=new WorkArea();
        renew(w);
        return front.reach(w,k);
    }
    protected final void releaseWorkArea(){
        if(front!=null&&level instanceof ServerLevel w)front.close(w);
        front=null;
    }
    public final int workChunks(){return front==null?0:front.size();}
    @Override public void setRemoved(){releaseWorkArea();super.setRemoved();}
    @Override public void onChunkUnloaded(){releaseWorkArea();super.onChunkUnloaded();}
    protected final void active(ServerLevel level){dirty=true;renew(level);}
    public final void setSignal(int strength) {
        int value=Math.clamp(strength,0,15);
        if(signal!=value) {
            signal=value;dirty=true;
            if(level!=null)level.updateNeighborsAt(worldPosition,getBlockState().getBlock());
        }
    }
    public int burnValue(ItemStack stack) {
        if(stack.isEmpty())return 0;
        if(stack.is(Stacks.ic("filled_fuel_can")))return Math.clamp(2L*Stacks.data(stack).getIntOr("value",0),0,Integer.MAX_VALUE);
        if(stack.is(Stacks.ic("coke")))return 3200;
        if(stack.is(Stacks.ic("rubber_wood")))return 300;
        if(stack.is(Stacks.ic("rubber_sapling")))return 80;
        if(stack.is(Items.LAVA_BUCKET))return 20000;
        if(!(level instanceof ServerLevel server))return stack.has(DataComponents.COOKING_FUEL)?1:0;
        return ResolvableInt.getFromItem(stack,DataComponents.COOKING_FUEL,CookingFuel::burnTime,getLootContext(server,stack),0);
    }
    protected final int consumeFuel(int slot,boolean liquids) {
        var stack=getItem(slot);
        if(stack.isEmpty()||!liquids&&Stacks.volume(stack)>0)return 0;
        int n=burnValue(stack);
        if(n<=0)return 0;
        ItemStackTemplate rest=stack.getItem().getCraftingRemainder(stack);
        if(rest!=null && stack.getCount()>1)return 0;
        stack.shrink(1);
        if(rest!=null)setItem(slot,rest.create());
        dirty=true;
        return n;
    }
    public Reservoir tank(int index){return tanks.get(index);}
    public List<Reservoir> tanks(){return Collections.unmodifiableList(tanks);}
    protected Reservoir addTank(String name,int size,boolean input,boolean output,Predicate<String> valid) {
        Reservoir t=new Reservoir(name,size,input,output,valid,this::changed);
        tanks.add(t);return t;
    }
    public int capacity(){return tanks.isEmpty()?0:tanks.getFirst().capacity();}
    public int water(){return tanks.isEmpty()?water:tank(0).available("minecraft:water");}
    public int lava(){return tanks.isEmpty()?lava:tank(0).available("minecraft:lava");}
    public boolean sendFluid(){return !tanks.isEmpty()&&tank(0).output;}
    public boolean acceptsFluid(boolean hot) {
        return !tanks.isEmpty()&&tank(0).input&&tank(0).space()>0&&tank(0).accepts(hot?"minecraft:lava":"minecraft:water");
    }
    public void changeFluid(boolean hot,int amount) {
        if(tanks.isEmpty())throw new IllegalStateException(id);
        var t=tank(0);
        String fluid=hot?"minecraft:lava":"minecraft:water";
        if(amount>0&&t.fill(fluid,amount,false)==amount)t.fill(fluid,amount,true);
        else if(amount<0&&t.available(fluid)>=-amount)t.drain(-amount,true);
        else if(amount!=0)throw new IllegalArgumentException("Invalid volume for "+id);
        setChanged();
    }
    public boolean interactFluid(Player player,InteractionHand hand,ItemStack stack) {
        return interactFluid(player,hand,stack,null);
    }
    public boolean interactFluid(Player player,InteractionHand hand,ItemStack stack,Direction side) {
        if(tanks.isEmpty())return false;
        int volume=Stacks.volume(stack);
        for(int index=0;index<tanks.size();index++) {
            var t=tank(index);
            ItemStack result;
            if(volume>0) {
                String type=Stacks.fluid(stack);
                if(!mayFill(index,side)||t.fill(type,volume,false)!=volume)continue;
                result=Stacks.emptied(stack);
                if(result.isEmpty())continue;
                t.fill(type,volume,true);
            } else {
                if(!mayDrain(index,side)||t.amount()<1000)continue;
                result=Stacks.vessel(stack,t.fluid());
                if(result.isEmpty())continue;
                t.drain(1000,true);
            }
            player.setItemInHand(hand,ItemUtils.createFilledResult(stack,player,result));
            setChanged();
            player.sendOverlayMessage(status());
            return true;
        }
        return false;
    }
    void bucket(Player player,InteractionHand hand,ItemStack stack,Direction side) {
        if(!interactFluid(player,hand,stack,side))player.sendOverlayMessage(status());
    }
    protected boolean loadTank(int from,int to,int index) {
        var s=getItem(from);
        if(s.isEmpty())return false;
        var t=tank(index);
        var op=Vessels.drain(s,t::accepts,t.space());
        if(op==null||t.fill(op.liquid(),op.amount(),false)!=op.amount()||!transferContainer(from,to,op))return false;
        t.fill(op.liquid(),op.amount(),true);return true;
    }
    protected boolean unloadTank(int from,int to,int index) {
        var s=getItem(from);var t=tank(index);
        if(s.isEmpty()||t.amount()==0)return false;
        var op=Vessels.fill(s,t.fluid(),t.amount());
        if(op==null||!transferContainer(from,to,op))return false;
        t.drain(op.amount(),true);return true;
    }
    private boolean transferContainer(int from,int to,Vessels.Move op){
        if(!op.complete()){setItem(from,op.result());return true;}
        if(!op.result().isEmpty()&&!output(to,1,List.of(op.result()),true))return false;
        getItem(from).shrink(1);return true;
    }
    protected boolean output(List<ItemStack> products,boolean commit){return output(9,8,products,commit);}
    public boolean output(int start,int count,List<ItemStack> products,boolean commit) {
        if(products.isEmpty())return true;
        if(start<0||start+count>slots.size())return false;
        if(count==1&&products.size()==1){
            ItemStack product=products.getFirst(),old=slots.get(start);
            if(product.isEmpty())return true;
            if(!old.isEmpty()&&!ItemStack.isSameItemSameComponents(old,product))return false;
            int n=old.getCount()+product.getCount();
            if(n>Math.min(slotLimit(start),product.getMaxStackSize()))return false;
            if(commit){slots.set(start,product.copyWithCount(n));dirty=true;}
            return true;
        }
        // Check all outputs on a copy. Failed batches have no side effects.
        ItemStack[] stage=new ItemStack[count];
        for(int i=0;i<count;i++)stage[i]=slots.get(i+start);
        for(var product:products) {
            int left=product.getCount();
            for(int pass=0;pass<2&&left>0;pass++)for(int i=0;i<count&&left>0;i++) {
                var old=stage[i];
                if(pass==0?old.isEmpty()||!ItemStack.isSameItemSameComponents(old,product):!old.isEmpty())continue;
                int n=Math.min(left,Math.min(product.getMaxStackSize(),slotLimit(start+i))-old.getCount());
                if(n>0){stage[i]=product.copyWithCount(old.getCount()+n);left-=n;}
            }
            if(left>0)return false;
        }
        if(commit){for(int i=0;i<count;i++)slots.set(start+i,stage[i]);dirty=true;}
        return true;
    }
    protected abstract boolean work(ServerLevel world);
    protected boolean clock(ServerLevel world){return true;}
    public static void tick(Level level,BlockPos pos,BlockState state,Machine m) {
        if(!(level instanceof ServerLevel world)||!m.clock(world))return;
        int before=m.energy,progress=m.progress,cursor=m.cursor,burn=m.burn,heat=m.heat;
        boolean running=m.work(world);
        if(m.isRemoved())return;
        boolean switchLight=state.hasProperty(BlockStateProperties.LIT)&&running!=m.running();
        boolean save=m.dirty||before!=m.energy||progress!=m.progress||cursor!=m.cursor||burn!=m.burn||heat!=m.heat;
        if(!switchLight&&!save)return;
        // A work cycle can remove its own block (e.g. overheating).
        // Recheck identity only when we are about to modify the level.
        if(world.getBlockEntity(pos)!=m)return;
        if(switchLight)world.setBlock(pos,m.getBlockState().setValue(BlockStateProperties.LIT,running),2);
        if(save){
            m.dirty=false;world.blockEntityChanged(pos);
            // Marking a chunk unsaved does not cause the vanilla comparator to re-sample.
            if(m.observedOutput==-1){
                // A comparator installed by a structure has no initial player placement query.
                // Invite a first sample, then skip the calculation unless one is actually listening.
                m.observedOutput=-2;
                world.updateNeighbourForOutputSignal(pos,state.getBlock());
            }else if(m.observedOutput>=0){
                int now=m.comparator();
                if(now!=m.observedOutput){
                    m.observedOutput=now;
                    world.updateNeighbourForOutputSignal(pos,state.getBlock());
                }
            }
        }
    }
}
