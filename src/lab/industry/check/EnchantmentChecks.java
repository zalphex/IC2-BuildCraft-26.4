package industry.check;

import industry.ic2.*;
import static industry.ic2.Stacks.*;
import static industry.ic2.IndustrialMachine.*;
import static industry.check.IndustrialChecks.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import net.minecraft.world.item.enchantment.Enchantments;

final class EnchantmentChecks {
    static void tables(GameTestHelper h){
        var registry=h.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var sturdy=registry.getOrThrow(Enchantments.UNBREAKING);
        var protection=registry.getOrThrow(Enchantments.PROTECTION);
        var efficiency=registry.getOrThrow(Enchantments.EFFICIENCY);
        var sharp=registry.getOrThrow(Enchantments.SHARPNESS);
        for(String name:List.of("helmet","chestplate","leggings","boots","axe","hoe","pickaxe","shovel","sword","alloy_chestplate")){
            boolean alloy=name.startsWith("alloy");
            var item=stack(alloy?name:"bronze_"+name);
            var expected=switch(name){
                case "axe","hoe","pickaxe","shovel"->efficiency;
                case "sword"->sharp;
                default->protection;
            };
            h.assertTrue(item.isEnchantable()&&item.isPrimaryItemFor(expected)&&item.supportsEnchantment(sturdy),"native enchantment "+name);
            h.assertTrue(item.isValidRepairItem(stack(alloy?"alloy":"bronze_ingot"))&&!item.isValidRepairItem(new ItemStack(Items.IRON_INGOT)),"repair "+name);
        }
        for(String name:List.of("nano_helmet","quantum_boots","diamond_drill","drill","iridium_drill","chainsaw","electric_hoe","nano_saber","mining_laser")){
            var item=stack(name);Charge.set(item,123);
            h.assertTrue(!item.isEnchantable()&&!item.supportsEnchantment(sturdy)&&!item.supportsEnchantment(protection)&&
                !item.supportsEnchantment(efficiency)&&!item.supportsEnchantment(sharp),"powered tool "+name);
            for(var material:List.of(Items.IRON_INGOT,Items.DIAMOND,Items.NETHERITE_INGOT))
                h.assertFalse(item.isValidRepairItem(new ItemStack(material)),"anvil "+name);
        }
        h.succeed();
    }
}
