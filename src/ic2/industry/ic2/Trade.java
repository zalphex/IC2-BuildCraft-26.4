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
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandlerUtil;
import net.neoforged.neoforge.transfer.item.*;
import net.neoforged.neoforge.transfer.transaction.*;

/** Owner-only price/inventory slots and transactions spanning all adjacent stock inventories. */
public final class Trade extends IndustrialMachine {
    public static final int DEMAND=SECOND,OFFER=BLADE;
    private static final int[] ELECTRIC={INPUT,CHARGE};
    private static final int[] PRICES={-100000,-10000,-1000,-100,100000,10000,1000,100};
    private static final Map<ServerLevel,Set<BlockPos>> MARKET=new WeakHashMap<>();
    private final boolean safe,electric,terminal;
    private String ownerName="";
    private UUID owner;
    private int price=1000,paid,trades,stock,phase;
    private boolean radio,unlimited,registered;

    Trade(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);safe=id.equals("personal_chest");electric=id.equals("energy_o_mat");terminal=id.equals("trading_terminal");
        phase=Math.floorMod(pos.hashCode(),64);
        if(electric){dischargeSlot=false;chargeSlot=true;}
    }
    public UUID owner(){return owner;}
    public String ownerName(){return ownerName;}
    public int price(){return price;}
    public int paid(){return paid;}
    public int stock(){return stock;}
    public int trades(){return trades;}
    public boolean infinite(){return unlimited;}
    public boolean wireless(){return radio;}
    public boolean personal(){return safe;}
    @Override public boolean access(Player p){return !safe||manage(p);}
    @Override public String panel(Player p){return super.panel(p)+(!safe&&!terminal&&manage(p)?"_owner":"");}
    public int range(){return !getItem(UPGRADE).isEmpty()?1024:512;}
    public static boolean operator(Player p){
        return p instanceof net.minecraft.server.level.ServerPlayer s&&s.level().getServer().getPlayerList().isOp(p.nameAndId());
    }
    public boolean manage(Player p){return terminal||p!=null&&(owner!=null&&owner.equals(p.getUUID())||operator(p));}
    public void claim(Player p){
        if(!terminal&&owner==null&&p!=null){
            owner=p.getUUID();ownerName=p.getGameProfile().name();setChanged();
        }
    }
    @Override public void placed(net.minecraft.world.entity.LivingEntity placer,ItemStack item){if(placer instanceof Player p)claim(p);}
    @Override public boolean activate(Player player){
        claim(player);
        if(safe&&!manage(player)){
            player.sendOverlayMessage(Component.translatableWithFallback("ic2.safe.owner","Owner: %s",ownerName));return true;
        }
        return false;
    }
    public boolean canRemove(Player player){
        claim(player);return manage(player)&&(!safe||isEmpty());
    }
    public boolean wireless(Player player){
        if(!id.equals("trade_o_mat")||radio||!(level instanceof ServerLevel world))return false;
        claim(player);
        radio=true;
        register(world);setChanged();return true;
    }
    public List<Trade> offers(){
        if(!terminal||!(level instanceof ServerLevel world))return List.of();
        int max=range();
        var result=new ArrayList<Trade>();
        for(var p:MARKET.getOrDefault(world,Set.of())){
            if(worldPosition.distSqr(p)>max*max||!world.isLoaded(p))continue;
            if(world.getBlockEntity(p) instanceof Trade m&&m.radio&&!m.isRemoved())result.add(m);
        }
        result.sort(Comparator.comparingLong(m->m.worldPosition.asLong()));
        return result;
    }
    private void register(ServerLevel world){
        if(radio&&!registered){
            MARKET.computeIfAbsent(world,k->new HashSet<>()).add(worldPosition);
            registered=true;
        }
    }
    @Override public void setRemoved(){
        if(registered&&level instanceof ServerLevel world&&MARKET.containsKey(world))MARKET.get(world).remove(worldPosition);
        registered=false;super.setRemoved();
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState state){
        if(radio&&level instanceof ServerLevel world)Block.popResource(world,pos,new ItemStack(ic("remote_interface_upgrade")));
        super.preRemoveSideEffects(pos,state);
    }
    @Override public Machine inventoryEndpoint(){return safe||terminal?null:this;}
    @Override public int[] getSlotsForFace(Direction side){return safe||terminal?NOTHING:electric?ELECTRIC:BASIC;}
    @Override public boolean canPlaceItemThroughFace(int slot,ItemStack s,Direction face){
        return !safe&&!terminal&&(slot==INPUT||electric&&slot==CHARGE)&&canPlaceItem(slot,s);
    }
    @Override public boolean canTakeItemThroughFace(int slot,ItemStack s,Direction face){
        return !safe&&!terminal&&(electric?slot==CHARGE&&Charge.get(s)>=Charge.capacity(s):slot==OUT);
    }
    @Override public int slotLimit(int slot){return terminal&&slot==UPGRADE?16:super.slotLimit(slot);}
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(safe)return true;
        if(slot==UPGRADE)return validUpgrade(s);
        if(terminal)return false;
        if(slot==INPUT)return ItemStack.isSameItemSameComponents(getItem(DEMAND),s);
        return slot==DEMAND||(!electric&&slot==OFFER)||(electric&&slot==CHARGE&&Charge.spec(s)!=null);
    }
    private List<ResourceHandler<ItemResource>> neighbors(ServerLevel world){
        var inventories=new ArrayList<ResourceHandler<ItemResource>>(6);
        for(var dir:Mining.SIDES){
            var p=worldPosition.relative(dir);
            if(!world.isLoaded(p))continue;
            if(world.getBlockEntity(p) instanceof Trade privateBlock&&privateBlock.safe){
                if(owner!=null&&owner.equals(privateBlock.owner))inventories.add(VanillaContainerWrapper.of(privateBlock));
                continue;
            }
            var other=Transport.items(world,p,dir.getOpposite());
            if(other!=null&&other.size()>0)inventories.add(other);
        }
        return inventories;
    }
    private int collect(List<ResourceHandler<ItemResource>> handlers,ItemStack requested,int limit,TransactionContext tx){
        int n=0;
        var offer=ItemResource.of(requested);
        for(var other:handlers){
            n+=other.extract(offer,limit-n,tx);
            if(n>=limit)break;
        }
        return n;
    }
    private void checkStock(ServerLevel world){
        if(unlimited)stock=-1;
        else if(getItem(OFFER).isEmpty())stock=0;
        else try(var tx=Transaction.openRoot()){
            var offer=getItem(OFFER);
            stock=collect(neighbors(world),offer,Integer.MAX_VALUE,tx)/offer.getCount();
        }
    }
    private boolean exchange(ServerLevel world){
        var incoming=getItem(INPUT);if(incoming.isEmpty())return false;
        var cost=getItem(DEMAND);
        if(cost.isEmpty()||incoming.getCount()<cost.getCount()||!ItemStack.isSameItemSameComponents(incoming,cost))return false;
        if(electric&&paid>Integer.MAX_VALUE-price)return false;
        var product=getItem(OFFER);
        if(!electric&&(product.isEmpty()||!output(OUT,1,List.of(product),false)))return false;
        if(!unlimited){
            var handlers=neighbors(world);
            try(var tx=Transaction.openRoot()){
                if(!electric&&collect(handlers,product,product.getCount(),tx)!=product.getCount())return false;
                int left=cost.getCount();
                var payment=ItemResource.of(cost);
                for(var handler:handlers){
                    left-=ResourceHandlerUtil.insertStacking(handler,payment,left,tx);
                    if(left<=0)break;
                }
                if(left>0)return false;
                tx.commit();
            }
        }
        incoming.shrink(cost.getCount());
        if(electric)paid+=price;
        else{
            output(OUT,1,List.of(product),true);
            if(stock>0)stock--;
            FactorySounds.play(world,worldPosition,"o-mat");
        }
        trades++;setChanged();return true;
    }
    @Override public void action(int event,Player p){
        if(!manage(p))return;
        if(electric&&event>=0&&event<PRICES.length)price=Math.clamp((long)price+PRICES[event],100,Integer.MAX_VALUE);
        if(id.equals("trade_o_mat")&&event==0&&operator(p)){unlimited=!unlimited;phase=0;}
        setChanged();
    }
    @Override boolean accepts(Direction d){return electric&&d!=facing();}
    @Override boolean sends(Direction d){return electric&&d==facing();}
    @Override int receive(int amount,long time){
        int n=super.receive(Math.min(amount,paid),time);paid-=n;return n;
    }
    @Override protected boolean clock(ServerLevel world){return !safe&&!terminal;}
    @Override boolean perform(ServerLevel server){
        if(electric)outputTier=tier;
        else {
            register(server);
            if(phase++%64==0)checkStock(server);
        }
        return exchange(server);
    }
    @Override protected boolean work(ServerLevel server){
        super.work(server);return radio;
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        String raw=in.getStringOr("Owner","");
        owner=raw.isEmpty()?null:UUID.fromString(raw);
        ownerName=in.getStringOr("OwnerName","");
        price=Math.max(100,in.getIntOr("Price",1000));paid=Math.max(0,in.getIntOr("Paid",0));
        trades=in.getIntOr("Trades",0);unlimited=in.getBooleanOr("Unlimited",false);radio=in.getBooleanOr("Wireless",false);
        phase=0;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        if(owner!=null){out.putString("Owner",owner.toString());out.putString("OwnerName",ownerName);}
        out.putInt("Price",price);out.putInt("Paid",paid);out.putInt("Trades",trades);
        out.putBoolean("Unlimited",unlimited);out.putBoolean("Wireless",radio);
    }
}
