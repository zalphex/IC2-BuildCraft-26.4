package industry.ic2.client.jei;

import java.util.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.crafting.*;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.transfer.*;
import mezz.jei.api.recipe.types.IRecipeType;
import industry.ic2.*;
import industry.ic2.client.RecipeClient;

/** A transfer to a pattern copies only the recipe id, while a bench takes real items. */
final class BenchTransfers implements IRecipeTransferHandler<FactoryMenu,RecipeHolder<CraftingRecipe>> {
    private final IRecipeTransferHandlerHelper helper;
    private final IRecipeTransferHandler<FactoryMenu,RecipeHolder<CraftingRecipe>> full,hammer,cutter;
    BenchTransfers(IRecipeTransferHandlerHelper helper){
        this.helper=helper;
        full=helper.createUnregisteredRecipeTransferHandler(new Info(0,9));
        hammer=helper.createUnregisteredRecipeTransferHandler(new Info(Workbench.LEFT,1));
        cutter=helper.createUnregisteredRecipeTransferHandler(new Info(Workbench.RIGHT,1));
    }
    @Override public Class<FactoryMenu> getContainerClass(){return FactoryMenu.class;}
    @Override public Optional<MenuType<FactoryMenu>> getMenuType(){return Optional.of(FactoryMenu.TYPE.get());}
    @Override public IRecipeType<RecipeHolder<CraftingRecipe>> getRecipeType(){return RecipeTypes.CRAFTING;}
    private record Info(int start,int count) implements IRecipeTransferInfo<FactoryMenu,RecipeHolder<CraftingRecipe>> {
        @Override public Class<FactoryMenu> getContainerClass(){return FactoryMenu.class;}
        @Override public Optional<MenuType<FactoryMenu>> getMenuType(){return Optional.of(FactoryMenu.TYPE.get());}
        @Override public IRecipeType<RecipeHolder<CraftingRecipe>> getRecipeType(){return RecipeTypes.CRAFTING;}
        @Override public boolean canHandle(FactoryMenu menu,RecipeHolder<CraftingRecipe> recipe){
            return menu.key.equals("ic2:industrial_workbench");
        }
        @Override public List<Slot> getRecipeSlots(FactoryMenu m,RecipeHolder<CraftingRecipe> recipe){
            return m.slots.subList(start,start+count);
        }
        @Override public List<Slot> getInventorySlots(FactoryMenu m,RecipeHolder<CraftingRecipe> recipe){
            List<Slot> slots=new ArrayList<>(m.slots.subList(Workbench.BUFFER,Workbench.HAMMER));
            slots.addAll(m.slots.subList(m.slots.size()-36,m.slots.size()));
            return slots;
        }
    }
    @Override public IRecipeTransferError transferRecipe(IRecipeTransferContext<RecipeHolder<CraftingRecipe>,FactoryMenu> ctx,boolean transfer){
        var m=ctx.getContainer();
        if(m.key.equals("ic2:industrial_workbench")){
            // Prefer a tool that is already mounted and leave the large grid alone.
            var inputs=ctx.getRecipeSlots().getSlotViews(RecipeIngredientRole.INPUT).stream()
                .filter(s->s.getItemStacks().anyMatch(i->!i.isEmpty())).toList();
            if(inputs.size()==2)for(int start:new int[]{Workbench.HAMMER,Workbench.CUTTER}){
                var tool=m.getSlot(start);
                if(!tool.hasItem())continue;
                for(int i=0;i<2;i++){
                    if(inputs.get(i).getItemStacks().noneMatch(s->s.is(tool.getItem().getItem())))continue;
                    var material=inputs.get(1-i);
                    if(material.getItemStacks().noneMatch(m.getSlot(start+1)::mayPlace))continue;
                    // Re-inserting a tool and its material in unspecified order can make
                    // the target reject the material. The mounted tool is already in place.
                    var ordered=helper.createRecipeSlotsView(List.of(material));
                    var side=helper.createRecipeTransferContext(ctx.getScreen(),ctx.getRecipe(),getRecipeType(),ordered,
                        ctx.getPlayer(),ctx.isMaxTransfer(),ctx::completeRecipeTransfer);
                    var handler=start==Workbench.HAMMER?hammer:cutter;
                    if(handler.transferRecipe(side,false)==null)return transfer?handler.transferRecipe(side,true):null;
                }
            }
            return full.transferRecipe(ctx,transfer);
        }
        if(!m.key.equals("ic2:batch_crafter")&&!m.key.equals("buildcraft:autoworkbench")
            &&!m.key.equals("buildcraft:advanced_crafting_table"))return helper.createInternalError();
        var recipe=ctx.getRecipe();
        if(recipe.value().isSpecial()||recipe.value().placementInfo().isImpossibleToPlace())return helper.createInternalError();
        if(transfer)RecipeClient.choose(m.containerId,recipe.id().identifier(),ok->ctx.completeRecipeTransfer(
            ok?RecipeTransferResult.SUCCESS:RecipeTransferResult.REJECTED));
        return null;
    }
}
