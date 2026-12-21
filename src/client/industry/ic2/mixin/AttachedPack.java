package industry.ic2.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import industry.ic2.Stacks;
import industry.ic2.Suit;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Reuse the renderer's posed chest mesh, including its armor-stand and small models. */
@Mixin(HumanoidArmorLayer.class)
abstract class AttachedPack {
    @Shadow private void renderArmorPiece(PoseStack pose,SubmitNodeCollector out,ItemStack item,EquipmentSlot part,int light,HumanoidRenderState state){throw new AssertionError();}
    @Unique private ItemStack ic2$jet;
    @Inject(method="submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/HumanoidRenderState;FF)V",at=@At("TAIL"))
    private void ic2$attached(PoseStack pose,SubmitNodeCollector out,int light,HumanoidRenderState state,float yaw,float pitch,CallbackInfo callback){
        if(!Suit.attached(state.chestEquipment))return;
        if(ic2$jet==null)ic2$jet=Stacks.of("ic2:jetpack_electric");
        pose.pushPose();
        try{
            pose.translate(0,-.004,0);
            pose.scale(1.015f,1.012f,1.024f);
            renderArmorPiece(pose,out,ic2$jet,EquipmentSlot.CHEST,light,state);
        }finally{pose.popPose();}
    }
}
