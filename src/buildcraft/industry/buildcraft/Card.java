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
import net.minecraft.world.item.component.TooltipDisplay;
import java.util.function.Consumer;
import java.time.*;
import java.time.format.DateTimeFormatter;

/** Templates, blueprints and single-block schematics. Used cards have a limit of one. */
public final class Card extends Gear {
    Card(String name,Properties p){super(name,p.stacksTo(16));}
    public record Header(String key,boolean template,UUID owner,String author,long date,String name){
        public Header{
            if(!Plans.valid(key))throw new IllegalArgumentException("Invalid snapshot key");
            name=clean(name,64);author=clean(author,32);
            if(owner==null)owner=new UUID(0,0);
        }
        public Header rekey(String value){return new Header(value,template,owner,author,System.currentTimeMillis(),name);}
        public Component title(){return name.isBlank()?Component.translatable("legacy.buildcraft.item.blueprint.unnamed"):Component.literal(name);}
        public CompoundTag tag(){
            var v=new CompoundTag();v.putString("Key",key);v.putString("Name",name);
            v.putString("Author",author);v.store("Owner",UUIDUtil.CODEC,owner);
            v.putLong("Date",date);v.putBoolean("Template",template);return v;
        }
        public static Header read(CompoundTag v){
            String key=v.getStringOr("Key","");if(!Plans.valid(key))return null;
            return new Header(key,v.getBooleanOr("Template",false),v.read("Owner",UUIDUtil.CODEC).orElse(null),
                v.getStringOr("Author",""),v.getLongOr("Date",0),v.getStringOr("Name",""));
        }
        public ItemStack stack(){
            var card=BuildCraft.stack(template?"template":"blueprint");
            Stacks.update(card,v->v.put("Header",tag()));used(card);return card;
        }
        public String time(){return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(date));}
    }
    static String clean(String s,int length){
        if(s==null)return "";
        StringBuilder text=new StringBuilder();s.codePoints().filter(c->c!='§'&&!Character.isISOControl(c)).limit(length).forEach(text::appendCodePoint);
        return text.toString();
    }
    private static void used(ItemStack s){s.set(DataComponents.MAX_STACK_SIZE,1);Stacks.active(s,true);}
    public static boolean snapshot(ItemStack s){return s.is(item("blueprint"))||s.is(item("template"));}
    public static Header header(ItemStack s){
        if(!snapshot(s))return null;
        var header=Header.read(Stacks.data(s).getCompoundOrEmpty("Header"));
        return header!=null&&header.template()==s.is(item("template"))?header:null;
    }
    public static String keyOf(ItemStack s){
        if(!snapshot(s))return "";
        return Stacks.data(s).getCompoundOrEmpty("Header").getStringOr("Key","");
    }
    public static boolean schematic(ItemStack s){return s.is(item("single_schematic"))&&Stacks.data(s).contains("Schematic");}
    public static Stamp stamp(ItemStack s,HolderGetter.Provider access){
        if(!schematic(s))return Stamp.AIR;
        try{return Stamp.read(Stacks.data(s).getCompoundOrEmpty("Schematic"),access);}
        catch(RuntimeException invalid){return Stamp.AIR;}
    }
    public static ItemStack one(Stamp block){
        var s=stack("single_schematic");
        if(!block.air()){Stacks.update(s,v->v.put("Schematic",block.write()));used(s);}
        return s;
    }
    private static void clear(ItemStack s){
        Stacks.update(s,v->v.remove("Schematic"));Stacks.active(s,false);
        s.set(DataComponents.MAX_STACK_SIZE,16);
    }
    @Override public InteractionResult use(Level world,Player user,InteractionHand hand){
        if(name.equals("single_schematic")&&user.isShiftKeyDown()){
            if(!world.isClientSide())clear(user.getItemInHand(hand));
            return InteractionResult.SUCCESS;
        }
        return super.use(world,user,hand);
    }
    @Override public InteractionResult onItemUseFirst(ItemStack held,UseOnContext ctx){
        if(!name.equals("single_schematic"))return InteractionResult.PASS;
        var p=ctx.getPlayer();var pos=ctx.getClickedPos();if(p==null||p.isSpectator())return InteractionResult.FAIL;
        if(!(ctx.getLevel() instanceof ServerLevel w))return InteractionResult.SUCCESS;
        if(p.isShiftKeyDown()){clear(held);return InteractionResult.SUCCESS;}
        if(!schematic(held)){
            if(!w.mayInteract(p,pos))return InteractionResult.FAIL;
            var target=Stamp.capture(w,pos);if(target.air())return InteractionResult.FAIL;
            var card=one(target);
            if(held.getCount()==1)p.setItemInHand(ctx.getHand(),card);
            else{held.shrink(1);p.getInventory().placeItemBackInInventory(card,net.minecraft.util.Prediction.SERVER_ONLY);}
            return InteractionResult.SUCCESS;
        }
        var target=stamp(held,w.registryAccess());if(target.air())return InteractionResult.FAIL;
        if(!w.getBlockState(pos).canBeReplaced())pos=pos.relative(ctx.getClickedFace());
        if(!p.mayUseItemAt(pos,ctx.getClickedFace(),held)||target.correct(w,pos))return InteractionResult.FAIL;
        var bill=target.cost();var inv=p.getInventory();
        var plan=Materials.select(inv,0,inv.getContainerSize(),bill.items());
        if(plan==null||bill.amount()>0){
            var message=Component.translatable("buildcraft.blueprint.need").append(" ");
            boolean comma=false;
            for(var s:bill.items()){
                if(comma)message.append(", ");comma=true;
                message.append(s.getCount()+" × ").append(s.getHoverName());
            }
            if(bill.amount()>0)message.append(" "+bill.amount()+" mB "+bill.fluid());
            p.sendOverlayMessage(message);return InteractionResult.FAIL;
        }
        if(!target.build(w,pos,p,true))return InteractionResult.FAIL;
        Materials.pay(inv,0,plan);return InteractionResult.SUCCESS;
    }
    @Override public void appendHoverText(ItemStack s,TooltipContext c,TooltipDisplay display,Consumer<Component> out,TooltipFlag flags){
        if(name.equals("single_schematic")&&schematic(s)){
            var state=Stacks.data(s).getCompoundOrEmpty("Schematic").read("State",BlockState.CODEC);
            state.ifPresent(st->out.accept(st.getBlock().getName()));return;
        }
        var h=header(s);
        if(h==null){out.accept(Component.translatable("legacy.buildcraft.item.blueprint.blank"));return;}
        out.accept(h.title());
        if(!h.author().isBlank())out.accept(Component.translatable("legacy.buildcraft.item.blueprint.author").append(" "+h.author()));
        if(flags.isAdvanced()){
            out.accept(Component.literal("SHA-256 "+h.key()));out.accept(Component.literal(h.time()));
            out.accept(Component.literal("UUID "+h.owner()));
        }
    }
}
