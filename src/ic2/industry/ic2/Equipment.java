package industry.ic2;

import java.util.*;
import java.util.function.Consumer;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.*;
import net.minecraft.util.Unit;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.equipment.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

final class Equipment {
    private static final TagKey<Item> BRONZE=TagKey.create(Registries.ITEM,Identifier.parse("c:ingots/bronze"));
    private static final ToolMaterial MATERIAL=new ToolMaterial(BlockTags.INCORRECT_FOR_IRON_TOOL,350,6F,2F,13,BRONZE);
    private static final Map<String,String> WEARABLE=Map.ofEntries(
        Map.entry("lappack","lappack"),Map.entry("advanced_batpack","advbatpack"),Map.entry("batpack","batpack"),Map.entry("energy_pack","energypack"),
        Map.entry("jetpack","jetpack"),Map.entry("jetpack_electric","jetpack"),Map.entry("cf_pack","batpack"),
        Map.entry("static_boots","rubber"),Map.entry("rubber_boots","hazmat"),Map.entry("nightvision_goggles","nightvision"),
        Map.entry("solar_helmet","solar"));
    static String armor(String id) {
        if(WEARABLE.containsKey(id))return WEARABLE.get(id);
        if(id.endsWith("_chestplate")||id.endsWith("_helmet")||id.endsWith("_boots")||id.endsWith("_leggings"))return id.split("_")[0];
        return null;
    }
    static void armorProperties(String id,String type,Item.Properties p) {
        ArmorType part=id.endsWith("_helmet")||id.endsWith("goggles")?ArmorType.HELMET:id.endsWith("_leggings")?ArmorType.LEGGINGS:
            id.endsWith("_boots")?ArmorType.BOOTS:ArmorType.CHESTPLATE;
        var asset=ResourceKey.create(EquipmentAssets.ROOT_ID,Identifier.fromNamespaceAndPath("ic2",type));
        if(type.equals("bronze")||type.equals("alloy")) {
            boolean b=type.equals("bronze");
            var mat=new ArmorMaterial(b?15:50,Map.of(ArmorType.HELMET,b?2:4,ArmorType.CHESTPLATE,b?6:9,
                ArmorType.LEGGINGS,b?5:7,ArmorType.BOOTS,b?2:4),b?9:12,ArmorMaterials.IRON.equipSound(),b?0:2,0,
                b?BRONZE:TagKey.create(Registries.ITEM,Identifier.parse("ic2:alloy_repair")),asset);
            p.humanoidArmor(mat,part);
        } else {
            p.stacksTo(1).component(DataComponents.EQUIPPABLE,Equippable.builder(part.getSlot())
                .setAsset(asset).setDamageOnHurt(false).build());
            if(type.equals("hazmat"))p.durability(64);
        }
    }
    static net.minecraft.world.item.component.CookingFuel fuel(int ticks){
        return new net.minecraft.world.item.component.CookingFuel(
            new net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt.Constant(ticks),
            new net.minecraft.world.level.storage.loot.providers.number.floats.ResolvableFloat.Constant(1f));
    }
    static void fuels(net.neoforged.neoforge.event.ModifyDefaultComponentsEvent event){
        event.modifyMatching((item,components)->item instanceof Cell,(builder,registries,type)->{
            builder.set(DataComponents.ENCHANTABLE,null);
            builder.set(DataComponents.REPAIRABLE,null);
        });
        for(var item:List.of(Items.SUGAR_CANE,Items.CACTUS))
            event.modify(item,(b,registries,type)->b.set(DataComponents.COOKING_FUEL,fuel(50)));
    }
    static Item make(String id, Item.Properties p) {
        p.rarity(MaterialUses.rarity(id));
        if(ClassicCell.TYPES.contains(id))return new ClassicCell(id,p);
        if(id.equals("scrap_box"))IndustrialDispenser.attach(p);
        if(id.equals("debug_item"))return new TestMeter(p);
        int ticks=switch(id){case "coke"->3200;case "scrap"->350;case "scrap_box"->3150;default->0;};
        if(ticks>0)p.component(DataComponents.COOKING_FUEL,fuel(ticks));
        if(id.equals("crop_seed_bag"))return new CropCard.Bag(p);
        if(id.endsWith("_tfbp"))return new Item(p.stacksTo(1));
        String material=armor(id);
        if(material!=null)armorProperties(id,material,p);
        Charge.Spec spec=Charge.spec(id);
        if(spec!=null) {
            switch(id) {
                case "drill"->p.pickaxe(ToolMaterial.IRON,1,-2.8F);
                case "diamond_drill"->p.pickaxe(ToolMaterial.DIAMOND,1,-2.8F);
                case "iridium_drill"->p.pickaxe(ToolMaterial.NETHERITE,1,-2.8F);
                case "chainsaw"->p.axe(ToolMaterial.IRON,4,-3.0F);
                case "electric_hoe"->p.hoe(ToolMaterial.IRON,-2,-1F);
                case "nano_saber"->p.sword(ToolMaterial.DIAMOND,1,-2.4F);
                default->{}
            }
            if(id.endsWith("drill")||id.equals("chainsaw")||id.equals("electric_hoe")||id.equals("nano_saber"))
                p.component(DataComponents.UNBREAKABLE,Unit.INSTANCE);
            return new Cell(id,p,spec);
        }
        if(IC2Profile.classic()&&(id.equals("cf_pack")||id.equals("foam_sprayer")))return new ClassicFoam(id,p);
        if(id.equals("jetpack")||id.equals("cf_pack")||id.equals("foam_sprayer"))return new FluidGear(id,p);
        if(id.endsWith("_upgrade"))return new Upgrade(id,p);
        if(ComponentItem.known(id))return new ComponentItem(id,p);
        if(Rotor.TYPES.containsKey(id))return new Rotor.Blade(p,Rotor.TYPES.get(id));
        if(id.equals("dynamite")||id.equals("dynamite_sticky")||id.equals("remote"))return new Dynamite(id,p);
        if(id.endsWith("_mug")&&!id.equals("empty_mug"))return new Drink(id,p);
        if(id.equals("terra_wart"))return new Radiation.Cure(p);
        if(id.endsWith("_painter"))return new Painter(id,p);
        return switch (id) {
            case "fluid_cell" -> new FluidCell(p.dispensed(ResourceKey.create(Registries.DISPENSE_BEHAVIOR,Identifier.parse("ic2:fluid_cell"))));
            case "forge_hammer","cutter" -> new CraftTool(p,id.equals("forge_hammer")?80:60);
            case "treetap" -> new ToolItem(id,p.durability(16));
            case "wrench","wrench_new" -> new ToolItem(id,p.durability(120));
            case "crowbar"->new ToolItem(id,p.durability(250));
            case "bronze_axe"->new Item(p.axe(MATERIAL,6,-3.1F));
            case "bronze_pickaxe"->new Item(p.pickaxe(MATERIAL,1,-2.8F));
            case "bronze_hoe"->new Item(p.hoe(MATERIAL,-2,-1F));
            case "bronze_sword"->new Item(p.sword(MATERIAL,3,-2.4F));
            case "bronze_shovel"->new Item(p.shovel(MATERIAL,1.5F,-3F));
            case "tool_box","containment_box"->new ToolItem(id,p.stacksTo(1));
            case "scrap_box","filled_tin_can","iodine_tablet"->new ConsumableItem(id,p);
            case "electric_boat"->new ToolItem(id,p.fireResistant());
            case "filled_fuel_can","empty_mug"->new ToolItem(id,p.stacksTo(1));
            case "meter","frequency_transmitter","weeding_trowel","crystal_memory","painter"->new ToolItem(id,p.stacksTo(1));
            default -> new ToolItem(id,p);
        };
    }

