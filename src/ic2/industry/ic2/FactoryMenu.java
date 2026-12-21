package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.*;
import static industry.ic2.Readings.*;

/** The server chooses all slots, roles, button meanings and the accessible endpoint on open. */
public final class FactoryMenu extends RecipeBookMenu {
    private static final DeferredRegister<MenuType<?>> TYPES=DeferredRegister.create(Registries.MENU,"ic2");
    public static final DeferredHolder<MenuType<?>,MenuType<FactoryMenu>> TYPE=TYPES.register("machine",()->IMenuTypeExtension.create(FactoryMenu::client));
    public static void register(IEventBus bus){
        Layout.register("ic2",FactoryMenu.class);
        SlotHints.register(bus);
        RecipeChoice.register(bus);
        TYPES.register(bus);
    }
    private final Machine machine;
    private final net.minecraft.server.level.ServerPlayer serverPlayer;
    private final SlotHints hints;
    public void receive(SlotHints.Update update){if(machine==null)hints.apply(update);}
    private final Container contents;
    private final SimpleContainer display;
    public final Readings data;
    public final List<Layout.Element> buttons;
    public final String key,owner;
    public final Layout layout;
    public final BlockPos pos;
    private int page;
    private final int end;
    private final boolean protectedMenu;
    private List<Trade> offers=List.of();
    private long checked=Long.MIN_VALUE;

