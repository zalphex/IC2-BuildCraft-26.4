package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static industry.ic2.Stacks.*;


import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.*;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;

public final class Crop extends Machine {
    public static final int INTERVAL=256;
    private static final Direction[] DIRECTIONS={Direction.NORTH,Direction.SOUTH,Direction.EAST,Direction.WEST};
    private CropCard species;
    private int age=-1,moisture,nutrition,weedEx,humidity,soil,bonusHumidity;
    int air,gain,stage=1;
    private int growth,resistance,scan,points;
    private boolean cross,eaten;
    Crop(BlockEntityType<Machine> type,BlockPos pos,BlockState state){super(type,pos,state,0);}
    @Override public Machine endpoint(){return null;}
    @Override public Machine inventoryEndpoint(){return null;}
    @Override public Machine fluidEndpoint(){return null;}
    public int stage(){return stage;}
    public int points(){return points;}
    public int water(){return moisture;}
    public int nutrition(){return nutrition;}
    public int weedEx(){return weedEx;}
    public boolean crossing(){return cross;}
    public CropCard species(){return species;}
    public CropCard.Seed genes(){return species==null?null:new CropCard.Seed(species,stage,growth,gain,resistance,scan);}
    int light(){return level.getMaxLocalRawBrightness(worldPosition);}
    boolean below(Block target){
        for(int i=1;i<5;i++){
            var s=level.getBlockState(worldPosition.below(i));
            if(s.isAir())return false;
            if(s.is(target))return true;
        }
        return false;
    }
    boolean hasMetal(String type){
        for(int i=1;i<5;i++){
            var s=level.getBlockState(worldPosition.below(i));if(s.isAir())return false;
            var name=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
            if(name.equals(type+"_ore")||name.equals("deepslate_"+type+"_ore")||name.equals(type+"_block"))return true;
            if(s.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,Identifier.parse("c:ores/"+type)))||
               s.is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK,Identifier.parse("c:storage_blocks/"+type))))return true;
        }
        return false;
    }
    boolean fastPredator(){
        var b=level.getBiome(worldPosition);
        return b.is(Biomes.SWAMP)||b.is(Biomes.MANGROVE_SWAMP)||b.is(BiomeTags.IS_MOUNTAIN);
    }
    public boolean fertilize(boolean manual){
        if(nutrition>=100)return false;
        nutrition+=manual?100:90;setChanged();return true;
    }
    public int hydrate(int available){
        int n=Math.clamp(200-moisture,0,Math.max(available,0));
        if(n>0){moisture+=n;setChanged();}
        return n;
    }
    public int treat(int available,boolean manual){
        int n=Math.clamp((manual?100:150)-weedEx,0,Math.max(available,0));
        if(n>0){weedEx+=n;setChanged();}
        return n;
    }
    public boolean interact(Player player,InteractionHand hand){
        var s=player.getItemInHand(hand);
        if(s.is(ic("weeding_trowel"))&&is("weed")){
            drop(of("ic2:weed",stage));reset();refresh();return true;
        }
        if(s.is(ic("crop_stick"))&&species==null&&!cross){
            s.consume(1,player);cross=true;refresh();return true;
        }
        if(s.is(ic("fertilizer"))&&species!=null){fertilize(true);s.consume(1,player);return true;}
        if(Vessels.handles(s)){
            var one=s.copyWithCount(1);
            var move=Vessels.drain(one,"minecraft:water"::equals,200-moisture);
            if(move!=null)hydrate(move.amount());
            else {
                move=Vessels.drain(one,"ic2:weed_ex"::equals,100-weedEx);
                if(move!=null)treat(move.amount(),true);
            }
            if(move!=null&&!player.isCreative()){
                if(move.result().isEmpty())s.shrink(1);
                else player.setItemInHand(hand,ItemUtils.createFilledResult(s,player,move.result()));
            }
            return true;
        }
        if(species==null&&!cross){
            var seed=CropCard.Seed.from(s);
            if(seed!=null&&plant(seed,s.is(ic("crop_seed_bag")))){s.consume(1,player);return true;}
        }
        if(species!=null){
            if(is("venomilia")&&!player.isShiftKeyDown())collide(player);
            var loot=harvest();if(loot!=null){loot.forEach(this::drop);return true;}
        }
        return false;
    }
    public boolean plant(CropCard.Seed seed,boolean bag){
        if(cross||species!=null||seed==null||!seed.card().enabled()||bag&&(seed.card()==CropCard.byName("weed")||!seed.card().grows(this)))return false;
        reset();species=seed.card();stage=seed.stage();growth=seed.growth();gain=seed.gain();
        resistance=seed.resistance();scan=seed.scan();refresh();return true;
    }
    private void reset(){
        species=null;stage=1;growth=gain=resistance=scan=points=0;air=soil=humidity=-1;eaten=false;
    }
    public boolean is(String name){return species!=null&&species.name.equals(name);}
    private void refresh(){
        if(level==null||isRemoved())return;
        int target=species==null?(cross?1:0):species.first+stage-1;
        if(getBlockState().getValue(Stick.PLANT)!=target)
            level.setBlock(worldPosition,getBlockState().setValue(Stick.PLANT,target),Block.UPDATE_ALL);
        setSignal(is("redwheat")&&stage==7?15:0);
        setChanged();
    }
    private void drop(ItemStack s){Block.popResource(level,worldPosition,s);}
    private void left(Player user){
        if(is("weed"))return;
        if(is("venomilia")&&!user.isShiftKeyDown())collide(user);
        if(species!=null)pick();
        else if(cross){cross=false;drop(of("ic2:crop_stick"));}
        refresh();
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        if(level instanceof ServerLevel){if(cross)drop(of("ic2:crop_stick"));pick();}
        super.preRemoveSideEffects(pos,state);
    }
    private void pick(){
        if(species==null)return;
        float rate=stage==1?0:stage==2?.25F:.5F;
        for(int i=0;i<species.tier;i++)rate*=.8F;
        var rng=level.getRandom();
        float first=(float)(rate*Math.pow(1.1,resistance));int count=0;
        if(species.ripe(stage)){
            if(rng.nextFloat()<=(first+1)*.8F)count++;
            rate+=growth/100F;
            for(int i=23;i<gain;i++)rate*=.95F;
            if(rng.nextFloat()<=rate)count++;
        }else if(rng.nextFloat()<=first*1.5F)count++;
        for(int n=0;n<count;n++){
            if(gain<=1&&growth<=1&&resistance<=1&&species.group.equals("vanilla")){
                drop(switch(species.name){
                    case "melon"->of("minecraft:melon_seeds",1+rng.nextInt(2));
                    case "pumpkin"->of("minecraft:pumpkin_seeds",1+rng.nextInt(3));
                    case "carrots"->of("minecraft:carrot");
                    case "beetroots"->of("minecraft:beetroot_seeds");
                    default->of("minecraft:wheat_seeds");
                });
            }else drop(genes().bag());
        }
        reset();
    }
    public List<ItemStack> harvest(){
        if(species==null||!species.ripe(stage))return null;
        double chance=species.yieldRate()*Math.pow(1.03,gain);var rng=level.getRandom();
        int n=(int)Math.max(0,Math.round(rng.nextGaussian()*chance*.6827+chance));
        List<ItemStack> drops=new ArrayList<>(n);
        for(int i=0;i<n;i++)species.produce(this,drops);
        stage=is("stickreed")&&stage==4?3-rng.nextInt(3):species.after;refresh();return drops;
    }
    private void collide(Entity entity){
        if(species==null||is("weed")||is("reed")||is("stickreed")||!(entity instanceof LivingEntity living))return;
        var r=level.getRandom();
        if(is("venomilia")&&stage==5&&(!living.isShiftKeyDown()||r.nextInt(50)==0)){
            living.addEffect(new MobEffectInstance(MobEffects.POISON,(r.nextInt(10)+5)*20));
            stage=4;refresh();
        }
        if(entity.isSprinting()&&r.nextInt(100)==0&&r.nextInt(40)>resistance){
            reset();refresh();level.setBlockAndUpdate(worldPosition.below(),Blocks.DIRT.defaultBlockState());
        }
    }
    private static boolean metal(LivingEntity e){
        if(!(e instanceof Player))return false;
        for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET)){
            if(Protection.metal(e.getItemBySlot(slot)))return true;
        }
        return false;
    }
    private void eat(ServerLevel w){
        if(stage==1)return;
        if(eaten){drop(of("minecraft:rotten_flesh"));eaten=false;}
        var center=Vec3.atCenterOf(worldPosition);
        var nearby=w.getEntitiesOfClass(LivingEntity.class,new AABB(center.x-1,center.y-.5,center.z-1,center.x+1,center.y+1.5,center.z+1),
            e->e.isAlive()&&!(e instanceof Player player&&(player.isCreative()||player.isSpectator())));
        if(nearby.isEmpty())return;
        var target=nearby.get(w.getRandom().nextInt(nearby.size()));
        target.setDeltaMovement((center.x-target.getX())*.5,Math.min(-.05,target.getDeltaMovement().y),(center.z-target.getZ())*.5);
        target.hurtServer(w,Protection.damage(w,"crop_eating"),stage*2F);
        if(!metal(target)){
            target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS,64,50));
            target.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY,64));
            target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,64));
        }
        if(species.grows(this))points+=100;
        w.playSound(null,worldPosition,SoundEvents.GENERIC_EAT,SoundSource.BLOCKS,1,.9F+w.getRandom().nextFloat()*.1F);
        eaten=true;
    }
    private void climate(){
        var b=level.getBiome(worldPosition).value();
        var c=b.getModifiedClimateSettings();
        int rain=Math.clamp((int)(25*c.downfall()-12.5),-10,10);
        float temp=((industry.ic2.mixin.BiomeClimate)(Object)b).ic2$temperature(worldPosition,level.getSeaLevel());
        bonusHumidity=rain+Math.clamp((int)(Math.abs(rain)*(-2.0*temp*temp+4*temp-1)),-10,10);
    }
    private void quality(){
        int fresh=9;
        for(int x=-1;x<1;x++)for(int z=-1;z<1;z++){
            var p=worldPosition.offset(x,0,z);
            if(level.getBlockState(p).isRedstoneConductor(level,p)||level.getBlockEntity(p) instanceof Crop)fresh--;
        }
        air=Math.clamp(Math.floorDiv(worldPosition.getY()-40,15),0,2)+fresh/2+(level.canSeeSky(worldPosition.above())?4:0);
    }
    private void nutrients(){
        var b=level.getBiome(worldPosition);
        int score=b.is(BiomeTags.IS_JUNGLE)||b.is(Biomes.SWAMP)||b.is(Biomes.MANGROVE_SWAMP)?10:
            b.is(Biomes.MUSHROOM_FIELDS)||b.is(BiomeTags.IS_FOREST)?5:b.is(BiomeTags.IS_RIVER)?2:0;
        for(int i=1;i<5&&level.getBlockState(worldPosition.below(i)).is(Blocks.DIRT);i++)score++;
        soil=score+(nutrition+19)/20;
    }
    private void humidity(){
        var ground=level.getBlockState(worldPosition.below());
        humidity=bonusHumidity+(ground.getValueOrElse(BlockStateProperties.MOISTURE,0)>=7?2:0)+(moisture>=5?2:0)+(moisture+24)/25;
    }

    private boolean canPollinate(Crop parent){
        if(parent.species==null||!parent.species.grows(this)||!parent.species.crosses(parent.stage))return false;
        int base=4+(parent.growth>=16?1:0)+(parent.growth>=30?1:0)+Math.min(0,27-parent.resistance);
        return base>=level.getRandom().nextInt(16);
    }
    private int randomStat(int total,int count){
        return Math.clamp(total/count+level.getRandom().nextInt(2*count+1)-count,0,31);
    }
    private boolean breed(){
        var rng=level.getRandom();
        boolean trial=rng.nextInt(3)==0;
        var parents=new Crop[4];int count=0,sides=0;Crop single=null;
        for(var d:DIRECTIONS)if(level.getBlockEntity(worldPosition.relative(d)) instanceof Crop crop){
            sides++;single=crop;
            if(trial&&canPollinate(crop))parents[count++]=crop;
        }
        if(count<2){
            if(sides!=1||!canPollinate(single))return false;
            species=single.species;stage=1;cross=false;growth=single.growth;gain=single.gain;resistance=single.resistance;
            return true;
        }
        int total=0;var weights=new int[CropCard.ordered.length];
        for(int i=0;i<weights.length;i++){
            CropCard next=CropCard.ordered[i];
            if(next.enabled()&&next.grows(this))for(int j=0;j<count;j++)total+=next.chance(parents[j].species);
            weights[i]=total;
        }
        if(total==0)return false;
        int choice=rng.nextInt(total),at=0;
        while(weights[at]<=choice)at++;
        species=CropCard.ordered[at];cross=false;stage=1;
        int gr=0,ga=0,re=0;
        for(int i=0;i<count;i++){gr+=parents[i].growth;ga+=parents[i].gain;re+=parents[i].resistance;}
        growth=randomStat(gr,count);gain=randomStat(ga,count);resistance=randomStat(re,count);
        return true;
    }
    private boolean weed(){
        return is("venomilia")?stage==5&&growth>=8:stage>=2&&(is("weed")||growth>=24);
    }
    private boolean protectedBySpray(){
        if(weedEx<=0)return false;
        weedEx-=5;setChanged();return true;
    }
    private void spread(){
        var rng=level.getRandom();var dst=worldPosition.relative(DIRECTIONS[rng.nextInt(4)]);
        if(level.getBlockEntity(dst) instanceof Crop target){
            if(target.species==null||!target.weed()&&rng.nextInt(32)>=target.resistance&&!target.protectedBySpray()){
                int gr=Math.max(growth,target.growth);
                if(gr<31&&rng.nextBoolean())gr++;
                target.reset();target.species=CropCard.byName("weed");target.growth=gr;target.refresh();
            }
        }else if(level.isEmptyBlock(dst)){
            var s=level.getBlockState(dst.below());
            if(s.is(Blocks.DIRT)||s.is(Blocks.GRASS_BLOCK)||s.is(Blocks.FARMLAND)){
                level.setBlockAndUpdate(dst.below(),Blocks.GRASS_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(dst,Blocks.SHORT_GRASS.defaultBlockState());
            }
        }
    }
    private void grow(){
        var rng=level.getRandom();
        int base=3+rng.nextInt(7)+growth;
        int needed=Math.max(0,(species.tier-1)*4+growth+gain+resistance);
        int delta=species.influence(humidity,soil,air)*5-needed;
        if(delta< -25&&rng.nextInt(32)>resistance){reset();return;}
        points+=Math.max(0,base*(100+(delta<0?delta*4:delta))/100);
        if(points>=species.duration(this)){points=0;stage++;}
    }
    @Override protected boolean clock(ServerLevel w){
        if(age<0){age=w.getRandom().nextInt(INTERVAL);climate();}
        return (++age&(INTERVAL-1))==0;
    }
    @Override protected boolean work(ServerLevel w){
        if(age%(INTERVAL*40)==0)climate();
        switch((age/INTERVAL)&3){case 0->humidity();case 3->nutrients();case 2->quality();}
        var random=w.getRandom();
        if(species==null&&(!cross||!breed())){
            if(random.nextInt(100)!=0||weedEx>0){
                if(weedEx>0&&random.nextInt(10)==0){weedEx--;changed();}
                return false;
            }
            reset();species=CropCard.byName("weed");
        }
        if(is("eatingplant"))eat(w);
        else if(is("nether_wart")||is("terra_wart")){
            boolean nether=is("nether_wart");
            if(below(nether?Blocks.SOUL_SAND:Blocks.SNOW_BLOCK)){
                if(species.grows(this))points+=100;
            }else if(below(nether?Blocks.SNOW_BLOCK:Blocks.SOUL_SAND)&&random.nextInt(300)==0){
                var other=CropCard.byName(nether?"terra_wart":"nether_wart");
                if(other.enabled())species=other;
            }
        }
        if(species.grows(this))grow();
        if(species!=null){
            if(nutrition>0)nutrition--;if(moisture>0)moisture--;
            if(weed()&&random.nextInt(50)-growth<=2)spread();
        }
        refresh();return false;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        species=CropCard.byName(in.getStringOr("Species",""));
        if(species!=null&&!species.enabled())species=null;
        if(species!=null){
            stage=Math.clamp(in.getIntOr("Size",1),1,species.maximum);
            growth=Math.clamp(in.getIntOr("Growth",0),0,31);gain=Math.clamp(in.getIntOr("Gain",0),0,31);
            resistance=Math.clamp(in.getIntOr("Resistance",0),0,31);scan=Math.clamp(in.getIntOr("Scan",0),0,4);
        }
        nutrition=in.getIntOr("Nutrition",0);moisture=in.getIntOr("Moisture",0);weedEx=in.getIntOr("WeedEX",0);
        points=in.getIntOr("GrowthPoints",0);cross=in.getBooleanOr("Cross",false);eaten=in.getBooleanOr("Eaten",false);
        humidity=in.getIntOr("Humidity",0);soil=in.getIntOr("Soil",0);air=in.getIntOr("Air",0);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        if(species!=null){
            out.putString("Species",species.name);out.putInt("Size",stage);out.putInt("Growth",growth);out.putInt("Gain",gain);
            out.putInt("Resistance",resistance);out.putInt("Scan",scan);
        }
        out.putInt("Nutrition",nutrition);out.putInt("Moisture",moisture);out.putInt("WeedEX",weedEx);
        out.putInt("GrowthPoints",points);out.putBoolean("Cross",cross);out.putBoolean("Eaten",eaten);
        out.putInt("Humidity",humidity);out.putInt("Soil",soil);out.putInt("Air",air);
    }
    static final class Stick extends BaseEntityBlock {
        static final IntegerProperty PLANT=IntegerProperty.create("plant",0,CropCard.visuals-1);
        private static final VoxelShape OUTLINE=Block.box(3.2,-1,3.2,12.8,13.6,12.8);
        private final Content content;
        Stick(Properties p,Content content){
            super(p.noCollision().noOcclusion().strength(.8F,.2F).sound(net.minecraft.world.level.block.sounds.BlockSoundSets.GRASS)
                .lightLevel(s->s.getValue(PLANT)==CropCard.byName("redwheat").first+6?7:0));
            this.content=content;registerDefaultState(stateDefinition.any().setValue(PLANT,0));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(PLANT);}
        @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return content.create(pos,state);}
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world,BlockState state,BlockEntityType<T> type){
            return world.isClientSide()?null:createTickerHelper(type,content.type(),Machine::tick);
        }
        @Override protected boolean canSurvive(BlockState s,LevelReader w,BlockPos p){return w.getBlockState(p.below()).is(Blocks.FARMLAND);}
        @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext ctx){return OUTLINE;}
        @Override protected void neighborChanged(BlockState s,Level w,BlockPos p,Block other,net.minecraft.world.level.redstone.Orientation dir,boolean moved){
            if(!w.isClientSide()&&!canSurvive(s,w,p))w.destroyBlock(p,true);
        }
        @Override protected InteractionResult useItemOn(ItemStack s,BlockState state,Level w,BlockPos p,Player player,InteractionHand hand,BlockHitResult hit){
            if(!w.isClientSide()&&w.getBlockEntity(p) instanceof Crop crop&&!crop.interact(player,hand))return InteractionResult.PASS;
            return InteractionResult.SUCCESS;
        }
        @Override protected void attack(BlockState s,Level w,BlockPos p,Player user){
            if(!w.isClientSide()&&w.getBlockEntity(p) instanceof Crop c)c.left(user);
        }
        @Override protected void entityInside(BlockState s,Level w,BlockPos p,Entity entity,InsideBlockEffectApplier effects,boolean contact){
            if(!w.isClientSide()&&w.getBlockEntity(p) instanceof Crop c)c.collide(entity);
        }
        @Override protected boolean isSignalSource(BlockState s){return true;}
        @Override protected int getSignal(BlockState s,BlockGetter w,BlockPos p,Direction side){
            return s.getValue(PLANT)==CropCard.byName("redwheat").first+6?15:0;
        }
    }
}
