package industry.ic2;

import com.google.common.base.Suppliers;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.fluids.BaseFlowingFluid;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Original named liquids use the single-fluid registry introduced in the current game. */
public final class FluidCatalog {
    public record Rules(int quanta,int mapRGB,java.util.function.BooleanSupplier sticky,java.util.function.BooleanSupplier flammable) {
        public Rules{if(quanta<2||quanta>16)throw new IllegalArgumentException("Invalid flow distance "+quanta);}
        static final Rules DEFAULT=new Rules(8,-1,()->false,()->false);
    }
    private static MapColor mapColor(int rgb){
        int best=Integer.MAX_VALUE;MapColor found=MapColor.COLOR_BLACK;
        for(int i=1;i<64;i++){
            MapColor c=MapColor.byId(i);if(c==null||c==MapColor.NONE||c.col==0)continue;
            int dr=(c.col>>16&255)-(rgb>>16&255),dg=(c.col>>8&255)-(rgb>>8&255),db=(c.col&255)-(rgb&255);
            int err=dr*dr+dg*dg+db*db;if(err<best){best=err;found=c;}
        }
        return found;
    }
    public record Spec(String mod,String name,int color,int density,int viscosity,int light,int temperature,boolean gas,
                       String still,String flow,Rules rules){
        public String id(){return mod+":"+name;}
    }
    private static final Map<String,Spec> SPECS=Collections.synchronizedMap(new LinkedHashMap<>());
    private static final Map<String,String> BUCKETS=Collections.synchronizedMap(new LinkedHashMap<>());
    public static Spec spec(String id){return SPECS.get(id);}
    public static List<Spec> all(){synchronized(SPECS){return List.copyOf(SPECS.values());}}
    public static String vessel(ItemStack item){
        if(item.isEmpty()||!(item.getItem() instanceof BucketItem))return "";
        return BUCKETS.getOrDefault(Stacks.id(item),"");
    }
    public static ItemStack bucket(String fluid){
        if(!SPECS.containsKey(fluid))return ItemStack.EMPTY;
        return Stacks.of(fluid+"_bucket");
    }
    public static void register(String namespace,Class<?> source,IEventBus bus,Map<String,Supplier<? extends Item>> items) {
        register(namespace,source,bus,items,Map.of());
    }
    public static void register(String namespace,Class<?> source,IEventBus bus,Map<String,Supplier<? extends Item>> items,Map<String,Rules> rules) {
        register(namespace,source,bus,items,rules,namespace+"-fluids.tsv");
    }
    public static void register(String namespace,Class<?> source,IEventBus bus,Map<String,Supplier<? extends Item>> items,Map<String,Rules> rules,String materialTable) {
        var fluids=DeferredRegister.create(Registries.FLUID,namespace);
        var blocks=DeferredRegister.createBlocks(namespace);
        var vessels=DeferredRegister.createItems(namespace);
        for(var row:Content.rows(source,materialTable)) {
            String name=row[0];
            String tex=namespace+":block/fluid/"+name;
            String still=row.length>7?row[7]:tex+"_still";
            String flow=row.length>8?row[8]:Set.of("air","hydrogen","oxygen","biogas","steam","superheated_steam","pahoehoe_lava","weed_ex").contains(name)?still:tex+"_flow";
            var spec=new Spec(namespace,name,Integer.parseInt(row[1]),Integer.parseInt(row[2]),Integer.parseInt(row[3]),
                Integer.parseInt(row[4]),Integer.parseInt(row[5]),Boolean.parseBoolean(row[6]),still,flow,rules.getOrDefault(name,Rules.DEFAULT));
            SPECS.put(spec.id(),spec);
            BUCKETS.put(spec.id()+"_bucket",spec.id());
            Identifier id=Identifier.parse(spec.id());
            var bucket=ResourceKey.create(Registries.ITEM,Identifier.parse(spec.id()+"_bucket"));
            Supplier<Liquid> value=Suppliers.memoize(()->new Liquid(spec,Fluid.Properties.of().bucketItem(bucket)
                .soundEvent(SoundEvents.BUCKET_FILL).explosionResistance(100F).drag(0.8F).fallDistanceMultiplier(0)
                .canPushEntity(!spec.gas).canDrown(!spec.gas).canExtinguish(!spec.gas&&spec.temperature<400)
                .lightEmission(spec.light).descriptionId("fluid."+spec.mod+"."+spec.name),
                ()->(LiquidBlock)BuiltInRegistries.BLOCK.getOptional(id).orElseThrow()));
            fluids.register(name,value);
            blocks.registerBlock(name,p->new Pool(value.get(),p.replaceable().noCollision().noOcclusion().liquid()
                .mapColor(mapColor(spec.rules.mapRGB<0?spec.color:spec.rules.mapRGB)).strength(100).noLootTable().pushReaction(PushReaction.POPPED).lightLevel(state->spec.light)));
            items.put(name+"_bucket",vessels.registerItem(name+"_bucket",p->new BucketItem(value.get(),p.stacksTo(1).craftRemainder(Items.BUCKET))));
        }
        fluids.register(bus);blocks.register(bus);vessels.register(bus);
    }
    public static final class Liquid extends BaseFlowingFluid {
        public final Spec spec;
        Liquid(Spec spec,Properties props,Supplier<? extends LiquidBlock> block){super(props,block);this.spec=spec;}
        @Override public void tick(ServerLevel w,BlockPos pos,BlockState block,FluidState state){
            ClassicFlow.flow(w,pos,block,this);
        }
        @Override public net.minecraft.world.phys.Vec3 getFlow(BlockGetter level,BlockPos p,FluidState state){
            var v=super.getFlow(level,p,state);
            if(spec.density<=0&&v.y<0)return new net.minecraft.world.phys.Vec3(v.x,-v.y,v.z);
            return v;
        }
        @Override public int getTickDelay(LevelReader world){return Math.max(1,spec.viscosity/200);}
        @Override protected boolean canBeReplacedWith(FluidState state,BlockGetter world,BlockPos pos,FluidState other,Direction direction){
            if(other.is(this))return false;
            if(other.getType() instanceof Liquid l)return l.spec.density>spec.density;
            return direction==Direction.DOWN&&density(other)>spec.density;
        }
        private int density(FluidState s){
            if(s.getType() instanceof Liquid l)return l.spec.density;
            return s.is(Fluids.LAVA)?3000:1000;
        }
    }
    private static final class Pool extends LiquidBlock {
        private final Liquid liquid;
        private final String id;
        Pool(Liquid liquid,Properties props){super(liquid,props);this.liquid=liquid;id=liquid.spec.id();}
        // IC2BucketHandler intercepts a handheld vanilla bucket on IC2 pools. Dedicated
        // fluid containers and machines use NeoForge's direct pickup route instead.
        @Override public ItemStack pickupBlock(LivingEntity user,LevelAccessor level,BlockPos pos,BlockState state){
            if(user instanceof net.minecraft.world.entity.player.Player&&liquid.spec.mod.equals("ic2"))return ItemStack.EMPTY;
            return super.pickupBlock(user,level,pos,state);
        }
        @Override public net.neoforged.neoforge.fluids.FluidStack pickupFluid(LivingEntity user,Level level,BlockPos pos,BlockState state){
            var bucket=super.pickupBlock(user,level,pos,state);
            return bucket.isEmpty()?net.neoforged.neoforge.fluids.FluidStack.EMPTY:
                new net.neoforged.neoforge.fluids.FluidStack(liquid,1000);
        }
        @Override protected FluidState getFluidState(BlockState state){
            int d=state.getValue(LEVEL);
            if(d==0||liquid==null)return super.getFluidState(state);
            int q=liquid.spec.rules.quanta;
            return liquid.getFlowing(Math.clamp(Math.round(8f*(q-d)/q),1,7));
        }
        @Override public int getBurnOdds(BlockState state,BlockGetter w,BlockPos p,Direction d){return liquid.spec.rules.flammable.getAsBoolean()?200:0;}
        @Override public int getIgniteOdds(BlockState state,BlockGetter w,BlockPos p,Direction d){return getBurnOdds(state,w,p,d);}
        @Override protected void neighborChanged(BlockState s,Level level,BlockPos pos,Block b,net.minecraft.world.level.redstone.Orientation dir,boolean moved){
            if(level instanceof ServerLevel w&&solidify(w,pos,s,false))return;
            super.neighborChanged(s,level,pos,b,dir,moved);
        }
        private void schedule(Level level,BlockPos pos){
            if(!level.isClientSide()&&(id.equals("ic2:hot_water")||id.equals("ic2:pahoehoe_lava")))
                level.scheduleTick(pos,this,liquid.getTickDelay(level));
        }
        @Override protected void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moved) {
            super.onPlace(state,level,pos,old,moved);
            if(level instanceof ServerLevel server&&!solidify(server,pos,state,false))schedule(server,pos);
        }
        private boolean solidify(ServerLevel world,BlockPos pos,BlockState state,boolean checkLight){
            if(!id.equals("ic2:pahoehoe_lava"))return false;
            boolean source=state.getFluidState().isSource();
            boolean cool=checkLight&&source&&world.getMaxLocalRawBrightness(pos)>=world.getRandom().nextInt(120);
            for(Direction dir:Direction.values()){
                var p=pos.relative(dir);
                if(!world.isLoaded(p))continue;
                var neighbor=world.getFluidState(p);
                if(neighbor.isEmpty())continue;
                if(neighbor.is(Fluids.WATER)||neighbor.getType() instanceof Liquid l&&l.spec.temperature<=300){cool=true;break;}
            }
            if(!cool)return false;
            if(source)world.setBlockAndUpdate(pos,BuiltInRegistries.BLOCK.getOptional(Identifier.parse("ic2:basalt")).orElseThrow().defaultBlockState());
            else world.setBlockAndUpdate(pos,Blocks.AIR.defaultBlockState());
            return true;
        }
        @Override protected void tick(BlockState state,ServerLevel world,BlockPos pos,RandomSource random){
            super.tick(state,world,pos,random);
            if(!world.getBlockState(pos).is(this)||solidify(world,pos,state,true))return;
            if(id.equals("ic2:hot_water")&&state.getFluidState().isSource()&&!world.getFluidState(pos.below(2)).is(Fluids.LAVA)
                &&!world.getBlockState(pos.below()).is(this)&&random.nextInt(60)==0){
                world.setBlockAndUpdate(pos,Blocks.WATER.defaultBlockState());return;
            }
            schedule(world,pos);
        }
        @Override protected void entityInside(BlockState state,Level level,BlockPos pos,Entity entity,InsideBlockEffectApplier effects,boolean flag){
            super.entityInside(state,level,pos,entity,effects,flag);
            if(liquid.spec.rules.sticky.getAsBoolean())entity.makeStuckInBlock(state,new net.minecraft.world.phys.Vec3(.25,.05,.25));
            if(!(level instanceof ServerLevel))return;
            if(id.equals("ic2:pahoehoe_lava"))entity.igniteForSeconds(10);
            if(id.equals("ic2:hot_coolant"))entity.igniteForSeconds(30);
            if(!(entity instanceof LivingEntity living))return;
            switch(id){
                case "ic2:construction_foam" -> apply(living,MobEffects.SLOWNESS,300,2);
                case "ic2:uu_matter" -> apply(living,MobEffects.REGENERATION,100,1);
                case "ic2:steam","ic2:superheated_steam" -> apply(living,MobEffects.BLINDNESS,300,0);
                case "ic2:hot_water" -> apply(living,living.isInvertedHealAndHarm()?MobEffects.WITHER:MobEffects.REGENERATION,100,level.getRandom().nextInt(2));
            }
        }
        private void apply(LivingEntity e,Holder<MobEffect> effect,int time,int strength) {
            if(!e.hasEffect(effect))e.addEffect(new MobEffectInstance(effect,time,strength));
        }
    }
}
