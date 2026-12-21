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

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

public final class Brush extends Gear {
    private final DyeColor shade;
    public static final int[] RGB={0xf9fffe,0xf9801d,0xc74ebd,0x3ab3da,0xfed83d,0x80c71f,0xf38baa,0x474f52,
        0x9d9d97,0x169c9c,0x8932b8,0x3c44aa,0x835432,0x5e7c16,0xb02e26,0x1d1d21};
    Brush(String id,Properties p){
        super(id,p.stacksTo(1));
        shade=id.equals("paintbrush")?null:DyeColor.byName(id.substring(0,id.length()-11),null);
    }
    public static int shade(ItemStack stack){return stack.getItem() instanceof Brush b&&b.shade!=null?b.shade.getId():-1;}
    public static int color(ItemStack stack){
        var s=stack.getOrDefault(DataComponents.CUSTOM_MODEL_DATA,CustomModelData.EMPTY).getString(0);
        DyeColor color=s==null?null:DyeColor.byName(s,null);
        return color==null?-1:color.getId();
    }
    public static ItemStack color(ItemStack stack,int c){
        Stacks.model(stack,c<0?"":DyeColor.byId(c).getName());return stack;
    }
    private static int used(ItemStack stack){return Stacks.data(stack).getIntOr("BrushDamage",0);}
    @Override public boolean isBarVisible(ItemStack s){return used(s)>0;}
    @Override public int getBarWidth(ItemStack s){return Math.round(13f*(64-used(s))/64);}
    @Override public int getBarColor(ItemStack s){return shade==null?0xffffff:RGB[shade.getId()];}
    @Override public InteractionResult useOn(UseOnContext ctx){
        var world=ctx.getLevel();var p=ctx.getClickedPos();var s=world.getBlockState(p);
        var player=ctx.getPlayer();
        if(player==null||!player.mayUseItemAt(p,ctx.getClickedFace(),ctx.getItemInHand()))return InteractionResult.FAIL;
        int target=shade==null?-1:shade.getId();
        if(world.getBlockEntity(p) instanceof Duct pipe){
            if(pipe.color()==target)return InteractionResult.FAIL;
            if(!world.isClientSide())pipe.paint(target);
        }else{
            Identifier id=BuiltInRegistries.BLOCK.getKey(s.getBlock());
            if(!id.getNamespace().equals("minecraft"))return InteractionResult.PASS;
            String name=id.getPath(),stem=null;
            for(var type:List.of("glass","glass_pane","terracotta")){
                if(name.equals(type))stem=type;
                String suffix=type.equals("terracotta")?"_terracotta":"_stained_"+type;
                if(name.endsWith(suffix)&&DyeColor.byName(name.substring(0,name.length()-suffix.length()),null)!=null)stem=type;
            }
            if(stem==null)return InteractionResult.PASS;
            String to=shade==null?stem:shade.getName()+"_"+(stem.equals("terracotta")?"":"stained_")+stem;
            if(name.equals(to))return InteractionResult.FAIL;
            var dest=BuiltInRegistries.BLOCK.getOptional(Identifier.withDefaultNamespace(to)).orElseThrow().withPropertiesOf(s);
            if(!world.isClientSide()&&!world.setBlockAndUpdate(p,dest))return InteractionResult.FAIL;
        }
        if(!world.isClientSide()){
            world.playSound(null,p,SoundEvents.SLIME_SQUISH_SMALL,SoundSource.BLOCKS,.5f,1.3f);
            if(!player.hasInfiniteMaterials()&&shade!=null){
                var stack=ctx.getItemInHand();int n=used(stack)+1;
                if(n>=64)player.setItemInHand(ctx.getHand(),stack("paintbrush"));
                else Stacks.update(stack,t->t.putInt("BrushDamage",n));
            }
        }
        return InteractionResult.SUCCESS;
    }
    static final class PipeItem extends BlockItem {
        PipeItem(Block b,Properties p){super(b,p.useBlockDescriptionPrefix());}
        @Override public Component getName(ItemStack stack){
            var name=super.getName(stack);
            int c=color(stack);
            if(c<0)return name;
            return Component.translatable("color.minecraft."+DyeColor.byId(c).getName()).withColor(RGB[c]).append(" ").append(name);
        }
    }
}
