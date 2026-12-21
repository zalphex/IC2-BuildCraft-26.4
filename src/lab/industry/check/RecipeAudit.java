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

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.*;

/** Check each registered recipe against both its own matcher and the server's real winner.
 * The TSVs retain individual candidates and are also used by the survival dependency audit. */
final class RecipeAudit {
    static String key(ItemStack s){
        String base=Stacks.id(s);
        if(s.is(ic("fluid_cell"))&&!fluid(s).isEmpty())return base+"!"+fluid(s);
        return base;
    }
    static String targets(List<ItemStack> items){
        var contents=new LinkedHashMap<String,Integer>();
        for(var s:items)contents.merge(key(s),s.getCount(),Integer::sum);
        return String.join(",",contents.entrySet().stream().map(t->t.getKey()+"*"+t.getValue()).toList());
    }
    static void fluids(GameTestHelper h){
        var grid=new ArrayList<>(Collections.nCopies(9,ItemStack.EMPTY));
        for(int i:new int[]{1,3,5,7})grid.set(i,stack(IC2Profile.classic()?"tin_ingot":"tin_plate"));
        String liquid=IC2Profile.classic()?"minecraft:water":"ic2:coolant";
        grid.set(4,Stacks.filled(liquid,999));
        h.assertTrue(Craft.craft(h.getLevel(),3,3,grid,null)==null,"no partial vessels");
        grid.set(4,Stacks.filled("minecraft:lava",1000));
        h.assertTrue(Craft.craft(h.getLevel(),3,3,grid,null)==null,"wrong liquid");
        var portion=new FluidPortion(liquid);
        var samples=portion.display().resolveForStacks(SlotDisplayContext.fromLevel(h.getLevel()));
        h.assertTrue(samples.size()>=2,"each form visible in the book");
        for(var s:samples){
            h.assertTrue(portion.test(s)&&volume(s)==1000,"fluid glyph "+s);
            grid.set(4,s);
            var batch=Craft.craft(h.getLevel(),3,3,grid,null);
            h.assertTrue(batch!=null&&batch.result().is(ic("heat_storage"))&&ItemStack.matches(batch.remainder().get(4),Stacks.emptied(s)),"vessel returned "+s);
        }
        var wet=IC2Profile.classic()?stack("water_cell"):Stacks.filled("minecraft:water",1000);
        var hot=IC2Profile.classic()?stack("lava_cell"):Stacks.filled("minecraft:lava",1000);
        var mix=List.of(wet,new ItemStack(Items.LAVA_BUCKET),hot,new ItemStack(Items.WATER_BUCKET));
        var obsidian=Craft.craft(h.getLevel(),2,2,mix,null);
        h.assertTrue(obsidian!=null&&obsidian.result().is(Items.OBSIDIAN),"two buckets of each");
        for(int i=0;i<4;i++)h.assertTrue(ItemStack.matches(obsidian.remainder().get(i),Stacks.emptied(mix.get(i))),"mixed shell "+i);
        h.assertTrue(Craft.craft(h.getLevel(),2,2,List.of(wet,wet,hot,wet),null)==null,"no 3:1 mixing");
        h.succeed();
    }
    static void recipes(GameTestHelper h){
        var world=h.getLevel();var map=world.recipeAccess().recipeMap();
        var context=SlotDisplayContext.fromLevel(world);
        var rows=new ArrayList<String>();int count=0,invalid=0;
        rows.add("type\tname\tproducts\tinputs\tstatus\twinner");
        for(var holder:map.byType(RecipeType.CRAFTING)){
            var id=holder.id().identifier();
            if(!id.getNamespace().equals("ic2")&&!id.getNamespace().equals("buildcraft"))continue;
            var recipe=holder.value();
            var displays=recipe instanceof AdvancedRecipe adv?adv.originalDisplays():recipe.display();
            for(var display:displays){
                List<SlotDisplay> ingredients;
                int width,height;
                if(display instanceof ShapedCraftingRecipeDisplay s){width=s.width();height=s.height();ingredients=s.ingredients();}
                else if(display instanceof ShapelessCraftingRecipeDisplay s){width=height=3;ingredients=s.ingredients();}
                else continue;
                int dx=0,dy=0;
                var fluids=new ArrayDeque<String>();
                if(recipe instanceof AdvancedRecipe adv)for(String rule:adv.constraints()){
                    if(rule.startsWith("fixed=")){
                        String bits=rule.substring(6);dx=dy=3;
                        for(int i=0;i<9;i++)if(bits.charAt(i)=='1'){dx=Math.min(dx,i%3);dy=Math.min(dy,i/3);}
                    }
                    if(rule.startsWith("fluid="))fluids.add(rule.substring(6));
                }
                List<ItemStack> grid=new ArrayList<>(Collections.nCopies(9,ItemStack.EMPTY));
                List<String> keys=new ArrayList<>();
                for(int i=0;i<ingredients.size();i++){
                    var choices=ingredients.get(i).resolveForStacks(context);
                    if(choices.isEmpty())continue;
                    var first=choices.getFirst().copyWithCount(1);
                    if(first.is(ic("fluid_cell"))&&!fluids.isEmpty()&&fluid(first).isEmpty()){
                        first=Stacks.filled(fluids.removeFirst(),1000);
                        choices=List.of(first);
                    }else if(!fluid(first).isEmpty())fluids.removeFirstOccurrence(fluid(first));
                    keys.add(String.join("|",choices.stream().map(RecipeAudit::key).distinct().toList()));
                    grid.set((dy+i/width)*3+dx+i%width,first);
                }
                var input=CraftingInput.ofPositioned(3,3,grid).input();
                var expected=display.result().resolveForFirstStack(context);
                var own=Craft.craft(world,3,3,grid,recipe);
                var winner=world.recipeAccess().getRecipeFor(RecipeType.CRAFTING,input,world).orElse(null);
                var result=winner==null?ItemStack.EMPTY:winner.value().assemble(input);
                String status=own==null?"unmatched":!ItemStack.matches(own.result(),expected)?"display":
                    !ItemStack.matches(own.result(),result)?"shadowed":"ok";
                rows.add("craft\t"+id+"\t"+targets(List.of(expected))+"\t"+String.join(";",keys)+"\t"+status+"\t"+(winner==null?"":winner.id().identifier()));
                count++;
                if(!status.equals("ok"))invalid++;
            }
        }
        for(var holder:map.byType(RecipeType.SMELTING)){
            var id=holder.id().identifier();
            if(!id.getNamespace().equals("ic2")&&!id.getNamespace().equals("buildcraft"))continue;
            var recipe=holder.value();
            var options=recipe.input().items().map(t->new ItemStack(t.value())).toList();
            var first=options.isEmpty()?ItemStack.EMPTY:options.getFirst();var input=new SingleRecipeInput(first);
            var expected=recipe.assemble(input);
            var winner=world.recipeAccess().getRecipeFor(RecipeType.SMELTING,input,world).orElse(null);
            var result=winner==null?ItemStack.EMPTY:winner.value().assemble(input);
            String status=!recipe.matches(input,world)?"unmatched":!ItemStack.matches(expected,result)?"shadowed":"ok";
            rows.add("furnace\t"+id+"\t"+targets(List.of(expected))+"\t"+String.join("|",options.stream().map(RecipeAudit::key).toList())+"\t"+status+"\t"+(winner==null?"":winner.id().identifier()));
            if(!status.equals("ok"))invalid++;
        }
        var process=new Processing();
        int n=0;
        for(var row:Content.rows(Processing.class,IC2Profile.classic()?"ic2-processing-classic.tsv":"ic2-processing.tsv")){
            String id=row[0];int cost=Integer.parseInt(row[1]);n++;
            var options=new LinkedHashMap<String,ItemStack>();
            for(var token:row[2].split("\\|")){
                if(token.startsWith("#")){
                    for(var item:BuiltInRegistries.ITEM){
                        var t=new ItemStack(item,cost);
                        if(Stacks.matches(t,token))options.put(key(t),t);
                    }
                }else {
                    var t=token.startsWith("^")?Stacks.filled(token.substring(1),1000):Stacks.of(token,cost);
                    if(!t.isEmpty())options.put(key(t),t);
                }
            }
            if(row[9].equals("1"))options.remove(row[3].substring(0,row[3].indexOf('*')));
            var matches=new ArrayList<String>();var other=new ArrayList<String>();
            for(var e:options.entrySet()){
                var result=process.lookup(world,id,e.getValue());
                if(result!=null&&result.cost()==cost&&(targets(result.products()).equals(row[3])||
                    row[2].startsWith("^")&&targets(result.products()).startsWith(row[3]+",")))matches.add(e.getKey());
                else other.add(e.getKey()+"=>"+(result==null?"none":targets(result.products())));
            }
            String status=matches.isEmpty()?(options.isEmpty()?"empty":"unmatched"):"ok";
            if(!status.equals("ok")&&!(status.equals("empty")&&(row[2].equals("#c:ores/silver")||row[2].equals("#c:drops/uranium"))))invalid++;
            rows.add(id+"\t"+n+"\t"+row[3]+"\t"+String.join("|",matches)+"\t"+status+"\t"+String.join(";",other));
        }
        try{
            var output=Path.of("recipe-audit.tsv");
            Files.write(output,rows);
        }catch(java.io.IOException ex){throw new java.io.UncheckedIOException(ex);}
        System.out.println("RECIPE_AUDIT rows="+rows.size()+" craft="+count+" invalid="+invalid);
        h.assertTrue(invalid==0&&count>200&&n==Processing.rows(h.getLevel().recipeAccess().recipeMap()).size(),"registered mod recipes. Check recipe-audit.tsv for "+invalid+" conflicts");
        h.succeed();
    }
}
