package industry.ic2;


import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Use handlers from the Experimental miscellaneous and crafting material variants. */
final class MaterialUses {
    private static boolean allowed(Level level,Player player,BlockPos p,Direction side,ItemStack stack){
        return player!=null&&level.isInWorldBounds(p)&&level.getWorldBorder().isWithinBounds(p)&&level.hasChunkAt(p)
            &&level.mayInteract(player,p)&&player.mayUseItemAt(p,side,stack);
    }
    private static InteractionResult place(Level level,Player player,BlockPos pos,Direction face,ItemStack item,BlockState next,SoundEvent sound){
        if(!allowed(level,player,pos,face,item)||!next.canSurvive(level,pos))return InteractionResult.FAIL;
        if(level instanceof ServerLevel server){
            if(!server.setBlockAndUpdate(pos,next))return InteractionResult.FAIL;
            if(sound!=null)server.playSound(null,pos,sound,SoundSource.BLOCKS,1,.8F);
            item.consume(1,player);
        }
        return InteractionResult.SUCCESS;
    }
    static InteractionResult mix(Level world,BlockPos p,Player player,ItemStack powder){
        var state=world.getBlockState(p);
        if(!state.is(Blocks.WATER)||!state.getFluidState().isSource())return InteractionResult.PASS;
        return place(world,player,p,Direction.UP,powder,Terrain.block("construction_foam"),SoundEvents.BUCKET_EMPTY);
    }
    static InteractionResult use(String id,UseOnContext ctx){
        var level=ctx.getLevel();var p=ctx.getClickedPos();var face=ctx.getClickedFace();
        var player=ctx.getPlayer();var item=ctx.getItemInHand();
        var state=level.getBlockState(p);
        if(id.equals("resin")){
            if(state.is(Blocks.PISTON)&&state.getValue(BlockStateProperties.FACING)==face){
                var sticky=Blocks.STICKY_PISTON.defaultBlockState().setValue(BlockStateProperties.FACING,face)
                    .setValue(PistonBaseBlock.EXTENDED,state.getValue(PistonBaseBlock.EXTENDED));
                return place(level,player,p,face,item,sticky,null);
            }
            if(face!=Direction.UP||!level.isEmptyBlock(p.above()))return InteractionResult.PASS;
            return place(level,player,p.above(),face,item,Terrain.block("resin_sheet"),null);
        }
        if(id.equals("cf_powder"))return mix(level,p,player,item);
        if(!state.canBeReplaced())p=p.relative(face);
        if(!level.getBlockState(p).canBeReplaced())return InteractionResult.FAIL;
        boolean water=id.equals("water_sheet");
        return place(level,player,p,face,item,(water?Blocks.WATER:Blocks.LAVA).defaultBlockState(),
            water?SoundEvents.BUCKET_EMPTY:SoundEvents.BUCKET_EMPTY_LAVA);
    }
    static Rarity rarity(String id){
        if(id.startsWith("quantum_"))return Rarity.RARE;
        if(id.startsWith("nano_"))return Rarity.UNCOMMON;
        return switch(id){
            case "iridium","iridium_ore","matter","terra_wart"->Rarity.RARE;
            case "lappack","iridium_shard","advanced_circuit","lapotron_crystal","charging_lapotron_crystal",
                "containment_box","tool_box","cropnalyzer","mining_laser"->Rarity.UNCOMMON;
            default->Rarity.COMMON;
        };
    }
    private MaterialUses(){}
}
