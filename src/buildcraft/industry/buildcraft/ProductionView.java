package industry.buildcraft;

import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntity;

/** The public part of the current blueprint and the unmet energy cost. No machine
 * inventory, inventory-bearing components or nested block data are sent here. */
public record ProductionView(boolean bench,ItemStack result,List<ItemStack> materials,long energy) {
    private static ItemStack icon(ItemStack s){
        if(s.isEmpty())return ItemStack.EMPTY;
        var copy=new ItemStack(s.getItem(),Math.min(64,s.getCount()));
        if(s.has(DataComponents.CUSTOM_MODEL_DATA))copy.set(DataComponents.CUSTOM_MODEL_DATA,s.get(DataComponents.CUSTOM_MODEL_DATA));
        if(s.has(DataComponents.DYED_COLOR))copy.set(DataComponents.DYED_COLOR,s.get(DataComponents.DYED_COLOR));
        if(s.isDamaged())copy.setDamageValue(s.getDamageValue());
        return copy;
    }
    public static boolean supported(BlockEntity block){
        return block instanceof AutoBench||block instanceof LaserTable;
    }
    public static ProductionView of(BlockEntity block){
        boolean crafting=block instanceof AutoBench||block instanceof AdvancedTable;
        long cost=block instanceof LaserTable t?t.needed():0;
        if(!crafting)return new ProductionView(false,ItemStack.EMPTY,List.of(),cost);
        var station=(Station)block;
        var result=icon(station.panelItem(9));
        if(result.isEmpty())return new ProductionView(true,result,List.of(),cost);
        List<ItemStack> parts=new ArrayList<>(9);
        for(int i=0;i<9;i++){
            var stack=icon(station.ghost(i));
            if(stack.isEmpty())continue;
            int k=0;
            while(k<parts.size()&&!ItemStack.isSameItemSameComponents(parts.get(k),stack))k++;
            if(k==parts.size())parts.add(stack.copyWithCount(1));
            else parts.get(k).grow(1);
        }
        return new ProductionView(true,result,List.copyOf(parts),cost);
    }
    public void write(CompoundTag data){
        if(bench){
            data.putBoolean("bc_workbench",true);
            if(!result.isEmpty()){
                data.store("bc_making",ItemStack.CODEC,result);
                data.store("bc_inputs",ItemStack.CODEC.listOf(),materials);
            }
        }
        if(energy>0)data.putLong("bc_needed",energy);
    }
    public static ProductionView read(CompoundTag data){
        return new ProductionView(data.getBooleanOr("bc_workbench",false),
            data.read("bc_making",ItemStack.CODEC).orElse(ItemStack.EMPTY),
            data.read("bc_inputs",ItemStack.CODEC.listOf()).orElse(List.of()),data.getLongOr("bc_needed",0));
    }
    public static Component label(String id){return Component.translatable("buildcraft.overlay."+id);}
    public Component laser(){
        return Component.translatable("buildcraft.overlay.laser").append(" ")
            .append(Component.literal(Settings.energy(energy/(double)Station.MJ)).withStyle(ChatFormatting.AQUA));
    }
}
