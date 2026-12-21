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

import static industry.ic2.Readings.*;

public final class Filler extends Construction {
    private UUID volume;
    private boolean attached,byMarker=true,checked;
    private ShapePlan plan=ShapePlan.NONE;
    private ShapePlan.Mask mask;
    private int locked;
    Filler(BlockPos p,BlockState s){super(p,s,0);}
    @Override public void placed(net.minecraft.world.entity.LivingEntity user,ItemStack item){
        super.placed(user,item);
        if(!(level instanceof ServerLevel w)||site!=null)return;
        var pos=worldPosition.relative(facing().getOpposite());
        var v=Regions.get(w).at(pos);
        if(v!=null){
            if(!valid(v.area())||v.area().contains(worldPosition)||!v.acquire(this,true,v.slot()!=-1))return;
            byMarker=false;volume=v.id;attached=v.slot()!=-1;
            if(attached)plan=ShapePlan.read(v.plan());
            assign(v.area());
        }else if(w.getBlockEntity(pos) instanceof Marker m&&!m.path){
            var bounds=m.bounds();
            if(bounds.contains(worldPosition))return;
            m.take();assign(bounds);
        }
        if(site!=null)updatePlan();
        checked=true;
    }
    public boolean byMarker(){return byMarker;}
    public boolean attached(){return attached;}
    public boolean locked(){return locked>0;}
    public ShapePlan plan(){return plan;}
    @Override protected boolean enabled(){return site!=null&&plan.kind()!=ShapePlan.Kind.NONE&&mask!=null;}
    @Override protected boolean wanted(BlockPos p){
        return mask.at(p.getX()-site.min().getX(),p.getY()-site.min().getY(),p.getZ()-site.min().getZ());
    }
    @Override public boolean open(Player p,BlockHitResult hit){return site!=null&&super.open(p,hit);}
    private void updatePlan(){
        mask=plan.compile(site);
        int part=switch(plan.kind()){
            case FILL -> 1;case BOX -> 2;case FRAME -> 3;case CLEAR -> 4;
            case PYRAMID -> 6;case STAIRS -> 7;case CIRCLE -> 8;
            default -> 0;
        };
        var s=getBlockState();
        if(s.getValue(StationBlock.PATTERN)!=part)level.setBlockAndUpdate(worldPosition,s.setValue(StationBlock.PATTERN,part));
        changed();sync();
    }
    @Override protected boolean before(ServerLevel w){
        if(locked>0)locked--;
        if(!checked&&site!=null){
            checked=true;
            if(volume!=null){
                var v=Regions.get(w).get(volume);
                if(v==null||!v.area().equals(site)||!v.acquire(this,true,attached)){assign(null);return false;}
                if(attached)plan=ShapePlan.read(v.plan());
            }
            updatePlan();
        }
        if(attached&&w.getGameTime()%5==0){
            var v=Regions.get(w).get(volume);
            if(v!=null){
                var other=ShapePlan.read(v.plan());
                if(!other.equals(plan))configure(other);
            }
        }
        return super.before(w);
    }
    public void configure(ShapePlan next){
        if(site==null||!(level instanceof ServerLevel w)||next.equals(plan))return;
        if(attached){
            var v=Regions.get(w).get(volume);
            if(v==null||!v.program(worldPosition,next.tag()))return;
        }
        assign(site);plan=next;updatePlan();
    }
    public void command(ShapePlan next){configure(next);locked=3;}
    public static ShapePlan apply(ShapePlan old,int event){
        if(event>=0&&event<ShapePlan.Kind.values().length)return old.select(event);
        if(event>=20&&event<=25){
            int index=(event-20)/2;
            if(index<old.kind().options().size())return old.change(index,old.parameter(index)+((event&1)==0?1:-1));
        }
        if(event==26)return old.invert();
        return old;
    }
    @Override public void action(int event,Player p){
        if(event>=0&&event<=26){if(!locked())configure(apply(plan,event));return;}
        super.action(event,p);
    }
    @Override public void readings(Readings data){
        super.readings(data);data.put(K,plan.encode());data.put(L,locked());data.put(DETAIL,attached);
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        if(level instanceof ServerLevel w&&volume!=null){
            var v=Regions.get(w).get(volume);if(v!=null)v.release(worldPosition);
        }
        super.preRemoveSideEffects(pos,state);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        out.putInt("Plan",plan.encode());out.putInt("Locked",locked);
        if(volume!=null){out.store("Volume",UUIDUtil.CODEC,volume);out.putBoolean("Attached",attached);}
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        plan=ShapePlan.decode(in.getIntOr("Plan",0));locked=Math.clamp(in.getIntOr("Locked",0),0,3);
        volume=in.read("Volume",UUIDUtil.CODEC).orElse(null);attached=volume!=null&&in.getBooleanOr("Attached",false);
        byMarker=volume==null;checked=false;mask=null;
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider registries){
        super.writeDisplay(tag,registries);tag.putBoolean("Markers",byMarker);tag.putInt("Plan",plan.encode());
    }
    @Override public void handleUpdateTag(ValueInput in){
        super.handleUpdateTag(in);byMarker=in.getBooleanOr("Markers",true);plan=ShapePlan.decode(in.getIntOr("Plan",0));
    }
}
