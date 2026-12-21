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

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;

public final class PlannerMenu extends AbstractContainerMenu {
    private static final DeferredRegister<MenuType<?>> TYPES=DeferredRegister.create(Registries.MENU,MODID);
    public static final DeferredHolder<MenuType<?>,MenuType<PlannerMenu>> TYPE=TYPES.register("filler_planner",()->
        new MenuType<>((window,bag)->new PlannerMenu(window,bag,null),net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS));
    static void register(IEventBus bus){TYPES.register(bus);}
    public final Readings data=new Readings(5);
    private final Regions.Volume box;
    private final Level level;
    public PlannerMenu(int window,Inventory bag,Regions.Volume box){
        super(TYPE.get(),window);
        this.box=box;level=bag.player.level();addDataSlots(data);update();
    }
    private void update(){
        if(box==null)return;
        var b=box.area();data.put(0,ShapePlan.read(box.plan()).encode());
        data.put(1,b.width());data.put(2,b.height());data.put(3,b.depth());
    }
    @Override public void broadcastChanges(){update();super.broadcastChanges();}
    @Override public boolean stillValid(Player p){
        if(box==null)return level.isClientSide();
        return p.level()==level&&level instanceof ServerLevel w&&Regions.get(w).get(box.id)==box
            &&box.slot()>=0&&!box.reserved()&&Regions.slotBox(box.area(),box.slot()).distanceToSqr(p.getEyePosition())<=64;
    }
    @Override public ItemStack quickMoveStack(Player p,int slot){return ItemStack.EMPTY;}
    @Override public boolean clickMenuButton(Player p,int event){
        if(box==null||p.isSpectator()||!p.mayBuild()||!stillValid(p)||event<0||event>26)return false;
        if(!box.setPlan(Filler.apply(ShapePlan.read(box.plan()),event).tag()))return false;
        update();return true;
    }
}
