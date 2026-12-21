package industry.buildcraft.client;

import industry.ic2.FactoryMenu;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.recipebook.*;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Native recipe book with an empty crafting inventory and a nine-cell template. */
final class PatternScreen extends FactoryScreen implements RecipeUpdateListener {
    private final CraftingRecipeBookComponent book;
    private ImageButton toggle;
    private boolean ready;
    private static final class Grid extends AbstractCraftingMenu {
        private final Player player;
        private final FactoryMenu visible;
        Grid(FactoryMenu visible,Player player){
            super(visible.getType(),visible.containerId,3,3);
            this.visible=visible;this.player=player;
        }
        @Override public Slot getResultSlot(){return visible.getSlot(visible.key.endsWith("autoworkbench")?10:9);}
        @Override public List<Slot> getInputGridSlots(){return visible.slots.subList(0,9);}
        @Override protected Player owner(){return player;}
        @Override public RecipeBookType getRecipeBookType(){return RecipeBookType.CRAFTING;}
        @Override public ItemStack quickMoveStack(Player player,int index){return ItemStack.EMPTY;}
        @Override public boolean stillValid(Player player){return visible.stillValid(player);}
        @Override public void fillCraftSlotsStackedContents(StackedItemContents items){}
    }
    PatternScreen(FactoryMenu menu,Inventory inv,Component title){
        super(menu,inv,title);
        book=new CraftingRecipeBookComponent(new Grid(menu,inv.player));
    }
    @Override protected void init(){
        ready=false;
        super.init();
        book.init(width,height,minecraft);ready=true;
        addWidget(book);book.setTabOrderGroup(0);
        toggle=addRenderableWidget(new ImageButton(0,0,20,18,RecipeBookComponent.RECIPE_BUTTON_SPRITES,
            button->{book.toggleVisibility();updateScreenPositions();},Component.translatable("gui.recipebook.toggleRecipes")));
        toggle.setTabOrderGroup(1);updateScreenPositions();
    }
    @Override public void updateScreenPositions(){
        leftPos=ready&&book.isVisible()&&!book.isWidthTooNarrow()?177+(width-imageWidth-200)/2:(width-imageWidth)/2;
        super.updateScreenPositions();
        if(toggle!=null)toggle.setPosition(leftPos+5,topPos+(menu.key.endsWith("autoworkbench")?32:30));
    }
    @Override public java.util.List<net.minecraft.client.renderer.Rect2i> occupied(){
        var result=super.occupied();
        if(ready&&book.isVisible()&&!book.isWidthTooNarrow())
            result.add(new net.minecraft.client.renderer.Rect2i(leftPos-177,height/2-83,177,166));
        return result;
    }
    private boolean narrow(){return ready&&book.isVisible()&&book.isWidthTooNarrow();}
    @Override public void extractRenderState(GuiGraphicsExtractor graphics){
        if(narrow())extractBackground(graphics);else super.extractContents(graphics);
        graphics.nextStratum();
        book.extractRenderState(graphics);
        NeoForge.EVENT_BUS.post(new ScreenEvent.Render.Foreground(this,graphics));
        graphics.nextStratum();
        extractCarriedItem(graphics);
    }
    @Override protected SlotWidget getHoveredSlot(){return narrow()?null:super.getHoveredSlot();}
    @Override public boolean isInputCaptured(){return super.isInputCaptured()||book.capturesInput();}
    @Override public boolean keyPressed(KeyEvent key){
        if(book.isVisible()&&!minecraft.player.isSpectator()){
            if(key.isEscape()&&book.closeOverlay())return true;
            if(key.isEscape()&&narrow()){book.setVisible(false);updateScreenPositions();return true;}
            if(minecraft.options.keyChat.matches(key)&&book.focusSearchBox()){setFocused(book);return true;}
            if(minecraft.options.keyRepeatRecipeOrTrade.matches(key)&&!isInputCaptured()&&book.repeatLastRecipe(key.hasShiftDown()))return true;
        }
        return super.keyPressed(key);
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        if(minecraft.options.keyRepeatRecipeOrTrade.matchesMouse(e)&&book.isVisible()&&!minecraft.player.isSpectator()
            &&book.repeatLastRecipe(e.hasShiftDown()))return true;
        if(book.mouseClicked(e,twice)){setFocused(book);return true;}
        if(!narrow()&&toggle.mouseClicked(e,twice)){setFocused(toggle);return true;}
        return narrow()||super.mouseClicked(e,twice);
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){
        return book.mouseDragged(e,dx,dy)||super.mouseDragged(e,dx,dy);
    }
    @Override protected boolean hasClickedOutside(double x,double y){
        return super.hasClickedOutside(x,y)&&book.hasClickedOutside(x,y,leftPos,topPos,imageWidth,imageHeight);
    }
    @Override protected void slotClicked(SlotWidget slot,int id,int button,ContainerInput action){
        super.slotClicked(slot,id,button,action);book.slotClicked(slot);
    }
    @Override public void containerTick(){super.containerTick();book.tick();}
    @Override public void recipesUpdated(){book.recipesUpdated();}
    @Override public void fillGhostRecipe(RecipeDisplay display){book.fillGhostRecipe(display);}
}
