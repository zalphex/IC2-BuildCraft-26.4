package industry.ic2.client;

import industry.ic2.FluidCatalog;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterFluidModelsEvent;
import net.neoforged.neoforge.client.fluid.FluidTintSource;

@EventBusSubscriber(modid="ic2",value=Dist.CLIENT)
public final class FluidArt {
    @SubscribeEvent public static void fog(net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent event){
        for(var spec:FluidCatalog.all())if(spec.mod().equals("ic2")){
            var fluid=BuiltInRegistries.FLUID.getOptional(Identifier.parse(spec.id())).orElseThrow();
            event.registerFluid(new FluidFog(spec),fluid);
        }
    }
    @SubscribeEvent public static void load(RegisterFluidModelsEvent event) {
        for(var spec:FluidCatalog.all()){
            var fluid=BuiltInRegistries.FLUID.getOptional(Identifier.parse(spec.id())).orElseThrow();
            var still=new Material(Identifier.parse(spec.still()),true);
            var flow=new Material(Identifier.parse(spec.flow()),true);
            event.register(fluid,new FluidModel.Unbaked(still,flow,null,(FluidTintSource)state->0xffffffff));
        }
    }
}
