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


/** Checks an entire bill before changing the first slot. Filters include components (charge, name, banner etc.). */
final class Materials {
    static boolean same(ItemStack a,ItemStack b){return ItemStack.isSameItemSameComponents(a,b);}
    static void merge(List<ItemStack> into,ItemStack s){
        if(s.isEmpty())return;
        int n=s.getCount();
        for(var old:into)if(same(s,old)){
            int add=Math.min(n,Math.max(0,old.getMaxStackSize()-old.getCount()));
            old.grow(add);n-=add;if(n==0)return;
        }
        while(n>0){int add=Math.min(n,Math.max(1,s.getMaxStackSize()));into.add(s.copyWithCount(add));n-=add;}
    }
    static List<ItemStack> merge(Collection<ItemStack> items){
        var list=new ArrayList<ItemStack>();for(var s:items)merge(list,s);return list;
    }
    static int[] select(Container input,int offset,int size,Collection<ItemStack> bill){
        int[] taken=new int[size];
        for(var required:bill){
            int left=required.getCount();
            for(int i=0;i<size&&left>0;i++){
                var current=input.getItem(i+offset);if(current.isEmpty()||!same(current,required))continue;
                int n=Math.min(left,current.getCount()-taken[i]);
                left-=n;taken[i]+=n;
            }
            if(left>0)return null;
        }
        return taken;
    }
    static List<ItemStack> pay(Container input,int offset,int[] plan){
        var items=new ArrayList<ItemStack>();
        for(int i=0;i<plan.length;i++)if(plan[i]>0)items.add(input.removeItem(offset+i,plan[i]));
        return items;
    }
    static Construction.Bundle reserve(Construction c,Construction.Bundle bill){
        int[] plan=select(c,c.resources,27,bill.items());
        if(plan==null)return null;
        int left=bill.amount();
        if(left>0){
            int total=0;for(var t:c.tanks())total+=t.available(bill.fluid());
            if(total<left)return null;
            for(var t:c.tanks())if(left>0&&t.is(bill.fluid()))left-=t.drain(left,true);
        }
        return new Construction.Bundle(pay(c,c.resources,plan),bill.fluid(),bill.amount());
    }
    static boolean matches(Construction.Bundle cargo,Construction.Bundle bill){
        if(cargo.amount()!=bill.amount()||!cargo.fluid().equals(bill.fluid()))return false;
        int expected=0,actual=0;
        for(var s:bill.items())expected+=s.getCount();
        for(var s:cargo.items())actual+=s.getCount();
        if(expected!=actual)return false;
        return select(new SimpleContainer(cargo.items().toArray(ItemStack[]::new)),0,cargo.items().size(),bill.items())!=null;
    }
}
