package industry.buildcraft.client;

import industry.buildcraft.*;
import industry.ic2.Machine;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.registries.DependentDeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;

@Mod(value="buildcraft",dist=Dist.CLIENT)
public final class BuildClient {
    public BuildClient(IEventBus bus,net.neoforged.fml.ModContainer container){
        ClientOptions.register(container,bus);
        var screens=DependentDeferredRegister.createMenuScreens("buildcraft");
        screens.registerScreen(GateMenu.TYPE,GateScreen::new);
        screens.registerScreen(PlannerMenu.TYPE,PlanPanel.Planner::new);
        screens.register(bus);
        SurveyRenderer.register(bus);BlueprintClient.register(bus);ZonePanel.register(bus);GuideScreen.register(bus);DebugView.register(bus);
        FactoryScreen.register();
        bus.addListener(PipeModel::bake);
        bus.addListener(ScanGrid::register);
        var renderers=DependentDeferredRegister.createBlockEntityRenderers("buildcraft");
        renderers.registerRenderer(DeferredHolder.<BlockEntityType<?>,BlockEntityType<Machine>>create(
            Registries.BLOCK_ENTITY_TYPE,BuildCraft.key("factory")),PlantRenderer::new);
        renderers.register(bus);
    }
}
