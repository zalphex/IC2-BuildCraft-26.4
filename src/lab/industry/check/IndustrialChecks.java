package industry.check;

import industry.ic2.*;
import static industry.ic2.Stacks.*;
import static industry.ic2.IndustrialMachine.*;
import static industry.check.IndustrialChecks.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import java.util.function.Consumer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class IndustrialChecks {
    public static void register(IEventBus bus){
        if(IndustrialChecks.class.getResource("/factorychecks-fluids.tsv")!=null)
            FluidCatalog.register("factorychecks",IndustrialChecks.class,bus,new LinkedHashMap<>());
        if(IndustrialChecks.class.getResource("/interop.flag")!=null){
            var other=DeferredRegister.createItems("factorychecks");
            for(var id:List.of("foreign_tin","control_board","logic_board","cassiterite","fresh_alloy"))other.registerItem(id,Item::new);
            other.register(bus);
        }
        DeferredRegister<Consumer<GameTestHelper>> tests=DeferredRegister.create(Registries.TEST_FUNCTION,"factorychecks");
        tests.register("working_chunks",()->ChunkChecks::run);
        tests.register("wire_loss",()->IndustrialChecks::loss);
        tests.register("voltage",()->IndustrialChecks::transformer);
        tests.register("overload",()->IndustrialChecks::overload);
        tests.register("cell_charge",()->IndustrialChecks::charges);
        tests.register("milling",()->IndustrialChecks::milling);
        tests.register("washing",()->IndustrialChecks::washing);
        tests.register("overclocking",()->IndustrialChecks::upgrades);
        tests.register("heat_and_eu",()->IndustrialChecks::smelting);
        tests.register("furnace_experience",()->FurnaceExperienceChecks::run);
        tests.register("geothermal",()->IndustrialChecks::geothermal);
        tests.register("rod_pulses",()->ReactorChecks::pulses);
        tests.register("reactor_ports",()->ReactorAccessChecks::ports);
        tests.register("reactor_closed_ports",()->ReactorAccessChecks::shell);
        tests.register("reactor_indicators",()->ReactorAccessChecks::indicators);
        tests.register("reactor_injector_feed",()->ReactorAccessChecks::injector);
        tests.register("cooling",()->ReactorChecks::cooling);
        tests.register("coolant",()->ReactorChecks::fluid);
        tests.register("lithium",()->ReactorChecks::lithium);
        tests.register("rods_and_cans",()->CannerChecks::solid);
        tests.register("enrich",()->CannerChecks::liquid);
        tests.register("bottler",()->CannerChecks::bottler);
        tests.register("injector",()->CannerChecks::injector);
        tests.register("steel",()->HeatChecks::steel);
        tests.register("ferment",()->HeatChecks::ferment);
        tests.register("heat_conversion",()->HeatChecks::conversion);
        tests.register("heat_exchanger",()->HeatChecks::exchange);
        tests.register("solid_heat",()->HeatChecks::solids);
        tests.register("boiling",()->SteamChecks::boiler);
        tests.register("pressure",()->SteamChecks::pressure);
        tests.register("steam_loop",()->SteamChecks::steam);
        tests.register("condenser",()->SteamChecks::condenser);
        tests.register("kinetic_stirling",()->SteamChecks::stirling);
        tests.register("rotor_space",()->HeatChecks::rotors);
        tests.register("manual_kinetic",()->HeatChecks::manual);
        tests.register("transport_nested",()->TransferChecks::nested);
        tests.register("transport_cells",()->TransferChecks::cells);
        tests.register("transport_source",()->TransferChecks::source);
        tests.register("transport_slots",()->TransferChecks::slots);
        tests.register("ic_pipe",()->FluidPipeChecks::network);
        tests.register("distribution",()->FluidPipeChecks::split);
        tests.register("priority",()->FluidPipeChecks::weighted);
        tests.register("regulation",()->FluidPipeChecks::regulator);
        tests.register("powered_loader",()->FluidPipeChecks::selectedChunks);
        tests.register("sorter",()->RouterChecks::sort);
        tests.register("atomic_lots",()->RouterChecks::full);
        tests.register("item_priority",()->RouterChecks::priority);
        tests.register("auto_upgrade",()->RouterChecks::upgrade);
        tests.register("auto_liquid",()->RouterChecks::fluids);
        tests.register("electrolysis",()->MiningChecks::electrolysis);
        tests.register("tank_pump",()->MiningChecks::pump);
        tests.register("snow",()->MiningChecks::snow);
        tests.register("shaft",()->MiningChecks::shaft);
        tests.register("ore_branch",()->MiningChecks::branch);
        tests.register("miner_water",()->MiningChecks::wet);
        tests.register("adv_mine",()->MiningChecks::advanced);
        tests.register("coke_kiln",()->KilnChecks::structure);
        tests.register("uu_graph",()->MatterIndexChecks::values);
        tests.register("full_scan",()->MatterChecks::scan);
        tests.register("crystal_memory",()->MatterChecks::disk);
        tests.register("solid_matter",()->MatterChecks::solid);
        tests.register("amplified",()->MatterChecks::amplified);
        tests.register("workbench",()->CraftChecks::tools);
        tests.register("batch_crafter",()->CraftChecks::batch);
        tests.register("balance",()->CraftChecks::balance);
        tests.register("assembly",()->CraftChecks::uu);
        tests.register("teleport",()->FieldChecks::link);
        tests.register("teleporter_links",()->TeleporterLinkChecks::links);
        tests.register("lamp",()->FieldChecks::lamp);
        tests.register("coil",()->FieldChecks::coil);
        tests.register("trade_items",()->TradeChecks::trade);
        tests.register("private_stock",()->TradeChecks::safe);
        tests.register("trade_energy",()->TradeChecks::energy);
        tests.register("itnt",()->BlastChecks::tnt);
        tests.register("disarm",()->BlastChecks::defuse);
        tests.register("dynamite",()->BlastChecks::remote);
        tests.register("radiation",()->BlastChecks::radiation);
        tests.register("brew_beer",()->BrewChecks::beer);
        tests.register("brew_rum",()->BrewChecks::rum);
        tests.register("drink_coffee",()->BrewChecks::coffee);
        tests.register("terraform_ground",()->TerrainChecks::soil);
        tests.register("terraform_mushroom",()->TerrainChecks::fungus);
        tests.register("terraform_charge",()->TerrainChecks::drain);
        tests.register("crop_seed_genetics",()->CropChecks::seeds);
        tests.register("cropmatron",()->CropChecks::monitor);
        tests.register("crop_collect",()->CropChecks::harvester);
        tests.register("crop_redwheat",()->CropChecks::redstone);
        tests.register("crop_irrigation",()->OrchardChecks::irrigation);
        tests.register("crop_metal",()->CropChecks::metal);
        tests.register("crop_spread",()->CropChecks::reproduction);
        tests.register("scaffold_loads",()->FrameChecks::structure);
        tests.register("foam_curing",()->FrameChecks::spray);
        tests.register("foam_cable",()->FrameChecks::coat);
        tests.register("fluid_tools",()->FrameChecks::tools);
        tests.register("rubber_support",()->FrameChecks::bridge);
        tests.register("tool_wrench",()->ToolChecks::wrench);
        tests.register("tool_disassembly",()->ToolChecks::harvest);
        tests.register("portable_inventory",()->ToolChecks::move);
        tests.register("painter_automatic",()->ToolChecks::painter);
        tests.register("menu_panels",()->MenuChecks::panels);
        tests.register("menu_data",()->MenuChecks::data);
        tests.register("menu_ghost",()->MenuChecks::ghosts);
        tests.register("menu_privacy",()->MenuChecks::privateSlots);
        tests.register("menu_bench",()->MenuChecks::bench);
        tests.register("menu_box",()->MenuChecks::box);
        tests.register("rubber_grass",()->TerrainChecks::sapling);
        tests.register("portable_case",()->HandChecks::tools);
        tests.register("portable_seed",()->HandChecks::seed);
        tests.register("portable_meter",()->HandChecks::meter);
        tests.register("portable_filter",()->HandChecks::filters);
        tests.register("portable_scan",()->HandChecks::scan);
        tests.register("jetpacks",()->SuitChecks::jets);
        tests.register("armor_damage",()->SuitChecks::damages);
        tests.register("visor_food",()->SuitChecks::head);
        tests.register("hazmat_air",()->SuitChecks::gas);
        tests.register("armor_charging",()->SuitChecks::deep);
        tests.register("laser_glass",()->LaserChecks::glass);
        tests.register("laser_low",()->LaserChecks::low);
        tests.register("laser_water",()->LaserChecks::water);
        tests.register("laser_level",()->LaserChecks::level);
        tests.register("laser_smelt",()->LaserChecks::smelt);
        tests.register("laser_scatter",()->LaserChecks::scatter);
        tests.register("laser_wide",()->LaserChecks::wide);
        tests.register("laser_blast",()->LaserChecks::blast);
        tests.register("powered_drills",()->PowerToolChecks::drills);
        tests.register("powered_saber",()->PowerToolChecks::blade);
        tests.register("powered_shears",()->PowerToolChecks::shears);
        tests.register("powered_hoe",()->PowerToolChecks::till);
        tests.register("upgrade_store",()->VehicleChecks::kit);
        tests.register("boat_fluids",()->VehicleChecks::boats);
        tests.register("boat_break",()->VehicleChecks::landing);
        tests.register("printed_wall",()->SurfaceChecks::print);
        tests.register("printed_cable",()->SurfaceChecks::cable);
        tests.register("pipe_spill",()->MiscChecks::spill);
        tests.register("test_tools",()->MiscChecks::utility);
        tests.register("vanilla_copper",()->OreChecks::copper);
        tests.register("deep_ores",()->OreChecks::rock);
        tests.register("daylight",()->GenerationChecks::nature);
        tests.register("generation_fuels",()->GenerationChecks::fuel);
        tests.register("higher_transformers",()->GenerationChecks::creative);
        tests.register("induction_heat",()->GenerationChecks::induction);
        tests.register("thermal_separation",()->GenerationChecks::thermal);
        tests.register("charging_pads",()->PowerStationChecks::pad);
        tests.register("container_sizes",()->PowerStationChecks::safeTransport);
        tests.register("redstone_injector",()->PowerStationChecks::condensator);
        tests.register("iridium_value",()->PowerStationChecks::iridium);
        tests.register("ignition",()->BlastChecks::arrows);
        tests.register("energy_network_cache",()->GridChecks::routes);
        tests.register("ic_unsided_prices",()->PortChecks::pricing);
        tests.register("ic_unsided_faces",()->PortChecks::faces);
        tests.register("ic_advanced_miner_remote",()->PortChecks::remoteMiner);
        tests.register("ic_isolated_uu_scan",()->SurveyCommandChecks::survey);
        tests.register("ic_fuel_values",()->FuelChecks::values);
        tests.register("ic_fuel_burning",()->FuelChecks::fires);
        tests.register("tuned_values",()->TunedChecks::balance);
        tests.register("tuned_conversion",()->TunedChecks::conversions);
        tests.register("tuned_biogas",()->TunedChecks::liquids);
        tests.register("tuned_steam",()->TunedChecks::steam);
        tests.register("tuned_rules",()->TunedChecks::rules);
        tests.register("tuned_grid",()->TunedChecks::loss);
        tests.register("ic_lift",()->LiftChecks::shaft);
        tests.register("ic_reactor_attachment",()->ReactorChecks::chamber);
        tests.register("ic_materials",()->InteractionChecks::materials);
        tests.register("ic_cutters",()->InteractionChecks::wrap);
        tests.register("ic_dispense",()->InteractionChecks::dispenser);
        tests.register("ic_hotbar_manual",()->ChargeChecks::click);
        tests.register("ic_hotbar_auto",()->ChargeChecks::auto);
        tests.register("ic_bottler_partial",()->VesselChecks::partial);
        tests.register("ic_canner_remainder",()->VesselChecks::enrichment);
        tests.register("ic_loot_chests",()->LootChecks::chests);
        tests.register("ic_seasons",()->SeasonChecks::windows);
        tests.register("classic_machines",()->ClassicChecks::layout);
        tests.register("classic_uu",()->ClassicChecks::uu);
        tests.register("classic_fluid_cells",()->ClassicDevices::cells);
        tests.register("classic_care",()->ClassicDevices::farm);
        tests.register("classic_storage",()->ClassicDevices::electrolysis);
        tests.register("classic_rations",()->ClassicDevices::stock);
        tests.register("classic_mixture",()->ClassicDevices::fuel);
        tests.register("classic_sprayer",()->ClassicDevices::foam);
        tests.register("classic_amplifier",()->ClassicDevices::mass);
        tests.register("classic_isotopes",()->ClassicDevices::isotopes);
        tests.register("classic_panels",()->MenuChecks::panels);
        tests.register("recipe_audit",()->RecipeAudit::recipes);
        tests.register("classic_audit",()->RecipeAudit::recipes);
        tests.register("rubber_furnaces",()->FuelChecks::rubber);
        tests.register("liquid_ingredients",()->RecipeAudit::fluids);
        tests.register("classic_furnaces",()->FuelChecks::rubber);
        tests.register("classic_fluids",()->RecipeAudit::fluids);
        tests.register("viewer_transfer",()->ViewerChecks::choose);
        tests.register("viewer_examples",()->ViewerChecks::examples);
        tests.register("classic_examples",()->ViewerChecks::examples);
        tests.register("ore_distributions",()->DepositChecks::distribution);
        tests.register("ore_features",()->DepositChecks::nativeFeatures);
        tests.register("ore_tuned",()->DepositChecks::options);
        tests.register("foreign_aliases",()->DictionaryChecks::aliases);
        tests.register("foreign_recipes",()->DictionaryChecks::recipes);
        tests.register("ic_bucket_handler",()->TransferChecks::handheld);
        tests.register("armor_pack",()->SuitChecks::mounted);
        tests.register("ic2_recipe_sync",()->RecipeWireChecks::industrial);
        tests.register("classic_recipe_sync",()->RecipeWireChecks::industrial);
        tests.register("entity_catalog",()->EntityChecks::types);
        tests.register("entity_lava",()->EntityChecks::lava);
        tests.register("entity_particle",()->EntityChecks::particle);
        tests.register("hull_seats",()->EntityChecks::passenger);
        tests.register("tools_enchantment_rules",()->EnchantmentChecks::tables);
        tests.register("filter_variants",()->VariantChecks::blocks);
        tests.register("filter_comparisons",()->VariantChecks::options);
        tests.register("cold_square",()->ColdSquare::load);
        tests.register("rubber_meal",()->TreeChecks::grow);
        tests.register("rubber_day",()->TreeChecks::sunlight);
        tests.register("rubber_knot",()->TreeChecks::fire);
        tests.register("rubber_drops",()->TreeChecks::drops);
        tests.register("rubber_taps",()->TreeChecks::tap);
        tests.register("crop_equipment",()->OrchardChecks::armor);
        tests.register("crop_bite",()->OrchardChecks::unprotected);
        tests.register("crop_batpack",()->OrchardChecks::protectedPlayer);
        tests.register("inventory_limits",()->InventoryChecks::stackSizes);
        tests.register("inventory_food",()->InventoryChecks::food);
        tests.register("inventory_scrap",()->InventoryChecks::boxes);
        tests.register("strength_blocks",()->StrengthChecks::legacy);
        tests.register("strength_cover",()->StrengthChecks::cable);
        tests.register("door_double",()->StrengthChecks::door);
        tests.register("ic2_catalogue_descriptions",()->DescriptionChecks::describe);
        tests.register(bus);
    }
    static IndustrialMachine put(GameTestHelper h,int x,int y,int z,String id){
        return put(h,x,y,z,id,null);
    }
    static IndustrialMachine put(GameTestHelper h,int x,int y,int z,String id,Direction face){
        var block=BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id.indexOf(':')<0?"ic2:"+id:id)).orElseThrow().defaultBlockState();
        var pos=new BlockPos(x,y,z);
        h.setBlock(pos,face==null?block:block.setValue(BlockStateProperties.FACING,face));
        return block.hasBlockEntity()?h.getBlockEntity(pos,IndustrialMachine.class):null;
    }
    static ItemStack stack(String name,int count){return of(name.indexOf(':')<0?"ic2:"+name:name,count);}
    static ItemStack stack(String name){return stack(name,1);}
    static void expect(GameTestHelper h,Machine m,int slot,String id,int count){
        var item=m.getItem(slot);
        h.assertTrue(item.getCount()==count&&(count==0||item.is(stack(id).getItem())),
            m.id+" slot "+slot+" should be "+id+" * "+count+", got "+item);
    }
    static IndustrialMachine copy(GameTestHelper h,IndustrialMachine m){
        var reg=h.getLevel().registryAccess();
        var data=m.saveCustomOnly(reg);
        var copy=(IndustrialMachine)m.getType().create(m.getBlockPos(),m.getBlockState());
        copy.loadCustomOnly(TagValueInput.create(ProblemReporter.DISCARDING,reg,data));
        return copy;
    }
    static void loss(GameTestHelper h) {
        var a=put(h,1,1,2,"batbox",Direction.EAST);
        for(int x=2;x<7;x++)put(h,x,1,2,"copper_cable");
        var b=put(h,7,1,2,"batbox",Direction.EAST);
        a.putEnergy(320);
        var c=put(h,1,1,5,"batbox",Direction.EAST);
        for(int x=2;x<6;x++)put(h,x,1,5,"copper_cable");
        var d=put(h,6,1,5,"batbox",Direction.EAST);
        c.putEnergy(320);
        h.runAfterDelay(13,()->{
            h.assertTrue(a.energy()==0&&b.energy()==310,"5 x 0.2 loss per packet: "+a.energy()+" / "+b.energy());
            h.assertTrue(c.energy()==0&&d.energy()==320,"4 x 0.2 loss should floor to zero: "+c.energy()+" / "+d.energy());
            b.putEnergy(32);
            h.setBlock(3,1,2,Blocks.AIR);
            a.putEnergy(32);
            h.runAfterDelay(3,()->{
                h.assertTrue(a.energy()==32&&b.energy()==342,"cut wire must invalidate routes");
                h.succeed();
            });
        });
    }
    static void transformer(GameTestHelper h) {
        var gen=put(h,1,1,1,"cesu",Direction.EAST);
        var t=put(h,2,1,1,"lv_transformer",Direction.WEST);
        var out=put(h,3,1,1,"batbox",Direction.EAST);
        gen.putEnergy(128);
        var low=put(h,1,1,5,"batbox",Direction.EAST);
        var t2=put(h,2,1,5,"lv_transformer",Direction.EAST);
        t2.action(3,null);
        var high=put(h,3,1,5,"cesu",Direction.EAST);
        h.runAfterDelay(3,()->{
            h.assertTrue(t.energy()==0&&out.energy()==128&&out.tier()==1,"4x32 EU down");
            low.putEnergy(128);
        });
        h.runAfterDelay(12,()->{
            h.assertTrue(t2.energy()==0&&high.energy()==128&&t2.outputTier()==2,"1x128 EU up");
            h.succeed();
        });
    }
    static void overload(GameTestHelper h) {
        var src=put(h,1,1,1,"cesu",Direction.EAST);
        put(h,2,1,1,"tin_cable");
        var sink=put(h,3,1,1,"cesu",Direction.EAST);
        src.putEnergy(128);
        var other=put(h,4,2,7,"cesu",Direction.EAST);
        put(h,5,2,7,"copper_cable");
        var fragile=put(h,6,2,7,"macerator");
        other.putEnergy(128);
        h.runAfterDelay(4,()->{
            h.assertTrue(h.getBlockState(new BlockPos(2,1,1)).isAir()&&!sink.isRemoved(),"tin conductor failure");
            h.assertTrue(fragile.isRemoved(),"tier 1 machine must not accept 128 EU packet intact");
            h.succeed();
        });
    }
    static void charges(GameTestHelper h){
        var box=put(h,1,1,1,"batbox");
        var battery=stack("re_battery");
        Charge.set(battery,2700);
        box.setItem(DISCHARGE,battery);
        var higher=stack("energy_crystal");
        h.assertTrue(!box.canPlaceItem(DISCHARGE,higher),"tier mismatch");
        h.runAfterDelay(32,()->{
            h.assertTrue(box.energy()==2700&&Charge.get(box.getItem(DISCHARGE))==0,"battery discharge "+box.energy());
            box.setItem(CHARGE,stack("drill"));
            h.runAfterDelay(30,()->{
                h.assertTrue(box.energy()==0&&Charge.get(box.getItem(CHARGE))==2700,"charge exact "+box.energy());
                h.assertTrue(Charge.get(copy(h,box).getItem(CHARGE))==2700,"charged tool serialization");
                h.succeed();
            });
        });
    }
    static void milling(GameTestHelper h){
        var gen=put(h,2,1,1,"generator");
        put(h,3,1,1,"copper_cable");
        var mac=put(h,4,1,1,"macerator");
        mac.setItem(INPUT,new ItemStack(Items.RAW_IRON));
        gen.setItem(INPUT,new ItemStack(Items.COAL));
        h.runAfterDelay(125,()->{
            h.assertTrue(mac.progress()>=120&&mac.progress()<=126,"milling progress "+mac.progress());
            h.assertTrue(mac.getItem(OUT).isEmpty()&&gen.fuelMax()==400,"400 ticks per coal, 300 ticks per ore "+gen.fuelMax());
            var clone=copy(h,mac);
            h.assertTrue(clone.progress()==mac.progress()&&clone.energy()==mac.energy(),"save mill");
        });
        h.runAfterDelay(405,()->{
            expect(h,mac,OUT,"crushed_iron",2);
            expect(h,mac,INPUT,"",0);
            h.assertTrue(mac.energy()+gen.energy()==3400,"4000 - 600 EU conservation: "+mac.energy()+"+"+gen.energy());
            h.succeed();
        });
    }
    static void washing(GameTestHelper h){
        var wash=put(h,1,1,2,"ore_washing_plant");
        wash.setItem(INPUT,stack("crushed_iron",2));
        wash.setItem(FLUID,new ItemStack(Items.WATER_BUCKET));
        wash.putEnergy(16000);
        wash.setItem(OUT+2,new ItemStack(Items.COBBLESTONE));
        h.runAfterDelay(10,()->{
            h.assertTrue(wash.water()==1000&&wash.progress()==0&&wash.energy()==16000,"all 3 outputs required");
            expect(h,wash,EMPTY,"minecraft:bucket",1);
            wash.setItem(OUT+2,ItemStack.EMPTY);
        });
        h.runAfterDelay(513,()->{
            expect(h,wash,INPUT,"crushed_iron",1);
            expect(h,wash,OUT,"purified_iron",1);
            expect(h,wash,OUT+1,"small_iron_dust",2);
            expect(h,wash,OUT+2,"stone_dust",1);
            h.assertTrue(wash.water()==0&&wash.energy()==8000,"consume 1B water + 8000 EU");
            h.succeed();
        });
    }
    static void upgrades(GameTestHelper h){
        var mac=put(h,2,1,2,"macerator");
        mac.setItem(UPGRADE,stack("overclocker_upgrade",2));
        mac.setItem(UPGRADE+1,stack("transformer_upgrade"));
        mac.setItem(UPGRADE+2,stack("energy_storage_upgrade"));
        mac.setItem(INPUT,new ItemStack(Items.RAW_IRON));
        mac.putEnergy(1200);
        h.runAfterDelay(3,()->{
            h.assertTrue(mac.tier()==2&&mac.duration()==147&&mac.consumption()==5&&mac.energyCapacity()==11335,
                "tier/duration/consumption/capacity "+mac.tier()+"/"+mac.duration()+"/"+mac.consumption()+"/"+mac.energyCapacity());
        });
        h.runAfterDelay(152,()->{
            h.assertTrue(mac.energy()==465,"5 x 147 EU consumed");
            expect(h,mac,OUT,"crushed_iron",2);
            h.succeed();
        });
    }
    static void smelting(GameTestHelper h){
        var iron=put(h,1,1,2,"iron_furnace");
        iron.setItem(INPUT,new ItemStack(Items.RAW_IRON));
        iron.setItem(FUEL,new ItemStack(Items.COAL));
        var eu=put(h,1,1,4,"electric_furnace");
        eu.setItem(INPUT,new ItemStack(Items.RAW_IRON));
        eu.putEnergy(600);
        h.runAfterDelay(104,()->{
            expect(h,eu,OUT,"minecraft:iron_ingot",1);
            h.assertTrue(eu.energy()==300&&iron.getItem(OUT).isEmpty(),"100 vs 160 ticks");
        });
        h.runAfterDelay(165,()->{
            expect(h,iron,OUT,"minecraft:iron_ingot",1);
            h.succeed();
        });
    }
    static void geothermal(GameTestHelper h){
        var m=put(h,1,1,1,"geothermal_generator");
        m.changeFluid(true,2500);
        m.setItem(INPUT,new ItemStack(Items.LAVA_BUCKET));
        h.runAfterDelay(124,()->{
            var rest=copy(h,m);
            h.assertTrue(rest.lava()==3260&&rest.energy()==2400,"save/load geo "+rest.lava()+" / "+rest.energy());
            expect(h,rest,OUT,"minecraft:bucket",1);
            h.succeed();
        });
    }
}
