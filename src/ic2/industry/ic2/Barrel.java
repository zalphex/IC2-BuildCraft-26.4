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
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public final class Barrel extends IndustrialMachine {
    private int age,amount,wheat,hops,solid,bitterness,stage;
    private boolean opened;
    Barrel(BlockEntityType<Machine> type,BlockPos pos,BlockState state){super(type,pos,state);}
    public int age(){return age;}
    public int volume(){return amount;}
    public int stage(){return stage;}
    public int type(){return mode;}
    public static int rum(int amount){return (int)(1200*amount*Math.pow(.95,amount-1));}
    @Override public Machine endpoint(){return null;}
    @Override public int[] getSlotsForFace(Direction side){return NOTHING;}
    @Override boolean perform(ServerLevel server){
        if(!running()&&amount>0){
            if(mode==1&&stage<5){
                int n=stage==4?6:stage;
                if(++age>=24000*Math.pow(3,n)){age=0;stage++;}
                active(server);
            }else if(mode==2&&age<rum(amount)){
                age++;active(server);
            }
        }
        return running();
    }
    @Override protected void renew(ServerLevel world){
        if(!running())super.renew(world);
    }
    private void changedRecipe(){
        var r=level.getRandom();
        switch(stage){
            case 0->age=0;
            case 1->{if(r.nextBoolean())stage=0;else if(r.nextBoolean())stage=5;}
            case 2->{if(r.nextBoolean())stage=5;}
            default->stage=5;
        }
    }
    private void open(){
        if(opened)return;
        opened=true;
        if(mode!=1)return;
        float ratio=hops==0?0:(float)hops/wheat;
        bitterness=ratio<=.25f?0:ratio<=1/3f?1:ratio<=.5f?2:ratio<2?3:(int)Math.min(6,Math.floor(ratio)+2);
        if(ratio>=5)stage=5;
        float density=(float)(wheat+hops)/amount;
        solid=density<=5/12f?0:density<=.5f?1:density<1?2:density==1?3:density<2?4:density<2.4F?5:6;
        if(density>=4)stage=5;
    }
    public int packed(){
        if(amount<=0)return 0;
        open();
        int flags=mode==1?solid|(bitterness<<3)|(stage<<6):Math.min(100,(int)((long)age*100/rum(amount)));
        return mode|((amount-1)<<2)|(flags<<7);
    }
    public boolean drain(){
        if(amount<=0)return false;
        open();
        int percent=mode==2?(int)((long)age*100/rum(amount)):0;
        amount--;
        if(mode==2)age=percent/100*rum(amount);
        if(amount<=0){opened=false;amount=mode=wheat=hops=solid=bitterness=stage=age=0;}
        setChanged();return true;
    }
    public boolean use(Player player,InteractionHand hand,Direction side){
        var s=player.getItemInHand(hand);
        boolean client=level.isClientSide();
        if(s.is(ic("treetap"))&&!s.isDamaged()&&side.getAxis().isHorizontal()&&!running()){
            if(!client){
                s.consume(1,player);
                level.setBlockAndUpdate(worldPosition,getBlockState().setValue(BlockStateProperties.LIT,true).setValue(BlockStateProperties.FACING,side));
            }
            return true;
        }
        if(s.is(ic("empty_mug"))&&running()&&facing()==side&&amount>0){
            if(!client){
                var mug=Drink.filled(packed());
                if(drain())player.setItemInHand(hand,ItemUtils.createFilledResult(s,player,mug));
            }
            return true;
        }
        if(opened||s.isEmpty())return false;
        if(mode!=2&&amount<32&&Stacks.fluid(s).equals("minecraft:water")&&Stacks.volume(s)>=1000){
            var empty=emptied(s);
            if(empty.isEmpty())return false;
            if(!client){player.setItemInHand(hand,ItemUtils.createFilledResult(s,player,empty));mode=1;amount++;setChanged();}
            return true;
        }
        boolean grain=s.is(Items.WHEAT),hop=s.is(ic("hops")),cane=s.is(Items.SUGAR_CANE);
        int limit=player.isShiftKeyDown()?1:s.getCount();
        int n=(grain||hop)&&mode!=2?Math.min(limit,64-(grain?wheat:hops)):cane&&mode!=1&&age<=600?Math.min(limit,32-amount):0;
        if(n<=0)return false;
        if(!client){
            if(cane){mode=2;amount+=n;}
            else {mode=1;if(grain)wheat+=n;else hops+=n;changedRecipe();}
            s.consume(n,player);setChanged();
        }
        return true;
    }
    void detach(ServerLevel world){
        if(running()){
            Block.popResource(world,worldPosition,new ItemStack(ic("treetap")));
            world.setBlockAndUpdate(worldPosition,getBlockState().setValue(BlockStateProperties.LIT,false));
            drain();
        }else{
            ItemStack item=new ItemStack(ic("barrel"));
            adjustDrop(item,false);Block.popResource(world,worldPosition,item);
            world.setBlockAndUpdate(worldPosition,((BlockItem)ic("wood_scaffold")).getBlock().defaultBlockState());
        }
    }
    @Override public void adjustDrop(ItemStack item,boolean wrench){
        int value=packed();if(value!=0)update(item,t->t.putInt("brew",value));
    }
    @Override public void placed(LivingEntity user,ItemStack item){
        int value=data(item).getIntOr("brew",0);
        mode=value&3;
        if(mode==0||mode>2){mode=0;return;}
        amount=((value>>2)&31)+1;
        if(mode==1){opened=true;solid=(value>>7)&7;bitterness=(value>>10)&7;stage=(value>>13)&7;}
        if(mode==2)age=rum(amount)*((value>>7)&127)/100;
        setChanged();
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        age=in.getIntOr("Age",0);amount=in.getIntOr("Amount",0);wheat=in.getIntOr("Wheat",0);hops=in.getIntOr("Hops",0);
        solid=in.getIntOr("Solid",0);bitterness=in.getIntOr("Bitterness",0);stage=in.getIntOr("Stage",0);opened=in.getBooleanOr("Opened",false);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        out.putInt("Age",age);out.putInt("Amount",amount);out.putInt("Wheat",wheat);out.putInt("Hops",hops);
        out.putInt("Solid",solid);out.putInt("Bitterness",bitterness);out.putInt("Stage",stage);out.putBoolean("Opened",opened);
    }
    public static final class Portable extends BlockItem {
        Portable(Block b,Properties p){super(b,p.useBlockDescriptionPrefix().stacksTo(1));}
        @Override public InteractionResult useOn(UseOnContext ctx){
            var world=ctx.getLevel();var p=ctx.getClickedPos();var s=ctx.getItemInHand();
            if(!world.getBlockState(p).is(((BlockItem)ic("wood_scaffold")).getBlock()))return InteractionResult.PASS;
            if(world instanceof ServerLevel&&world.setBlockAndUpdate(p,getBlock().defaultBlockState())&&world.getBlockEntity(p) instanceof Barrel barrel){
                barrel.placed(ctx.getPlayer(),s);s.consume(1,ctx.getPlayer());
            }
            return InteractionResult.SUCCESS;
        }
        @Override public Component getName(ItemStack stack){
            int n=data(stack).getIntOr("brew",0);
            return n==0?Component.translatableWithFallback("ic2.item.EmptyBoozeBarrel","Empty barrel"):
                Component.literal(Integer.toString(((n>>2)&31)+1)).append(Component.translatableWithFallback("ic2.item.LBoozeBarrel"," L barrel"));
        }
    }
}
