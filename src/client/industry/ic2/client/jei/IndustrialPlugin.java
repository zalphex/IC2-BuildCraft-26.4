package industry.ic2.client.jei;

import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.*;
import mezz.jei.api.*;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import mezz.jei.api.registration.*;
import industry.ic2.*;
import industry.ic2.client.MachineScreen;
import industry.ic2.client.Panels;
import mezz.jei.api.gui.handlers.*;
import mezz.jei.api.recipe.types.IRecipeType;
import static industry.ic2.Stacks.*;

/** Only JEI loads this class. Neither dedicated servers nor the base client link the JEI API. */
@JeiPlugin
public final class IndustrialPlugin implements IModPlugin {
    private final Map<String,PlantCategory> categories=new LinkedHashMap<>();
    private static Component tr(String key,Object... args){return Component.translatable("ic2.jei."+key,args);}
    @Override public Identifier getPluginUid(){return Identifier.parse("ic2:machines");}
    private IRecipeType<?> destination(FactoryMenu menu){
        String name=menu.key.substring(4);
        int mode=menu.data.val(Readings.MODE);
        String id=switch(name){
            case "metal_former"->"metal_former_"+switch(mode){case 1->"rolling";case 2->"cutting";default->"extruding";};
            case "canner"->mode==3?"enrichment":"canning";
            case "classic_canner","solid_canner"->"canning";
            case "classic_electrolyzer"->"electrolyzer";
            default->name;
        };
        if(id.equals("electric_furnace")||id.equals("iron_furnace")||id.equals("induction_furnace"))return RecipeTypes.SMELTING;
        if(id.equals("batch_crafter"))return RecipeTypes.CRAFTING;
        var category=categories.get(id);
        return category==null?null:category.getRecipeType();
    }
    @Override public void registerGuiHandlers(IGuiHandlerRegistration r){
        r.addGuiContainerHandler(MachineScreen.class,new IGuiContainerHandler<MachineScreen>(){
            @Override public Collection<IGuiClickableArea> getGuiClickableAreas(MachineScreen screen,double x,double y){
                var menu=screen.getMenu();
                var type=destination(menu);
                if(type==null)return List.of();
                if(menu.key.equals("ic2:canner"))return List.of(IGuiClickableArea.createBasic(74,22,23,14,type));
                if(menu.key.equals("ic2:electrolyzer"))return List.of(IGuiClickableArea.createBasic(76,37,22,16,type));
                var areas=new ArrayList<IGuiClickableArea>();
                for(var element:menu.layout.draw()){
                    if(!element.kind().equals("gauge"))continue;
                    var rect=Panels.indicator(element);
                    if(rect==null)continue;
                    var target=element.key().startsWith("progress")||menu.key.equals("ic2:classic_electrolyzer")?type:
                        element.key().equals("fuel")?RecipeTypes.SMELTING_FUEL:null;
                    if(target!=null)areas.add(IGuiClickableArea.createBasic(rect.getX(),rect.getY(),rect.getWidth(),rect.getHeight(),target));
                }
                return areas;
            }
        });
    }
    @Override public void registerRecipeTransferHandlers(IRecipeTransferRegistration r){
        r.addRecipeTransferHandler(new BenchTransfers(r.getTransferHelper()),RecipeTypes.CRAFTING);
    }
    @Override public void registerItemSubtypes(ISubtypeRegistration r){
        r.registerSubtypeInterpreter(ic("fluid_cell"),(stack,ctx)->{
            String f=fluid(stack);return f.isEmpty()?null:f;
        });
        r.registerSubtypeInterpreter(ic("crop_seed_bag"),(stack,ctx)->{
            var seed=CropCard.Seed.from(stack);return seed==null?null:seed.card().name;
        });
    }
    private static final class Bench implements ICraftingCategoryExtension<AdvancedRecipe> {
        @Override public boolean isHandled(RecipeHolder<AdvancedRecipe> h){return !h.value().isSpecial();}
        @Override public void setRecipe(RecipeHolder<AdvancedRecipe> h,mezz.jei.api.gui.builder.IRecipeLayoutBuilder b,
                mezz.jei.api.gui.ingredient.ICraftingGridHelper helper,mezz.jei.api.recipe.IFocusGroup focus){
            if(isHandled(h))ICraftingCategoryExtension.super.setRecipe(h,b,helper,focus);
        }
        private RecipeDisplay display(RecipeHolder<AdvancedRecipe> h){return h.value().originalDisplays().getFirst();}
        @Override public int getWidth(RecipeHolder<AdvancedRecipe> h){
            return display(h) instanceof ShapedCraftingRecipeDisplay s?s.width():0;
        }
        @Override public int getHeight(RecipeHolder<AdvancedRecipe> h){
            return display(h) instanceof ShapedCraftingRecipeDisplay s?s.height():0;
        }
        @Override public List<SlotDisplay> getIngredients(RecipeHolder<AdvancedRecipe> h){
            var value=display(h);
            if(value instanceof ShapedCraftingRecipeDisplay s)return s.ingredients();
            return value instanceof ShapelessCraftingRecipeDisplay r?r.ingredients():List.of();
        }
    }
    @Override public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration r){
        r.getCraftingCategory().addExtension(AdvancedRecipe.class,new Bench());
    }
    private PlantCategory category(IRecipeCategoryRegistration r,String id,String machine,Component title){
        var category=new PlantCategory(r.getJeiHelpers().getGuiHelper(),"ic2:"+id,"ic2:"+machine,title);
        r.addRecipeCategories(category);categories.put(id,category);
        return category;
    }
    @Override public void registerCategories(IRecipeCategoryRegistration r){
        categories.clear();
        for(var key:ProcessRecipe.MACHINES){
            if(IC2Profile.classic()&&!List.of("compressor","extractor","macerator").contains(key))continue;
            if(key.startsWith("metal_former_"))category(r,key,"metal_former",tr(key));
            else category(r,key,key,null);
        }
        for(var key:List.of("scrap_box","recycler","electrolyzer"))category(r,key,key,null);
        if(IC2Profile.classic())category(r,"canning","canner",null);
        else{
            category(r,"canning","solid_canner",null).also("ic2:canner");
            category(r,"enrichment","canner",tr("enrichment"));
        }
    }
    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration r){
        for(var c:categories.values())c.bind(r);
        r.addCraftingStation(RecipeTypes.SMELTING,ic("iron_furnace"),ic("electric_furnace"),ic("induction_furnace"));
        r.addCraftingStation(RecipeTypes.SMELTING_FUEL,ic("iron_furnace"),ic("generator"),ic("solid_heat_generator"));
        r.addCraftingStation(RecipeTypes.CRAFTING,ic("industrial_workbench"),ic("batch_crafter"));
    }
    private static String timing(IndustrialMachine.Profile p){return p.demand()+" EU/t  ×  "+p.ticks()+" t   ·   "+p.demand()*p.ticks()+" EU";}
    private void machines(){
        var resolver=new Processing();
        var level=net.minecraft.client.Minecraft.getInstance().level;
        if(level==null)return;
        for(var holder:Processing.rows(ProductionRecipe.Client.current())){
            var rule=holder.value();
            String name=rule.machine();
            if(!categories.containsKey(name))continue;
            var choices=new ArrayList<>(rule.samples(level));
            choices.removeIf(s->!resolver.applies(name,s,rule));
            if(choices.isEmpty())continue;
            var plan=resolver.lookup(null,name,choices.getFirst());
            var id=holder.id().identifier();
            var page=categories.get(name).add(id.getNamespace()+"/"+id.getPath()).alternatives(choices);
            var params=IndustrialMachine.parameters(name.startsWith("metal_former_")?"metal_former":name);
            for(var stack:plan.products())page.output(stack.copy());
            if(params!=null)page.note(timing(params));
            if(name.equals("blast_furnace")){
                page.feed("ic2:air",plan.duration()*plan.fluid()).note(tr("blast",plan.duration()));
            }else if(plan.fluid()>0)page.feed("minecraft:water",plan.fluid()).title(tr("water",plan.fluid()));
            if(plan.heat()>0)page.title(tr("heat",plan.heat()));
            if(plan.hardness()>0){
                var blades=new ArrayList<ItemStack>();
                if(plan.hardness()<=3)blades.add(of("ic2:iron_block_cutting_blade"));
                if(plan.hardness()<=6)blades.add(of("ic2:steel_block_cutting_blade"));
                if(plan.hardness()<=9)blades.add(of("ic2:diamond_block_cutting_blade"));
                page.catalyst(blades).title(tr("blade",plan.hardness()));
            }
        }
    }
    private void canning(){
        boolean classic=IC2Profile.classic();
        var can=categories.get("canning");
        new TreeMap<>(Canner.foods()).forEach((food,n)->{
            int tins=Math.max(n,1);
            can.add(Identifier.parse(food).getPath()).input(food,Math.max(-n,1)).input("ic2:tin_can",tins)
                .output("ic2:filled_tin_can",tins).note(classic?"1 EU/t  ×  "+(50*tins)+" t":timing(IndustrialMachine.parameters("solid_canner")));
        });
        var electro=categories.get("electrolyzer");
        if(classic){
            for(var fuel:List.of("biofuel_cell","coalfuel_cell")){
                int value=(fuel.equals("coalfuel_cell")?2548:868)*6;
                var out=of("ic2:filled_fuel_can");update(out,t->t.putInt("value",value));
                can.add(fuel).input("ic2:empty_fuel_can",1).input("ic2:"+fuel,6).output(out)
                    .title(tr("fuel",value*2)).note("1 EU/t  ×  600 t");
            }
            ItemStack full=of("ic2:cf_pack");ClassicFoam.store(full,2);
            can.add("cf_pack").input("ic2:cf_pack",1).input("ic2:pellet",1).output(full).note("1 EU/t  ×  50 t");
            var boxes=List.of(of("ic2:batbox"),of("ic2:mfe"),of("ic2:mfsu"));
            electro.add("in").input("ic2:water_cell",1).catalyst(boxes).output("ic2:electrolyzed_water_cell",1).note("≥ 70%   ·   20 000 EU");
            electro.add("out").input("ic2:electrolyzed_water_cell",1).catalyst(boxes).output("ic2:water_cell",1).note("≤ 30%   ·   14 000 – 18 000 EU");
            return;
        }
        for(var fuel:List.of("uranium","mox"))can.add(fuel).input("ic2:fuel_rod",1).input("ic2:"+fuel,1)
            .output("ic2:"+fuel+"_fuel_rod",1).note(timing(IndustrialMachine.parameters("solid_canner")));
        if(Canner.oil())can.add("oil").input("ic2:fluid_cell",1).input("ic2:oil_berry",4)
            .output(Stacks.filled("buildcraft:oil",1000)).note(timing(IndustrialMachine.parameters("solid_canner")));
        var mix=categories.get("enrichment");
        var process=timing(IndustrialMachine.parameters("canner"));
        new TreeMap<>(Canner.enrichments()).forEach((key,liquid)->{
            int n=key.equals("ic2:lapis_dust")?8:1;
            mix.add(Identifier.parse(liquid).getPath()).input(key,n).feed("minecraft:water",key.equals("minecraft:stick")?6000:1000)
                .drain(liquid,1000).note(process);
        });
        mix.add("distilled").input("ic2:lapis_dust",1).feed("ic2:distilled_water",1000).drain("ic2:coolant",1000).note(process);
        electro.add("water").feed("minecraft:water",40).drain("ic2:hydrogen",26).drain("ic2:oxygen",13)
            .title(tr("electrodes")).note("32 EU/t  ×  200 t   ·   6 400 EU");
    }
    private void scrap(){
        var rows=Content.rows(Content.class,"ic2-scrap.tsv");
        float[] weights=new float[rows.size()];float total=0;
        for(int i=0;i<rows.size();i++){
            var row=rows.get(i);
            total+=weights[i]=row[0].equals("minecraft:wooden_hoe")?Seasonal.CURRENT.hoeWeight():Float.parseFloat(row[1]);
        }
        for(int i=0;i<rows.size();i++)categories.get("scrap_box").add(Integer.toString(i))
            .input("ic2:scrap_box",1).output(rows.get(i)[0],1).note(String.format(Locale.ROOT,"%.4f %%",100*weights[i]/total));
        var usable=new ArrayList<ItemStack>();
        for(var item:net.minecraft.core.registries.BuiltInRegistries.ITEM){
            if(item==Items.AIR)continue;
            var s=new ItemStack(item);
            if(Balance.recyclable(id(s))&&(!id(s).startsWith("ic2:")||IC2Profile.visible(path(s))))usable.add(s);
        }
        if(!usable.isEmpty())categories.get("recycler").add("scrap").alternatives(usable)
            .output("ic2:scrap",1).title(Component.literal("1 / 8   ·   12.5%")).note(timing(IndustrialMachine.parameters("recycler")));
    }
    @Override public void registerRecipes(IRecipeRegistration r){
        r.addRecipes(RecipeTypes.CRAFTING,RecipeExamples.all());
        machines();canning();scrap();
        for(var c:categories.values())c.publish(r);
    }
}
