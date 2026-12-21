package industry.buildcraft.client.jei;

import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import mezz.jei.api.*;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.registration.*;
import industry.buildcraft.*;
import industry.buildcraft.client.FactoryScreen;
import mezz.jei.api.gui.handlers.*;
import industry.ic2.FactoryMenu;
import industry.ic2.Stacks;
import industry.ic2.ProductionRecipe;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import mezz.jei.api.recipe.transfer.IRecipeTransferInfo;
import mezz.jei.api.recipe.types.IRecipeType;
import industry.ic2.client.jei.PlantCategory;
import industry.ic2.client.jei.PlantPage;
import static industry.buildcraft.BuildCraft.*;

@JeiPlugin
public final class BuildCraftPlugin implements IModPlugin {
    private final Map<String,PlantCategory> categories=new LinkedHashMap<>();
    @Override public Identifier getPluginUid(){return Identifier.parse("buildcraft:machines");}
    private static Component tr(String key,Object... values){return Component.translatable("buildcraft.jei."+key,values);}
    @Override public void registerGuiHandlers(IGuiHandlerRegistration r){
        r.addGuiContainerHandler(FactoryScreen.class,new IGuiContainerHandler<FactoryScreen>(){
            @Override public List<net.minecraft.client.renderer.Rect2i> getGuiExtraAreas(FactoryScreen screen){
                return screen.occupied();
            }
            @Override public Collection<IGuiClickableArea> getGuiClickableAreas(FactoryScreen screen,double x,double y){
                var menu=screen.getMenu();
                if(menu.key.equals("buildcraft:stirling_engine"))
                    return List.of(IGuiClickableArea.createBasic(80,24,16,16,RecipeTypes.SMELTING_FUEL));
                if(menu.key.equals("buildcraft:autoworkbench"))
                    return List.of(IGuiClickableArea.createBasic(90,47,23,10,RecipeTypes.CRAFTING));
                if(menu.key.equals("buildcraft:assembly_table")||menu.key.equals("buildcraft:advanced_crafting_table")){
                    var target=menu.key.endsWith("assembly_table")?categories.get("assembly").getRecipeType():RecipeTypes.CRAFTING;
                    for(var e:menu.layout.draw())if(e.key().equals("table"))
                        return List.of(IGuiClickableArea.createBasic(e.x()-1,e.y()-1,6,72,target));
                }
                return List.of();
            }
        });
    }
    @Override public void registerRecipeTransferHandlers(IRecipeTransferRegistration r){
        var type=categories.get("assembly").getRecipeType();
        r.addRecipeTransferHandler(new IRecipeTransferInfo<FactoryMenu,PlantPage>(){
            @Override public Class<FactoryMenu> getContainerClass(){return FactoryMenu.class;}
            @Override public Optional<MenuType<FactoryMenu>> getMenuType(){return Optional.of(FactoryMenu.TYPE.get());}
            @Override public IRecipeType<PlantPage> getRecipeType(){return type;}
            @Override public boolean canHandle(FactoryMenu m,PlantPage recipe){return m.key.equals("buildcraft:assembly_table");}
            @Override public List<Slot> getRecipeSlots(FactoryMenu m,PlantPage recipe){return m.slots.subList(0,12);}
            @Override public List<Slot> getInventorySlots(FactoryMenu m,PlantPage recipe){
                return m.slots.subList(m.slots.size()-36,m.slots.size());
            }
        });
    }
    @Override public void registerItemSubtypes(ISubtypeRegistration r){
        for(var pipe:rows("pipes"))r.registerSubtypeInterpreter(item(pipe[0]),(s,c)->{
            int dye=Brush.color(s);return dye<0?null:dye;
        });
        r.registerSubtypeInterpreter(item("fragile_fluid_shard"),(s,c)->Shard.fluid(s));
    }
    private void category(IRecipeCategoryRegistration r,String id,String name,Component label){
        var type=new PlantCategory(r.getJeiHelpers().getGuiHelper(),"buildcraft:"+id,"buildcraft:"+name,label);
        categories.put(id,type);r.addRecipeCategories(type);
    }
    @Override public void registerCategories(IRecipeCategoryRegistration r){
        categories.clear();
        category(r,"assembly","assembly_table",null);
        if(!IntegrationTable.recipes(ProductionRecipe.Client.current()).isEmpty())category(r,"integration","integration_table",null);
        category(r,"distilling","distiller",null);
        category(r,"combustion","combustion_engine",null);
        category(r,"heating","heat_exchanger",tr("heating"));
        category(r,"cooling","heat_exchanger",tr("cooling"));
    }
    @Override public void registerRecipeCatalysts(IRecipeCatalystRegistration r){
        for(var category:categories.values())category.bind(r);
        r.addCraftingStation(RecipeTypes.SMELTING_FUEL,item("stirling_engine"));
        r.addCraftingStation(RecipeTypes.CRAFTING,item("autoworkbench"),item("advanced_crafting_table"));
    }
    private void exchange(String type,Collection<Refinery.Exchange> rules){
        for(var transfer:rules){
            var page=categories.get(type).add(transfer.in().replace(':','/')).feed(transfer.in(),transfer.amount())
                .title(tr("temperature",transfer.before(),transfer.after()));
            if(transfer.out().isEmpty())page.note(tr("waste"));
            else page.drain(transfer.out(),transfer.amount()).note(transfer.amount()+" mB");
        }
    }
    private void laser(String category,String key,List<SizedIngredient> materials,ItemStack result,long cost){
        var context=SlotDisplayContext.fromLevel(net.minecraft.client.Minecraft.getInstance().level);
        var inputs=new ArrayList<List<ItemStack>>();
        for(var part:materials){
            var choices=part.ingredient().display().resolveForStacks(context);
            if(choices.isEmpty())return;
            inputs.add(choices.stream().map(s->s.copyWithCount(part.count())).toList());
        }
        var page=categories.get(category).add(key.replace(':','/'));
        for(var list:inputs)page.alternatives(list);
        page.output(result).title(tr("assembly")).note(Settings.energy(cost/(double)Station.MJ));
    }
    @Override public void registerRecipes(IRecipeRegistration r){
        for(var recipe:AssemblyTable.recipes())laser("assembly",recipe.id(),recipe.ingredients(),recipe.result(),recipe.cost());
        if(categories.containsKey("integration"))for(var recipe:IntegrationTable.recipes(ProductionRecipe.Client.current())){
            var parts=new ArrayList<SizedIngredient>();parts.add(recipe.middle());parts.addAll(recipe.rim());
            laser("integration",recipe.key().toString(),parts,recipe.result(),recipe.cost());
        }
        var fluids=Refinery.of(ProductionRecipe.Client.current());
        for(var fuel:fluids.fuels.values()){
            var page=categories.get("combustion").add(fuel.fluid().replace(':','/')).feed(fuel.fluid(),1000)
                .title(tr("fuel",Settings.energy(fuel.power()/(double)Station.MJ),fuel.ticks()));
            if(fuel.residue()>0)page.drain(fuel.waste(),fuel.residue()).note(tr("residue",fuel.residue()));
            else page.note(Settings.energy(fuel.power()/(double)Station.MJ*fuel.ticks()));
        }
        for(var split:fluids.distilling.values()){
            categories.get("distilling").add(split.input().replace(':','/'))
                .feed(split.input(),split.amount()).drain(split.gas(),split.upper()).drain(split.liquid(),split.lower())
                .title(tr("distill")).note(Settings.energy(split.cost()/(double)Station.MJ));
        }
        exchange("heating",fluids.heating.values());
        exchange("cooling",fluids.cooling.values());
        for(var category:categories.values())category.publish(r);
    }
}
