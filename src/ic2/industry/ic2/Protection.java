package industry.ic2;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;

public final class Protection {
    private static final net.minecraft.tags.TagKey<Item> METAL=net.minecraft.tags.TagKey.create(
        Registries.ITEM,Identifier.parse("ic2:metal_armor"));
    public static boolean metal(ItemStack armor){return armor.is(METAL);}
    public static boolean sealed(LivingEntity entity){
        for(var slot:EquipmentSlot.VALUES)if(slot==EquipmentSlot.HEAD||slot==EquipmentSlot.CHEST||slot==EquipmentSlot.LEGS||slot==EquipmentSlot.FEET){
            var s=entity.getItemBySlot(slot);String name=Stacks.id(s);
            if(name.startsWith("ic2:quantum_")&&Charge.get(s)>0)continue;
            if(!name.startsWith("ic2:hazmat_")&&!name.equals("ic2:rubber_boots"))return false;
        }
        return true;
    }
    public static DamageSource damage(ServerLevel world,String cause){
        var key=ResourceKey.create(Registries.DAMAGE_TYPE,Identifier.fromNamespaceAndPath("ic2",cause));
        return new DamageSource(world.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(key));
    }
    private Protection(){}
}
