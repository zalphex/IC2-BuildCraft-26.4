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


import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Re-evaluate only affected wire components after the gates have evaluated the current game tick.
 * A node is a corner of a pipe, so wires of one colour can cross without joining. */
final class WireGrid {
    private static final Map<ServerLevel,LongOpenHashSet> dirty=new WeakHashMap<>();
    private record Node(Mounts mount,int corner){}
    static void register(){
        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post e)->{
            if(e.getLevel() instanceof ServerLevel w){
                var queue=dirty.remove(w);if(queue!=null)resolve(w,queue);
            }
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e)->{if(e.getLevel() instanceof ServerLevel w)dirty.remove(w);});
    }
    static void dirty(Duct pipe){
        if(!(pipe.getLevel() instanceof ServerLevel w))return;
        var queue=dirty.computeIfAbsent(w,k->new LongOpenHashSet());
        var pos=pipe.getBlockPos();queue.add(pos.asLong());
        for(var d:Duct.ALL)queue.add(pos.relative(d).asLong());
    }
    private static void resolve(ServerLevel w,LongOpenHashSet todo){
        var seen=new HashSet<Node>();
        var next=new ArrayDeque<Node>();
        var circuit=new ArrayList<Node>();
        for(var it=todo.iterator();it.hasNext();){
            var p=BlockPos.of(it.nextLong());
            if(!w.isLoaded(p)||!(w.getBlockEntity(p) instanceof Duct pipe)||pipe.isRemoved())continue;
            var mount=pipe.mounted();if(mount==null||!mount.wired())continue;
            mount.invalidateShape();
            for(int i=0;i<8;i++){
                int color=mount.wire(i);if(color<0)continue;
                var start=new Node(mount,i);if(!seen.add(start))continue;
                boolean high=false;next.add(start);circuit.clear();
                while(!next.isEmpty()){
                    var n=next.removeFirst();circuit.add(n);high|=n.mount.emits(color);
                    for(var d:Duct.ALL){
                        var segment=n.mount.adjacent(n.corner,d);int j=n.corner^Mounts.bit(d);
                        if(segment==null||segment.wire(j)!=color)continue;
                        var other=new Node(segment,j);if(seen.add(other))next.addLast(other);
                    }
                }
                for(var node:circuit)node.mount.power(node.corner,high);
            }
        }
    }
}
