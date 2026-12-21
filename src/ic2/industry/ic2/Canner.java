package industry.ic2;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import static industry.ic2.Stacks.*;

/** Canner, solid canning machine and fluid bottler share atomic batch validation. */
public final class Canner extends IndustrialMachine {
    static final Map<String,Integer> FOOD=new HashMap<>();
    private static final Map<String,String> WATER=new HashMap<>();
    static {
        food(1,"potato");
        food(2,"cookie","melon_slice","cod","chicken");
        food(3,"porkchop","beef");
        food(4,"apple","carrot");
        food(5,"bread","cooked_cod");
        food(6,"cooked_chicken","baked_potato","mushroom_stew","pumpkin_pie");
        food(8,"cooked_porkchop","cooked_beef");
        food(12,"cake");
        food(-2,"poisonous_potato","rotten_flesh");
        WATER.put("ic2:milk_dust","ic2:milk");WATER.put("ic2:cf_powder","ic2:construction_foam");
        WATER.put("ic2:lapis_dust","ic2:coolant");WATER.put("ic2:bio_chaff","ic2:biomass");
        WATER.put("minecraft:stick","ic2:hot_water");
    }
    private static void food(int count,String...items){for(String name:items)FOOD.put("minecraft:"+name,count);}
    Canner(BlockEntityType<Machine> type,BlockPos pos,BlockState state){super(type,pos,state);}
    @Override public void action(int event,Player p){
        if(!id.equals("canner"))return;
        if(event>=0&&event<4)mode=event;
        else if(event==5&&progress==0)tank(0).swapContents(tank(1));
        else return;
        setChanged();
    }
    private static boolean empty(ItemStack stack){
        return Vessels.refillable(stack,"");
    }
    public static Map<String,Integer> foods(){return java.util.Collections.unmodifiableMap(FOOD);}
    public static Map<String,String> enrichments(){return java.util.Collections.unmodifiableMap(WATER);}
    public static boolean oil(){return Balance.BC_FUELS.get()&&ModList.get().isLoaded("buildcraft");}
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(slot>SECOND)return slot>=UPGRADE&&super.canPlaceItem(slot,s);
        if(s.isEmpty()||slot<0)return false;
        if(id.equals("fluid_bottler"))return slot==INPUT?Vessels.contains(s,f->true):empty(s);
        if(mode==0){
            if(slot==SECOND)return s.is(ic("fuel_rod"))||s.is(ic("tin_can"))||oil()&&s.is(ic("oil_berry"));
            return s.is(ic("uranium"))||s.is(ic("mox"))||FOOD.containsKey(Stacks.id(s))||
                oil()&&s.is(ic("fluid_cell"))&&Stacks.volume(s)==0;
        }
        if(mode==3&&slot==INPUT)return WATER.containsKey(Stacks.id(s));
        return slot==SECOND&&(mode==1?Vessels.contains(s,f->true):empty(s)||mode==3&&Vessels.contains(s,f->true));
    }
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack s,Direction face){
        if(id.equals("fluid_bottler")&&(slot==INPUT&&face==Direction.DOWN||slot==SECOND&&face==Direction.UP))return false;
        return canPlaceItem(slot,s);
    }
    private record Batch(int input,int cans,int drain,int fill,String fluid,int amount,ItemStack product,ItemStack inPlace) {
        Batch(int input,int cans,ItemStack product){this(input,cans,0,0,"",0,product,ItemStack.EMPTY);}
    }
    private Batch solid(ItemStack in,ItemStack can){
        if(in.isEmpty()||can.isEmpty())return null;
        if(can.is(ic("fuel_rod"))&&(in.is(ic("uranium"))||in.is(ic("mox"))))
            return new Batch(1,1,of("ic2:"+Stacks.path(in)+"_fuel_rod"));
        if(can.is(ic("tin_can"))){
            int n=FOOD.getOrDefault(Stacks.id(in),0);
            if(n!=0)return new Batch(n<0?-n:1,Math.max(1,n),of("ic2:filled_tin_can",Math.max(1,n)));
        }
        if(can.is(ic("oil_berry"))&&in.is(ic("fluid_cell"))&&Stacks.volume(in)==0&&oil())
            return new Batch(1,4,Stacks.filled("buildcraft:oil",1000));
        return null;
    }
    private Batch enrich(ItemStack in,ItemStack can){
        var t=tank(0);
        String result=WATER.get(Stacks.id(in));
        if(result==null)return null;
        boolean lapis=in.is(ic("lapis_dust"));
        int n=1;
        if(t.is("minecraft:water")){if(lapis)n=8;}
        else if(!lapis||!t.is("ic2:distilled_water"))return null;
        int drain=in.is(Items.STICK)?6000:1000;
        // Try the container before the output tank. A part-filled item stays
        // in place, and the balance of the 1,000 mB batch must fit in the tank.
        int remaining=1000,consumed=0;
        var items=ItemStack.EMPTY;
        var after=ItemStack.EMPTY;
        while(consumed<can.getCount()&&remaining>0){
            var held=can.copyWithCount(can.getCount()-consumed);
            var move=Vessels.fill(held,result,remaining);
            if(move==null)break;
            if(!move.complete()){
                after=move.result();remaining-=move.amount();break;
            }
            if(!move.result().isEmpty()){
                if(!items.isEmpty()&&!ItemStack.isSameItemSameComponents(items,move.result()))break;
                var proposed=move.result().copyWithCount(items.getCount()+1);
                if(!output(OUT,1,List.of(proposed),false))break;
                items=proposed;
            }
            remaining-=move.amount();consumed++;
        }
        return new Batch(n,consumed,drain,1,result,remaining,items,after);
    }
    private Batch pour(ItemStack can,boolean bottle){
        var input=tank(0);
        var move=Vessels.drain(can,f->input.amount()==0||input.is(f),Integer.MAX_VALUE);
        if(move==null||!move.complete())return null;
        return new Batch(bottle?1:0,bottle?0:1,0,bottle?0:1,move.liquid(),move.amount(),move.result(),ItemStack.EMPTY);
    }
    private Batch fill(ItemStack can){
        var input=tank(0);
        var move=Vessels.fill(can,input.fluid(),input.amount());
        if(move==null)return null;
        return new Batch(0,move.complete()?1:0,move.amount(),0,"",0,
            move.complete()?move.result():ItemStack.EMPTY,move.complete()?ItemStack.EMPTY:move.result());
    }
    private Batch validate(Batch b){
        if(b==null||getItem(INPUT).getCount()<b.input||getItem(SECOND).getCount()<b.cans)return null;
        if(b.drain>0&&tank(0).amount()<b.drain||b.amount>0&&tank(b.fill).fill(b.fluid,b.amount,false)!=b.amount)return null;
        return b.product.isEmpty()||output(OUT,1,List.of(b.product),false)?b:null;
    }
    private Batch next(){
        var in=getItem(INPUT);var can=getItem(SECOND);
        if(id.equals("fluid_bottler")){
            var b=validate(pour(in,true));return b!=null?b:validate(fill(can));
        }
        return validate(switch(mode){
            case 1->pour(can,false);case 2->fill(can);case 3->enrich(in,can);default->solid(in,can);
        });
    }
    @Override boolean perform(ServerLevel level){
        var b=next();
        if(b==null){progress=0;return false;}
        if(!useEnergy(demand))return false;
        if(++progress<duration)return true;
        progress=0;
        for(int i=0;i<operations&&b!=null;i++){
            if(!b.product.isEmpty())output(OUT,1,List.of(b.product),true);
            if(b.input>0)getItem(INPUT).shrink(b.input);
            if(b.cans>0)getItem(SECOND).shrink(b.cans);
            if(!b.inPlace.isEmpty())setItem(SECOND,b.inPlace);
            if(b.drain>0)tank(0).drain(b.drain,true);
            if(b.amount>0)tank(b.fill).fill(b.fluid,b.amount,true);
            if(i+1<operations)b=next();
        }
        setChanged();return true;
    }
}
