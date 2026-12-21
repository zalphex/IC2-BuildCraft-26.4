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

public class Gear extends Item {
    protected final String name;
    Gear(String name,Properties p){super(p);this.name=name;}
    @Override public InteractionResult use(Level level,Player player,InteractionHand hand){
        if(name.equals("list")){
            if(!level.isClientSide()){Milestones.grant(player,"list");GateMenu.list(player,hand);}
            return InteractionResult.SUCCESS;
        }
        if(name.equals("gate_copier")&&player.isShiftKeyDown()){
            var copier=player.getItemInHand(hand);
            if(!Stacks.data(copier).contains("Program"))return InteractionResult.PASS;
            if(!level.isClientSide()){Stacks.update(copier,t->t.remove("Program"));Stacks.active(copier,false);}
            return InteractionResult.SUCCESS;
        }
        return super.use(level,player,hand);
    }
    static Item make(String name,Properties p){
        if(Set.of("single_schematic","blueprint","template").contains(name))return new Card(name,p);
        if(Set.of("filler_planner","volume_box","marker_connector","map_location").contains(name))return new SurveyTool(name,p);
        if(name.equals("guide")||name.equals("guide_note"))return new Manual(name,p);
        if(name.equals("debugger"))return new Debugger(p);
        if(name.equals("wrench"))return new Wrench(p);
        if(name.equals("fragile_fluid_shard"))return new Shard(p);
        if(name.endsWith("paintbrush"))return new Brush(name,p);
        if(name.equals("water_gelifier"))return new Gel.Gelifier(p.stacksTo(16));
        if(Set.of("gate_copier","list").contains(name))p.stacksTo(1);
        return new Gear(name,p);
    }
}
