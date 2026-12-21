package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.block.BreakBlockEvent;

/** World interactions shared by the drills, miners and quarry. */
public final class Mining {
    public static final Direction[] SIDES=Direction.values();
    private static final TagKey<Block> ORES=TagKey.create(Registries.BLOCK,Identifier.parse("c:ores"));
    public static final class Pipe extends Block {
        public static final BooleanProperty TIP=BooleanProperty.create("tip");
        private static final VoxelShape COLUMN=Block.box(6,0,6,10,16,10);
        Pipe(Properties p){
            super(p);
            registerDefaultState(stateDefinition.any().setValue(TIP,false));
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){return null;}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(TIP);}
        @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext ctx){
            return state.getValue(TIP)?Shapes.block():COLUMN;
        }
    }
    public static boolean permitted(ServerLevel world,BlockPos pos,BlockState state){
        if(!world.isLoaded(pos)||!world.getWorldBorder().isWithinBounds(pos)||state.getDestroySpeed(world,pos)<0)return false;
        var worker=FakePlayerFactory.getMinecraft(world);
        return world.mayInteract(worker,pos)&&!NeoForge.EVENT_BUS.post(new BreakBlockEvent(world,pos,state,worker)).isCanceled()
            &&world.getBlockState(pos)==state;
    }
    public static ItemStack tool(ServerLevel world,boolean silk,int fortune){
        ItemStack pick=new ItemStack(Items.DIAMOND_PICKAXE);
        if(silk||fortune>0)pick.enchant(world.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
            .getOrThrow(silk?Enchantments.SILK_TOUCH:Enchantments.FORTUNE),silk?1:fortune);
        return pick;
    }
    public static List<ItemStack> drops(ServerLevel world,BlockPos pos,BlockState state,ItemStack tool){
        return Block.getDrops(state,world,pos,world.getBlockEntity(pos),null,tool);
    }
    private static final Map<Block,Integer> ORE_VALUES=new java.util.concurrent.ConcurrentHashMap<>();
    static void invalidate(){ORE_VALUES.clear();}
    public static int value(BlockState state){
        if(state.isAir())return 0;
        var block=state.getBlock();
        int n=ORE_VALUES.computeIfAbsent(block,Mining::estimate);
        return n>0||Balance.VALUABLES.get().isEmpty()?n:
            IngredientNames.ids(Balance.VALUABLES).contains(BuiltInRegistries.BLOCK.getKey(block).toString())?1:0;
    }
    private static int estimate(Block block){
        var state=block.defaultBlockState();
        if(state.isAir())return 0;
        var key=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        var name=key.getPath();
        int byName=name.endsWith("_ore")||state.is(ORES)?material(name.replace("dense_","").replace("deepslate_","").replace("nether_","")):0;
        int n=block.builtInRegistryHolder().tags().mapToInt(tag->tagValue(tag.location())).max().orElse(0);
        if(block.asItem()!=Items.AIR)n=Math.max(n,block.asItem().builtInRegistryHolder().tags().mapToInt(tag->tagValue(tag.location())).max().orElse(0));
        return Math.max(n,name.startsWith("dense_")?3*byName:byName);
    }
    private static int tagValue(Identifier key){
        if(!key.getNamespace().equals("c"))return 0;
        var tag=key.getPath();
        if(tag.startsWith("ores/"))return material(tag.substring(5)+"_ore");
        if(tag.startsWith("dense_ores/"))return 3*material(tag.substring(11)+"_ore");
        return tag.equals("ores")?1:0;
    }
    private static int material(String name){
        return switch(name){
            case "copper_ore","tin_ore","lead_ore","quartz_ore"->2;
            case "iron_ore","gold_ore","redstone_ore","lapis_ore","silver_ore"->3;
            case "uranium_ore","ruby_ore","green_sapphire_ore","sapphire_ore"->4;
            case "diamond_ore","emerald_ore","tungsten_ore","iridium_ore_block","iridium_ore"->5;
            default->1;
        };
    }
    public static void distribute(ServerLevel level,BlockPos pos,ItemStack stack){
        if(stack.isEmpty())return;
        for(var d:SIDES){
            var target=Transport.items(level,pos.relative(d),d.getOpposite());
            int n=Transport.insert(target,stack,stack.getCount(),false);
            if(n>0)stack.shrink(n);
            if(stack.isEmpty())return;
        }
        Block.popResource(level,pos,stack);
    }
    private Mining(){}
}
