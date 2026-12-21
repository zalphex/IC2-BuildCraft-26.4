package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.*;
import static industry.ic2.Readings.*;
import static industry.ic2.Stacks.*;

/** Portable inventories persist on the specific held stack. The owner slot may not move while open. */
public final class Handheld extends AbstractContainerMenu {
    private static final DeferredRegister<MenuType<?>> TYPES=DeferredRegister.create(Registries.MENU,"ic2");
    public static final DeferredHolder<MenuType<?>,MenuType<Handheld>> TYPE=TYPES.register("handheld",()->IMenuTypeExtension.create(Handheld::client));
    public record Filter(int window,int channel,Upgrade.Setting rule) implements CustomPacketPayload {
        public static final Type<Filter> ID=new Type<>(Identifier.parse("ic2:filter_options"));
        private static final StreamCodec<RegistryFriendlyByteBuf,Upgrade.Setting> VALUES=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Upgrade.Setting::type,ByteBufCodecs.VAR_INT,Upgrade.Setting::left,
            ByteBufCodecs.VAR_INT,Upgrade.Setting::op,ByteBufCodecs.VAR_INT,Upgrade.Setting::right,
            ByteBufCodecs.VAR_INT,Upgrade.Setting::op2,Upgrade.Setting::new);
        public static final StreamCodec<RegistryFriendlyByteBuf,Filter> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Filter::window,ByteBufCodecs.VAR_INT,Filter::channel,VALUES,Filter::rule,Filter::new);
        public Type<Filter> type(){return ID;}
        public boolean apply(Player p){
            if(!(p.containerMenu instanceof Handheld m)||m.containerId!=window||m.device!=Device.FILTER||
                !m.server||!m.stillValid(p)||p.isSpectator()||!Upgrade.advanced(m.held)||channel<0||channel>1)return false;
            if(rule.type()<0||rule.type()>3||rule.left()<0||rule.right()<0||rule.op()<0||rule.op()>3||rule.op2()<0||rule.op2()>3)return false;
            Stacks.update(m.held,n->rule.save(n,channel==0?"meta":"energy"));
            m.options();m.inventory.setChanged();return true;
        }
    }
    static void register(IEventBus bus){
        TYPES.register(bus);
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar(IC2Profile.protocol()).playToServer(
            Filter.ID,Filter.CODEC,(m,c)->m.apply(c.player())));
    }
    public enum Device {
        TOOLS(9,166,84,"guitoolbox"),SHIELD(12,166,84,"guicontainmentbox"),CROPS(3,223,141,"guicropnalyzer"),
        METER(0,217,136,"guitooleumeter"),SCAN(0,230,149,"guitoolscanner"),FILTER(9,166,84,"common");
        public final int count,height,py;
        public final String texture;
        Device(int count,int height,int py,String texture){this.count=count;this.height=height;this.py=py;this.texture=texture;}
    }
    private static final int[] COST={10,90,900,9000};
    private final Inventory inventory;
    private final SimpleContainer bag;
    private final ItemStack held;
    private final InteractionHand hand;
    private final boolean server;
    private final Meter meter;
    private long checked=Long.MIN_VALUE;
    public final Device device;
    public final int locked;
    public final Readings data=new Readings(36);

    private record Holder(Device device,InteractionHand hand,ItemStack item,BlockPos target) implements MenuProvider {
        @Override public Component getDisplayName(){return item.getHoverName();}
        @Override public AbstractContainerMenu createMenu(int window,Inventory bag,Player player){
            if(player.getItemInHand(hand)!=item)return null;
            return new Handheld(window,bag,device,hand,target);
        }
        @Override public void writeClientSideData(ServerPlayer player,AbstractContainerMenu menu,RegistryFriendlyByteBuf out){
            out.writeEnum(device);out.writeEnum(hand);
        }
    }
    private static Handheld client(int id,Inventory bag,RegistryFriendlyByteBuf in){
        return new Handheld(id,bag,in.readEnum(Device.class),in.readEnum(InteractionHand.class),null);
    }
    public static MenuProvider provider(Device device,Player p,InteractionHand hand,BlockPos target){
        return new Holder(device,hand,p.getItemInHand(hand),target);
    }
    static InteractionResult use(String name,Level level,Player player,InteractionHand hand){
        ItemStack s=player.getItemInHand(hand);
        if(name.equals("wind_meter")){
            if(Charge.get(s)<50)return InteractionResult.PASS;
            if(level instanceof ServerLevel server){
                Charge.use(s,50,player);
                float wind=(float)Math.round(Math.max(0,Environment.wind(server,player.getBlockY()))*100)/100;
                player.sendOverlayMessage(Component.translatable("ic2.wind_meter.info",wind));
            }
            return InteractionResult.SUCCESS;
        }
        Device kind=switch(name){
            case "tool_box"->Device.TOOLS;
            case "containment_box"->Device.SHIELD;
            case "cropnalyzer"->Device.CROPS;
            case "scanner","advanced_scanner"->Device.SCAN;
            default->Upgrade.advanced(s)?Device.FILTER:null;
        };
        if(kind==null)return InteractionResult.PASS;
        if(kind==Device.SCAN&&Charge.get(s)<Charge.spec(s).cost())return InteractionResult.FAIL;
        if(level instanceof ServerLevel server){
            if(kind==Device.SCAN){
                Charge.use(s,Charge.spec(s).cost(),player);FactorySounds.play(server,player.blockPosition(),"odscanner");
            }
            player.openMenu(provider(kind,player,hand,null));
        }
        return InteractionResult.SUCCESS;
    }
    static InteractionResult onBlock(String name,UseOnContext ctx){
        var player=ctx.getPlayer();
        if(player==null)return InteractionResult.PASS;
        var level=ctx.getLevel();var pos=ctx.getClickedPos();var stack=ctx.getItemInHand();
        if(name.equals("meter")){
            if(level instanceof ServerLevel world){
                if(Meter.valid(world,pos))player.openMenu(provider(Device.METER,player,ctx.getHand(),pos));
                else player.sendOverlayMessage(Component.translatable("ic2.panel.no_energy"));
            }
            return InteractionResult.SUCCESS;
        }
        if(player.isShiftKeyDown())return InteractionResult.PASS;
        if(name.equals("wind_meter")&&level.getBlockEntity(pos) instanceof IndustrialMachine m&&
                (m.id.equals("wind_generator")||m.id.equals("wind_kinetic_generator"))){
            if(Charge.get(stack)<50)return InteractionResult.PASS;
            if(level instanceof ServerLevel world){
                if(m instanceof Rotor r&&!r.running()){
                    player.sendOverlayMessage(Component.translatable("ic2.wind_meter.info.rotor."+(r.diameter()==0?"none":"blocked")));
                    return InteractionResult.FAIL;
                }
                Charge.use(stack,50);
                int obs=m instanceof Rotor r?r.obstructions():m.aux;
                double n=m instanceof Rotor r?r.strength():Environment.wind(world,pos.getY())*(1-obs/567d);
                player.sendOverlayMessage(obs<0&&m instanceof Rotor r?Component.translatable("ic2.wind_meter.info.blocked",3*r.diameter()):
                    n<=0?Component.translatable("ic2.wind_meter.info.obstructed",obs):Component.translatable("ic2.wind_meter.info.effective",Math.round(n*100)/100f));
            }
            return InteractionResult.SUCCESS;
        }
        if(name.equals("cropnalyzer")&&level.getBlockEntity(pos) instanceof Crop crop){
            if(level instanceof ServerLevel world){
                var c=crop.species();
                if(c==null||Charge.extract(stack,900,3,true,false)==0)return InteractionResult.PASS;
                player.sendSystemMessage(Component.translatable("ic2.panel.check_crop",c.label(),c.author,crop.stage(),c.maximum,crop.nutrition(),
                    crop.water(),crop.weedEx(),crop.points(),c.duration(crop)));
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    private Handheld(int window,Inventory inv,Device kind,InteractionHand hand,BlockPos target){
        super(TYPE.get(),window);
        this.device=kind;this.hand=hand;this.inventory=inv;this.held=inv.player.getItemInHand(hand);
        server=!inv.player.level().isClientSide();
        locked=hand==InteractionHand.MAIN_HAND?inv.getSelectedSlot():40;
        bag=new SimpleContainer(kind.count);
        meter=server&&kind==Device.METER?new Meter((ServerLevel)inv.player.level(),target):null;
        if(server){
            if(kind==Device.SCAN)scan((ServerLevel)inv.player.level(),inv.player.blockPosition(),held.is(ic("advanced_scanner"))?12:6);
            else if(kind==Device.FILTER){
                var patterns=Upgrade.patterns(held,kind.count);
                for(int i=0;i<kind.count;i++)bag.setItem(i,patterns.get(i));
                options();
            }else if(kind.count!=0)held.getOrDefault(DataComponents.CONTAINER,ItemContainerContents.EMPTY).copyInto(bag.getItems());
        }
        for(int i=0;i<kind.count;i++){
            int index=i;
            int x=switch(kind){
                case TOOLS->8+18*i;
                case SHIELD->53+18*(i%4);
                case FILTER->98+18*(i%3);
                case CROPS->i==0?8:i==1?41:152;
                default->0;
            };
            int y=switch(kind){
                case TOOLS->41;
                case SHIELD->19+18*(i/4);
                case FILTER->21+18*(i/3);
                default->7;
            };
            addSlot(new Slot(bag,i,x,y,Slot.Section.CONTAINER){
                @Override public boolean mayPlace(ItemStack stack){return accepts(kind,index,stack);}
                @Override public boolean mayPickup(Player p){return kind!=Device.FILTER&&super.mayPickup(p);}
                @Override public boolean isFake(){return kind==Device.FILTER;}
                @Override public ItemStack safeClone(Player p){return kind==Device.FILTER?ItemStack.EMPTY:super.safeClone(p);}
                @Override public int getMaxStackSize(){return kind==Device.CROPS&&index<2||kind==Device.FILTER?1:64;}
                @Override public void setChanged(){super.setChanged();save();}
            });
        }
        for(int i=0;i<36;i++){
            int n=(i+9)%36;
            int x=8+18*(i%9),y=kind.py+(i<27?18*(i/9):58);
            addSlot(new Slot(inv,n,x,y,i<27?Slot.Section.INVENTORY:Slot.Section.HOTBAR){
                @Override public boolean mayPickup(Player p){return n!=locked&&super.mayPickup(p);}
                @Override public boolean mayPlace(ItemStack s){return n!=locked&&super.mayPlace(s);}
                @Override public ItemStack safeClone(Player p){return n==locked?ItemStack.EMPTY:super.safeClone(p);}
            });
        }
        addDataSlots(data);
        if(server&&kind==Device.CROPS)data.put(ENERGY,Charge.get(held));
    }
    private static boolean tools(ItemStack item){
        if(!id(item).startsWith("ic2:"))return false;
        String s=path(item);
        if(s.contains("charging_"))return Stacks.data(item).getIntOr("mode",0)==1;
        if(s.endsWith("_painter")||s.contains("_cable")||s.contains("_pipe_")||s.endsWith("drill"))return true;
        return switch(s){
            case "crop_stick","single_use_battery","dynamite","dynamite_sticky","debug_item","scanner","advanced_scanner",
                "foam_sprayer","forge_hammer","cutter","meter","painter","wrench","wrench_new","electric_wrench",
                "treetap","electric_treetap","crowbar","wind_meter","nano_saber","mining_laser","chainsaw","electric_hoe"->true;
            default->false;
        };
    }
    public static boolean accepts(Device kind,int slot,ItemStack item){
        if(item.isEmpty()||item.has(DataComponents.CONTAINER)||item.has(DataComponents.BUNDLE_CONTENTS))return false;
        return switch(kind){
            case TOOLS->tools(item);
            case SHIELD->Radiation.unsafe(item);
            case CROPS->slot==0?item.is(ic("crop_seed_bag")):slot==2&&(item.is(ic("single_use_battery"))||
                item.is(Items.REDSTONE)||Charge.spec(item)!=null&&Charge.spec(item).supply());
            default->false;
        };
    }
    private void save(){
        if(!server||device.count==0||held.isEmpty())return;
        if(device==Device.FILTER)Upgrade.patterns(held,bag.getItems());
        else if(bag.isEmpty())held.remove(DataComponents.CONTAINER);
        else held.set(DataComponents.CONTAINER,ItemContainerContents.fromItems(bag.getItems()));
        inventory.setChanged();
    }
    private void scan(ServerLevel world,BlockPos center,int dist){
        Map<Item,Integer> counts=new IdentityHashMap<>();
        for(BlockPos p:BlockPos.betweenClosed(center.offset(-dist,-dist,-dist),center.offset(dist,dist,dist))){
            if(!world.isLoaded(p))continue;
            var state=world.getBlockState(p);
            if(Mining.value(state)<=0)continue;
            Item item=state.getBlock().asItem();
            if(item!=Items.AIR)counts.merge(item,1,Integer::sum);
        }
        int index=0;
        var order=Comparator.<Map.Entry<Item,Integer>>comparingInt(Map.Entry::getValue).reversed()
            .thenComparing(entry->BuiltInRegistries.ITEM.getKey(entry.getKey()).toString());
        for(var e:counts.entrySet().stream().sorted(order).limit(10).toList()){
            data.put(2*index,BuiltInRegistries.ITEM.getId(e.getKey()));data.put(2*index+1,e.getValue());index++;
        }
        data.put(A,index);
    }
    private void options(){
        var n=Stacks.data(held);
        data.put(C,Math.clamp(n.getIntOr("nbt",0),0,2));
        for(int i=0;i<2;i++){
            int base=D+i*4;
            var r=Upgrade.Setting.read(n,i==0?"meta":"energy");
            data.put(A+i,Math.clamp(r.type(),0,3));
            data.put(base,Math.max(0,r.left()));data.put(base+1,r.op()&3);
            data.put(base+2,Math.max(0,r.right()));data.put(base+3,r.op2()&3);
        }
    }
    private void analyze(){
        var battery=bag.getItem(2);
        int need=Charge.capacity(held)-Charge.get(held);
        if(!battery.isEmpty()&&need>0){
            int n=battery.is(Items.REDSTONE)?800:battery.is(ic("single_use_battery"))?1200:0;
            if(n>0)battery.shrink(1);else n=Charge.extract(battery,need,Integer.MAX_VALUE,false,true);
            if(n>0){Charge.insert(held,n,3,true);save();}
        }
        if(bag.getItem(1).isEmpty()&&bag.getItem(0).is(ic("crop_seed_bag"))){
            var input=bag.getItem(0);
            var seed=CropCard.Seed.from(input);
            if(seed!=null){
                int stage=seed.scan();
                if(stage<4){
                    int n=COST[stage];
                    if(Charge.extract(held,n,2,true,false)<n){data.put(ENERGY,Charge.get(held));return;}
                    Stacks.update(input,tag->tag.putInt("scan",stage+1));
                }
                bag.setItem(1,bag.removeItemNoUpdate(0));save();
            }
        }
        data.put(ENERGY,Charge.get(held));
    }

    @Override public boolean stillValid(Player p){
        return p==inventory.player&&(!server||p.getItemInHand(hand)==held&&!held.isEmpty()&&
            (hand==InteractionHand.OFF_HAND||inventory.getSelectedSlot()==locked)&&(meter==null||meter.valid()));
    }
    public void broadcastChanges(){
        if(server&&stillValid(inventory.player)){
            long now=inventory.player.level().getGameTime();
            if(now!=checked){
                if(device==Device.CROPS)analyze();
                if(meter!=null)meter.poll(data);
                checked=now;
            }
        }
        super.broadcastChanges();
    }
    @Override public void removed(Player p){
        if(meter!=null)meter.close();
        if(stillValid(p))save();
        super.removed(p);
    }
    private boolean reserved(Slot slot){return slot.isFake()||slot.container==inventory&&slot.getContainerSlot()==locked;}
    @Override public boolean canDragTo(Slot slot){return !reserved(slot)&&super.canDragTo(slot);}
    @Override public boolean canTakeItemForPickAll(ItemStack item,Slot slot){return !reserved(slot)&&super.canTakeItemForPickAll(item,slot);}
    @Override public void clicked(int id,int key,ContainerInput mode,Player p){
        if(id>=slots.size()||!stillValid(p)||mode==ContainerInput.SWAP&&key==locked)return;
        if(id>=0&&reserved(slots.get(id))){
            resetQuickCraft();
            if(server&&!p.isSpectator()&&slots.get(id).isFake()&&(mode==ContainerInput.PICKUP||mode==ContainerInput.QUICK_MOVE)){
                var filter=getCarried();
                if(!filter.isEmpty()&&(filter.has(Charge.PATTERNS.get())||filter==held))return;
                bag.setItem(id,mode==ContainerInput.QUICK_MOVE||filter.isEmpty()?ItemStack.EMPTY:filter.copyWithCount(1));
                save();
            }
            return;
        }
        super.clicked(id,key,mode,p);
        save();
    }
    @Override public ItemStack quickMoveStack(Player p,int id){
        if(id<0||id>=slots.size()||!stillValid(p))return ItemStack.EMPTY;
        var slot=slots.get(id);
        if(reserved(slot)||!slot.hasItem()||!slot.mayPickup(p))return ItemStack.EMPTY;
        int n=device.count;
        var original=slot.getItem();var before=original.copy();
        int start=id<n?n:0,end=id<n?n+36:n;
        for(int pass=0;pass<2;pass++)for(int j=start;j<end&&!original.isEmpty();j++){
            var dest=slots.get(j);
            if(!reserved(dest)&&dest.hasItem()==(pass==0)&&dest.mayPlace(original))dest.safeInsert(original);
        }
        if(original.getCount()==before.getCount()&&id>=n){
            start=id<n+27?n+27:n;end=id<n+27?n+36:n+27;
            for(int j=start;j<end&&!original.isEmpty();j++){
                var dest=slots.get(j);if(!reserved(dest)&&dest.mayPlace(original))dest.safeInsert(original);
            }
        }
        if(original.getCount()==before.getCount())return ItemStack.EMPTY;
        if(original.isEmpty())slot.setByPlayer(ItemStack.EMPTY,before);else slot.setChanged();
        slot.onTake(p,original);save();return before;
    }
    @Override public boolean clickMenuButton(Player p,int action){
        if(!server||p.isSpectator()||!stillValid(p)||action<0)return false;
        if(meter!=null&&action<=4){meter.change(action);meter.poll(data);return true;}
        if(device!=Device.FILTER||action>2)return false;
        String key=action==0?"meta":action==1?"energy":"nbt";
        Stacks.update(held,n->n.putInt(key,action==2?(data.val(C)+1)%3:data.val(A+action)==0?1:0));
        options();inventory.setChanged();return true;
    }
}