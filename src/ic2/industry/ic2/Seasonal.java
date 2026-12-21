package industry.ic2;

import java.time.LocalDate;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import static net.minecraft.world.entity.EquipmentSlot.*;

/** The two calendar windows in IC2.load use the local date at game startup. */
public enum Seasonal {
    REGULAR, APRIL, HALLOWEEN;
    public static final Seasonal CURRENT=at(LocalDate.now());
    public static Seasonal at(LocalDate date){
        int key=date.getMonthValue()*100+date.getDayOfMonth();
        if(key>400&&key<404)return APRIL;
        if(key>1029&&key<1102)return HALLOWEEN;
        return REGULAR;
    }
    static void register(){
        if(CURRENT==HALLOWEEN)NeoForge.EVENT_BUS.addListener((FinalizeSpawnEvent e)->
            CURRENT.equip(e.getEntity(),e.getLevel().getRandom()));
    }
    public float hoeWeight(){return this==APRIL?9001f:5.01f;}
    public boolean equip(Mob mob,RandomSource random){
        if(this!=HALLOWEEN||!(mob instanceof Zombie||mob instanceof Skeleton)||random.nextFloat()>=.1f)return false;
        // Mob.dropCustomDeathLoot skips a zero chance before applying looting.
        for(var slot:EquipmentSlot.values())mob.setDropChance(slot,0f);
        if(mob instanceof Zombie)mob.setItemSlot(MAINHAND,Stacks.of("ic2:nano_saber"));
        String kit=random.nextFloat()<.1f?"ic2:quantum_":"ic2:nano_";
        mob.setItemSlot(HEAD,Stacks.of(kit+"helmet"));
        mob.setItemSlot(CHEST,Stacks.of(kit+"chestplate"));
        mob.setItemSlot(LEGS,Stacks.of(kit+"leggings"));
        mob.setItemSlot(FEET,Stacks.of(kit+"boots"));
        return true;
    }
    public Item icon(int frame){
        if(this==HALLOWEEN&&(frame=Math.floorMod(frame,5000))>=2500){
            if(frame<3000)return Items.ZOMBIE_HEAD;
            return frame<4500?Items.SKELETON_SKULL:Stacks.ic("nano_chestplate");
        }
        return Stacks.ic("mining_laser");
    }
    /** The vanilla tab caches its supplier result, the Halloween icon changes
     * only after the specified number of icon queries. */
    static final class Tab extends CreativeModeTab {
        private int frame;
        private ItemStack icon;
        Tab(CreativeModeTab.Builder builder){super(builder);}
        @Override public ItemStack getIconItem(){
            if(CURRENT!=HALLOWEEN)return super.getIconItem();
            if(++frame==5000)frame=0;
            var item=CURRENT.icon(frame);
            if(icon==null||!icon.is(item))icon=new ItemStack(item);
            return icon;
        }
    }
}
