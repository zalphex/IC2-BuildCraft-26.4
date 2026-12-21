package industry.buildcraft;

import industry.ic2.*;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.registries.*;

@Mod("buildcraft")
public final class BuildCraft {
    public static final String MODID="buildcraft";
    private static final Map<String,Supplier<? extends Item>> ALL=new LinkedHashMap<>();
    private static final Map<String,String> TAB=new HashMap<>();
    public static DeferredHolder<BlockEntityType<?>,BlockEntityType<Machine>> TYPE;
    public static Identifier key(String path){return Identifier.fromNamespaceAndPath(MODID,path);}
    public static Block block(String id){return BuiltInRegistries.BLOCK.getOptional(key(id)).orElseThrow();}
    public static Item item(String id){return BuiltInRegistries.ITEM.getOptional(key(id)).orElseThrow();}
    public static ItemStack stack(String id){return new ItemStack(item(id));}
    public static boolean owns(ItemStack s){return !s.isEmpty()&&BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals(MODID);}
    public static List<String[]> rows(String name){return Content.rows(BuildCraft.class,"buildcraft-"+name+".tsv");}
    public BuildCraft(IEventBus bus,ModContainer container) {
        Layout.register(MODID,BuildCraft.class);
        Upgrade.registerVariants(rows("variants"),stack->{
            if(stack.getItem() instanceof Brush.PipeItem)return Brush.color(stack)+1;
            return Card.snapshot(stack)&&Card.header(stack)!=null?1:0;
        });
        LaserRecipe.register(bus);
        Refinery.register(bus);
        bus.addListener((net.neoforged.fml.event.lifecycle.InterModEnqueueEvent event)->{
            if(net.neoforged.fml.ModList.get().isLoaded("theoneprobe"))
                net.neoforged.fml.InterModComms.sendTo(MODID,"theoneprobe","getTheOneProbe",()->new ProbeOverlay());
        });
        Settings.register(container,bus);BuildCommands.register();GateMenu.register(bus);PlannerMenu.register(bus);WireGrid.register();SurveyView.register(bus);BlueprintNet.register(bus);ZoneMap.register(bus);Manual.register(bus);Debugger.register(bus);Milestones.register();OilClimate.register();OilFields.register(bus);QuarrySites.register(bus);
        var blocks=DeferredRegister.createBlocks(MODID);
        var items=DeferredRegister.createItems(MODID);
        var types=DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE,MODID);
        var tabs=DeferredRegister.create(Registries.CREATIVE_MODE_TAB,MODID);
        List<Supplier<Block>> entities=new ArrayList<>();
        for(var row:rows("registry")){
            String kind=row[0],name=row[1];
            TAB.put(name,kind.equals("pipe")?"pipes":
                row[2].contains(":plug_")||row[2].contains(":wire#")?"plugs":"equipment");
            if(kind.equals("item")){
                ALL.put(name,items.registerItem(name,p->Gear.make(name,p)));
                continue;
            }
            DeferredBlock<Block> block=blocks.registerBlock(name,p->{
                p.strength(5,6).sound(BlockSoundSets.METAL);
                return switch(kind){
                    case "decoration" -> new Block(p);
                    case "frame" -> new Framework.Frame(p.noOcclusion().noLootTable());
                    case "technical" -> name.equals("water_gel")?new Gel(p):new Framework.Tube(p.noLootTable().noOcclusion().strength(-1,6));
                    case "pipe" -> new DuctBlock(name,p.strength(.25f,1.8f).noOcclusion().dynamicShape());
                    default -> StationBlock.make(name,kind,p.pushReaction(PushReaction.IMMOVEABLE));
                };
            });
            if(kind.equals("machine")||kind.equals("engine")||kind.equals("pipe"))entities.add(block);
            if(kind.equals("pipe"))ALL.put(name,items.registerItem(name,p->new Brush.PipeItem(block.get(),p)));
            else if(!kind.equals("technical"))ALL.put(name,items.registerSimpleBlockItem(name,block));
        }
        var flows=new HashMap<String,FluidCatalog.Rules>();
        for(var r:rows("oil")){
            boolean sticky=r[4].equals("1"),burn=r[5].equals("1");
            flows.put(r[0],new FluidCatalog.Rules(Integer.parseInt(r[3]),Integer.parseInt(r[Settings.chocolate()?7:6]),
                ()->sticky&&Settings.sticky.get(),()->burn&&Settings.flammable.get()));
        }
        FluidCatalog.register(MODID,BuildCraft.class,bus,ALL,flows,Settings.chocolate()?"buildcraft-chocolate.tsv":"buildcraft-fluids.tsv");
        TYPE=types.register("factory",()->new BlockEntityType<>(BuildCraft::create,entities.stream().map(Supplier::get).toArray(Block[]::new)));
        bus.addListener((RegisterCapabilitiesEvent e)->{Transport.register(e,TYPE.get(),MODID);Joules.register(e,TYPE.get());Shard.register(e);});
        tab(tabs,"equipment","wrench","main");
        tab(tabs,"pipes","diamond_transport_pipe","pipes");
        tab(tabs,"plugs","pipe_plug","plugs");
        blocks.register(bus);items.register(bus);types.register(bus);tabs.register(bus);
    }
    private static void tab(DeferredRegister<CreativeModeTab> tabs,String name,String icon,String label){
        tabs.register(name,()->CreativeModeTab.builder()
            .title(Component.translatable("legacy.buildcraft.itemGroup.buildcraft."+label)).icon(()->stack(icon))
            .displayItems((ctx,out)->ALL.forEach((id,ref)->{
                if(!name.equals(TAB.getOrDefault(id,"equipment")))return;
                if(Settings.enabled(id)&&!id.equals("fragile_fluid_shard"))out.accept(ref.get());
            })).build());
    }
    static Machine create(BlockPos pos,BlockState state){
        String name=Content.id(state);
        if(name.equals("landmark")||name.equals("path_marker"))return new Marker(pos,state);
        if(name.equals("library"))return new Library(pos,state);
        if(name.equals("oil_spring"))return new OilSpring(pos,state);
        if(name.equals("water_spring"))return new Station(pos,state,0);
        if(name.equals("zone_planner"))return new ZonePlanner(pos,state);
        if(name.equals("builder"))return new Builder(pos,state);
        if(name.equals("architect_table"))return new Architect(pos,state);
        if(name.equals("replacer"))return new Replacer(pos,state);
        if(name.equals("filler"))return new Filler(pos,state);
        if(name.equals("quarry"))return new Quarry(pos,state);
        if(name.equals("laser"))return new FactoryLaser(pos,state);
        if(name.equals("assembly_table"))return new AssemblyTable(pos,state);
        if(name.equals("advanced_crafting_table"))return new AdvancedTable(pos,state);
        if(name.equals("integration_table"))return new IntegrationTable(pos,state);
        if(name.equals("autoworkbench"))return new AutoBench(pos,state);
        if(name.equals("filtered_buffer"))return new AutoBench.Buffer(pos,state);
        if(name.equals("pump")||name.equals("mining_well"))return new Bore(pos,state);
        if(name.equals("chute"))return new Chute(pos,state);
        if(name.equals("flood_gate"))return new FloodGate(pos,state);
        if(name.equals("heat_exchanger"))return new Exchanger(pos,state);
        if(name.equals("distiller"))return new Distiller(pos,state);
        if(name.equals("tank"))return new Tank(pos,state);
        if(name.endsWith("_engine")||name.equals("mj_dynamo"))return new Engine(pos,state);
        if(state.getBlock() instanceof DuctBlock)return Duct.create(pos,state);
        throw new IllegalArgumentException("Unregistered BuildCraft station "+name);
    }
}
