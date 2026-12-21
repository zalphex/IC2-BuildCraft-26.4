package industry.ic2;

import java.io.*;
import java.util.*;
import java.util.function.Supplier;
import java.nio.charset.StandardCharsets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;

public final class Content {
    public interface Named {String machineId();}
    public interface Factory {
        Machine make(BlockEntityType<Machine> type, BlockPos pos, BlockState state);
    }
    public interface Transfer {
        void run(ServerLevel level, BlockPos pos, boolean fluid);
    }

    private final Factory factory;
    final String namespace;
    private final Supplier<BlockEntityType<Machine>> type;
    private final List<Supplier<Block>> machines = new ArrayList<>();

    private static final class ReinforcedDoor extends DoorBlock {
        ReinforcedDoor(Properties p){
            super(BlockSetType.IRON,p.strength(50,90).sound(BlockSoundSets.METAL).noOcclusion().requiresCorrectToolForDrops());
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext placement){
            if(placement.getClickedFace()!=Direction.UP)return null;
            // ItemIC2Door passed an initial left hinge to the vanilla adjacency logic.
            return super.getStateForPlacement(BlockPlaceContext.at(placement,placement.getClickedPos(),Direction.UP));
        }
    }

    private record Mineral(float hardness,float resistance,boolean metal){
        Block create(String id,BlockBehaviour.Properties properties){
            boolean deep=id.startsWith("deepslate_");
            return new Block(properties.strength(hardness,resistance).requiresCorrectToolForDrops()
                .sound(deep?BlockSoundSets.DEEPSLATE:metal?BlockSoundSets.METAL:BlockSoundSets.STONE)
                .mapColor(deep?MapColor.DEEPSLATE:metal?MapColor.METAL:MapColor.STONE));
        }
    }

