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


import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Keep advancement progress in the vanilla player advancement store. No separate persistent counters. */
public final class Milestones {
    static boolean extra(){return Settings.finishChallenges.get();}
    private static ServerPlayer online(Station s){
        return s.owner!=null&&s.getLevel() instanceof ServerLevel w?w.getServer().getPlayerList().getPlayer(s.owner):null;
    }
    private static AdvancementHolder entry(ServerPlayer p,String id){return p.level().getServer().getAdvancements().get(key(id));}
    static void criterion(Player user,String id,String name){
        if(!(user instanceof ServerPlayer p))return;
        var a=entry(p,id);if(a==null)return;
        var store=p.getAdvancements();var progress=store.getOrStartProgress(a);
        if(!progress.isDone()&&progress.getCriterion(name)!=null&&!progress.getCriterion(name).isDone())store.award(a,name);
    }
    static void grant(Player p,String id){criterion(p,id,"code_trigger");}
    static void grant(Station machine,String id){
        if(machine.owner==null||machine.earned!=null&&machine.earned.contains(id))return;
        var user=online(machine);if(user==null)return;
        grant(user,id);
        if(machine.earned==null)machine.earned=new HashSet<>();
        machine.earned.add(id);
    }
    static void placed(Player user,Station s){
        if(!(user instanceof ServerPlayer))return;
        if(s instanceof Quarry)grant(user,"shaping_the_world");
        if(s instanceof Duct pipe){
            grant(user,"pipe_dream");
            if(extra()){
                criterion(user,"pipe_fanatic",pipe.id);
                criterion(user,"pipe_diversification",Duct.spec(pipe.id).flow().name().toLowerCase(Locale.ROOT));
            }
        }
    }
    static void fitted(Player user,String id){
        if(!(user instanceof ServerPlayer p))return;
        if(id.endsWith("_wire")){
            grant(user,"logic_transportation");
            if(extra()){
                var entry=entry(p,"colorful_electricial");if(entry==null)return;
                String prefix=id.substring(0,id.length()-4);
                for(var criterion:p.getAdvancements().getOrStartProgress(entry).getRemainingCriteria()){
                    if(criterion.startsWith(prefix)){p.getAdvancements().award(entry,criterion);break;}
                }
            }
            return;
        }
        if(id.equals("pipe_plug"))grant(user,"plugging_the_gap");
        if(id.endsWith("_gate")){
            grant(user,"pipe_logic");
            if(LogicGate.Variant.of(id).actions()>0)grant(user,"extended_logic");
        }
        if(extra()){
            for(String suffix:List.of("gate","filter","lens"))if(id.endsWith("_"+suffix)){id=suffix;break;}
            criterion(user,"all_plugged_up",id);
        }
    }
    static void full(Tank s){
        if(!extra())return;
        String id=s.tank(0).fluid();
        if(id.startsWith("buildcraft:"))criterion(online(s),"refine_and_redefine",id.substring(11).replaceFirst("_heat_[12]$",""));
    }
    private record Run(long tick,BlockPos pos){}
    private static final Map<ServerPlayer,Run> QUARRIES=new WeakHashMap<>();
    static void fullPower(Quarry q,ServerLevel world){
        if(!extra()||q.owner==null||q.frame().width()<64||q.frame().depth()<64)return;
        var owner=online(q);if(owner==null)return;
        var prev=QUARRIES.put(owner,new Run(world.getGameTime(),q.getBlockPos()));
        if(prev!=null&&prev.tick==world.getGameTime()&&!prev.pos.equals(q.getBlockPos()))grant(q,"destroying_the_world");
    }
    static void register(){
        NeoForge.EVENT_BUS.addListener((PlayerEvent.ItemCraftedEvent e)->{
            if(e.getEntity() instanceof ServerPlayer p&&extra()&&e.getCrafting().is(item("pipe_sealant")))grant(p,"sealing_fluids");
        });
    }
}
