package industry.ic2;

import java.util.*;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.level.storage.loot.LootParams;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.model.data.*;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.*;
import static industry.ic2.Stacks.*;

/** Only blocks with at least one printed face need a block entity. Regular walls stay ordinary blocks. */
public final class Obscuration extends BlockEntity {
    public record Sample(BlockState state,Direction face,List<Integer> tints){
        public static final Codec<Sample> CODEC=RecordCodecBuilder.create(i->i.group(
            BlockState.CODEC.fieldOf("source").forGetter(Sample::state),
            Direction.CODEC.fieldOf("side").forGetter(Sample::face),
            Codec.INT.listOf(1,32).fieldOf("colors").forGetter(Sample::tints)).apply(i,Sample::new));
        public Sample{tints=List.copyOf(tints);}
    }
    public record Scan(BlockPos pos,Direction face,boolean offhand,List<Integer> tints) implements CustomPacketPayload{
        static final Type<Scan> TYPE=new Type<>(Identifier.parse("ic2:obscurator"));
        static final StreamCodec<RegistryFriendlyByteBuf,Scan> CODEC=StreamCodec.composite(
            BlockPos.STREAM_CODEC,Scan::pos,Direction.STREAM_CODEC,Scan::face,ByteBufCodecs.BOOL,Scan::offhand,
            ByteBufCodecs.INT.apply(ByteBufCodecs.list(32)),Scan::tints,Scan::new);
        @Override public Type<Scan> type(){return TYPE;}
    }
    @FunctionalInterface public interface Sampler{boolean scan(UseOnContext ctx);}
    public static volatile Sampler client;
    private static DeferredBlock<Block> wall,wire;
    private static DeferredHolder<BlockEntityType<?>,BlockEntityType<Obscuration>> type;
    public static final ModelProperty<Map<Direction,Sample>> FACES=new ModelProperty<>();
    private Map<Direction,Sample> samples=Map.of();
    private ModelData model=ModelData.EMPTY;
    static void register(DeferredRegister.Blocks blocks,DeferredRegister<BlockEntityType<?>> types,IEventBus bus){
        wall=blocks.registerBlock("printed_wall",Wall::new);wire=blocks.registerBlock("printed_cable",Coating::new);
        type=types.register("surface",()->new BlockEntityType<>(Obscuration::new,wall.get(),wire.get()));
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToServer(Scan.TYPE,Scan.CODEC,(scan,ctx)->{
            if(ctx.player() instanceof ServerPlayer p&&p.isShiftKeyDown())capture(p,scan);
        }));
    }
    private Obscuration(BlockPos pos,BlockState state){super(type.get(),pos,state);}
    public static Sample sample(ItemStack s){return data(s).read("ic2_texture",Sample.CODEC).orElse(null);}
    public static boolean capture(Player p,Scan scan){
        if(p.isSpectator()||!(p.level() instanceof ServerLevel world)||scan.tints().isEmpty()||scan.tints().size()>32)return false;
        var pos=scan.pos();
        if(!p.isWithinBlockInteractionRange(pos,1)||!world.isLoaded(pos)||!world.mayInteract(p,pos))return false;
        var s=p.getItemInHand(scan.offhand()?InteractionHand.OFF_HAND:InteractionHand.MAIN_HAND);
        if(!s.is(ic("obscurator"))||Charge.get(s)<20000)return false;
        var state=world.getBlockState(pos);
        if(state.isAir()||state.getRenderShape()!=RenderShape.MODEL||state.getBlock() instanceof TransparentBlock)return false;
        var sample=new Sample(state,scan.face(),scan.tints());
        if(sample.equals(sample(s))||!Charge.use(s,20000,p))return false;
        update(s,t->t.store("ic2_texture",Sample.CODEC,sample));
        return true;
    }
    private static BlockState printable(BlockState s){
        if(s.getBlock() instanceof Wall||s.getBlock() instanceof Coating)return s;
        if(s.getBlock() instanceof Foam.Covered)return s.getValue(Foam.Covered.SKIN)==Foam.Covered.SOFT?null:wire.get().withPropertiesOf(s);
        var key=BuiltInRegistries.BLOCK.getKey(s.getBlock());
        if(key.getNamespace().equals("ic2")&&key.getPath().endsWith("_wall")){
            var name=key.getPath().substring(0,key.getPath().length()-5);
            DyeColor tint=DyeColor.byName(name,null);
            if(tint!=null)return wall.get().defaultBlockState().setValue(Wall.COLOR,tint.getId());
        }
        return null;
    }
    static InteractionResult use(UseOnContext ctx){
        var s=ctx.getItemInHand();var player=ctx.getPlayer();var level=ctx.getLevel();
        if(player==null||player.isSpectator())return InteractionResult.PASS;
        if(player.isShiftKeyDown()){
            if(Charge.get(s)<20000)return InteractionResult.PASS;
            return !level.isClientSide()||client!=null&&client.scan(ctx)?InteractionResult.SUCCESS:InteractionResult.PASS;
        }
        var sample=sample(s);
        if(sample==null||Charge.get(s)<5000)return InteractionResult.PASS;
        var pos=ctx.getClickedPos();var face=ctx.getClickedFace();
        var before=level.getBlockState(pos);var result=printable(before);
        if(result==null)return InteractionResult.PASS;
        if(!player.mayUseItemAt(pos,face,s))return InteractionResult.FAIL;
        if(level instanceof ServerLevel server){
            if(!server.mayInteract(player,pos))return InteractionResult.FAIL;
            if(result!=before&&!server.setBlockAndUpdate(pos,result))return InteractionResult.FAIL;
            if(!(level.getBlockEntity(pos) instanceof Obscuration entity))return InteractionResult.FAIL;
            if(sample.equals(entity.samples.get(face)))return InteractionResult.PASS;
            var map=new EnumMap<Direction,Sample>(Direction.class);map.putAll(entity.samples);map.put(face,sample);
            entity.setSamples(map);entity.setChanged();
            server.sendBlockUpdated(pos,result,result,Block.UPDATE_CLIENTS);
            Charge.use(s,5000,player);
        }
        return InteractionResult.SUCCESS;
    }
    private void setSamples(Map<Direction,Sample> map){
        samples=Map.copyOf(map);
        model=map.isEmpty()?ModelData.EMPTY:ModelData.of(FACES,samples);
        if(level!=null&&level.isClientSide()){
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
        }
    }
    @Override public ModelData getModelData(){return model;}
    public Sample face(Direction side){return samples.get(side);}
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        var all=new EnumMap<Direction,Sample>(Direction.class);
        for(var d:Direction.values())in.read(d.getName(),Sample.CODEC).ifPresent(sample->all.put(d,sample));
        setSamples(all);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);samples.forEach((face,sample)->out.store(face.getName(),Sample.CODEC,sample));
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket(){return ClientboundBlockEntityDataPacket.create(this);}
    @Override public net.minecraft.nbt.CompoundTag getUpdateTag(HolderGetter.Provider registries){return saveCustomOnly(registries);}
    public static final class Wall extends Block implements EntityBlock {
        static final IntegerProperty COLOR=IntegerProperty.create("finish",0,15);
        Wall(Properties p){super(p.strength(3,18).sound(BlockSoundSets.STONE).noLootTable());}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(COLOR);}
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new Obscuration(pos,state);}
        private ItemStack item(BlockState s){return new ItemStack(ic(DyeColor.byId(s.getValue(COLOR)).getName()+"_wall"));}
        @Override protected ItemStack getCloneItemStack(LevelReader level,BlockPos pos,BlockState s,boolean data){return item(s);}
        @Override protected List<ItemStack> getDrops(BlockState s,LootParams.Builder loot){return new ArrayList<>(List.of(item(s)));}
    }
    public static final class Coating extends Foam.Covered implements EntityBlock {
        Coating(Properties p){super(p);}
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new Obscuration(pos,state);}
    }
}