    private static final class CraftTool extends Item {
        final int max;
        CraftTool(Properties p,int uses){super(p.durability(uses).setNoCombineRepair());max=uses;}
        @Override public InteractionResult useOn(UseOnContext ctx){
            if(!ctx.getItemInHand().is(Stacks.ic("cutter")))return InteractionResult.PASS;
            return Conduit.insulate(ctx.getLevel(),ctx.getClickedPos(),ctx.getPlayer(),ctx.getHand(),ctx.getClickedFace(),false);
        }
        @Override public ItemStackTemplate getCraftingRemainder(ItemInstance s) {
            int wear=s.getOrDefault(DataComponents.DAMAGE,0)+1;
            if(wear>=max)return null;
            ItemStack after=s instanceof ItemStack stack?stack.copyWithCount(1):s instanceof ItemStackTemplate t?t.create():new ItemStack(this);
            after.setDamageValue(wear);
            return ItemStackTemplate.fromNonEmptyStack(after,1);
        }
    }
    static class ToolItem extends Item {
        final String id;
        ToolItem(String id,Properties p){super(p);this.id=id;}
        @Override public boolean hasCustomEntity(ItemStack s){return id.equals("electric_boat");}
        @Override public Entity createEntity(Level level,Entity original,ItemStack stack){
            if(!(level instanceof ServerLevel)||!id.equals("electric_boat"))return null;
            var dropped=new IndustrialBoat.FireproofItem(IndustrialBoat.DROPPED.get(),level);
            if(original instanceof net.minecraft.world.entity.item.ItemEntity previous){
                dropped.restoreFrom(previous);
                dropped.setTarget(previous.getTarget());
            }else{
                dropped.setPos(original.position());dropped.setDeltaMovement(original.getDeltaMovement());
                dropped.setDefaultPickUpDelay();
            }
            dropped.setItem(stack.copy());
            return dropped;
        }
        @Override public ItemStackTemplate getCraftingRemainder(ItemInstance s){
            if(id.equals("filled_fuel_can"))return new ItemStackTemplate(Stacks.ic("empty_fuel_can"));
            return super.getCraftingRemainder(s);
        }
        @Override public void appendHoverText(ItemStack s,TooltipContext c,TooltipDisplay display,Consumer<Component> out,TooltipFlag flags){
            if(id.equals("mfsu_upgrade_kit"))out.accept(Component.translatable("ic2.upgrade_kit.mfsu.info"));
        }
        @Override public InteractionResult onItemUseFirst(ItemStack s,UseOnContext ctx){
            if(id.equals("wrench")||id.equals("wrench_new")||id.equals("electric_wrench"))return Tools.wrench(s,ctx);
            if(id.equals("mining_laser"))return Laser.onBlock(ctx);
            if(id.equals("mfsu_upgrade_kit"))return Tools.upgrade(ctx);
            if(id.equals("obscurator"))return Obscuration.use(ctx);
            if(id.equals("meter")||id.equals("wind_meter")||id.equals("cropnalyzer")){
                var result=Handheld.onBlock(id,ctx);
                if(result!=InteractionResult.PASS)return result;
            }
            return super.onItemUseFirst(s,ctx);
        }
        @Override public float getDestroySpeed(ItemStack s,BlockState state){
            if(id.equals("wrench_new")&&state.getBlock() instanceof MachineBlock block&&block.industrial)return 6;
            return super.getDestroySpeed(s,state);
        }
        @Override public boolean isCorrectToolForDrops(ItemStack s,BlockState state){
            if(id.equals("wrench_new")&&state.getBlock() instanceof MachineBlock block&&block.industrial)return true;
            return super.isCorrectToolForDrops(s,state);
        }
        @Override public boolean mineBlock(ItemStack stack,Level level,BlockState state,BlockPos pos,LivingEntity user){
            if(id.equals("wrench_new")&&state.getBlock() instanceof MachineBlock block&&block.industrial){
                if(!level.isClientSide())stack.hurtAndBreak(1,user,EquipmentSlot.MAINHAND);return true;
            }
            return super.mineBlock(stack,level,state,pos,user);
        }
        @Override public void inventoryTick(ItemStack s,ServerLevel world,Entity wearer,EquipmentSlot slot){
            Radiation.check(s,wearer,id);
        }
        @Override public InteractionResult use(Level world,Player user,InteractionHand hand){
            if(id.equals("cf_powder")){
                var hit=getPlayerPOVHitResult(world,user,net.minecraft.world.level.ClipContext.Fluid.SOURCE_ONLY);
                if(hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK)
                    return MaterialUses.mix(world,hit.getBlockPos(),user,user.getItemInHand(hand));
                return InteractionResult.PASS;
            }
            if(id.endsWith("_boat")&&!id.equals("broken_rubber_boat"))return IndustrialBoat.place(world,user,hand,id);
            if(id.equals("frequency_transmitter")){
                if(!world.isClientSide())Teleporter.clear(user.getItemInHand(hand),user);
                return InteractionResult.SUCCESS;
            }
            var opened=Handheld.use(id,world,user,hand);
            return opened==InteractionResult.PASS?super.use(world,user,hand):opened;
        }
        @Override public InteractionResult useOn(UseOnContext ctx) {
            if(id.equals("resin")||id.equals("water_sheet")||id.equals("lava_sheet")||id.equals("cf_powder"))return MaterialUses.use(id,ctx);
            var level=ctx.getLevel();var pos=ctx.getClickedPos();var s=ctx.getItemInHand();
            var state=level.getBlockState(pos);
            if(id.equals("treetap")||id.equals("electric_treetap")) {
                if(!(state.getBlock() instanceof RubberWood))return InteractionResult.PASS;
                boolean electric=id.equals("electric_treetap");
                if(electric&&Charge.get(s)<50)return InteractionResult.PASS;
                var side=ctx.getClickedFace();
                if(state.getValue(RubberWood.RESIN).direction()!=side||level instanceof ServerLevel w&&!RubberWood.tap(w,pos,side)){
                    if(electric)Charge.fromArmor(s,ctx.getPlayer());
                    return electric?InteractionResult.PASS:InteractionResult.FAIL;
                }
                if(level instanceof ServerLevel){
                    if(electric)Charge.use(s,50,ctx.getPlayer());
                    else if(ctx.getPlayer()!=null)s.hurtAndBreak(1,ctx.getPlayer(),ctx.getHand());
                }
                return InteractionResult.SUCCESS;
            }
            return super.useOn(ctx);
        }
        @Override public Component getName(ItemStack stack) {
            var name=super.getName(stack);
            if(id.equals("fluid_cell") && Stacks.volume(stack)>0) {
                String fluid=Stacks.fluid(stack).replace(':','.');
                return name.copy().append(" (").append(Component.translatableWithFallback("fluid."+fluid,fluid.substring(fluid.indexOf('.')+1))).append(")");
            }
            return name;
        }
    }
    static final class Cell extends ToolItem {
        @Override public boolean isPrimaryItemFor(ItemStack stack,Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment){return false;}
        @Override public boolean supportsEnchantment(ItemStack stack,Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment){return false;}
        final Charge.Spec spec;
        final boolean battery,tool,automatic;
        Cell(String id,Properties p,Charge.Spec spec) {
            super(id,p.stacksTo(spec.supply()&&armor(id)==null?16:1).setNoCombineRepair());
            this.spec=spec;battery=spec.supply()&&armor(id)==null;tool=!battery;automatic=id.contains("charging_");
        }
        @Override public boolean isBarVisible(ItemStack s){return Charge.get(s)<spec.capacity();}
        @Override public int getBarWidth(ItemStack s){return Math.clamp(Math.round(13.0*Charge.get(s)/spec.capacity()),0,13);}
        @Override public int getBarColor(ItemStack s){return 0x43b9e3;}
        @Override public void appendHoverText(ItemStack s,TooltipContext c,TooltipDisplay display,Consumer<Component> out,TooltipFlag flags) {
            if(id.equals("mining_laser"))out.accept(Laser.label(s));
            if(id.equals("scanner")||id.equals("advanced_scanner"))out.accept(Component.translatable("ic2.scanner.range",id.equals("scanner")?6:12));
            if(id.equals("obscurator")){
                var sample=Obscuration.sample(s);
                if(sample!=null)out.accept(sample.state().getBlock().getName().copy().append(" / ").append(Component.translatable("ic2.panel."+sample.face().getName())));
            }
            if(automatic)out.accept(Component.translatable("ic2.battery.mode."+Stacks.data(s).getIntOr("mode",0)));
        }
        @Override public float getDestroySpeed(ItemStack stack, BlockState state) {
            if(id.equals("nano_saber"))return PowerTools.active(stack)?state.is(Blocks.COBWEB)?50:4:1;
            if (Charge.get(stack)<spec.cost()) return 1;
            if(id.endsWith("drill") && (state.is(BlockTags.MINEABLE_WITH_PICKAXE)||state.is(BlockTags.MINEABLE_WITH_SHOVEL)))
                return id.equals("iridium_drill")?24:id.equals("diamond_drill")?16:8;
            if(id.equals("chainsaw")&&(state.is(BlockTags.MINEABLE_WITH_AXE)||state.is(BlockTags.LEAVES)||state.is(BlockTags.WOOL)||state.is(Blocks.COBWEB)))return 12;
            return super.getDestroySpeed(stack,state);
        }
        @Override public boolean isCorrectToolForDrops(ItemStack s,BlockState state){
            if(Charge.get(s)<spec.cost())return false;
            if(id.endsWith("drill")&&state.is(BlockTags.MINEABLE_WITH_SHOVEL))return true;
            return super.isCorrectToolForDrops(s,state);
        }
        @Override public boolean mineBlock(ItemStack stack, Level level, BlockState state, BlockPos pos, LivingEntity user) {
            if(!tool||spec.cost()==0||state.getDestroySpeed(level,pos)<=0)return false;
            return level.isClientSide()||Charge.use(stack,spec.cost(),user);
        }
        @Override public void postHurtEnemy(ItemStack stack,LivingEntity victim,LivingEntity owner) {
            if(tool)PowerTools.hit(id,stack,victim,owner);
        }
        @Override public boolean canPerformAction(ItemInstance instance,net.neoforged.neoforge.common.ItemAbility action){
            if(id.equals("chainsaw")&&instance instanceof ItemStack s&&Charge.get(s)>=100&&!Stacks.flag(s,"disableShear")&&
                    action==net.neoforged.neoforge.common.ItemAbilities.SHEARS_DIG)return true;
            return super.canPerformAction(instance,action);
        }
        @Override public InteractionResult useOn(UseOnContext ctx){
            var p=ctx.getPlayer();
            if(tool&&p!=null&&!id.equals("electric_treetap"))Charge.fromArmor(ctx.getItemInHand(),p);
            if(id.equals("electric_hoe"))return PowerTools.hoe(ctx);
            return super.useOn(ctx);
        }
        @Override public boolean onEntitySwing(ItemStack s,LivingEntity entity,InteractionHand hand){
            if(id.equals("nano_saber")&&PowerTools.active(s)&&entity.level() instanceof ServerLevel world)
                FactorySounds.play(world,entity.blockPosition(),"nanosabreswing"+(world.getRandom().nextInt(3)+1));
            return false;
        }
        @Override public void onCraftedPostProcess(ItemStack s,Level level){
            super.onCraftedPostProcess(s,level);
            if(id.equals("iridium_drill")&&level instanceof ServerLevel world)PowerTools.iridium(world,s,false);
        }
        private void recharge(ItemStack source,Player player,int mode,boolean manual) {
            int remaining=spec.rate();
            for(int i=0;i<9 && remaining>0;i++){
                var target=player.getInventory().getItem(i);
                if(target.isEmpty()||target==source||mode==2&&i==player.getInventory().getSelectedSlot())continue;
                // Manual batteries must not drain each other. A charging battery may top
                // up ordinary cells, but never a second automatic charger.
                var dst=Charge.spec(target);
                if(dst==null||(manual?dst.supply()&&Charge.get(target)>0:
                    target.getItem() instanceof Cell cell&&cell.automatic))continue;
                int n=Charge.transfer(source,target,manual?spec.rate()*2:remaining,manual);
                if(!manual)remaining-=n;
            }
        }
        @Override public void inventoryTick(ItemStack s,ServerLevel world,Entity wearer,EquipmentSlot slot) {
            super.inventoryTick(s,world,wearer,slot);
            if(tool)PowerTools.tick(id,s,world,wearer);
            if(automatic&&s.getCount()==1&&Charge.get(s)>0&&wearer instanceof Player player&&world.getGameTime()%10<spec.tier()) {
                int mode=Stacks.data(s).getIntOr("mode",0);
                if(mode!=1)recharge(s,player,mode,false);
            }
        }
        @Override public InteractionResult use(Level world, Player player, InteractionHand hand) {
            var s=player.getItemInHand(hand);
            if(tool){
                if(id.equals("mining_laser"))return Laser.use(world,player,s);
                var result=PowerTools.use(id,s,player,hand);
                if(result!=InteractionResult.PASS)return result;
                Charge.fromArmor(s,player);
            }
            if(battery && s.getCount()==1) {
                if(world instanceof ServerLevel server) {
                    if(automatic) {
                        int mode=(Stacks.data(s).getIntOr("mode",0)+1)%3;
                        Stacks.update(s,t->t.putInt("mode",mode));
                        player.sendOverlayMessage(Component.translatable("ic2.battery.mode."+mode));
                    } else {
                        int before=Charge.get(s);
                        recharge(s,player,0,true);
                        if(Charge.get(s)<before)FactorySounds.play(server,player.blockPosition(),"batteryuse");
                    }
                }
                return InteractionResult.SUCCESS;
            }
            return super.use(world,player,hand);
        }
    }
    /** Both the quantum helmet and the player's hand open an entire meal at once. */
    static boolean eatCan(Player player,ItemStack cans){
        int n=Math.min(cans.getCount(),20-player.getFoodData().getFoodLevel());
        if(n<=0)return false;
        var empty=new ItemStack(Stacks.ic("tin_can"),n);
        if(!Suit.canStore(player,empty))return false;
        if(player.level() instanceof ServerLevel server){
            player.getFoodData().eat(n,n);
            cans.shrink(n);
            player.getInventory().add(empty);
            FactorySounds.play(server,player.blockPosition(),"eat");
        }
        return true;
    }
    private static final class ConsumableItem extends Item {
        final String id;
        ConsumableItem(String id,Properties p){super(p);this.id=id;}
        @Override public InteractionResult use(Level world,Player player,InteractionHand hand){
            var stack=player.getItemInHand(hand);
            if(id.equals("filled_tin_can"))return eatCan(player,stack)?InteractionResult.SUCCESS:InteractionResult.PASS;
            if(id.equals("iodine_tablet")){
                var dose=player.getEffect(Radiation.EFFECT);
                if(dose==null||dose.getDuration()<20)return InteractionResult.PASS;
                if(world instanceof ServerLevel server){
                    int seconds=dose.getDuration()/20,amount=Math.min(seconds,stack.getCount());
                    player.removeEffect(Radiation.EFFECT);
                    if(seconds>amount)player.addEffect(new net.minecraft.world.effect.MobEffectInstance(Radiation.EFFECT,(seconds-amount)*20));
                    stack.shrink(amount);FactorySounds.play(server,player.blockPosition(),"eat");
                }
            }else if(world instanceof ServerLevel server){
                var drop=player.drop(Scrap.draw(server),false,net.minecraft.util.Prediction.SERVER_ONLY);
                if(drop==null)return InteractionResult.PASS;
                stack.consume(1,player);
            }
            return InteractionResult.SUCCESS;
        }
    }
    static final class Scrap {
        private record Drop(Item item,float bound){}
        private static final List<Drop> table=new ArrayList<>();
        private static float sum;
        static {
            for(var row:Content.rows(Equipment.class,"ic2-scrap.tsv")){
                sum+=row[0].equals("minecraft:wooden_hoe")?Seasonal.CURRENT.hoeWeight():Float.parseFloat(row[1]);table.add(new Drop(Stacks.item(row[0]),sum));
            }
        }
        static ItemStack draw(ServerLevel world) {
            float sample=world.getRandom().nextFloat()*sum;
            for(var d:table)if(sample<d.bound)return new ItemStack(d.item);
            return new ItemStack(table.getLast().item);
        }
    }
}