    @Override public RecipeBookType getRecipeBookType(){return RecipeBookType.CRAFTING;}
    @Override public void fillCraftSlotsStackedContents(StackedItemContents items){
        // Template icons have no physical items. Only the player's inventory is considered craftable.
    }
    boolean choose(ServerLevel world,Player user,net.minecraft.world.item.crafting.RecipeHolder<?> recipe){
        if(machine==null||machine.getLevel()!=world||user.containerMenu!=this||user.isSpectator()
            ||!stillValid(user)||!Craft.template(world,machine,recipe))return false;
        broadcastChanges();
        return true;
    }
    @Override public PostPlaceAction handlePlacement(boolean maximum,boolean creative,
            net.minecraft.world.item.crafting.RecipeHolder<?> recipe,ServerLevel world,Inventory inv){
        choose(world,inv.player,recipe);
        return PostPlaceAction.NOTHING;
    }
    public static FactoryMenu open(int id,Inventory bag,Machine m){
        if(!m.access(bag.player))return null;
        String key=m.panel(bag.player);
        if(Layout.get(key)==null)return null;
        return new FactoryMenu(id,bag,m,key,m.getBlockPos(),m.getContainerSize(),m.tanks.size(),m.ownerName());
    }
    private static FactoryMenu client(int id,Inventory bag,RegistryFriendlyByteBuf buf){
        return new FactoryMenu(id,bag,null,buf.readUtf(),buf.readBlockPos(),buf.readVarInt(),buf.readVarInt(),buf.readUtf());
    }
    public void write(RegistryFriendlyByteBuf buf){
        buf.writeUtf(key);buf.writeBlockPos(pos);buf.writeVarInt(contents.getContainerSize());
        buf.writeVarInt(machine.tanks.size());buf.writeUtf(owner);
    }
    private FactoryMenu(int window,Inventory bag,Machine m,String key,BlockPos pos,int size,int tanks,String owner){
        super(TYPE.get(),window);
        serverPlayer=bag.player instanceof net.minecraft.server.level.ServerPlayer p?p:null;
        this.machine=m;this.key=key;this.pos=pos;this.owner=owner;
        layout=Objects.requireNonNull(Layout.get(key),key);
        buttons=layout.buttons();
        contents=m!=null?m:new SimpleContainer(size);
        display=new SimpleContainer(layout.slots().size());
        data=new Readings(TANK+3*tanks);
        protectedMenu=key.endsWith("_owner")||key.equals("ic2:personal_chest");
        refresh();
        for(Layout.Cell c:layout.slots()){
            int i=c.i();
            if(c.kind().equals("armor")){
                var equip=Inventory.EQUIPMENT_SLOT_MAPPING.get(i);
                Identifier icon=switch(equip){
                    case HEAD -> InventoryMenu.EMPTY_ARMOR_SLOT_HELMET;
                    case CHEST -> InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE;
                    case LEGS -> InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS;
                    case FEET -> InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS;
                    default -> throw new IllegalArgumentException(key+" invalid armor slot "+i);
                };
                addSlot(new ArmorSlot(bag,bag.player,equip,i,c.x(),c.y(),icon));
            }else if(c.display()){
                addSlot(new Picture(display,slots.size(),c));
            }else{
                if(i<0||i>=size)throw new IllegalArgumentException(key+" slot "+i+" of "+size);
                addSlot(new Slot(contents,i,c.x(),c.y(),Slot.Section.CONTAINER){
                    public boolean mayPlace(ItemStack s){return isActive()&&(machine!=null?machine.canPlaceItem(i,s):hints!=null&&hints.accepts(index,s));}
                    public boolean mayPickup(Player p){return isActive()&&super.mayPickup(p);}
                    public int getMaxStackSize(){return machine!=null?machine.slotLimit(i):hints==null?super.getMaxStackSize():hints.limit(index,super.getMaxStackSize());}
                    public boolean isActive(){
                        return switch(c.kind()){
                            case "core"->i%9<data.val(A);
                            case "coolant"->data.flag(B);
                            default->true;
                        };
                    }
                });
            }
        }
        end=slots.size();
        if(layout.py()>=0){
            addInventoryExtendedSlots(bag,layout.px(),layout.py());
            addInventoryHotbarSlots(bag,layout.px(),layout.py()+layout.delta());
        }
        hints=new SlotHints(this);
        addDataSlots(data);
        contents.startOpen(bag.player);
    }
    static final class Picture extends Slot {
        private final boolean visible;
        Picture(Container container,int index,Layout.Cell c){super(container,index,c.x(),c.y(),Slot.Section.CONTAINER);visible=c.x()>=0;}
        @Override public boolean isActive(){return visible;}
        public boolean mayPlace(ItemStack item){return false;}
        public boolean mayPickup(Player p){return false;}
        public boolean isFake(){return true;}
        public ItemStack safeClone(Player p){return ItemStack.EMPTY;}
    }
    public boolean stillValid(Player p){
        if(machine==null)return true;
        return !machine.isRemoved()&&machine.stillValid(p)&&machine.access(p)&&
            (!protectedMenu||!(machine instanceof Trade t)||t.manage(p));
    }
    @Override public void removed(Player p){super.removed(p);contents.stopOpen(p);}
    private void refresh(){
        if(machine==null||machine.isRemoved())return;
        data.poll(machine);
        if(machine instanceof Trade t&&machine.id.equals("trading_terminal")){
            long time=machine.getLevel().getGameTime();
            if(checked==Long.MIN_VALUE||time-checked>=20){
                checked=time;offers=t.offers();
            }
            int pages=Math.max(1,(offers.size()+4)/5);
            page=Math.clamp(page,0,pages-1);
            data.put(A,page);data.put(B,pages);
            for(int i=0;i<5;i++){
                int j=page*5+i;
                if(j>=offers.size())break;
                Trade listing=offers.get(j);
                var p=listing.getBlockPos();
                data.put(DETAIL+4*i,p.getX());data.put(DETAIL+4*i+1,p.getY());data.put(DETAIL+4*i+2,p.getZ());
                data.put(DETAIL+4*i+3,listing.infinite()?-1:listing.stock());
            }
        }
        int index=0;
        for(var c:layout.slots()){
            if(c.display()){
                ItemStack icon=switch(c.kind()){
                    case "locked","mirror"->machine.getItem(c.i());
                    case "ghost"->machine.ghost(c.i());
                    case "pattern"->((PatternMachine)machine).pattern();
                    case "craft"->((Workbench)machine).preview(c.i());
                    case "offer"->{
                        int i=page*5+c.i()/2;
                        yield i<offers.size()&&!offers.get(i).isRemoved()?offers.get(i).getItem(Trade.DEMAND+c.i()%2):ItemStack.EMPTY;
                    }
                    default->machine.panelItem(c.i());
                };
                if(!ItemStack.matches(icon,display.getItem(index)))display.setItem(index,icon.copy());
            }
            index++;
        }
    }
    @Override public void broadcastChanges(){
        refresh();super.broadcastChanges();
        if(serverPlayer!=null)hints.send(serverPlayer,false);
    }
    @Override public void sendAllDataToRemote(){
        refresh();super.sendAllDataToRemote();
        if(serverPlayer!=null)hints.send(serverPlayer,true);
    }
    @Override public boolean canDragTo(Slot slot){return !(slot instanceof Picture)&&slot.isActive()&&super.canDragTo(slot);}
    @Override public boolean canTakeItemForPickAll(ItemStack item,Slot slot){return !(slot instanceof Picture)&&slot.isActive()&&super.canTakeItemForPickAll(item,slot);}

