package industry.ic2;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.*;

/** Profile-specific ratings are obtained from the same factories used on placement.
 * The catalogue retains immutable ratings only, never block entities or worlds. */
final class ItemDetails {
    private record Rating(int tier,int low,int capacity,int slots,int tank){
        static Rating read(MachineBlock block){
            var machine=(IndustrialMachine)block.newBlockEntity(BlockPos.ZERO,block.defaultBlockState());
            int tier=machine.outputTier()>0?machine.outputTier():machine.tier();
            return new Rating(tier,machine.isTransformer()?machine.outputTier():0,
                machine.isStorage()?machine.energyCapacity():0,machine.getContainerSize(),machine.capacity());
        }
    }
    private static final Map<MachineBlock,Rating> ratings=new ConcurrentHashMap<>();
    private static MutableComponent tr(String key,Object... values){
        return Component.translatable("ic2."+key,values);
    }
    private static Component amount(int n){return tr("spec.amount",n);}
    private static Component fluid(String id){
        return Component.translatableWithFallback("fluid."+id.replace(':','.'),id);
    }
    private static void machine(MachineBlock block,String name,ItemStack s,List<Component> lines){
        if(!Balance.ready())return;
        var rating=ratings.computeIfAbsent(block,Rating::read);
        int tier=switch(name){
            case "miner"->Balance.MINER_TIER.get();
            case "advanced_miner"->Math.min(5,2+Balance.MINER_TIER.get());
            case "matter_generator"->Balance.MATTER_TIER.get();
            case "mass_fabricator"->Balance.MASS_TIER.get();
            default->rating.tier;
        };
        if(tier>0)lines.add(tr("item.tooltip.PowerTier",tier));
        if(rating.capacity>0){
            lines.add(tr("item.tooltip.Output").append(" "+EnergyGrid.power(tier)+" ").append(tr("generic.text.EUt"))
                .append("  ").append(tr("item.tooltip.Capacity")).append(" "+rating.capacity+" ").append(tr("generic.text.EU")));
            int stored=Math.clamp(Stacks.data(s).getIntOr("energy",0),0,rating.capacity);
            lines.add(tr("item.tooltip.Store").append(" "+stored+" ").append(tr("generic.text.EU")));
        }else if(rating.low>0){
            lines.add(tr("item.tooltip.Low").append(" "+EnergyGrid.power(rating.low)+" ").append(tr("generic.text.EUt"))
                .append("  ").append(tr("item.tooltip.High")).append(" "+EnergyGrid.power(rating.low+1)+" ").append(tr("generic.text.EUt")));
        }else if(name.endsWith("_storage_box")){
            lines.add(tr("spec.carry"));lines.add(tr("spec.slots",rating.slots));
        }else if(name.endsWith("_tank")||name.equals("tank")){
            lines.add(tr("item.tooltip.Capacity").append(" ").append(amount(rating.tank)));
            var data=Stacks.data(s);
            String key=data.getStringOr("tankFluid","");int n=data.getIntOr("tankAmount",0);
            if(key.isEmpty()||n<=0)lines.add(tr("item.FluidContainer.Empty"));
            else{
                var spec=FluidCatalog.spec(key);
                lines.add(fluid(key).copy().append("  ").append(amount(n)));
                if(spec!=null||key.equals("minecraft:water")||key.equals("minecraft:lava"))
                    lines.add(tr(spec!=null&&spec.gas()?"spec.gas":"spec.liquid"));
            }
        }else if(name.equals("coke_kiln")){
            lines.add(tr("spec.kilnBase"));lines.add(tr("spec.kilnCenter"));lines.add(tr("spec.kilnTop"));
        }else if(name.equals("uu_assembly_bench")||name.equals("mass_fabricator")&&!IC2Profile.classic()){
            lines.add(tr("spec.replica",Stacks.of(name.equals("uu_assembly_bench")?"ic2:replicator":"ic2:matter_generator").getHoverName()));
        }
    }
    private static String volume(double buckets){
        String[] units={" B"," mB"," µB"," nB"," pB"," fB"};
        int i=0;
        while(buckets!=0&&buckets<1&&i<units.length-1){buckets*=1000;i++;}
        return BigDecimal.valueOf(buckets).round(new MathContext(4)).stripTrailingZeros().toPlainString()+units[i];
    }
    static void describe(ItemStack stack,List<Component> lines){
        if(stack.isEmpty())return;
        var id=BuiltInRegistries.ITEM.getKey(stack.getItem());
        if(!id.getNamespace().equals("ic2"))return;
        String name=id.getPath();
        if(stack.getItem() instanceof BlockItem item){
            if(item.getBlock() instanceof Conduit c&&c.wire!=null){
                lines.add(Component.literal(c.wire.capacity()+" ").append(tr("generic.text.EUt")));
                String loss=BigDecimal.valueOf(c.wire.loss()).setScale(3,RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
                lines.add(tr("cable.tooltip.loss",loss));
            }else if(item.getBlock() instanceof LiquidPipe.PipeBlock){
                int n=LiquidPipe.pipeVolume(name);
                lines.add(tr("spec.rate",n).withStyle(ChatFormatting.WHITE));
                lines.add(tr("spec.inner",n).withStyle(ChatFormatting.WHITE));
                lines.add(tr("spec.connect").withStyle(ChatFormatting.GOLD));
            }else if(item.getBlock() instanceof MachineBlock b)machine(b,name,stack,lines);
            return;
        }
        switch(name){
            case "pump_lv","pump_mv" -> lines.add(tr("spec.attach",20*LiquidPipe.coverRate(stack)));
            case "frequency_transmitter"->{
                var pos=Stacks.data(stack).read("ic2_target",BlockPos.CODEC).orElse(null);
                lines.add(pos==null?tr("frequency_transmitter.tooltip.blank"):
                    tr("frequency_transmitter.tooltip.target",pos.getX(),pos.getY(),pos.getZ()));
            }
            case "remote"->{
                int n=Dynamite.targets(stack).size();if(n>0)lines.add(tr("spec.linked",n));
            }
            case "crystal_memory"->{
                var stored=PatternMachine.disk(stack);
                if(stored.isEmpty())lines.add(tr("item.CrystalMemory.tooltip.Empty"));
                else{
                    lines.add(tr("item.CrystalMemory.tooltip.Item").append(" ").append(stored.getHoverName()));
                    double price=Stacks.data(stack).getDoubleOr("ic2_uu_buckets",-1);
                    if(Double.isFinite(price)&&price>=0)lines.add(tr("item.CrystalMemory.tooltip.UU-Matter").append(" "+volume(price)));
                }
            }
            case "wind_meter"->{lines.add(tr("wind_meter.tooltipA"));lines.add(tr("wind_meter.tooltipB"));}
            case "forge_hammer","cutter"->lines.add(tr("item.ItemTool.tooltip.UsesLeft",stack.getMaxDamage()-stack.getDamageValue()));
            case "fluid_cell"->{
                int n=Stacks.volume(stack);
                lines.add(n==0?tr("item.FluidContainer.Empty"):fluid(Stacks.fluid(stack)).copy().append("  ").append(amount(n)));
            }
            default->{
                if(stack.getItem() instanceof Painter painter)lines.add(Component.translatable("item.minecraft."+painter.tint.getName()+"_dye"));
                int hardness=IndustrialMachine.bladeStrength(stack);
                if(hardness>0){
                    lines.add(tr((hardness==3?"Iron":hardness==6?"AdvIron":"Diamond")+"BlockCuttingBlade.info"));
                    lines.add(tr("CuttingBlade.hardness",hardness));
                }
            }
        }
    }
    private ItemDetails(){}
}
