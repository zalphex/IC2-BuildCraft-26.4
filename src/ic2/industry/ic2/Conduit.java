package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;

public class Conduit extends PipeBlock {
    record Wire(String metal,int layers,int width,double loss,int capacity,boolean paint) {
        int insulation(){
            if(IC2Profile.classic())return switch(metal){
                case "tin"->3;
                case "iron"->layers==0?0:EnergyGrid.power(layers+1);
                case "copper","gold"->EnergyGrid.power(layers);
                default->9001;
            };
            return metal.equals("detector")||metal.equals("splitter")||metal.equals("glass")?
                Integer.MAX_VALUE:EnergyGrid.power(layers+(metal.equals("tin")?0:1));
        }
        Wire profile(){
            if(!IC2Profile.classic())return this;
            double classicLoss=switch(metal){
                case "tin","glass"->.025;
                case "copper"->.3-.1*layers;
                case "gold"->.5-.05*layers;
                case "iron"->layers==0?1:1-.05*(1<<(layers-1));
                default->.5;
            };
            int voltage=switch(metal){
                case "tin"->5;
                case "glass"->512;
                case "copper"->32;
                case "gold"->128;
                default->2048;
            };
            return new Wire(metal,layers,width,classicLoss,voltage,paint);
        }
    }
    private static final Map<String,Wire> WIRES=new LinkedHashMap<>();
    static {
        for(var r:Content.rows(Conduit.class,"ic2-cables.tsv"))
            WIRES.put(r[0],new Wire(r[1],Integer.parseInt(r[2]),Integer.parseInt(r[3]),Double.parseDouble(r[4]),Integer.parseInt(r[5]),r[6].equals("1")).profile());
    }
    static final EnumProperty<DyeColor> COLOR=EnumProperty.create("color",DyeColor.class);
    final String id;
    final boolean cable,fluid,industrial;
    final Wire wire;
    private final Content.Transfer transfer;
    static Set<String> names(){return WIRES.keySet();}
    static Conduit create(Properties p,String id,Content.Transfer transfer) {
        Wire w=WIRES.get(id);
        if(w!=null&&w.paint)return new Painted(p,id);
        if(id.equals("splitter_cable")||id.equals("detector_cable"))return new Logic(p,id);
        return new Conduit(p,id,transfer);
    }
    private static int diameter(String name){
        if(WIRES.containsKey(name))return WIRES.get(name).width;
        return name.endsWith("_tiny")?4:name.endsWith("_small")?6:name.endsWith("_large")?10:8;
    }
    Conduit(Properties properties,String id,Content.Transfer transfer) {
        super(diameter(id),properties);
        this.id=id;wire=WIRES.get(id);cable=wire!=null;industrial=transfer==null;
        fluid=!cable&&(industrial||id.endsWith("_fluid_pipe"));
        this.transfer=id.startsWith("wooden_")?transfer:null;
        BlockState base=stateDefinition.any();
        for(var prop:PROPERTY_BY_DIRECTION.values())base=base.setValue(prop,false);
        if(base.hasProperty(COLOR))base=base.setValue(COLOR,DyeColor.BLACK);
        if(base.hasProperty(BlockStateProperties.POWERED))base=base.setValue(BlockStateProperties.POWERED,false);
        registerDefaultState(base);
    }
    protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(NORTH,EAST,SOUTH,WEST,UP,DOWN);}
    private static final class Painted extends Conduit {
        Painted(Properties p,String id){super(p,id,null);}
        protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(COLOR);}
    }
    private static final class Logic extends Conduit {
        Logic(Properties p,String id){super(p,id,null);}
        protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){super.createBlockStateDefinition(b);b.add(BlockStateProperties.POWERED);}
    }
    public static DyeColor color(BlockState state){return state.hasProperty(COLOR)?state.getValue(COLOR):DyeColor.BLACK;}
    static boolean compatible(BlockState a,BlockState b) {
        var c=color(a);var d=color(b);
        return c==DyeColor.BLACK||d==DyeColor.BLACK||c==d;
    }
    boolean conducting(BlockState s){return cable&&(!id.equals("splitter_cable")||!s.getValue(BlockStateProperties.POWERED));}
    private boolean links(BlockState self,BlockState state) {
        state=Foam.Covered.wire(state);
        if(state.getBlock() instanceof Conduit other)return cable==other.cable&&fluid==other.fluid&&compatible(self,state);
        if(cable)return state.getBlock() instanceof MachineBlock b&&b.industrial;
        return fluid?state.getBlock() instanceof MachineBlock:state.hasBlockEntity();
    }
    BlockState connections(BlockState state,LevelReader level,BlockPos pos){
        for(var e:PROPERTY_BY_DIRECTION.entrySet())state=state.setValue(e.getValue(),links(state,level.getBlockState(pos.relative(e.getKey()))));
        return state;
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connections(defaultBlockState(),context.getLevel(),context.getClickedPos());
    }
    @Override protected BlockState updateShape(BlockState s,LevelReader world,ScheduledTickAccess ticks,BlockPos pos,
                                     Direction dir,BlockPos other,BlockState neighbor,RandomSource random) {
        return s.setValue(PROPERTY_BY_DIRECTION.get(dir),links(s,neighbor));
    }
    @Override protected void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moved) {
        if(level.isClientSide())return;
        if(cable&&(old.getBlock()!=this||color(old)!=color(state)))EnergyGrid.invalidate(level,pos);
        if(id.equals("splitter_cable"))updateSwitch(state,level,pos);
        if(transfer!=null&&old.getBlock()!=this)level.scheduleTick(pos,this,1+Math.floorMod(pos.hashCode(),10));
    }
    private void updateSwitch(BlockState s,Level level,BlockPos pos) {
        boolean powered=level.hasNeighborSignal(pos);
        if(s.getValue(BlockStateProperties.POWERED)!=powered){
            level.setBlock(pos,s.setValue(BlockStateProperties.POWERED,powered),2);
            EnergyGrid.invalidate(level,pos);
        }
    }
    @Override protected void neighborChanged(BlockState s,Level level,BlockPos pos,Block from,Orientation o,boolean moved) {
        if(!level.isClientSide()&&id.equals("splitter_cable"))updateSwitch(s,level,pos);
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moved) {
        ActiveChunks.removed(level,pos);
        if(cable)EnergyGrid.invalidate(level,pos);
        if(id.equals("detector_cable"))level.updateNeighborsAt(pos,this);
    }
    @Override protected boolean isSignalSource(BlockState s){return id.equals("detector_cable");}
    @Override protected int getSignal(BlockState s,BlockGetter w,BlockPos pos,Direction d){
        return isSignalSource(s)&&s.getValue(BlockStateProperties.POWERED)?15:0;
    }
    @Override protected boolean hasAnalogOutputSignal(BlockState s){return id.equals("detector_cable");}
    @Override protected int getAnalogOutputSignal(BlockState s,Level w,BlockPos p,Direction d){
        return w instanceof ServerLevel world?Math.clamp((long)EnergyGrid.transmitted(world,p)*15/8192,0,15):0;
    }
    void detect(ServerLevel world,BlockPos pos) {
        var s=world.getBlockState(pos);
        if(s.getBlock() instanceof Foam.Covered){Foam.Covered.detect(world,pos,s);return;}
        if(s.getBlock()==this&&!s.getValue(BlockStateProperties.POWERED)){
            world.setBlockAndUpdate(pos,s.setValue(BlockStateProperties.POWERED,true));
            world.scheduleTick(pos,this,32);
        }
    }
    @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random) {
        if(id.equals("detector_cable")){
            if(EnergyGrid.transmitted(level,pos)==0)level.setBlockAndUpdate(pos,state.setValue(BlockStateProperties.POWERED,false));
            else level.scheduleTick(pos,this,32);
        }
        if(transfer!=null){transfer.run(level,pos,fluid);level.scheduleTick(pos,this,10);}
    }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState s,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit) {
        if(!cable)return InteractionResult.TRY_WITH_EMPTY_HAND;
        String tool=Stacks.id(stack);
        if(tool.equals("ic2:foam")){
            if(level instanceof ServerLevel server&&Foam.Covered.apply(server,pos))stack.consume(1,player);
            return InteractionResult.SUCCESS;
        }
        if(tool.equals("ic2:meter")){
            if(level instanceof ServerLevel server)player.sendOverlayMessage(net.minecraft.network.chat.Component.literal(EnergyGrid.transmitted(server,pos)+" EU/t"));
            return InteractionResult.SUCCESS;
        }
        if(tool.endsWith("_painter")&&tool.startsWith("ic2:")&&wire.paint) {
            String name=Stacks.path(stack);
            DyeColor tint=DyeColor.valueOf(name.substring(0,name.length()-8).toUpperCase(Locale.ROOT));
            if(tint==color(s))return InteractionResult.PASS;
            if(level instanceof ServerLevel server){
                level.setBlockAndUpdate(pos,connections(s.setValue(COLOR,tint),level,pos));
                if(stack.getItem() instanceof Painter painter)painter.consume(stack,player,hand);
                FactorySounds.play(server,pos,"painter");
                EnergyGrid.invalidate(level,pos);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.TRY_WITH_EMPTY_HAND;
    }
    @Override protected void attack(BlockState state,Level world,BlockPos pos,Player user){strip(world,pos,user);}
    static void strip(Level world,BlockPos pos,Player user){
        if(world.isClientSide())return;
        for(var hand:InteractionHand.values())if(user.getItemInHand(hand).is(Stacks.ic("cutter"))
            &&insulate(world,pos,user,hand,Direction.UP,true)==InteractionResult.SUCCESS)break;
    }
    static InteractionResult insulate(Level world,BlockPos pos,Player user,InteractionHand hand,Direction face,boolean cut){
        var current=world.getBlockState(pos);
        var raw=Foam.Covered.wire(current);
        if(user==null||!(raw.getBlock() instanceof Conduit previous)||!previous.cable)return InteractionResult.PASS;
        var tool=user.getItemInHand(hand);
        if(!world.mayInteract(user,pos)||!user.mayUseItemAt(pos,face,tool))return InteractionResult.FAIL;
        if(IC2Profile.classic()&&!cut&&previous.wire.metal.equals("tin"))return InteractionResult.PASS;
        int layers=previous.wire.layers+(cut?-1:1);
        for(var entry:WIRES.entrySet()){
            var wire=entry.getValue();
            if(wire.layers!=layers||!wire.metal.equals(previous.wire.metal))continue;
            int rubber=-1;
            if(!cut&&!user.hasInfiniteMaterials()){
                rubber=user.getInventory().findSlotMatchingItem(new ItemStack(Stacks.ic("rubber")));
                if(rubber<0)return InteractionResult.PASS;
            }
            if(!(world instanceof ServerLevel server))return InteractionResult.SUCCESS;
            DyeColor tint=wire.paint?color(raw):DyeColor.BLACK;
            BlockState next;
            if(current.getBlock() instanceof Foam.Covered){
                next=current.setValue(Foam.Covered.CORE,Foam.Covered.IDs.indexOf(entry.getKey())).setValue(COLOR,tint);
            }else{
                next=Terrain.block(entry.getKey());
                if(next.hasProperty(COLOR))next=next.setValue(COLOR,tint);
                next=((Conduit)next.getBlock()).connections(next,world,pos);
            }
            if(!world.setBlockAndUpdate(pos,next))return InteractionResult.FAIL;
            EnergyGrid.invalidate(world,pos);
            if(rubber>=0)user.getInventory().removeItem(rubber,1);
            if(cut){
                popResource(world,pos,new ItemStack(Stacks.ic("rubber")));
                FactorySounds.play(server,pos,"insulationcutters");
            }
            tool.hurtAndBreak(cut?3:1,user,hand);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }
}
