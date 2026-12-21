package industry.buildcraft;

import industry.ic2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import static industry.buildcraft.BuildCraft.*;


import net.minecraft.util.ProblemReporter;

/** A pipe schematic carries its settings, never its transport buffers or pulses in flight. */
final class PipePlan {
    private static final String[] fields={"Color","Paint","Shift","Mode","Filter","Preset","Dye0","Dye1","Dye2","Dye3"};
    private static int turn(int n,Rotation rotation){
        return n<0||n>5?-1:rotation.rotate(Duct.ALL[n]).ordinal();
    }
    private static int corner(int index,Rotation rotation){
        int next=0;
        for(var d:Duct.ALL)if(Mounts.external(index,d)&&rotation.rotate(d).getAxisDirection()==Direction.AxisDirection.NEGATIVE)
            next|=Mounts.bit(rotation.rotate(d));
        return next;
    }
    static CompoundTag clean(CompoundTag old,Rotation rotation,BlockState state,HolderGetter.Provider access){
        var next=new CompoundTag();
        for(String key:fields)if(old.contains(key))next.putInt(key,old.getIntOr(key,0));
        next.putInt("Mode",Math.clamp(old.getIntOr("Mode",0),0,2));
        next.putInt("Selected",turn(old.getIntOr("Selected",-1),rotation));
        if(old.contains("Mounts")){
            var src=old.getCompoundOrEmpty("Mounts");var dst=new CompoundTag();
            for(var d:Duct.ALL)if(src.contains(d.getName())){
                var part=src.getCompoundOrEmpty(d.getName());
                var plug=new CompoundTag();
                if(!part.contains("Plug"))continue;
                plug.put("Plug",part.get("Plug").copy());
                if(part.getBooleanOr("Manual",false))plug.putBoolean("Manual",true);
                if(part.contains("Config")){
                    var config=part.getCompoundOrEmpty("Config").copy();
                    for(int i=0;i<8;i++){
                        if(!config.contains("Row"+i))continue;
                        var row=config.getCompoundOrEmpty("Row"+i);
                        for(String key:List.of("From","To"))row.putInt(key,turn(row.getIntOr(key,0),rotation));
                    }
                    plug.put("Config",config);
                }
                dst.put(rotation.rotate(d).getName(),plug);
            }
            int[] wires=src.getIntArray("Wires").orElse(null);
            if(wires!=null&&wires.length==8){
                int[] turned=new int[8];
                for(int i=0;i<8;i++)turned[corner(i,rotation)]=Math.clamp(wires[i],-1,15);
                dst.putIntArray("Wires",turned);
            }
            next.put("Mounts",dst);
        }
        if(old.contains("Patterns")){
            var pipe=Duct.create(BlockPos.ZERO,state);
            if(pipe.ghostCount()>0){
                var slots=NonNullList.withSize(pipe.ghostCount(),ItemStack.EMPTY);
                var input=TagValueInput.create(ProblemReporter.DISCARDING,access,old.getCompoundOrEmpty("Patterns"));
                ContainerHelper.loadAllItems(input,slots);
                var out=TagValueOutput.createWithContext(ProblemReporter.DISCARDING,access);
                if(slots.size()==54&&rotation!=Rotation.NONE){
                    var copy=NonNullList.withSize(54,ItemStack.EMPTY);
                    for(int i=0;i<54;i++)copy.set(turn(i/9,rotation)*9+i%9,slots.get(i));
                    slots=copy;
                }
                ContainerHelper.saveAllItems(out,slots);next.put("Patterns",out.buildResult());
            }
        }
        return next;
    }
    static List<ItemStack> bill(BlockState state,CompoundTag clean,HolderGetter.Provider access){
        var pipe=Duct.create(BlockPos.ZERO,state);
        pipe.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,access,clean));
        var bill=new ArrayList<ItemStack>();bill.add(pipe.product());
        if(pipe.mounted()!=null)pipe.mounted().drops(bill);
        return bill;
    }
}
