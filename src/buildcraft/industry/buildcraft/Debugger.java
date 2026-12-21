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


import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Only operating measurements are sent, never raw NBT, owner data or inventories. */
public final class Debugger extends Gear {
    public record Inspect(BlockPos position,Direction face) implements CustomPacketPayload {
        public static final Type<Inspect> ID=new Type<>(key("inspect"));
        static final StreamCodec<RegistryFriendlyByteBuf,Inspect> CODEC=StreamCodec.composite(
            BlockPos.STREAM_CODEC,Inspect::position,Direction.STREAM_CODEC,Inspect::face,Inspect::new);
        public Type<Inspect> type(){return ID;}
    }
    public record Report(BlockPos position,Direction side,int pin,List<String> lines) implements CustomPacketPayload {
        public static final Type<Report> ID=new Type<>(key("measurements"));
        static final StreamCodec<RegistryFriendlyByteBuf,Report> CODEC=StreamCodec.composite(
            BlockPos.STREAM_CODEC,Report::position,Direction.STREAM_CODEC,Report::side,ByteBufCodecs.VAR_INT,Report::pin,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(32)),Report::lines,Report::new);
        public Type<Report> type(){return ID;}
    }
    private static final Map<ServerPlayer,Long> NEXT=new WeakHashMap<>();
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->{
            var r=e.registrar("1");r.playToClient(Report.ID,Report.CODEC);
            r.playToServer(Inspect.ID,Inspect.CODEC,(m,c)->{
                if(!(c.player() instanceof ServerPlayer p)||!allowed(p))return;
                var w=p.level();long now=w.getGameTime();
                if(now<NEXT.getOrDefault(p,0L)||!p.isWithinBlockInteractionRange(m.position,2)||!w.isLoaded(m.position))return;
                NEXT.put(p,now+2);
                if(w.getBlockEntity(m.position) instanceof Station s)send(p,s,m.face,0);
            });
        });
    }
    Debugger(Properties p){super("debugger",p);}
    public static boolean allowed(Player p){return !p.isReducedDebugInfo()&&(p.isCreative()||
        p.getMainHandItem().getItem() instanceof Debugger||p.getOffhandItem().getItem() instanceof Debugger);}
    @Override public InteractionResult onItemUseFirst(ItemStack held,UseOnContext ctx){
        var user=ctx.getPlayer();
        if(user==null||!allowed(user))return InteractionResult.FAIL;
        if(!(ctx.getLevel().getBlockEntity(ctx.getClickedPos()) instanceof Station s))return InteractionResult.FAIL;
        if(user instanceof ServerPlayer p)send(p,s,ctx.getClickedFace(),p.isShiftKeyDown()?-1:1);
        return InteractionResult.SUCCESS;
    }
    @Override public InteractionResult use(Level world,Player user,InteractionHand hand){
        if(!user.isShiftKeyDown())return InteractionResult.PASS;
        if(user instanceof ServerPlayer p&&p.connection.hasChannel(Report.ID))PacketDistributor.sendToPlayer(p,new Report(user.blockPosition(),Direction.UP,-1,List.of()));
        return InteractionResult.SUCCESS;
    }
    private static void send(ServerPlayer p,Station s,Direction face,int pin){
        if(p.connection!=null&&p.connection.hasChannel(Report.ID))PacketDistributor.sendToPlayer(p,new Report(s.getBlockPos(),face,pin,read(s,face,p)));
    }
    private static String mj(long v){return String.format(Locale.ROOT,"%.3f",v/(double)Station.MJ);}
    private static String pos(BlockPos pos){return pos==null?"—":pos.toShortString();}
    public static List<String> read(Station s,Direction d){return read(s,d,null);}
    public static List<String> read(Station s,Direction d,Player viewer){
        var info=new ArrayList<String>();
        info.add("BuildCraft  "+s.id+"  ["+pos(s.getBlockPos())+"]");
        info.add("facing = "+s.facing()+" / "+d+"  redstone = "+s.powered());
        if(s.limit()>0)info.add("battery = "+mj(s.micro())+" / "+mj(s.limit())+" MJ");
        if(s.duration()>0)info.add("progress = "+s.progress()+"/"+s.duration());
        if(s.fuelMax()>0)info.add("fuel = "+s.fuelRemaining()+"/"+s.fuelMax());
        for(var t:s.tanks())info.add(t.fluid()+"  "+t.amount()+" / "+t.capacity()+" mB");
        if(s.hasWork()!=null)info.add("work = "+s.hasWork());
        switch(s){
            case Engine e->{
                info.add(String.format(Locale.ROOT,"heat = %.2f   stage = %s",e.temperature(),e.stage()));
                if(e.kind==Engine.Kind.DYNAMO)info.add("output = "+e.outputRate()+" RF/t   last = "+e.lastSent()+" RF");
                else info.add("output = "+mj(e.outputRate())+" MJ/t   last = "+mj(e.lastSent())+" MJ");
                if(e.kind==Engine.Kind.DYNAMO||e.kind==Engine.Kind.RF)info.add("RF = "+e.rfAmount()+" / 10000");
                info.add("pumping = "+e.pumping()+"   penalty = "+e.penalty());
            }
            case Duct duct->{
                info.add("pipe = "+Duct.spec(s.id).flow()+"   output = "+duct.selected());
                info.add("colour = "+duct.color()+"   connected = "+duct.connected(d));
                if(duct instanceof ItemDuct items)info.add("stacks = "+items.loads().size());
                if(duct instanceof FluidDuct f){
                    info.add(f.liquid()+"   total = "+f.total()+" mB   rate = "+f.rate+" mB/t");
                    info.add(d+" = "+f.amount(d.ordinal())+" mB   delay = "+f.delay);
                }
                if(duct instanceof PowerDuct p)info.add("limit = "+p.displayLimit()+"   shift = "+p.shift()+"   direction = "+p.direction(d));
                if(duct.mounted()!=null){
                    var m=duct.mounted();
                    for(int i=0;i<8;i++)if(m.wire(i)>=0)info.add("wire "+i+"  "+DyeColor.byId(m.wire(i)).getName()+" = "+m.on(i));
                    for(var dir:Direction.values())if(m.plug(dir)!=null)info.add(dir+" "+m.plug(dir).id+" = "+m.plug(dir).running());
                }
            }
            case Bore b->info.add("length = "+b.length()+"   target = "+pos(b.target()));
            case Quarry q->{
                info.add("task = "+q.task()+"   target = "+pos(q.target()));
                info.add("paid = "+mj(q.paid())+" / "+mj(q.targetCost())+" MJ");
                info.add("forced = "+q.held()+"   done = "+q.complete()+"   blocked = "+q.blocked());
            }
            case Construction b->{
                info.add("break = "+b.leftToBreak()+"   place = "+b.leftToPlace()+"   done = "+b.done());
                info.add("active = "+b.cutting().size()+" / "+b.building().size());
            }
            case Architect a->info.add("scan = "+a.from()+" → "+a.to()+"   time = "+a.scanTime());
            case FactoryLaser l->info.add("target = "+pos(l.target())+"   output = "+mj(l.rate())+" MJ/t");
            case LaserTable t->info.add("remaining = "+mj(t.needed())+" MJ   average = "+mj(t.average())+" MJ/t");
            case Exchanger e->info.add("role = "+e.role()+"   length = "+e.length()+"   state = "+e.process());
            case ZonePlanner z->{for(int i=0;i<16;i++)if(!z.layer(i).empty())info.add(DyeColor.byId(i)+" = "+z.layer(i).count());}
            case OilSpring spring->{
                info.add("sources = "+spring.total());
                if(viewer!=null){
                    long last=spring.lastPumpTick(viewer.getUUID());
                    info.add("pumped = "+spring.pumped(viewer.getUUID())+
                        (last<0?"":"   last = "+Math.max(0,viewer.level().getGameTime()-last)/20+" s"));
                }
            }
            case Marker m->info.add("region = "+m.bounds());
            case FloodGate f->{if(d!=Direction.UP)info.add(d+" = "+f.opened(d));}
            default->{}
        }
        return List.copyOf(info);
    }
}
