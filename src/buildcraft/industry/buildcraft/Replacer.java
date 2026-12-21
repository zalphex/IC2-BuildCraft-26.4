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


/** Slot 0 is edited in place. The archive itself is immutable, including any earlier copies of the card. */
public final class Replacer extends Station {
    private long retry;
    private String author="";
    Replacer(BlockPos p,BlockState s){super(p,s,3);}
    @Override public void placed(net.minecraft.world.entity.LivingEntity user,ItemStack item){
        super.placed(user,item);if(user!=null)author=user.getName().getString();
    }
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        return slot==0?s.is(item("blueprint"))&&Card.header(s)!=null:slot>0&&slot<3&&Card.schematic(s);
    }
    private static final int[] NONE={};
    @Override public int[] getSlotsForFace(Direction side){return NONE;}
    @Override public Machine inventoryEndpoint(){return null;}
    @Override protected boolean work(ServerLevel w){
        if(getItem(0).isEmpty()||getItem(1).isEmpty()||getItem(2).isEmpty()){retry=0;return false;}
        if(w.getGameTime()<retry)return false;
        retry=w.getGameTime()+40;
        var h=Card.header(getItem(0));if(h==null||h.template())return false;
        var reg=w.registryAccess();var old=Plans.load(h.key(),reg);if(old==null||old.template)return false;
        var from=Card.stamp(getItem(1),reg);var to=Card.stamp(getItem(2),reg);
        if(from.air()||to.air())return false;
        var updated=old.replace(from,to);var key=Plans.save(updated,reg);if(!Plans.valid(key))return false;
        var next=new Card.Header(key,false,owner,author,System.currentTimeMillis(),h.name());
        setItem(0,next.stack());removeItem(1,1);removeItem(2,1);retry=0;active(w);return true;
    }
    @Override protected void loadAdditional(ValueInput in){super.loadAdditional(in);author=in.getStringOr("Author","");}
    @Override protected void saveAdditional(ValueOutput out){super.saveAdditional(out);out.putString("Author",author);}
}
