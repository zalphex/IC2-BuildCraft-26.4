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


import java.lang.ref.WeakReference;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The book consumes the server's recipe displays, including pack changes and optional recipes.
 * A player opening it twice only receives an open-page message until the next data reload. */
public final class Manual extends Gear {
    public record Open(String page,boolean note) implements CustomPacketPayload {
        public static final Type<Open> ID=new Type<>(key("manual"));
        static final StreamCodec<RegistryFriendlyByteBuf,Open> CODEC=StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8,Open::page,ByteBufCodecs.BOOL,Open::note,Open::new);
        @Override public Type<Open> type(){return ID;}
    }
    public record Pages(boolean first,List<RecipeDisplay> entries) implements CustomPacketPayload {
        public static final Type<Pages> ID=new Type<>(key("manual_recipes"));
        static final StreamCodec<RegistryFriendlyByteBuf,Pages> CODEC=StreamCodec.composite(
            ByteBufCodecs.BOOL,Pages::first,RecipeDisplay.STREAM_CODEC.apply(ByteBufCodecs.list(64)),Pages::entries,Pages::new);
        @Override public Type<Pages> type(){return ID;}
    }
    private static final Map<ServerPlayer,WeakReference<RecipeMap>> SEEN=new WeakHashMap<>();
    private static final Map<RecipeMap,List<Pages>> CACHE=new WeakHashMap<>();
    static void register(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent e)->{
            var r=e.registrar("1");r.playToClient(Open.ID,Open.CODEC);r.playToClient(Pages.ID,Pages.CODEC);
        });
    }
    Manual(String name,Properties props){super(name,props);}
    @Override public ItemStackTemplate getCraftingRemainder(ItemInstance instance){
        if(!name.equals("guide"))return super.getCraftingRemainder(instance);
        if(instance instanceof ItemStack stack&&!stack.isEmpty())return ItemStackTemplate.fromNonEmptyStack(stack,1);
        return instance instanceof ItemStackTemplate t?t.withCount(1):new ItemStackTemplate(this);
    }
    private static List<Pages> displays(ServerLevel level,RecipeMap map){
        var result=new ArrayList<RecipeDisplay>();
        for(var group:List.of(map.byType(RecipeType.CRAFTING),map.byType(RecipeType.SMELTING),map.byType(RecipeType.BLASTING),
            map.byType(RecipeType.SMOKING),map.byType(RecipeType.CAMPFIRE_COOKING),map.byType(RecipeType.STONECUTTING),map.byType(RecipeType.SMITHING))){
            for(RecipeHolder<?> h:group){
                var recipe=h.value();
                if(recipe.isSpecial())continue;
                for(var d:recipe.display()){
                    if(!(d instanceof ShapedCraftingRecipeDisplay||d instanceof ShapelessCraftingRecipeDisplay||d instanceof FurnaceRecipeDisplay||
                        d instanceof SmithingRecipeDisplay||d instanceof StonecutterRecipeDisplay)||!d.isEnabled(level.enabledFeatures()))continue;
                    result.add(d);
                }
            }
        }
        var batches=new ArrayList<Pages>();
        for(int i=0;i<result.size()||i==0;i+=64)batches.add(new Pages(i==0,List.copyOf(result.subList(i,Math.min(result.size(),i+64)))));
        return List.copyOf(batches);
    }
    public static List<Pages> pages(ServerLevel level){
        return CACHE.computeIfAbsent(level.recipeAccess().recipeMap(),map->displays(level,map));
    }
    @Override public InteractionResult use(Level level,Player player,InteractionHand hand){
        if(player instanceof ServerPlayer p&&p.connection!=null&&p.connection.hasChannel(Open.ID)&&p.connection.hasChannel(Pages.ID)){
            var map=p.level().recipeAccess().recipeMap();
            var seen=SEEN.get(p);
            if(seen==null||seen.get()!=map){
                for(var batch:pages(p.level()))PacketDistributor.sendToPlayer(p,batch);
                SEEN.put(p,new WeakReference<>(map));
            }
            boolean note=name.equals("guide_note");
            if(!note)Milestones.grant(p,"guide");
            var page=Stacks.data(p.getItemInHand(hand)).getStringOr(note?"note_id":"BookName","buildcraftcore:main");
            PacketDistributor.sendToPlayer(p,new Open(page.length()<=255?page:"",note));
        }
        return InteractionResult.SUCCESS;
    }
}
