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
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** A client needs only nearby visible lines and boxes, not every marker or editing player in the dimension. */
public record SurveyView(List<Shape> shapes) implements CustomPacketPayload {
    public static final Type<SurveyView> ID=new Type<>(key("surveys"));
    public static final int CONNECTED=0,PATH=1,SIGNAL=2,POSSIBLE=3,ROUTE=4,VOLUME=5,EDITING=6,READ=7,WRITE=8;
    public record Shape(BlockPos a,BlockPos b,int type,int extra){}
    private static final StreamCodec<RegistryFriendlyByteBuf,Shape> SHAPE=StreamCodec.composite(
        BlockPos.STREAM_CODEC,Shape::a,BlockPos.STREAM_CODEC,Shape::b,ByteBufCodecs.VAR_INT,Shape::type,
        ByteBufCodecs.VAR_INT,Shape::extra,Shape::new);
    private static final int MAX=32768;
    static final StreamCodec<RegistryFriendlyByteBuf,SurveyView> CODEC=SHAPE.apply(ByteBufCodecs.list(MAX)).map(SurveyView::new,SurveyView::shapes);
    private record View(int x,int y,int z,int markers,int volumes,boolean connector,net.minecraft.resources.ResourceKey<Level> world){}
    private record Shown(View at,SurveyView payload){}
    private static final Map<ServerPlayer,Shown> shown=new WeakHashMap<>();
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("1").playToClient(ID,CODEC));
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post e)->{
            if(e.getLevel() instanceof ServerLevel w){
                var regions=Regions.get(w);regions.tick(w);
                if(w.players().isEmpty())return;
                var survey=Survey.get(w);
                for(var p:w.players()){
                    if(p.connection==null||!p.connection.hasChannel(ID))continue;
                    var pos=p.blockPosition();boolean connector=p.isHolding(item("marker_connector"));
                    var v=new View(pos.getX()>>4,pos.getY()>>4,pos.getZ()>>4,survey.revision(),regions.revision(),connector,w.dimension());
                    var last=shown.get(p);
                    if(last==null||!v.equals(last.at)){
                        var view=near(survey,regions,pos,connector,p.getUUID());
                        if(last==null||last.at.world!=v.world||!last.payload.equals(view))
                            PacketDistributor.sendToPlayer(p,view);
                        shown.put(p,new Shown(v,view));
                    }
                }
            }
        });
    }
    public static SurveyView near(Survey survey,Regions regions,BlockPos pos,boolean connector,UUID player){
        var eye=Vec3.atCenterOf(pos);var result=new ArrayList<Shape>();
        int range=160,signal=Settings.markerDistance.get();
        for(var box:regions.all()){
            if(result.size()>=MAX)break;
            var area=box.area();if(area.bounds().distanceToSqr(eye)>range*range)continue;
            int type=box.editing(player)?EDITING:box.writing()?WRITE:box.locked()?READ:VOLUME;
            int detail=box.slot()+1;
            if(detail!=0)detail|=ShapePlan.read(box.plan()).encode()<<4;
            result.add(new Shape(area.min(),area.max(),type,detail));
        }
        for(var chain:survey.connections()){
            if(result.size()>=MAX)break;
            var area=chain.box();if(area.bounds().distanceToSqr(eye)>range*range)continue;
            if(!chain.path())result.add(new Shape(area.min(),area.max(),CONNECTED,0));
            else{
                var points=chain.route();
                for(int i=1;i<points.size()&&result.size()<MAX;i++){
                    var a=points.get(i-1);var b=points.get(i);
                    if(Area.of(a,b).bounds().distanceToSqr(eye)<=range*range)result.add(new Shape(a,b,PATH,0));
                }
            }
        }
        for(var p:survey.powered()){
            if(result.size()>=MAX)break;
            if(pos.distSqr(p)>(range+signal)*(range+signal))continue;
            var c=survey.chain(p);
            for(var axis:Direction.Axis.values())if(result.size()<MAX&&(c==null||!c.axes().contains(axis))){
                var d=Direction.fromAxisAndDirection(axis,Direction.AxisDirection.POSITIVE);
                result.add(new Shape(p.relative(d,-signal),p.relative(d,signal),SIGNAL,0));
            }
        }
        if(connector&&result.size()<MAX)for(var l:survey.lines(pos,signal+32,MAX-result.size())){
            result.add(new Shape(l.a(),l.b(),l.path()?ROUTE:POSSIBLE,0));
        }
        return new SurveyView(List.copyOf(result));
    }
    @Override public Type<SurveyView> type(){return ID;}
}
