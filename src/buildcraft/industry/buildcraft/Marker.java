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

public final class Marker extends Station {
    public final boolean path;
    Marker(BlockPos pos,BlockState s){super(pos,s,0);path=id.equals("path_marker");}
    @Override public void onLoad(){
        super.onLoad();
        if(level instanceof ServerLevel w){
            Survey.get(w).add(worldPosition,path);
            updateSignal(w);
        }
    }
    private void updateSignal(ServerLevel w){
        if(!path)Survey.get(w).signal(worldPosition,w.hasNeighborSignal(worldPosition));
    }
    @Override public void neighbor(Block b){if(level instanceof ServerLevel w)updateSignal(w);}
    @Override public void placed(net.minecraft.world.entity.LivingEntity user,ItemStack item){
        super.placed(user,item);
        if(level instanceof ServerLevel w){
            var survey=Survey.get(w);
            if(path)survey.add(worldPosition,true);else survey.placed(worldPosition);
        }
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState s){
        if(level instanceof ServerLevel w)Survey.get(w).remove(worldPosition);
        super.preRemoveSideEffects(pos,s);
    }
    public Survey.Chain chain(){return level instanceof ServerLevel w?Survey.get(w).chain(worldPosition):null;}
    public Area bounds(){var c=chain();return c==null?new Area(worldPosition,worldPosition):c.box();}
    public List<BlockPos> route(){var c=chain();return c==null||!path?List.of():c.route();}
    public void take(){if(level instanceof ServerLevel w)Survey.get(w).collect(w,worldPosition);}
    public boolean usableAt(BlockPos p){
        if(chain()==null||bounds().contains(p))return false;
        for(var c:bounds().corners())if(p.distManhattan(c)==1)return true;
        return false;
    }
    @Override public boolean wrench(Player player,BlockHitResult hit){
        var d=facing();
        for(int i=1;i<6;i++){
            var side=Direction.values()[(d.ordinal()+i)%6];
            if(getBlockState().setValue(BlockStateProperties.FACING,side).canSurvive(level,worldPosition)){
                turn(side);return true;
            }
        }
        return false;
    }
    @Override public boolean open(Player player,BlockHitResult hit){
        if(level instanceof ServerLevel w&&player.mayBuild()&&!player.isSpectator()){
            var survey=Survey.get(w);survey.add(worldPosition,path);
            if(path)survey.reverse(worldPosition);else survey.manual(worldPosition);
        }
        return true;
    }
    @Override public Component status(){
        var c=chain();if(c==null)return super.status();
        return super.status().copy().append("  "+(path?route().size()+(c.loop()?" ↻":""):c.box().dimensions()));
    }
}
