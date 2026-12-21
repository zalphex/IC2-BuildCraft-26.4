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
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.*;
import static industry.buildcraft.LogicGate.*;

/** Server-authoritative editing of a gate or the two-row handheld list. Selectors are sent
 * with the menu. A click chooses a member of this list, never a program supplied by the client. */
public final class GateMenu extends AbstractContainerMenu {
    private static final DeferredRegister<MenuType<?>> TYPES=DeferredRegister.create(Registries.MENU,MODID);
    public static final DeferredHolder<MenuType<?>,MenuType<GateMenu>> TYPE=TYPES.register("logic",()->IMenuTypeExtension.create(GateMenu::client));
    public record Rename(int window,String label) implements CustomPacketPayload {
        static final Type<Rename> ID=new Type<>(key("label_list"));
        static final StreamCodec<RegistryFriendlyByteBuf,Rename> CODEC=StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Rename::window,ByteBufCodecs.stringUtf8(32),Rename::label,Rename::new);
        public Type<Rename> type(){return ID;}
        public boolean apply(Player player){
            if(!(player.containerMenu instanceof GateMenu open)||window!=open.containerId||!open.server||!open.list()
                ||!open.stillValid(player)||player.isSpectator()||label.length()>32)return false;
            StockList.label(open.held,label);open.inventory.setChanged();open.broadcastChanges();
            return true;
        }
    }
    static void register(IEventBus bus){
        TYPES.register(bus);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.TagsUpdatedEvent e)->StockList.invalidate());
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToServer(
            Rename.ID,Rename.CODEC,(message,c)->message.apply(c.player())));
    }
    public record Pick(boolean action,int kind,Direction side,int value){
        public int code(){return (action?1<<15:0)|(kind<<8)|(side.ordinal()<<5)|value;}
        public static Pick decode(int code){return new Pick((code&32768)!=0,(code>>8)&127,Direction.values()[(code>>5)&7],code&31);}
        public static Pick test(Test t,Direction side,int v){return new Pick(false,t.ordinal(),side,v);}
        public static Pick doIt(Action a,Direction side,int v){return new Pick(true,a.ordinal(),side,v);}
    }
    private final LogicGate gate;
    private final Inventory inventory;
    private final InteractionHand hand;
    private final ItemStack held;
    private final SimpleContainer samples;
    private final int locked;
    private final boolean server;
    public final Direction side;
    public final Variant variant;
    public final int height,py,lines;
    public final String itemId;
    public final List<Pick> choices;
    public final Readings data=new Readings(5+8*6);
    private record Provider(LogicGate gate,InteractionHand hand) implements MenuProvider {
        @Override public Component getDisplayName(){return stack(gate==null?"list":gate.itemId).getHoverName();}
        @Override public AbstractContainerMenu createMenu(int window,Inventory bag,Player user){
            if(gate==null&&!user.getItemInHand(hand).is(item("list")))return null;
            return new GateMenu(window,bag,gate==null?"list":gate.itemId,hand,gate==null?Direction.NORTH:gate.side,gate,gate==null?List.of():available(gate));
        }
        @Override public void writeClientSideData(ServerPlayer user,AbstractContainerMenu open,RegistryFriendlyByteBuf out){
            var menu=(GateMenu)open;out.writeUtf(menu.itemId);out.writeEnum(hand);out.writeEnum(menu.side);
            out.writeVarInt(menu.choices.size());for(var c:menu.choices)out.writeVarInt(c.code());
        }
    }
    public static void open(LogicGate gate,Player p){p.openMenu(new Provider(gate,InteractionHand.MAIN_HAND));}
    public static void list(Player p,InteractionHand hand){p.openMenu(new Provider(null,hand));}
    private static GateMenu client(int id,Inventory bag,RegistryFriendlyByteBuf in){
        var name=in.readUtf();var hand=in.readEnum(InteractionHand.class);var side=in.readEnum(Direction.class);
        int n=in.readVarInt();var choices=new ArrayList<Pick>();
        for(int i=0;i<n;i++)choices.add(Pick.decode(in.readVarInt()));
        return new GateMenu(id,bag,name,hand,side,null,List.copyOf(choices));
    }
    public static List<Pick> available(LogicGate g){
        var d=g.parent;var list=new ArrayList<Pick>();var w=(ServerLevel)d.getLevel();
        var m=d.fittings();var def=Direction.DOWN;
        for(var test:Test.values()){
            switch(test){
                case WIRE_ON,WIRE_OFF->{
                    for(int i=0;i<16;i++)if(m.color(i,false))list.add(Pick.test(test,def,i));
                    continue;
                }
                case ITEMS_TRAVERSING->{if(!(d instanceof ItemDuct))continue;}
                case FLUID_TRAVERSING->{if(!(d instanceof FluidDuct))continue;}
                case POWER_REQUESTED->{if(!(d instanceof PowerDuct))continue;}
                case TIMER_5,TIMER_10,TIMER_15->{if(!m.has("timer"))continue;}
                default->{}
            }
            if(!test.sided()){list.add(Pick.test(test,def,0));continue;}
            for(var side:Duct.ALL){
                var p=d.getBlockPos().relative(side);if(!w.isLoaded(p))continue;
                var tile=w.getBlockEntity(p);
                switch(test){
                    case LIGHT_LOW,LIGHT_HIGH->{if(m.has(side,"light_sensor"))list.add(Pick.test(test,side,0));}
                    case MACHINE_ACTIVE,MACHINE_IDLE->{if(tile instanceof Station s&&s.hasWork()!=null)list.add(Pick.test(test,side,0));}
                    case ENERGY_LOW,ENERGY_HIGH->{if(tile instanceof Powered)list.add(Pick.test(test,side,0));}
                    case ENGINE_STAGE->{if(tile instanceof Engine)for(int stage=0;stage<5;stage++)list.add(Pick.test(test,side,stage));}
                    default->{
                        if(tile instanceof Duct)continue;
                        if(test.ordinal()<Test.FLUID_EMPTY.ordinal()?Transport.items(w,p,side.getOpposite())!=null:Transport.fluids(w,p,side.getOpposite())!=null)
                            list.add(Pick.test(test,side,0));
                    }
                }
            }
        }
        for(var action:Action.values()){
            if(action.sided()){
                for(var side:Duct.ALL){
                    var p=d.getBlockPos().relative(side);
                    boolean ok=switch(action){
                        case DIRECTION->d.valid(side);
                        case PULSE,SINGLE_PULSE->m.has(side,"pulsar");
                        default->w.isLoaded(p)&&w.getBlockEntity(p) instanceof Station s&&s.id.equals("filler");
                    };
                    if(ok&&action==Action.PATTERN){
                        for(var shape:ShapePlan.Kind.values())if(shape.options().size()<=g.variant.actions())
                            list.add(Pick.doIt(action,side,shape.ordinal()));
                    }else if(ok)list.add(Pick.doIt(action,side,0));
                }
            }else{
                int n=switch(action){
                    case SIGNAL->16;
                    case DYE->d.material.equals("lapis")||d.material.equals("daizuli")?16:0;
                    case PRESET->d.material.equals("emzuli")?4:0;
                    case POWER_LIMIT->d.limiter()?7:0;
                    default->1;
                };
                for(int i=0;i<n;i++)if(action!=Action.SIGNAL||m.color(i,false))list.add(Pick.doIt(action,def,i));
            }
        }
        return List.copyOf(list);
    }
    public boolean list(){return itemId.equals("list");}
    public ItemStack listStack(){return list()?inventory.player.getItemInHand(hand):ItemStack.EMPTY;}
    public boolean accepts(ItemStack candidate){
        return list()&&!candidate.isEmpty()&&!candidate.is(item("list"))&&
            StockList.rows(samples::getItem,data.val(0),data.val(1),candidate);
    }
    public int rowX(int i){
        int width=18*(3+variant.tests()+variant.actions());
        return (162-width-(variant.slots()>4?width+18:0))/2+7+(i/lines)*(width+18);
    }
    public int rowY(int i){return 16+(i%lines)*18;}
    public int button(int field,int row){return field*8+row;}
    public int select(int row,int choice){return (choice+32)*8+row;}
    public Pick chosen(int row,boolean action){return Pick.decode(data.val(3+row*6+(action?1:0)));}
    public boolean connected(int i){return (data.val(0)&(1<<i))!=0;}
    public boolean high(int i,boolean action){return (data.val(action?2:1)&1<<i)!=0;}
    public boolean specific(int i,boolean action){return data.flag(3+i*6+(action?3:2));}
    public int signal(int i,boolean action,int slot){return ((data.val(3+6*i+(action?5:4))>>>(slot*6))&63)-1;}
    private static int pack(int[] signals){return signals[0]+1|((signals[1]+1)<<6)|((signals[2]+1)<<12);}
    public GateMenu(int id,Inventory inv,String name,InteractionHand hand,Direction side,LogicGate gate,List<Pick> choices){
        super(TYPE.get(),id);
        this.gate=gate;inventory=inv;this.hand=hand;this.side=side;this.choices=choices;this.itemId=name;
        server=!inv.player.level().isClientSide();
        held=list()?inv.player.getItemInHand(hand):ItemStack.EMPTY;
        locked=list()?(hand==InteractionHand.MAIN_HAND?inv.getSelectedSlot():40):-1;
        variant=list()?null:Variant.of(name);
        lines=list()?2:Math.min(4,variant.slots());
        height=list()?191:117+18*lines;py=list()?103:33+18*lines;
        int n=list()?18:variant.tests()>0?variant.slots():0;
        samples=new SimpleContainer(n);
        if(list()&&server){
            var content=Upgrade.patterns(held,n);
            for(int i=0;i<n;i++)samples.setItem(i,content.get(i));
            data.put(0,StockList.flags(held,0));data.put(1,StockList.flags(held,1));
        }
        for(int i=0;i<n;i++){
            int index=i;
            int x=list()?8+i%9*18:rowX(i)+19;
            int y=list()?32+i/9*34:rowY(i)+1;
            addSlot(new Slot(samples,i,x,y,Slot.Section.CONTAINER){
                @Override public boolean mayPlace(ItemStack s){return false;}
                @Override public boolean mayPickup(Player p){return false;}
                @Override public boolean isFake(){return true;}
                @Override public ItemStack safeClone(Player p){return ItemStack.EMPTY;}
                @Override public boolean isActive(){
                    return list()?index%9==0||(data.val(index/9)&6)==0:Test.values()[chosen(index,false).kind()].sample();
                }
            });
        }
        for(int i=0;i<36;i++){
            int slot=(i+9)%36;
            addSlot(new Slot(inv,slot,8+i%9*18,py+(i<27?18*(i/9):58),i<27?Slot.Section.INVENTORY:Slot.Section.HOTBAR){
                @Override public boolean mayPickup(Player p){return slot!=locked;}
                @Override public boolean mayPlace(ItemStack s){return slot!=locked;}
                @Override public ItemStack safeClone(Player p){return slot==locked?ItemStack.EMPTY:super.safeClone(p);}
            });
        }
        update();addDataSlots(data);
    }

    private void update(){
        if(gate==null)return;
        if(gate.parent instanceof PowerDuct e){data.put(51,e.baseLimit());data.put(52,e.spec.flow()==Duct.Flow.RF||Settings.displayRF());}
        data.put(0,gate.joins());int triggers=0,actions=0;
        for(int i=0;i<variant.slots();i++){
            var r=gate.row(i);
            int k=3+i*6;
            if(gate.triggered(i))triggers|=1<<i;
            if(gate.executing(i))actions|=1<<i;
            data.put(k,Pick.test(r.test,r.from,r.testValue).code());data.put(k+1,Pick.doIt(r.action,r.to,r.actionValue).code());
            data.put(k+2,r.inputSide);data.put(k+3,r.outputSide);data.put(k+4,pack(r.requirements));data.put(k+5,pack(r.signals));
            if(variant.tests()>0&&!ItemStack.matches(samples.getItem(i),r.sample))samples.setItem(i,r.sample.copy());
        }
        data.put(1,triggers);data.put(2,actions);
    }
    private void saveList(){
        if(!server||!list())return;
        var list=new ArrayList<ItemStack>(18);
        for(int i=0;i<18;i++)list.add(samples.getItem(i));
        StockList.write(held,list,data.val(0),data.val(1));inventory.setChanged();
        if(Milestones.extra()&&list.stream().noneMatch(ItemStack::isEmpty))Milestones.grant(inventory.player,"paper");
    }
    @Override public void broadcastChanges(){update();super.broadcastChanges();}
    @Override public boolean stillValid(Player p){
        if(!server)return true;
        if(list())return p.getItemInHand(hand)==held&&held.is(item("list"));
        return gate!=null&&!gate.parent.isRemoved()&&gate.parent.getLevel()==p.level()&&p.isWithinBlockInteractionRange(gate.parent.getBlockPos(),4)
            &&gate.parent.plug(side)!=null&&gate.parent.plug(side).gate==gate;
    }
    @Override public ItemStack quickMoveStack(Player p,int id){return ItemStack.EMPTY;}
    @Override public boolean canDragTo(Slot s){return !s.isFake()&&s.getContainerSlot()!=locked&&super.canDragTo(s);}
    @Override public boolean canTakeItemForPickAll(ItemStack item,Slot s){return !s.isFake()&&s.getContainerSlot()!=locked&&super.canTakeItemForPickAll(item,s);}
    @Override public void clicked(int id,int key,ContainerInput mode,Player p){
        if(id>=slots.size()||!stillValid(p)||mode==ContainerInput.SWAP&&key==locked)return;
        if(id>=0&&id<samples.getContainerSize()){
            resetQuickCraft();
            if(!server||!slots.get(id).isActive()||p.isSpectator()||mode!=ContainerInput.PICKUP&&mode!=ContainerInput.QUICK_MOVE)return;
            var s=mode==ContainerInput.QUICK_MOVE?ItemStack.EMPTY:getCarried();
            if(list()&&s.is(item("list")))return;
            s=s.isEmpty()?ItemStack.EMPTY:s.copyWithCount(1);
            samples.setItem(id,s);
            if(list())saveList();else{gate.row(id).sample=s;gate.parent.changed();}
            return;
        }
        if(id>=0&&slots.get(id).getContainerSlot()==locked)return;
        super.clicked(id,key,mode,p);
    }
    @Override public boolean clickMenuButton(Player p,int event){
        if(!server||event<0||p.isSpectator()||!stillValid(p))return false;
        if(list()){
            if(event>=6)return false;
            int row=event/3,key=event%3;
            data.put(row,data.val(row)^(1<<key));
            if((data.val(row)&6)!=0)for(int i=1;i<9;i++)samples.setItem(row*9+i,ItemStack.EMPTY);
            saveList();return true;
        }
        int field=event/8,index=event%8;
        if(index>=variant.slots())return false;
        var r=gate.row(index);
        if(field>=32){
            int choice=field-32;if(choice>=choices.size())return false;
            Pick v=choices.get(choice);
            if(v.action){
                r.then(Action.values()[v.kind],v.side,v.value);r.outputSide=false;Arrays.fill(r.signals,-1);
            }else{
                r.when(Test.values()[v.kind],v.side,v.value);r.inputSide=false;r.sample=ItemStack.EMPTY;Arrays.fill(r.requirements,-1);
            }
        }else if(field==0&&index+1<variant.slots())gate.connect(index,!connected(index));
        else if(field==1&&variant.tests()>0)r.inputSide=!r.inputSide;
        else if(field==2&&variant.actions()>0)r.outputSide=!r.outputSide;
        else if(field>=3&&field<15){
            int n=(field-3)%3;boolean out=field>=9;
            int amount=(field-3)%6>=3?-1:1;
            if(n>=(out?variant.actions():variant.tests()))return false;
            int[] sig=out?r.signals:r.requirements;
            if(out&&r.action==Action.PATTERN){
                var plan=new ShapePlan(ShapePlan.Kind.values()[r.actionValue]);
                if(n>=plan.kind().options().size())return false;
                sig[n]=Math.floorMod((sig[n]<0?plan.parameter(n):sig[n])+amount,plan.kind().options().get(n).count());
            }else sig[n]=Math.floorMod(sig[n]+1+amount,out?17:33)-1;
        }else return false;
        gate.parent.changed();update();return true;
    }
}