    public static List<String[]> rows(Class<?> owner, String name) {
        try (var in = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(owner.getResourceAsStream("/"+name),name), StandardCharsets.UTF_8))) {
            return in.lines().filter(line -> !line.isBlank() && !line.startsWith("#"))
                .map(line -> line.split("\t")).toList();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    public Content(String mod, String icon, IEventBus bus, Factory factory, Transfer transfer) {
        this.factory = factory;
        this.namespace=mod;
        var blocks = DeferredRegister.createBlocks(mod);
        var items = DeferredRegister.createItems(mod);
        if(mod.equals("ic2"))Dynamite.BLOCK=blocks.registerBlock("dynamite",p->new Dynamite.Stick(p.noCollision().noOcclusion().instabreak().noLootTable()));
        if(mod.equals("ic2"))blocks.registerBlock("covered_cable",Foam.Covered::new);
        var types = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, mod);
        if(mod.equals("ic2"))Obscuration.register(blocks,types,bus);
        var tabs = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, mod);
        Map<String,Supplier<? extends Item>> all = new LinkedHashMap<>();
        Map<String,Mineral> minerals=new HashMap<>();
        if(mod.equals("ic2"))for(String[] r:rows(Content.class,"ic2-resources.tsv"))
            minerals.put(r[0],new Mineral(Float.parseFloat(r[1]),Float.parseFloat(r[2]),Boolean.parseBoolean(r[3])));
        if(mod.equals("ic2")||factory.getClass().getResource("/"+mod+"-fluids.tsv")!=null)
            FluidCatalog.register(mod,factory.getClass(),bus,all);
        for (String[] row : rows(factory.getClass(), mod+"-registry.tsv")) {
            String kind = row[0], id = row[1];
            if (kind.equals("item")) {
                all.put(id, items.registerItem(id, p -> Equipment.make(id,p)));
                continue;
            }
            Mineral material=minerals.get(id);
            DeferredBlock<Block> block = blocks.registerBlock(id, p -> material!=null?material.create(id,p):switch(kind) {
                case "machine" -> mod.equals("ic2")&&id.equals("crop_stick")?new Crop.Stick(p,this):new MachineBlock(MachineSpec.of(mod,id).properties(p), this, id);
                case "pipe" -> mod.equals("ic2")
                    ? new LiquidPipe.PipeBlock(p.strength(1,5).sound(BlockSoundSets.METAL).noOcclusion(),id,this)
                    : Conduit.create(p.strength(0.5F).sound(BlockSoundSets.METAL).noOcclusion(),id,transfer);
                case "cable" -> Conduit.create(p.strength(0.5F).sound(BlockSoundSets.METAL).noOcclusion(), id, transfer);
                case "block" -> switch(id){
                    case "wood_scaffold","reinforced_wood_scaffold","iron_scaffold","reinforced_iron_scaffold" -> new Scaffold(id,p);
                    case "foam","reinforced_foam" -> new Foam(p,id.equals("reinforced_foam"));
                    case "resin_sheet","rubber_sheet","wool_sheet" -> new Sheet(id,p);
                    case "mining_pipe" -> new Mining.Pipe(p.strength(6,6).sound(BlockSoundSets.METAL).noOcclusion());
                    case "rubber_wood" -> new RubberWood(p.strength(1).sound(BlockSoundSets.WOOD).ignitedByLava());
                    case "rubber_leaves" -> new RubberWood.Crown(p);
                    case "rubber_sapling" -> new RubberWood.Sapling(p);
                    case "iron_fence" -> new FieldDevice.Rail(p.strength(5,10).sound(BlockSoundSets.METAL).noOcclusion());
                    case "reinforced_door" -> new ReinforcedDoor(p);
                    case "reinforced_glass" -> new TransparentBlock(p.strength(5,108).noOcclusion().sound(BlockSoundSets.GLASS));
                    case "refractory_bricks" -> new Block(p.strength(2,6).requiresCorrectToolForDrops());
                    default -> id.endsWith("_wall")?new Block(p.strength(3,18).sound(BlockSoundSets.STONE)):new Block(p.strength(4,7).sound(BlockSoundSets.METAL));
                };
                default -> throw new IllegalArgumentException(kind);
            });
            if (kind.equals("machine")||kind.equals("pipe")&&mod.equals("ic2")) machines.add(block);
            if(mod.equals("ic2")&&id.equals("barrel"))all.put(id,items.registerItem(id,p->new Barrel.Portable(block.get(),p.useBlockDescriptionPrefix())));
            else if(mod.equals("ic2")&&(id.equals("rubber_sapling")||id.equals("rubber_wood")))
                all.put(id,items.registerItem(id,p->new BlockItem(block.get(),p.useBlockDescriptionPrefix().component(net.minecraft.core.component.DataComponents.COOKING_FUEL,Equipment.fuel(id.equals("rubber_wood")?300:80)))));
            else if(kind.equals("machine")&&mod.equals("ic2"))all.put(id,items.registerItem(id,p->{
                if(id.equals("itnt"))IndustrialDispenser.attach(p);
                return new BlockItem(block.get(),p.useBlockDescriptionPrefix().rarity(Rarity.valueOf(MachineSpec.forBlock(id).rarity())));
            }));
            else if(mod.equals("ic2")&&id.equals("reinforced_door"))
                all.put(id,items.registerItem(id,p->new DoubleHighBlockItem(block.get(),p.useBlockDescriptionPrefix().stacksTo(8))));
            else all.put(id,items.registerSimpleBlockItem(id,block));
        }
        type = types.register("factory", () -> new BlockEntityType<>(this::create,
            machines.stream().map(Supplier::get).toArray(Block[]::new)));
        bus.addListener((net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent e)->Transport.register(e,type(),mod));
        tabs.register("equipment", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup."+mod))
            .icon(() -> new ItemStack(all.get(icon).get()))
            .withTabFactory(Seasonal.Tab::new)
            .displayItems((ctx,out) -> all.values().forEach(i -> {
                var item=i.get();
                if(item instanceof TestMeter||!IC2Profile.visible(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath()))return;
                if(IC2Profile.classic()&&item instanceof BucketItem&&!net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath().equals("coolant_bucket"))return;
                if(item instanceof CropCard.Bag){
                    for(var card:CropCard.all())out.accept(new CropCard.Seed(card,1,1,1,1,4).bag());
                    return;
                }
                out.accept(item);
                if(item==Stacks.ic("fluid_cell")){
                    out.accept(Stacks.filled("minecraft:water",1000));out.accept(Stacks.filled("minecraft:lava",1000));
                    for(var fluid:FluidCatalog.all())out.accept(Stacks.filled(fluid.id(),1000));
                }
                if(item instanceof FluidGear gear)out.accept(FluidGear.with(new ItemStack(item),gear.liquid,gear.capacity));
                if(item instanceof Equipment.Cell cell){
                    ItemStack stack=new ItemStack(item);
                    Charge.set(stack,cell.spec.capacity());
                    out.accept(stack);
                }
            })).build());
        blocks.register(bus);
        items.register(bus);
        types.register(bus);
        tabs.register(bus);
    }

    public static String id(BlockState state) {
        return switch (state.getBlock()) {
            case Named named -> named.machineId();
            case Conduit c -> c.id;
            case Crop.Stick stick -> "crop_stick";
            case MachineBlock m -> m.id;
            default -> "";
        };
    }

    Machine create(BlockPos pos, BlockState state) {
        if(state.getBlock() instanceof Crop.Stick)return new Crop(type.get(),pos,state);
        return state.getBlock() instanceof LiquidPipe.PipeBlock?new LiquidPipe(type.get(),pos,state):factory.make(type.get(),pos,state);
    }
    BlockEntityType<Machine> type() { return type.get(); }
}
