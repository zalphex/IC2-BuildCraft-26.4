package industry.ic2;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * IC2 Experimental leg algorithm. Each source sends packets to reachable sinks. The shortest
 * route is measured in milli-EU. By default losses are floored once at the destination.
 * Cached paths contain only positions and block singletons, never live world or BE references.
 */
final class EnergyGrid {
    private static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
    static boolean logIssues,logUpdates;
    private static final Direction[] DIRECTIONS=Direction.values();
    private static final Map<ServerLevel,Flow> FLOW=new WeakHashMap<>();
    // Grids share stamps for the chunks they actually examined. Stamps never refer back to a
    // world or a generator, so unloading a factory cannot pin its block entities in this index.
    private static final class Stamp {boolean stale;}
    private static final class Network {
        private final Long2ObjectOpenHashMap<Stamp> pages=new Long2ObjectOpenHashMap<>();
        private long revision;
        void expire(long pos){
            var old=pages.remove(pos);
            if(old!=null){old.stale=true;revision++;}
        }
        void border(ChunkPos center){
            expire(center.pack());
            for(var side:Direction.Plane.HORIZONTAL)
                expire(ChunkPos.pack(center.x()+side.getStepX(),center.z()+side.getStepZ()));
        }
    }
    private static final Map<ServerLevel,Network> NETWORKS=new WeakHashMap<>();
    private final Network network;
    private final Set<Stamp> pages=new HashSet<>();
    private long lastPage,rebuilds;
    EnergyGrid(ServerLevel level){network=NETWORKS.computeIfAbsent(level,k->new Network());}
    long rebuilds(){return rebuilds;}
    private void depend(BlockPos pos){
        long key=ChunkPos.pack(pos);
        if(lastPage==key)return;
        lastPage=key;
        pages.add(network.pages.computeIfAbsent(key,k->new Stamp()));
    }
    static void invalidate(Level level,BlockPos pos){
        if(level instanceof ServerLevel server){
            var network=NETWORKS.get(server);
            if(network!=null)network.expire(ChunkPos.pack(pos));
        }
    }
    private static void chunk(ChunkEvent event,boolean unloading){
        if(!(event.getLevel() instanceof ServerLevel server))return;
        var pos=event.getChunk().getPos();
        server.getServer().execute(()->{
            var network=NETWORKS.get(server);
            if(network==null)return;
            if(unloading)network.border(pos);
            else network.expire(pos.pack());
        });
    }
    static void register(){
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Unload event)->chunk(event,true));
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load event)->chunk(event,false));
    }
    static int power(int tier){return tier>=14?Integer.MAX_VALUE:8<<Math.max(0,2*tier);}
    private static class Flow {
        final Long2IntOpenHashMap[] data={new Long2IntOpenHashMap(),new Long2IntOpenHashMap()};
        long time=-1;
        void newTick(long t){
            if(time==t)return;
            if(t-time!=1)data[(int)(t+1)&1].clear();
            time=t;data[(int)t&1].clear();
        }
        void record(long pos,int amount){data[(int)time&1].addTo(pos,amount);}
        int current(long pos){var n=data[(int)time&1].get(pos);return n==0?data[(int)(time+1)&1].get(pos):n;}
    }
    static int transmitted(ServerLevel server,BlockPos pos){
        var flow=FLOW.get(server);
        if(flow==null)return 0;
        flow.newTick(server.getGameTime());
        return flow.current(pos.asLong());
    }
    private record Step(BlockPos pos,int loss,Step previous,BlockState state){}
    private record Path(BlockPos target,Direction side,int loss,Step wire){}
    private final List<Path> sinks=new ArrayList<>();
    private long checked=-1,expires,origin;
    private int next;
    private void scan(ServerLevel world,IndustrialMachine root,long time) {
        checked=network.revision;
        rebuilds++;pages.clear();lastPage=Long.MIN_VALUE;
        depend(root.getBlockPos());
        expires=time+1200+Math.floorMod(root.getBlockPos().hashCode(),200);
        sinks.clear();origin=root.getBlockPos().asLong();
        var queue=new PriorityQueue<Step>(Comparator.comparingInt(Step::loss));
        var best=new Long2IntOpenHashMap();
        best.defaultReturnValue(Integer.MAX_VALUE);
        var found=new HashSet<BlockPos>();
        // The leg model averages the two inner losses on each edge. Each terminal
        // contributes half of 0.001 EU, each intermediate cable its full loss.
        queue.add(new Step(root.getBlockPos(),1,null,root.getBlockState()));
        best.put(origin,1);
        if(root instanceof Reactor core)for(var d:DIRECTIONS){
            var pos=core.getBlockPos().relative(d);
            depend(pos);
            if(!world.isLoaded(pos)||!Reactor.chamber(world,pos))continue;
            best.put(pos.asLong(),1);
            queue.add(new Step(pos,1,null,world.getBlockState(pos)));
        }
        while(!queue.isEmpty()) {
            Step here=queue.poll();
            if(best.get(here.pos.asLong())<here.loss)continue;
            for(var side:DIRECTIONS){
                if(here.previous==null&&!root.sends(side))continue;
                BlockPos pos=here.pos.relative(side);
                depend(pos);
                if(pos.asLong()==origin||!world.isLoaded(pos))continue;
                var state=Foam.Covered.wire(world.getBlockState(pos));
                if(state.getBlock() instanceof Conduit wire&&wire.conducting(state)){
                    if(!Conduit.compatible(here.state,state))continue;
                    int loss=here.loss+(int)Math.round(wire.wire.loss()*1000);
                    if(loss>=best.get(pos.asLong()))continue;
                    best.put(pos.asLong(),loss);queue.add(new Step(pos,loss,here,state));
                }else if(state.getBlock() instanceof MachineBlock b&&b.industrial&&!found.contains(pos)
                    && world.getBlockEntity(pos) instanceof IndustrialMachine sink&&sink.accepts(side.getOpposite())){
                    found.add(pos);sinks.add(new Path(pos,side.getOpposite(),here.loss,here));
                }
            }
        }
        if(logUpdates)LOG.info("IC2 grid rebuilt at {} in {}, {} routes, {} chunks",root.getBlockPos(),world.dimension().identifier(),sinks.size(),pages.size());
        next=0;
    }
    void emit(ServerLevel world,IndustrialMachine source) {
        long time=world.getGameTime();
        if(checked!=network.revision){
            for(var page:pages)if(page.stale){expires=0;break;}
            checked=network.revision;
        }
        if(time>=expires||origin!=source.getBlockPos().asLong())scan(world,source,time);
        if(sinks.isEmpty())return;
        int available=source.offer(),initial=available;
        int voltage=power(source.outputTier());
        int offset=next;
        var observers=Meter.observing(world);
        boolean rounded=Balance.ROUND_LOSS.get();
        var flow=FLOW.computeIfAbsent(world,k->new Flow());
        flow.newTick(time);
        for(int p=0;p<source.packets&&available>0;p++){
            int packet=Math.min(voltage,available),before=available;
            for(int i=0;i<sinks.size()&&packet>0;i++){
                Path path=sinks.get((offset+i)%sinks.size());
                if(packet<=path.loss/1000||!world.isLoaded(path.target))continue;
                if(!(world.getBlockEntity(path.target) instanceof IndustrialMachine sink)||!sink.accepts(path.side)){expires=0;continue;}
                int accepted,spent;
                if(rounded){
                    int loss=path.loss/1000;
                    accepted=sink.receive(packet-loss,time);
                    if(accepted<=0)continue;
                    spent=accepted+loss;
                }else{
                    int credit=sink.fractionalEU();
                    int offer=(int)(((long)packet*1000-path.loss+credit)/1000);
                    if(offer==0){
                        if(!sink.enabled()||sink.energy()>=sink.energyCapacity()||sink instanceof Trade t&&t.paid()==0)continue;
                        accepted=0;spent=packet;
                    }else{
                        accepted=sink.receive(offer,time);
                        if(accepted<=0)continue;
                        spent=(int)Math.ceilDiv((long)accepted*1000+path.loss-credit,1000L);
                    }
                    sink.residue(credit+(spent-accepted)*1000-path.loss);
                }
                packet-=spent;available-=spent;
                sink.renew(world);
                if(observers!=null){
                    Meter.send(observers,source.getBlockPos(),time,0,accepted,spent);
                    Meter.send(observers,path.target,time,accepted,0,spent);
                    for(var step=path.wire;step.previous!=null;step=step.previous)
                        Meter.send(observers,step.pos,time,accepted,accepted,spent);
                }
                boolean breakdown=conduct(world,path.wire,spent,flow);
                if(!breakdown&&accepted>power(sink.tier())&&Balance.OVERLOAD.get()) {
                    if(logIssues)LOG.warn("Overvoltage at {}, {} EU on tier {}",path.target,accepted,sink.tier());
                    world.removeBlock(path.target,false);
                    FactorySounds.play(world,path.target,"machineoverload");
                    world.explode(null,path.target.getX()+0.5,path.target.getY()+0.5,path.target.getZ()+0.5,
                        sink.id.equals("matter_generator")||sink.id.equals("mass_fabricator")?15F:2.5F,Level.ExplosionInteraction.BLOCK);
                    invalidate(world,path.target);
                }
                if(checked!=network.revision)break;
            }
            if(available==before||checked!=network.revision)break;
        }
        if(initial>available) {
            source.debit(initial-available,time);
            source.renew(world);
            next=(offset+1)%sinks.size();
        }
    }
    private boolean conduct(ServerLevel world,Step path,int amount,Flow flow) {
        boolean failure=false;
        Set<LivingEntity> shocked=null;
        for(var step=path;step.previous!=null;step=step.previous){
            var b=(Conduit)step.state.getBlock();
            var cable=b.wire;
            BlockPos pos=step.pos;
            flow.record(pos.asLong(),amount);
            if(b.id.equals("detector_cable"))b.detect(world,pos);
            if(amount>cable.capacity()+1&&Balance.MELTDOWN.get()){
                if(logIssues)LOG.warn("Cable melted at {}, {} EU on {}",pos,amount,b.id);
                world.removeBlock(pos,false);
                failure=true;invalidate(world,pos);
            }
            int excess=amount-cable.insulation();
            if(excess>0){
                for(var entity:world.getEntitiesOfClass(LivingEntity.class,new AABB(pos).inflate(1.0))) {
                    if(shocked==null)shocked=Collections.newSetFromMap(new IdentityHashMap<>());
                    if(!shocked.add(entity))continue;
                    if(entity.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET).is(Stacks.ic("rubber_boots")))continue;
                    if(!Protection.sealed(entity))entity.hurtServer(world,Protection.damage(world,"electricity"),Math.ceilDiv(excess,64));
                }
            }
        }
        return failure;
    }
}
