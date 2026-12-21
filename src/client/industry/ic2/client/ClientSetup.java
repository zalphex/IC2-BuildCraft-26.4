package industry.ic2.client;

import industry.ic2.*;
import net.minecraft.client.renderer.entity.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.registries.DependentDeferredRegister;

@Mod(value="ic2",dist=Dist.CLIENT)
public final class ClientSetup {
    private static void toolHints(net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event){
        var s=event.getItemStack();
        if(s.isEmpty())return;
        var id=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem());
        if(!id.getNamespace().equals("ic2"))return;
        String key=id.getPath();
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc==null||mc.options==null)return;
        var out=event.getToolTip();
        if(key.equals("wrench_new")){
            out.add(net.minecraft.network.chat.Component.translatable("ic2.spec.mine",mc.options.keyAttack.getTranslatedKeyMessage()));
            out.add(net.minecraft.network.chat.Component.translatable("ic2.spec.rotate",mc.options.keyUse.getTranslatedKeyMessage()));
        }else if(key.equals("crowbar")){
            out.add(net.minecraft.network.chat.Component.translatable("ic2.spec.crowbar",mc.options.keyUse.getTranslatedKeyMessage()));
        }else if(key.startsWith("rotor_")&&mc.gui.screen() instanceof MachineScreen gui){
            String machine=gui.getMenu().key;
            if(machine.equals("ic2:water_kinetic_generator")||machine.equals("ic2:wind_kinetic_generator")){
                boolean fits=machine.equals("ic2:wind_kinetic_generator")||!key.equals("rotor_wood");
                out.add(net.minecraft.network.chat.Component.translatable("ic2.itemrotor.fitsin."+fits));
            }
        }
    }
    public ClientSetup(IEventBus bus,net.neoforged.fml.ModContainer container){
        AudioSettings.register(container);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(ClientSetup::toolHints);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            (net.neoforged.neoforge.client.event.RecipesReceivedEvent e)->ProductionRecipe.Client.update(e.getRecipeMap()));
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            (net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut e)->
                ProductionRecipe.Client.update(net.minecraft.world.item.crafting.RecipeMap.EMPTY));
        bus.addListener((net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent e)->{
            e.register(SlotHints.Update.ID,(update,ctx)->{
                if(ctx.player().containerMenu instanceof FactoryMenu menu)menu.receive(update);
            });
            e.register(RecipeChoice.Result.ID,(result,ctx)->RecipeClient.complete(result));
        });
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
            (net.neoforged.neoforge.client.event.ClientTickEvent.Post e)->RecipeClient.expire(net.minecraft.client.Minecraft.getInstance().level==null));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterColorHandlersEvent.BlockTintSources e)->{
            for(var row:Content.rows(Industrial.class,"ic2-registry.tsv")){
                String name=row[1];
                int color=switch(name){
                    case "wooden_storage_box"->0xffb6905c;
                    case "iron_storage_box"->0xffe1e1e1;
                    case "bronze_storage_box"->0xffcb7d45;
                    case "steel_storage_box"->0xff838794;
                    case "rubber_leaves"->0xff80a755;
                    default->row[0].equals("pipe")?name.startsWith("steel")?0xff808080:0xffae5111:0;
                };
                if(color!=0)e.register(java.util.List.of(state->color),
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.parse("ic2:"+name)));
            }
        });
        ClientCommands.register();
        SampleDisplay.register(bus);
        bus.addListener(PrintedModel::bake);
        Obscuration.client=PrintedModel::scan;
        PlantAudio.register();
        bus.addListener(PlantAudio::initialize);
        KeyControls.register(bus);
        SideOverlay.register();
        Visor.register(bus);
        var screens=DependentDeferredRegister.createMenuScreens("ic2");
        screens.registerScreen(FactoryMenu.TYPE,MachineScreen::create);
        screens.registerScreen(Handheld.TYPE,HandScreen::new);
        screens.register(bus);
        var dynamics=DependentDeferredRegister.createBlockEntityRenderers("ic2");
        dynamics.registerRenderer(net.neoforged.neoforge.registries.DeferredHolder.<net.minecraft.world.level.block.entity.BlockEntityType<?>,net.minecraft.world.level.block.entity.BlockEntityType<Machine>>create(
            net.minecraft.core.registries.Registries.BLOCK_ENTITY_TYPE,net.minecraft.resources.Identifier.parse("ic2:factory")),MechanismRenderer::new);
        dynamics.register(bus);
        var entities=DependentDeferredRegister.createEntityRenderers("ic2");
        entities.registerRenderer(Explosives.PRIMED,TntRenderer::new);
        entities.registerRenderer(Explosives.NUCLEAR,TntRenderer::new);
        entities.registerRenderer(Explosives.STICKY,ThrownItemRenderer::new);
        entities.registerRenderer(Explosives.PARTICLE,NoopRenderer::new);
        entities.registerRenderer(IndustrialBoat.DROPPED,ItemEntityRenderer::new);
        entities.registerRenderer(Explosives.THROWN,ThrownItemRenderer::new);
        entities.registerRenderer(Explosives.LASER,LaserRenderer::new);
        for(var hull:IndustrialBoat.Hull.values())entities.registerRenderer(hull.type,context->new HullRenderer(context,hull));
        entities.register(bus);
    }
}