    private void make(Player p,int grid,boolean shift){
        Workbench bench=(Workbench)machine;
        ItemStack first=bench.preview(grid);
        if(first.isEmpty())return;
        for(int i=0;i<(shift?64:1);i++){
            ItemStack expected=bench.preview(grid);
            if(!ItemStack.matches(expected,first))return;
            ItemStack held=getCarried();
            if(shift){
                int space=0;
                for(int j=end;j<slots.size();j++){
                    var dest=slots.get(j);
                    if(!dest.hasItem()||ItemStack.isSameItemSameComponents(expected,dest.getItem()))
                        space+=dest.getMaxStackSize(expected)-dest.getItem().getCount();
                }
                if(space<expected.getCount())return;
            }else if(!held.isEmpty()&&(!ItemStack.isSameItemSameComponents(expected,held)||
                held.getCount()+expected.getCount()>held.getMaxStackSize()))return;
            var result=bench.craft(grid);
            if(result.isEmpty())return;
            if(shift){
                if(!p.getInventory().add(result)&&!result.isEmpty())p.drop(result,false,net.minecraft.util.Prediction.SERVER_ONLY);
            }else if(held.isEmpty())setCarried(result);
            else held.grow(result.getCount());
        }
    }
    @Override public void clicked(int id,int mouse,ContainerInput type,Player p){
        if(!stillValid(p)||id>=slots.size())return;
        if(id>=0&&!slots.get(id).isActive())return;
        if(id>=0&&id<end&&slots.get(id) instanceof Picture){
            var alias=layout.slots().get(id);
            if(alias.kind().equals("mirror")&&type!=ContainerInput.QUICK_CRAFT){
                for(int j=0;j<end;j++){
                    var main=layout.slots().get(j);
                    if(!main.display()&&main.i()==alias.i()){super.clicked(j,mouse,type,p);refresh();return;}
                }
            }
            resetQuickCraft();
            if(machine==null||p.isSpectator()||(type!=ContainerInput.PICKUP&&type!=ContainerInput.QUICK_MOVE))return;
            var c=layout.slots().get(id);
            if(c.kind().equals("ghost")){
                var held=getCarried();
                if(type==ContainerInput.QUICK_MOVE||held.isEmpty())machine.template(c.i(),ItemStack.EMPTY);
                else machine.template(c.i(),mouse==1?held.copyWithCount(1):held);
            }else if(c.kind().equals("craft"))make(p,c.i(),type==ContainerInput.QUICK_MOVE);
            refresh();return;
        }
        super.clicked(id,mouse,type,p);
    }
    @Override public ItemStack quickMoveStack(Player p,int id){
        if(id<0||id>=slots.size()||layout.py()<0||!stillValid(p))return ItemStack.EMPTY;
        var origin=slots.get(id);
        if(origin instanceof Picture||!origin.isActive()||!origin.mayPickup(p)||!origin.hasItem())return ItemStack.EMPTY;
        var stack=origin.getItem();var before=stack.copy();
        if(id<end){
            if(!moveItemStackTo(stack,end,slots.size(),true))return ItemStack.EMPTY;
        }else{
            for(int pass=0;pass<2&&!stack.isEmpty();pass++)for(int j=0;j<end&&!stack.isEmpty();j++){
                var dst=slots.get(j);
                if(dst instanceof Picture||!dst.isActive()||!dst.mayPlace(stack)||dst.hasItem()!=(pass==0))continue;
                dst.safeInsert(stack);
            }
            if(before.getCount()==stack.getCount()&&
              !(id<end+27?moveItemStackTo(stack,end+27,end+36,false):moveItemStackTo(stack,end,end+27,false)))return ItemStack.EMPTY;
        }
        if(stack.isEmpty())origin.setByPlayer(ItemStack.EMPTY,before);
        else origin.setChanged();
        if(before.getCount()==stack.getCount())return ItemStack.EMPTY;
        origin.onTake(p,stack);
        return before;
    }
    @Override public boolean clickMenuButton(Player p,int button){
        if(machine==null||button<0||button>=buttons.size()||!stillValid(p)||p.isSpectator())return false;
        var b=buttons.get(button);
        int event=b.n();
        switch(b.key()){
            case "page"->{page+=event;refresh();return true;}
            case "priority"->{if(data.priority(event/10)==event%10)event=64+event/10;}
            case "canner"->event=(machine.mode()+1)%4;
            case "xp"->{
                if(machine instanceof IndustrialMachine im)im.collectExperience(p);
                refresh();return true;
            }
        }
        machine.action(event,p);
        refresh();return true;
    }
}
