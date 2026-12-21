package industry.ic2.client.jei;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.*;
import mezz.jei.api.helpers.IGuiHelper;
import industry.ic2.Stacks;

/** Recipe diagrams shared by the two optional JEI plugins. */
public final class PlantCategory implements IRecipeCategory<PlantPage> {
    private final IRecipeType<PlantPage> type;
    private final IDrawable icon,base,arrow;
    private final Component title;
    private final String machine;
    private final List<PlantPage> pages=new ArrayList<>();
    private final List<ItemStack> stations=new ArrayList<>();
    public PlantCategory(IGuiHelper helper,String id,String machine,Component name){
        this.machine=machine;
        this.type=IRecipeType.create(Identifier.parse(id),PlantPage.class);
        var stack=Stacks.of(machine);
        icon=helper.createDrawableItemStack(stack);
        title=name==null?stack.getHoverName():name;
        base=helper.getRecipeArrow();
        arrow=helper.createAnimatedRecipeArrow(38);
        stations.add(stack);
    }
    public PlantCategory also(String id){stations.add(Stacks.of(id));return this;}
    public PlantPage preview(String suffix){
        var uid=type.getUid();
        return new PlantPage(Identifier.fromNamespaceAndPath(uid.getNamespace(),"machine/"+uid.getPath()+"/"+suffix));
    }
    public PlantPage add(String suffix){
        var page=preview(suffix);
        pages.add(page);
        return page;
    }
    public void publish(IRecipeRegistration registration){registration.addRecipes(type,List.copyOf(pages));}
    public void bind(IRecipeCatalystRegistration registration){
        registration.addCraftingStation(type,stations.toArray(ItemStack[]::new));
    }
    public String machine(){return machine;}
    @Override public IRecipeType<PlantPage> getRecipeType(){return type;}
    @Override public Component getTitle(){return title;}
    @Override public int getWidth(){return 158;}
    @Override public int getHeight(){return 62;}
    @Override public IDrawable getIcon(){return icon;}
    @Override public Identifier getIdentifier(PlantPage p){return p.id;}
    private static void side(IRecipeLayoutBuilder b,List<PlantPage.Port> ports,int center){
        int count=ports.size();
        for(int i=0;i<count;i++){
            int inRow=Math.min(count-3*(i/3),3);
            int x=center-8+(2*(i%3)-inRow+1)*10;
            int y=22+(2*(i/3)-(count-1)/3)*10;
            var p=ports.get(i);
            var slot=b.addSlot(p.role(),x,y).setStandardSlotBackground();
            if(!p.fluid().isEmpty()){
                var fluid=BuiltInRegistries.FLUID.getValue(Identifier.parse(p.fluid()));
                slot.add(fluid,p.amount()).setFluidRenderer(p.amount(),false,16,16);
            }else for(var stack:p.alternatives())slot.add(stack);
        }
    }
    @Override public void setRecipe(IRecipeLayoutBuilder builder,PlantPage page,IFocusGroup focuses){
        side(builder,page.left,34);side(builder,page.right,124);
    }
    private static void center(GuiGraphicsExtractor graphics,Component text,int y,int width){
        var font=Minecraft.getInstance().font;
        int n=font.width(text);
        if(n==0)return;
        float scale=Math.min(1f,(float)width/n);
        var pose=graphics.pose();
        pose.pushMatrix();pose.translate(79-n*scale/2f,y+(1-scale)*4).scale(scale,scale);
        graphics.text(font,text,0,0,0xff444444,false);
        pose.popMatrix();
    }
    @Override public void draw(PlantPage page,IRecipeSlotsView slots,GuiGraphicsExtractor g,double mouseX,double mouseY){
        int x=(getWidth()-base.getWidth())/2,y=30-base.getHeight()/2;
        base.draw(g,x,y);arrow.draw(g,x,y);
        center(g,page.top,1,152);
        center(g,page.bottom,52,124);
    }
}
