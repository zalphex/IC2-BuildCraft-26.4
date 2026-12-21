package industry.ic2.mixin;

import org.spongepowered.asm.mixin.injection.ModifyVariable;
import industry.ic2.client.FluidFog;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ShaderManager.class)
abstract class FluidFogShader {
    @ModifyVariable(method="loadInclude",at=@At("STORE"),ordinal=0,require=0)
    private static String ic2$fog(String source,Identifier path,Resource resource,com.google.common.collect.ImmutableMap.Builder<?,?> builder){
        if(!path.getNamespace().equals("minecraft")||!path.getPath().equals("shaders/include/fog.glsl"))return source;
        return FluidFog.include(source,resource.sourcePackId().equals("vanilla"));
    }
}
