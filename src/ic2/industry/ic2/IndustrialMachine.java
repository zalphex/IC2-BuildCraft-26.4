package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static industry.ic2.Stacks.*;

/** Machine state on the logical server. Quantities are per tick, never per GUI refresh. */
public class IndustrialMachine extends Machine {
    public static final int INPUT=0, SECOND=1, BLADE=2, FLUID=3, EMPTY=4, CAN=5, FILLED=6, FUEL=8, OUT=9,
        UPGRADE=12, DISCHARGE=16, CHARGE=17;
    static final int[] BASIC={INPUT,OUT},BOTH={INPUT,SECOND,OUT,OUT+1},NOTHING={};
    static final int[] STORAGE={CHARGE,DISCHARGE},FURNACE={INPUT,FUEL,OUT},FILL={INPUT,OUT,FLUID,EMPTY},FUEL_SLOTS={INPUT,OUT},
        WASH={INPUT,OUT,OUT+1,OUT+2,FLUID,EMPTY},THREE={INPUT,OUT,OUT+1,OUT+2};
    public record Profile(int demand,int ticks,int outputs,int tier) {}
    public static Profile parameters(String name){return STANDARD.get(name);}
    static final Map<String,Profile> STANDARD=Map.ofEntries(
        Map.entry("batch_crafter",new Profile(2,40,1,1)),Map.entry("uu_assembly_bench",new Profile(2,40,1,1)),
        Map.entry("pump",new Profile(1,20,1,1)),Map.entry("macerator",new Profile(2,300,1,1)),Map.entry("extractor",new Profile(2,300,1,1)),
        Map.entry("compressor",new Profile(2,300,1,1)),Map.entry("electric_furnace",new Profile(3,100,1,1)),
        Map.entry("recycler",new Profile(1,45,1,1)),Map.entry("metal_former",new Profile(10,200,1,1)),
        Map.entry("ore_washing_plant",new Profile(16,500,3,1)),Map.entry("thermal_centrifuge",new Profile(48,500,3,2)),
        Map.entry("block_cutter",new Profile(4,450,1,1)),Map.entry("canner",new Profile(4,200,1,1)),
        Map.entry("solid_canner",new Profile(2,200,1,1)),Map.entry("fluid_bottler",new Profile(2,100,1,1)));
    private final Profile profile;
    private EnergyGrid grid;
    public long networkRebuilds(){return grid==null?0:grid.rebuilds();}
    int tier,baseTier,outputTier,packets=1,baseMax,demand,operations=1,upgrades;
    private int milliEU;
    public int fractionalEU(){return milliEU;}
    void residue(int value){
        if(milliEU!=value){milliEU=value;changed();}
    }
    int targetHeat,produced,production,aux,aux2;
    double fraction;
    boolean storage,transformer,stepUp,source,chargingPad,inventoryOnly,invert,chargeSlot,dischargeSlot;
    private int changedUpgrades;
    private Upgrade.Operation[] transfers;
    private boolean transferring;
    boolean isTransferring(){return transferring;}
    int overclockers;
    private Processing recipes;
    private final FurnaceExperience smelts;
    private int[] faceSlots;
    int lastSent,lastIn;
    long sentTime=-1,receivedTime=-1;
    static IndustrialMachine create(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        return switch(Content.id(state)){
            case "sorting_machine","item_buffer","item_buffer_2","weighted_item_distributor" -> new ItemRouter(type,pos,state);
            case "nuclear_reactor" -> new Reactor(type,pos,state);
            case "matter_generator","mass_fabricator" -> new Fabricator(type,pos,state);
            case "replicator","scanner_machine","pattern_storage" -> new PatternMachine(type,pos,state);
            case "industrial_workbench","batch_crafter","uu_assembly_bench" -> new Workbench(type,pos,state);
            case "luminator_flat","tesla_coil","magnetizer" -> new FieldDevice(type,pos,state);
            case "teleporter" -> new Teleporter(type,pos,state);
            case "personal_chest","energy_o_mat","trade_o_mat","trading_terminal" -> new Trade(type,pos,state);
            case "itnt","nuke" -> new Explosives(type,pos,state);
            case "barrel" -> new Barrel(type,pos,state);
            case "terraformer" -> new Terraformer(type,pos,state);
            case "crop_harvester" -> new Farm(type,pos,state);
            case "cropmatron" -> IC2Profile.classic()?new ClassicFarm(type,pos,state):new Farm(type,pos,state);
            case "miner","advanced_miner" -> new Miner(type,pos,state);
            case "coke_kiln","coke_kiln_hatch","coke_kiln_grate" -> new CokeKiln(type,pos,state);
            case "pump" -> new Pump(type,pos,state);
            case "electrolyzer" -> IC2Profile.classic()?new ClassicElectrolyzer(type,pos,state):new Pump(type,pos,state);
            case "chunk_loader" -> new ChunkLoader(type,pos,state);
            case "fluid_regulator","fluid_distributor","weighted_fluid_distributor" -> new FluidRouter(type,pos,state);
            case "wind_kinetic_generator","water_kinetic_generator" -> new Rotor(type,pos,state);
            case "wind_generator","water_generator" -> new Mill(type,pos,state);
            case "rci_rsh","rci_lzh" -> new Reactor.Injector(type,pos,state);
            case "canner" -> IC2Profile.classic()?new ClassicCanner(type,pos,state):new Canner(type,pos,state);
            case "solid_canner","fluid_bottler" -> new Canner(type,pos,state);
            case "stirling_generator","kinetic_generator" -> new Conversion(type,pos,state);
            case "solid_heat_generator","electric_heat_generator","rt_heat_generator","fluid_heat_generator",
                "liquid_heat_exchanger","manual_kinetic_generator","electric_kinetic_generator" -> new HeatSource(type,pos,state);
            case "blast_furnace","fermenter" -> new ThermalProcessor(type,pos,state);
            case "steam_generator","steam_kinetic_generator","stirling_kinetic_generator","steam_repressurizer",
                "condenser" -> new Steam(type,pos,state);
            case "reactor_chamber","reactor_access_hatch","reactor_fluid_port","reactor_redstone_port" -> new Reactor.Port(type,pos,state);
            default -> new IndustrialMachine(type,pos,state);
        };
    }
    public IndustrialMachine(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state,slotCount(Content.id(state)));
        smelts=switch(id){
            case "iron_furnace","electric_furnace","induction_furnace" -> new FurnaceExperience();
            default -> null;
        };
        boolean classic=IC2Profile.classic()&&switch(id){
            case "cropmatron","electrolyzer","canner","mass_fabricator"->true;
            default->false;
        };
        profile=classic?null:STANDARD.get(id);
        if(profile!=null) {
            duration=profile.ticks;demand=profile.demand;
            maxEnergy=duration*demand;tier=profile.tier;
        } else {
            switch(id) {
                case "batbox","chargepad_batbox" -> storage(1,40000);
                case "cesu","chargepad_cesu" -> storage(2,300000);
                case "mfe","chargepad_mfe" -> storage(IC2Profile.classic()&&id.equals("mfe")?2:3,IC2Profile.classic()&&id.equals("mfe")?600000:4000000);
                case "mfsu","chargepad_mfsu" -> storage(IC2Profile.classic()&&id.equals("mfsu")?3:4,IC2Profile.classic()&&id.equals("mfsu")?10000000:40000000);
                case "lv_transformer" -> transformer(1);
                case "mv_transformer" -> transformer(2);
                case "hv_transformer" -> transformer(3);
                case "ev_transformer" -> transformer(4);
                case "generator" -> source(1,4000);
                case "geothermal_generator" -> source(1,2400);
                case "solar_panel" -> source(1,2);
                case "wind_generator" -> source(1,32);
                case "water_generator" -> source(1,4);
                case "rt_generator" -> source(1,20000);
                case "semifluid_generator" -> source(1,32000);
                case "kinetic_generator","stirling_generator" -> source(1,0);
                case "creative_generator" -> {source(1,0);packets=10;}
                case "nuclear_reactor" -> source(5,0);
                case "iron_furnace" -> duration=160;
                case "induction_furnace" -> {sink(2,10000);duration=4000;}
                case "advanced_miner" -> sink(Math.min(2+Balance.MINER_TIER.get(),5),4000000);
                case "rci_rsh","rci_lzh" -> sink(2,48000);
                case "condenser" -> {sink(3,100000);duration=10000;}

                case "crop_harvester","cropmatron" -> sink(1,classic?1000:10000);
                case "canner" -> {sink(1,600);duration=600;demand=1;}
                case "electrolyzer" -> {if(classic)maxEnergy=20000;else sink(2,32000);}
                case "energy_o_mat" -> {sink(1,10000);outputTier=1;}
                case "fluid_regulator" -> sink(4,10000);
                case "magnetizer" -> sink(1,100);
                case "matter_generator" -> sink(Balance.MATTER_TIER.get(),Balance.matterCost());
                case "mass_fabricator" -> sink(Balance.MASS_TIER.get(),Balance.matterCost());
                case "miner" -> sink(Balance.MINER_TIER.get(),1000);
                case "replicator" -> sink(4,2000000);
                case "scanner_machine" -> sink(4,512000);
                case "sorting_machine" -> sink(2,15000);
                case "terraformer" -> sink(4,100000);
                case "electric_heat_generator","electric_kinetic_generator" -> sink(4,10000);
                case "chunk_loader" -> sink(1,2500);
                case "blast_furnace" -> {duration=6000;}
                case "fermenter" -> {duration=Balance.FERTILIZER.get();}

                case "luminator_flat" -> sink(1,5);
                case "tesla_coil" -> sink(2,10000);
                default -> inventoryOnly=id.endsWith("_storage_box") || id.equals("personal_chest");
            }
        }
        if(id.equals("batch_crafter")||id.equals("uu_assembly_bench"))maxEnergy=20000;
        upgrades=classic?0:Upgrade.slots(id);
        chargeSlot=(source&&maxEnergy>0)||storage;
        dischargeSlot=tier>0&&!transformer&&!(classic&&id.equals("cropmatron"));
        baseTier=transformer?outputTier:tier;
        baseMax=maxEnergy;
        if(!classic)configureTanks();
        if(upgrades>0)recalculate();
        faceSlots=automation();
    }
    private static int slotCount(String name) {
        return switch(name){
            case "nuclear_reactor" -> 58;
            case "liquid_heat_exchanger" -> 28;
            case "wooden_storage_box"->27;
            case "miner","batch_crafter","uu_assembly_bench","advanced_miner","industrial_workbench"->36;
            case "iron_storage_box","bronze_storage_box"->45;
            case "steel_storage_box"->63;
            case "iridium_storage_box"->126;
            case "personal_chest"->54;
            case "item_buffer"->66;
            case "crop_harvester","cropmatron"->36;
            default->18;
        };
    }
    private void configureTanks(){
        switch(id) {
            case "geothermal_generator"->input("fluid",8000,"minecraft:lava");
            case "semifluid_generator"->addTank("fluid",10000,true,false,Fuels::accepted);
            case "fluid_heat_generator"->addTank("fluidTank",10000,true,false,Fuels::heat);
            case "fermenter"->{input("input",10000,"ic2:biomass");out("output",2000);}
            case "cropmatron"->{input("waterTank",2000,"minecraft:water");input("exTank",2000,"ic2:weed_ex");}
            case "ore_washing_plant"->input("fluid",8000,"minecraft:water");
            case "blast_furnace"->input("fluid",8000,"ic2:air");
            case "pump"->addTank("fluid",8000,false,true,f->true);
            case "electrolyzer"->input("input",8000,"minecraft:water");
            case "solar_distiller"->{input("inputTank",10000,"minecraft:water");out("outputTank",10000);}
            case "steam_generator"->input("waterTank",10000,"minecraft:water","ic2:distilled_water");
            case "fluid_regulator"->addTank("fluidTank",10000,true,false,f->true);
            case "fluid_distributor","weighted_fluid_distributor"->addTank("fluidTank",1000,true,false,f->true);
            case "steam_kinetic_generator"->{
                input("steamTank",21000,"ic2:steam","ic2:superheated_steam");
                addTank("distilledWaterTank",1000,true,true,f->f.equals("minecraft:water")||f.equals("ic2:distilled_water"));
            }
            case "condenser"->{input("inputTank",100000,"ic2:steam","ic2:superheated_steam");out("outputTank",1000);}
            case "steam_repressurizer"->{input("input",10000,"ic2:steam","ic2:superheated_steam");out("output",10000);}
            case "stirling_kinetic_generator"->{input("inputTank",2000,"minecraft:water");out("outputTank",2000);}
            case "nuclear_reactor"->{input("inputTank",10000,"ic2:coolant","minecraft:water");out("outputTank",10000);}
            case "replicator"->input("fluidTank",16000,"ic2:uu_matter");
            case "matter_generator"->addTank("fluidTank",8000,true,true,f->f.equals("ic2:uu_matter"));
            case "canner"->{addTank("inputTank",8000,true,false,f->true);out("outputTank",8000);}
            case "fluid_bottler"->addTank("fluidTank",8000,true,true,f->true);
            case "liquid_heat_exchanger"->{input("inputTank",2000,"ic2:hot_coolant","minecraft:lava");out("outputTank",2000);}
            case "tank","bronze_tank","iron_tank","steel_tank","iridium_tank"->addTank(id.equals("tank")?"fluid":"contents",switch(id){
                case "iridium_tank"->1024000;case "steel_tank"->128000;case "tank"->24000;default->32000;},true,true,f->true);
        }
    }
    private void input(String name,int size,String...valid){var accept=Set.of(valid);addTank(name,size,true,false,accept::contains);}
    private void out(String name,int size){addTank(name,size,false,true,f->true);}
    private void source(int t,int cap){source=true;outputTier=t;maxEnergy=cap;}
    private void sink(int t,int cap){tier=t;maxEnergy=cap;}
    private void storage(int t,int cap){tier=t;outputTier=t;maxEnergy=cap;storage=true;chargingPad=id.startsWith("chargepad");}
    private void transformer(int t){transformer=true;tier=t+1;outputTier=t;packets=4;maxEnergy=EnergyGrid.power(t)*8;}
    @Override protected boolean packedInventory(){return id.endsWith("_storage_box");}
    @Override public void placed(net.minecraft.world.entity.LivingEntity user,ItemStack item){
        if(packedInventory()){
            var contents=item.get(net.minecraft.core.component.DataComponents.CONTAINER);
            if(contents!=null)contents.copyInto(getItems());
        }else if(id.endsWith("_tank")&&!tanks.isEmpty()){
            var n=data(item);int units=n.getIntOr("tankAmount",0);
            String key=n.getStringOr("tankFluid","");
            if(units>0&&!key.isEmpty()&&!Transport.fluid(key).isEmpty())tank(0).fill(key,units,true);
        }else if(storage||id.equals("advanced_miner")){
            energy=Math.clamp(data(item).getIntOr("energy",0),0,maxEnergy);
        }
        setChanged();
    }
    @Override public void adjustDrop(ItemStack item,boolean wrench){
        if(packedInventory()&&!isEmpty()){
            item.set(net.minecraft.core.component.DataComponents.CONTAINER,
                net.minecraft.world.item.component.ItemContainerContents.fromItems(getItems()));
        }else if(id.endsWith("_tank")&&!tanks.isEmpty()&&tank(0).amount()>0){
            update(item,t->{t.putString("tankFluid",tank(0).fluid());t.putInt("tankAmount",tank(0).amount());});
        }else if((storage||id.equals("advanced_miner"))&&(wrench||MachineSpec.forBlock(id).drop().equals("Self"))&&energy>0){
            update(item,t->t.putInt("energy",(int)(energy*Balance.RETAIN.get())));
        }
    }
    public int tier(){return tier;}
    public int outputTier(){return outputTier;}
    public int consumption(){return demand;}
    public int upgradeCount(){return upgrades;}
    public int targetHeat(){return targetHeat;}
    public int produced(){return produced;}
    public int sent(){return level!=null&&level.getGameTime()-sentTime<=1?lastSent:0;}
    public int received(){return level!=null&&level.getGameTime()-receivedTime<=1?lastIn:0;}
    public int outputSlots(){return profile==null?1:profile.outputs;}
    public boolean isStorage(){return storage;}
    public boolean isTransformer(){return transformer;}
    public boolean hasDischarge(){return dischargeSlot;}
    @Override public int comparator(){
        if(storage||transformer||id.equals("luminator_flat"))return maxEnergy<=0?0:Math.clamp(15L*energy/maxEnergy,0,15);
        if(id.equals("induction_furnace"))return Math.clamp(15L*heat/10000,0,15);
        if(profile!=null)return duration<=0?0:Math.clamp(15L*progress/duration,0,15);
        var layout=Layout.get("ic2:"+((this instanceof ClassicFarm||this instanceof ClassicCanner)?"classic_":"")+id);
        if(layout==null)return 0;
        int used=0,space=0;
        for(var cell:layout.slots()){
            int i=cell.i();
            if(cell.display()||i<0||i>=getContainerSize()||i>=UPGRADE&&i<UPGRADE+upgrades)continue;
            var stack=getItem(i);
            int max=slotLimit(i);
            space+=max;
            if(!stack.isEmpty())used+=Math.min(max,stack.getCount()*max/stack.getMaxStackSize());
        }
        return used>0&&space>0?1+14*used/space:0;
    }
    public boolean hasCharge(){return chargeSlot;}
    public int putEnergy(int amount){
        int n=Math.clamp(amount,0,Math.max(0,maxEnergy-energy));
        if(n>0){energy+=n;changed();}
        return n;
    }
    public int takeEnergy(int amount){int n=Math.clamp(amount,0,energy);if(n>0){energy-=n;changed();}return n;}
    public boolean useEnergy(int amount){if(amount<0||energy<amount)return false;takeEnergy(amount);return true;}
    public boolean inverted(){return invert;}
    @Override public boolean powered(){return invert!=super.powered();}
    @Override public void action(int event,Player player){
        if(event==0) {
            if(storage)mode=(mode+1)%(chargingPad?2:7);
            else if(transformer)mode=(mode+1)%3;
            else if(id.equals("metal_former")){mode=(mode+1)%3;progress=0;}
            else return;
        } else if(transformer&&event>=1&&event<=3)mode=event-1;
        setChanged();
    }
    private int upgradeHash(){
        int h=31;
        for(int i=UPGRADE;i<UPGRADE+upgrades;i++) {
            var s=getItem(i);
            h=31*h+(s.isEmpty()?0:s.getCount()+997*(Upgrade.timed(s)?ItemStack.hashItemAndComponents(s):System.identityHashCode(s.getItem())));
        }
        return h;
    }
    private void recalculate(){
        int fast=0,extra=0,voltage=0;invert=false;transfers=null;
        for(int i=UPGRADE;i<UPGRADE+upgrades;i++){
            var stack=getItem(i);
            if(stack.isEmpty()||!validUpgrade(stack))continue;
            if(Upgrade.timed(stack)){
                if(transfers==null)transfers=new Upgrade.Operation[upgrades];
                transfers[i-UPGRADE]=new Upgrade.Operation(stack);
            }
            switch(Stacks.id(stack)){
                case "ic2:overclocker_upgrade"->fast+=stack.getCount();
                case "ic2:energy_storage_upgrade"->extra+=10000*stack.getCount();
                case "ic2:transformer_upgrade"->voltage+=stack.getCount();
                case "ic2:redstone_inverter_upgrade"->invert^=(stack.getCount()%2==1);
            }
        }
        overclockers=fast;
        if(profile!=null){
            double old=duration<=0?0:(double)progress/duration;
            double ticks=profile.ticks*Math.pow(0.7,fast);
            operations=(int)Math.min(Integer.MAX_VALUE,Math.ceil(1/ticks));
            duration=Math.max(1,(int)Math.round(ticks*operations));
            demand=Math.clamp(Math.round(profile.demand*Math.pow(1.6,fast)),1,Integer.MAX_VALUE);
            progress=(int)Math.floor(old*duration+0.1);
        }
        tier=baseTier+voltage;
        maxEnergy=Math.clamp((long)baseMax+extra+(profile==null?0:(long)demand*duration),0,Integer.MAX_VALUE);
        energy=Math.min(energy,maxEnergy);
        changedUpgrades=upgradeHash();
    }
    private int[] automation() {
        if(inventoryOnly)return super.getSlotsForFace(Direction.UP);
        if(storage)return STORAGE;
        return switch(id){
            case "generator"->new int[]{INPUT,CHARGE};
            case "geothermal_generator","semifluid_generator"->new int[]{INPUT,OUT,CHARGE};
            case "water_generator"->new int[]{INPUT,CHARGE};
            case "wind_generator","solar_panel"->new int[]{CHARGE};
            case "iron_furnace"->FURNACE;
            case "induction_furnace"->BOTH;
            case "ore_washing_plant"->WASH;
            case "thermal_centrifuge"->THREE;
            case "block_cutter"->new int[]{INPUT,BLADE,OUT};
            case "blast_furnace"->new int[]{INPUT,FLUID,OUT,OUT+1,EMPTY};
            case "canner","solid_canner","fluid_bottler"->new int[]{INPUT,SECOND,OUT,EMPTY};
            case "rt_generator"->new int[]{0,1,2,3,4,5,CHARGE};
            case "replicator","matter_generator"->FILL;
            case "tank","bronze_tank","iron_tank","steel_tank","iridium_tank"->NOTHING;
            case "solar_distiller","liquid_heat_exchanger","stirling_kinetic_generator"->new int[]{FLUID,EMPTY,CAN,FILLED};
            case "condenser"->new int[]{CAN,FILLED};
            case "steam_kinetic_generator"->new int[]{INPUT};
            case "steam_generator","steam_repressurizer"->NOTHING;
            case "fluid_regulator","fluid_distributor","weighted_fluid_distributor"->new int[]{FLUID,EMPTY};
            case "fermenter"->new int[]{FLUID,EMPTY,CAN,FILLED,OUT};
            default->source||transformer?NOTHING:BASIC;
        };
    }
    public int[] getSlotsForFace(Direction side){return faceSlots;}
    @Override public int slotLimit(int slot) {
        if(inventoryOnly)return 64;
        if(id.equals("rt_generator")&&slot<6)return 1;
        if(slot==CHARGE||slot==DISCHARGE||slot==BLADE&&id.equals("block_cutter"))return 1;
        return 64;
    }
    @Override public int burnValue(ItemStack stack){
        if(stack.isEmpty())return 0;
        if(!Balance.BURN_SCRAP.get()&&(stack.is(ic("scrap"))||stack.is(ic("scrap_box"))))return 0;
        int ticks=super.burnValue(stack);
        return ticks>0&&Stacks.fluid(stack).equals("minecraft:lava")?ticks/10:ticks;
    }
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack stack,Direction side) {
        if(inventoryOnly)return true;
        if(chargeSlot&&slot==CHARGE)return Charge.get(stack)>=Charge.capacity(stack);
        if(id.equals("water_generator"))return Balance.WATER_AUTOMATION.get()&&slot==INPUT&&Stacks.fluid(stack).isEmpty();
        if(storage)return slot==CHARGE&&Charge.get(stack)>=Charge.capacity(stack)||slot==DISCHARGE&&Charge.get(stack)==0;
        if(slot==FUEL||slot==INPUT&&id.equals("generator"))
            return stack.is(Items.BUCKET)||stack.is(ic("empty_fuel_can"))||stack.is(ic("fluid_cell"))&&Stacks.volume(stack)==0;
        return slot>=OUT&&slot<UPGRADE||slot==EMPTY||slot==FILLED;
    }
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack stack,Direction side) {
        if(id.equals("water_generator")&&slot==INPUT&&!Balance.WATER_AUTOMATION.get())return false;
        if(storage&&slot==DISCHARGE&&side!=Direction.DOWN)return false;
        if(id.equals("iron_furnace") && (slot==FUEL&&side==Direction.UP||slot==INPUT&&side!=Direction.UP))return false;
        return canPlaceItem(slot,stack);
    }
    boolean isIngredient(ItemStack s){
        if(recipes==null)recipes=new Processing();
        return recipes.lookup(level instanceof ServerLevel server?server:null,recipeMode(),s,true)!=null;
    }
    @Override public boolean canPlaceItem(int slot,ItemStack s) {
        if(s.isEmpty()||slot<0||slot>=getContainerSize())return false;
        if(inventoryOnly)return true;
        if(slot==CHARGE&&chargeSlot){
            var cell=Charge.spec(s);
            return cell!=null&&(s.getItem() instanceof TestMeter||cell.tier()<=(storage?tier:1)&&Charge.get(s)<cell.capacity());
        }
        if(slot==DISCHARGE&&dischargeSlot) {
            var spec=Charge.spec(s);
            return s.getItem() instanceof TestMeter || spec!=null&&spec.supply()&&spec.tier()<=tier || s.is(ic("single_use_battery")) || s.is(Items.REDSTONE)&&acceptsDust();
        }
        if(slot>=UPGRADE&&slot<UPGRADE+upgrades)return validUpgrade(s);
        if(id.equals("rt_generator"))return slot<6&&s.is(ic("rtg_pellet"));
        if(slot==FLUID&&!tanks.isEmpty())return Vessels.contains(s,tank(0)::accepts)||
            tank(0).output&&Vessels.refillable(s,tank(0).fluid());
        if(slot==CAN&&tanks.size()>1)return Vessels.refillable(s,tank(1).fluid());
        if(slot>=OUT&&slot<UPGRADE||slot==FILLED||slot==EMPTY)return false;
        return switch(id){
            case "generator"->slot==INPUT&&burnValue(s)>0&&Stacks.volume(s)==0;
            case "geothermal_generator","semifluid_generator"->slot==INPUT&&Vessels.contains(s,tank(0)::accepts);
            case "water_generator"->slot==INPUT&&Stacks.fluid(s).equals("minecraft:water")&&Stacks.volume(s)>=1000;
            case "iron_furnace"->slot==FUEL?burnValue(s)>0:slot==INPUT&&isIngredient(s);
            case "induction_furnace"->slot<2&&isIngredient(s);
            case "block_cutter"->slot==BLADE?Stacks.path(s).endsWith("_block_cutting_blade"):slot==INPUT&&isIngredient(s);
            case "canner","solid_canner","fluid_bottler"->slot<2;
            case "pump"->slot==INPUT&&Vessels.refillable(s,tank(0).fluid());
            case "blast_furnace"->slot==INPUT&&isIngredient(s);
            case "matter_generator","mass_fabricator"->slot==INPUT&&(s.is(ic("scrap"))||s.is(ic("scrap_box")));
            default->slot==INPUT&&profile!=null&&isIngredient(s);
        };
    }
    boolean validUpgrade(ItemStack stack){return Upgrade.accepts(id,stack);}
    private boolean acceptsDust(){return !storage&&!id.equals("miner")&&!id.equals("mass_fabricator")&&!id.equals("crop_harvester");}
    private void chargeSlots(ServerLevel world) {
        if(chargeSlot&&energy>0&&!getItem(CHARGE).isEmpty()) {
            int amount=Charge.insert(getItem(CHARGE),energy,storage?tier:1,false);
            if(amount>0){energy-=amount;active(world);}
        }
        if(!dischargeSlot||energy>=maxEnergy)return;
        var s=getItem(DISCHARGE);
        if(s.isEmpty())return;
        int n=s.is(Items.REDSTONE)&&acceptsDust()?800:s.is(ic("single_use_battery"))?1200:0;
        if(n>0) {
            putEnergy(n);s.shrink(1);active(world);
        } else {
            int taken=Charge.extract(s,maxEnergy-energy,tier,false,true);
            if(taken>0){energy+=taken;active(world);}
        }
    }
    private String recipeMode() {
        return id.equals("metal_former")?switch(mode){
            case 1->"metal_former_rolling";case 2->"metal_former_cutting";default->"metal_former_extruding";}:id;
    }
    Processing.Result recipe(ServerLevel world,int slot,String kind) {
        ItemStack in=getItem(slot);
        if(in.isEmpty())return null;
        if(recipes==null)recipes=new Processing();
        return recipes.lookup(world,kind,in);
    }
    private int hardness(){return bladeStrength(getItem(BLADE));}
    static int bladeStrength(ItemStack blade){return switch(Stacks.id(blade)){
        case "ic2:iron_block_cutting_blade"->3;case "ic2:steel_block_cutting_blade"->6;case "ic2:diamond_block_cutting_blade"->9;default->0;};}
    private Processing.Result valid(ServerLevel world,boolean checkHeat) {
        var r=recipe(world,INPUT,recipeMode());
        if(r==null||r.heat()>heat&&checkHeat||r.hardness()>hardness()||r.fluid()>0&&(tanks.isEmpty()||tank(0).amount()<r.fluid()))return null;
        if(r.products().size()>profile.outputs&&id.equals("compressor")) {
            if(!output(OUT,1,List.of(r.product()),false)||!output(EMPTY,1,r.products().subList(1,r.products().size()),false))return null;
        } else if(!output(OUT,profile.outputs,r.products(),false))return null;
        return r;
    }
    private boolean process(ServerLevel world) {
        // Still revalidate a job already in progress: removing its input must reset it.
        if(progress==0&&energy<demand)return false;
        if(id.equals("compressor")&&getItem(INPUT).isEmpty())return Pump.snow(world,this);
        var r=valid(world,true);
        if(r==null){progress=0;return false;}
        if(!useEnergy(demand))return false;
        if(++progress>=duration) {
            progress=0;
            for(int i=0;i<operations&&r!=null;i++) {
                if(!id.equals("recycler")||world.getRandom().nextInt(8)==0) {
                    if(id.equals("compressor")&&r.products().size()>1) {
                        output(OUT,1,List.of(r.product()),true);output(EMPTY,1,r.products().subList(1,r.products().size()),true);
                    } else output(OUT,profile.outputs,r.products(),true);
                }
                getItem(INPUT).shrink(r.cost());
                if(r.fluid()>0)tank(0).drain(r.fluid(),true);
                if(smelts!=null)smelts.record(r);
                if(i+1<operations)r=valid(world,true);
            }
            setChanged();
        }
        return true;
    }
    private boolean centrifuge(ServerLevel world) {
        boolean on=process(world);
        var r=valid(world,false);
        boolean redstone=powered();
        targetHeat=redstone?5000:r==null?0:Math.min(5000,r.heat());
        if(!redstone&&r!=null&&heat>targetHeat)heat=targetHeat;
        if(targetHeat>0&&heat<=targetHeat&&useEnergy(1)){heat++;active(world);}
        else heat=Math.max(0,heat-1);
        return on;
    }
    private boolean ironFurnace(ServerLevel world){
        var r=recipe(world,INPUT,id);
        boolean can=r!=null&&output(OUT,1,r.products(),false);
        if(burn<=0&&can)burn=totalBurn=consumeFuel(FUEL,true);
        if(burn>0&&can) {
            if(++progress>=duration){
                output(OUT,1,r.products(),true);smelts.record(r);getItem(INPUT).shrink(1);progress=0;setChanged();
            }
        } else progress=0;
        if(burn>0){burn--;return true;}
        return false;
    }
    private boolean induction(ServerLevel world){
        boolean can=false;targetHeat=10000;
        boolean complete=progress>=duration;
        for(int i=0;i<2;i++){
            var r=recipe(world,i,id);
            if(r==null||!output(OUT+i,1,r.products(),complete))continue;
            if(complete){
                getItem(i).shrink(1);smelts.record(r);setChanged();
                r=recipe(world,i,id);
                if(r==null||!output(OUT+i,1,r.products(),false))continue;
            }
            can=true;
        }
        if(complete||!can)progress=0;
        boolean heating=energy>0&&(can||powered())&&useEnergy(1);
        heat=heating?Math.min(10000,heat+1):Math.max(0,heat-4);
        if(can&&useEnergy(15)){progress+=heat/30;return true;}
        return heating;
    }
    private boolean store(ServerLevel world) {
        int packet=EnergyGrid.power(tier);
        if(chargingPad) {
            boolean on=running();
            if(world.getGameTime()%2==0){
                on=false;
                if(energy>0)for(var player:world.getEntitiesOfClass(Player.class,new AABB(worldPosition))){
                    if(player.isSpectator())continue;
                    for(var slot:net.minecraft.world.entity.EquipmentSlot.values())if(slot.isArmor()){
                        if(player.getItemBySlot(slot).getItem() instanceof TestMeter)continue;
                        int n=Charge.insert(player.getItemBySlot(slot),Math.min(energy,packet*2),tier,true);
                        if(n>0){energy-=n;on=true;}
                    }
                    for(var stack:player.getInventory().getNonEquipmentItems()){
                        if(stack.getItem() instanceof TestMeter)continue;
                        int n=Charge.insert(stack,Math.min(energy,packet*2),tier,true);
                        if(n>0){energy-=n;on=true;}
                    }
                }
                setSignal(on==(mode==0)?15:0);
            }
            return on;
        }
        boolean redstone=switch(mode){
            case 1->energy>=maxEnergy-packet*20;
            case 2->energy>packet&&energy<maxEnergy-packet;
            case 3->energy<maxEnergy-packet;
            case 4->energy<packet;
            default->false;
        };
        setSignal(redstone?15:0);
        return false;
    }
    private void updateTransformer() {
        boolean up=mode==2||mode==0&&powered();
        if(up!=stepUp){
            stepUp=up;outputTier=baseTier+(up?1:0);tier=baseTier+(up?0:1);packets=up?1:4;
            EnergyGrid.invalidate(level,worldPosition);
        }
    }
    boolean enabled(){return true;}
    boolean accepts(Direction from){
        if(tier<=0||isRemoved())return false;
        if(storage)return from!=facing()&&(!chargingPad||from!=Direction.UP);
        if(transformer)return stepUp!=(from==facing());
        return true;
    }
    boolean sends(Direction side) {
        if(outputTier<=0||isRemoved())return false;
        if(storage)return facing()==side;
        if(transformer)return stepUp==(side==facing());
        return true;
    }
    int offer(){
        if(outputTier<=0)return 0;
        if(id.equals("creative_generator"))return 320;
        if(id.equals("nuclear_reactor")||id.equals("kinetic_generator")||id.equals("stirling_generator"))return produced;
        if(storage||transformer) {
            int packet=EnergyGrid.power(outputTier);
            if(energy<packet)return 0;
            if(storage&&!chargingPad&&(mode==5||mode==6&&energy<=maxEnergy-packet*20)&&powered())return 0;
        }
        return Math.min(energy,Math.clamp((long)EnergyGrid.power(outputTier)*packets,0,Integer.MAX_VALUE));
    }
    void debit(int amount,long time) {
        if(maxEnergy>0)takeEnergy(amount);
        if(sentTime!=time){sentTime=time;lastSent=0;}
        lastSent+=amount;
    }
    int receive(int amount,long time) {
        if(!enabled())return 0;
        int n=putEnergy(amount);
        if(receivedTime!=time){receivedTime=time;lastIn=0;}
        lastIn+=n;return n;
    }
    private int ambient;
    double freeOutput;
    @Override public void readings(Readings values){
        if(smelts!=null){
            double xp=smelts.expected();
            values.put(Readings.XP,(int)xp);
            values.putDouble(Readings.DETAIL,xp);
        }
        if(id.equals("solar_panel")||id.equals("wind_generator"))values.put(Readings.K,(int)(freeOutput*1000));
        if(id.equals("wind_generator"))values.put(Readings.L,aux2);
        if(id.equals("block_cutter")&&level instanceof ServerLevel world){
            var r=recipe(world,INPUT,recipeMode());
            values.put(Readings.K,r!=null&&r.hardness()>hardness());
        }
    }
    private boolean generate(ServerLevel world){
        produced=0;
        switch(id) {
            case "generator" -> {
                int rate=(int)Math.round(10*Balance.GENERATOR.get());
                if(rate>0&&burn<=0&&maxEnergy-energy>=rate)burn=totalBurn=consumeFuel(INPUT,false)/4;
                if(burn>0&&rate>0){burn--;produced=putEnergy(rate);return true;}
            }
            case "geothermal_generator" -> {
                int rate=(int)Math.round(20*Balance.GEOTHERMAL.get());
                if(rate>0&&maxEnergy-energy>=rate&&tank(0).amount()>=2){
                    tank(0).drain(2,true);produced=putEnergy(rate);
                }
                if(loadTank(INPUT,OUT,0))active(world);
            }
            case "semifluid_generator" -> {
                var t=tank(0);var fuel=Fuels.get(t.fluid());
                if(production<=0)production=32;
                if(fuel!=null&&burn<production&&maxEnergy-energy>=production){
                    int n=t.drain(Math.ceilDiv(fuel.euPerTick(),fuel.euPerMb()),true);
                    production=fuel.euPerTick();
                    burn+=n*fuel.euPerMb();totalBurn=Math.max(totalBurn,burn);
                }
                if(burn>=production&&maxEnergy-energy>=production){
                    burn-=production;produced=putEnergy(production);
                }
                if(loadTank(INPUT,OUT,0))active(world);
            }
            case "rt_generator" -> {
                int count=0;for(int i=0;i<6;i++)if(getItem(i).is(ic("rtg_pellet")))count++;
                if(count>0&&energy<maxEnergy)accumulate((1<<(count-1))*Balance.RTG.get());
            }
            case "solar_panel","wind_generator","water_generator"->{
                if(ambient++%128==0)refreshAmbient(world);
                double p=freeOutput;
                if(id.equals("water_generator")){
                    if(burn<=1500&&getItem(INPUT).getCount()==1&&canPlaceItem(INPUT,getItem(INPUT))){
                        var in=getItem(INPUT);var empty=Stacks.emptied(in);
                        setItem(INPUT,empty);burn+=500;totalBurn=2000;
                        production=empty.isEmpty()?2:1;
                    }
                    if(burn>0){p=production;burn--;active(world);}
                }
                if(energy<maxEnergy&&p>0){
                    accumulate(p);
                    return true;
                }
            }
            default -> {return false;}
        }
        return produced>0;
    }
    private void accumulate(double amount){
        fraction+=amount;
        int whole=(int)fraction;fraction-=whole;
        produced=putEnergy(whole);changed();
    }
    private void refreshAmbient(ServerLevel world){
        if(id.equals("solar_panel"))freeOutput=Environment.sunlight(world,worldPosition.above())*Balance.SOLAR.get();
        else if(id.equals("water_generator")){
            int n=0;
            for(var p:BlockPos.betweenClosed(worldPosition.offset(-1,-1,-1),worldPosition.offset(1,1,1)))
                if(world.isLoaded(p)&&world.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER))n++;
            aux=n;freeOutput=Math.round(n*Balance.WATER.get())/100.0;
        } else {
            if((ambient-1)%1024==0){
                int n=-1;
                for(var p:BlockPos.betweenClosed(worldPosition.offset(-4,-2,-4),worldPosition.offset(4,4,4)))
                    if(world.isLoaded(p)&&!world.isEmptyBlock(p))n++;
                aux=Math.max(0,n);
            }
            double wind=Environment.wind(world,worldPosition.getY())*(1-aux/567.0);
            aux2=(int)Math.round(Math.max(0,wind/54-1)*1000);
            freeOutput=wind*0.1*Balance.WIND.get();
        }
    }
    private boolean distill(ServerLevel world){
        boolean moved=loadTank(FLUID,EMPTY,0);
        if(ambient==0){
            duration=Environment.distillationPeriod(world,worldPosition);
            ambient=1+Math.floorMod(worldPosition.hashCode(),duration);
            freeOutput=Environment.sunlight(world,worldPosition.above());
        }
        boolean cycle=--ambient==0;
        if(cycle){
            duration=Environment.distillationPeriod(world,worldPosition);
            ambient=duration;
            freeOutput=Environment.sunlight(world,worldPosition.above());
        }
        boolean working=freeOutput>0.5&&tank(0).amount()>0&&tank(1).space()>0;
        if(cycle&&working){
            tank(0).drain(1,true);
            tank(1).fill("ic2:distilled_water",1,true);
        }
        if(unloadTank(CAN,FILLED,1)||moved)active(world);
        if(working)renew(world);
        return false;
    }
    boolean perform(ServerLevel world) {
        if(transformer){updateTransformer();return stepUp;}
        if(storage)return store(world);
        if(source)return generate(world);
        if(inventoryOnly)return false;
        return switch(id){
            case "iron_furnace"->ironFurnace(world);
            case "induction_furnace"->induction(world);
            case "thermal_centrifuge"->centrifuge(world);
            case "ore_washing_plant"->{boolean on=process(world);if(loadTank(FLUID,EMPTY,0))active(world);yield on;}
            case "solar_distiller"->distill(world);
            default->profile!=null&&process(world);
        };
    }
    @Override protected boolean work(ServerLevel world) {
        if(upgrades>0&&changedUpgrades!=upgradeHash())recalculate();
        if(enabled())chargeSlots(world);
        int wasProgress=progress;
        boolean running=perform(world);
        if(!running&&wasProgress>0&&running()&&switch(id){
            case "macerator","extractor","compressor","recycler"->true;
            default->false;
        })FactorySounds.play(world,worldPosition,"interruptone");
        if(running&&!transformer)active(world);
        if(transfers!=null&&!isRemoved()){
            transferring=true;
            if(id.equals("item_buffer")&&transfers[0]!=null&&transfers[1]!=null){
                if(transfers[aux&1].apply(this,world))active(world);
                aux^=1;
            }else for(var op:transfers)if(op!=null&&op.apply(this,world))active(world);
            transferring=false;
        }
        if(!isRemoved()&&outputTier>0&&offer()>0){
            if(grid==null)grid=new EnergyGrid(world);
            grid.emit(world,this);
        }
        return running;
    }
    void collectExperience(Player p){
        if(smelts==null||!(level instanceof ServerLevel world)||smelts.expected()<=0)return;
        int xp=smelts.take(world);
        setChanged();
        if(xp>0)p.giveExperiencePoints(xp);
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        super.preRemoveSideEffects(pos,state);
        if(smelts!=null&&level instanceof ServerLevel world){
            int xp=smelts.take(world);
            if(xp>0)ExperienceOrb.award(world,Vec3.atCenterOf(pos),xp);
        }
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        if(smelts!=null)smelts.load(in);
        production=in.getIntOr("Production",0);produced=in.getIntOr("Output",0);
        fraction=in.getDoubleOr("Fraction",0);aux=in.getIntOr("Aux",0);aux2=in.getIntOr("Aux2",0);
        milliEU=Math.clamp(in.getIntOr("MilliEU",0),0,999);
        if(upgrades>0){int saved=progress;recalculate();progress=saved;}
        energy=Math.clamp(energy,0,maxEnergy);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        if(smelts!=null)smelts.save(out);
        out.putInt("Production",production);out.putInt("Output",produced);
        out.putDouble("Fraction",fraction);out.putInt("Aux",aux);out.putInt("Aux2",aux2);
        if(milliEU!=0)out.putInt("MilliEU",milliEU);
    }
}
