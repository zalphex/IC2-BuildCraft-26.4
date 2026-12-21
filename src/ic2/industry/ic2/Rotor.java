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

/** The rotor plane is one block forward. Kinetic supply is on the other side. */
public final class Rotor extends IndustrialMachine implements Drive {
    public record Spec(String id,int diameter,int life,float efficiency,int min,int max){}
    public static final Map<String,Spec> TYPES;
    private static final int[] SLOTS={0};
    static {
        var specs=new LinkedHashMap<String,Spec>();
        for(var row:Content.rows(Rotor.class,"ic2-rotors.tsv"))specs.put(row[0],new Spec(row[0],Integer.parseInt(row[1]),
            Integer.parseInt(row[2]),Float.parseFloat(row[3]),Integer.parseInt(row[4]),Integer.parseInt(row[5])));
        TYPES=Map.copyOf(specs);
    }
    static final class Blade extends Item {
        final Spec spec;
        Blade(Properties props,Spec spec){super(props.durability(spec.life()).setNoCombineRepair());this.spec=spec;}
        @Override public void appendHoverText(ItemStack s,TooltipContext c,net.minecraft.world.item.component.TooltipDisplay display,
            java.util.function.Consumer<net.minecraft.network.chat.Component> lines,TooltipFlag flags){
            lines.accept(net.minecraft.network.chat.Component.translatable("ic2.itemrotor.wind.info",spec.min,spec.max));
        }
    }
    public final boolean waterWheel;
    private int countdown,obstructions,cross,shore;
    private float rotation;
    private boolean ocean,river,blocked;
    private double strength;
    private Direction sampled;
    private String last="";
    Rotor(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        waterWheel=id.equals("water_kinetic_generator");
    }
    public Spec spec(){return getItem(0).getItem() instanceof Blade b?b.spec:null;}
    public int diameter(){var p=spec();return p==null?0:waterWheel&&!ocean?(p.diameter+1)*2/3:p.diameter;}
    public int obstructions(){return obstructions;}
    public float speed(){return rotation;}
    public int shore(){return shore;}
    public boolean obstructed(){return blocked;}
    public double strength(){return strength;}
    public boolean validBiome(){return !waterWheel||ocean||river;}
    @Override public int slotLimit(int n){return 1;}
    @Override public boolean canPlaceItem(int slot,ItemStack s){return slot==0&&s.getItem() instanceof Blade b&&(!waterWheel||!b.spec.id.equals("rotor_wood"));}
    @Override public int[] getSlotsForFace(Direction side){return SLOTS;}
    @Override public boolean canTakeItemThroughFace(int n,ItemStack stack,Direction side){return false;}
    @Override public int bandwidth(Kind kind,Direction side){return kind==Kind.KU&&side==facing().getOpposite()?produced:0;}
    @Override public int draw(Kind kind,Direction side,int request,boolean simulate){return Math.min(request,bandwidth(kind,side));}
    private boolean sea(ServerLevel world,BlockPos pos){
        var b=world.isLoaded(pos)?world.getBiome(pos):world.getUncachedBiome(pos.getX(),pos.getY(),pos.getZ());
        return b.is(net.minecraft.tags.BiomeTags.IS_OCEAN)||b.is(net.minecraft.tags.BiomeTags.IS_RIVER);
    }
    private void survey(ServerLevel world){
        sampled=facing();
        var biome=world.getBiome(worldPosition);
        ocean=biome.is(net.minecraft.tags.BiomeTags.IS_OCEAN);
        river=biome.is(net.minecraft.tags.BiomeTags.IS_RIVER);
        if(!ocean&&!river){shore=0;return;}
        for(int i=1;i<200;i++){
            if(!sea(world,worldPosition.relative(sampled,i))){shore=i;return;}
            if(!sea(world,worldPosition.relative(sampled,-i))){shore=-i;return;}
        }
        shore=200;
    }
    public int checkSpace(ServerLevel world,boolean rotorOnly){
        var forward=facing();
        if(forward.getAxis().isVertical())return -1;
        var right=forward.getClockWise();
        int diameter=diameter(),radius=diameter/2*(rotorOnly?1:2),length=rotorOnly?1:diameter*3;
        var pos=new BlockPos.MutableBlockPos();
        int result=0;
        var chunks=world.getChunkSource();
        net.minecraft.world.level.chunk.LevelChunk cached=null;
        int cx=Integer.MIN_VALUE,cz=Integer.MIN_VALUE;
        for(int y=-radius;y<=radius;y++)for(int x=-radius;x<=radius;x++){
            boolean occupied=false;
            int baseX=worldPosition.getX()+x*right.getStepX();
            int baseZ=worldPosition.getZ()+x*right.getStepZ();
            for(int z=rotorOnly?1:-length;z<=length;z++){
                pos.set(baseX+z*forward.getStepX(),worldPosition.getY()+y,baseZ+z*forward.getStepZ());
                if(cx!=(pos.getX()>>4)||cz!=(pos.getZ()>>4)){
                    cx=pos.getX()>>4;cz=pos.getZ()>>4;cached=chunks.getChunkNow(cx,cz);
                }
                if(cached==null){
                    if(rotorOnly)return 1;
                    continue;
                }
                var state=cached.getBlockState(pos);
                if(waterWheel?state.is(net.minecraft.world.level.block.Blocks.WATER):state.isAir())continue;
                if(rotorOnly)return 1;
                if(!pos.equals(worldPosition)&&state.getBlock() instanceof MachineBlock b&&b.id.equals(id))return -1;
                occupied=true;
            }
            if(occupied)result++;
        }
        return result;
    }
    private int wind(ServerLevel server,Spec spec,double factor){
        strength=Math.max(0,Environment.wind(server,worldPosition.getY())*factor);
        rotation=(float)Math.clamp((strength-spec.min)/spec.max,0,2);
        if(strength<spec.min)return 0;
        produced=(int)(strength*10*Balance.KU_WIND.get()*spec.efficiency);
        return strength>spec.max?4:1;
    }
    private int water(ServerLevel server,Spec spec,double factor) {
        int flow;
        if(ocean) {
            float tide=(float)Math.sin(server.getOverworldClockTime()*Math.PI/6000.0);
            tide*=Math.abs(tide);
            rotation=(float)(tide*Math.abs(shore)/100F*factor);
            flow=(int)((int)(rotation*3000F)*spec.efficiency);
            if(shore>0)rotation=-rotation;
        }else{
            rotation=Math.clamp(Math.abs(shore),20,50)/50F;
            flow=(int)((int)(rotation*1000F)*(spec.efficiency*(1.0F-0.3F*server.getRandom().nextFloat()-0.1F*obstructions/cross)));
            if(facing()==Direction.EAST||facing()==Direction.NORTH)rotation=-rotation;
        }
        produced=(int)Math.abs(flow*0.2F*Balance.KU_WATER.get());
        return ocean?2:1;
    }
    private void calculate(ServerLevel server){
        produced=0;rotation=0;obstructions=0;blocked=false;strength=0;
        if(waterWheel&&sampled!=facing())survey(server);
        var spec=spec();
        if(spec==null||!validBiome()||!canPlaceItem(0,getItem(0)))return;
        if(checkSpace(server,true)!=0){blocked=true;return;}
        int size=diameter()/2*4+1;
        cross=size*size;
        obstructions=checkSpace(server,false);
        if(obstructions<0){blocked=true;return;}
        if(obstructions<=(diameter()+1)/2)obstructions=0;
        double fraction=(double)obstructions/cross;
        int wear=waterWheel?water(server,spec,1-fraction*fraction):wind(server,spec,1-fraction*fraction);
        if(wear>0){
            var stack=getItem(0);
            int next=stack.getDamageValue()+wear;
            if(next>=spec.life){setItem(0,ItemStack.EMPTY);produced=0;rotation=0;}
            else stack.setDamageValue(next);
            setChanged();
        }
    }
    @Override boolean perform(ServerLevel server){
        if(countdown--<=0||spec()==null&&!last.isEmpty()){
            float previous=rotation;
            countdown=(waterWheel?20:32)-1;
            calculate(server);
            String current=spec()==null?"":spec().id();
            if(previous!=rotation||!last.equals(current)){
                last=current;
                server.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),2);
            }
        }
        return produced>0;
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket(){
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public net.minecraft.nbt.CompoundTag getUpdateTag(HolderGetter.Provider registries){
        return saveCustomOnly(registries);
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        rotation=in.getFloatOr("RotorSpeed",0);ocean=in.getBooleanOr("Ocean",false);river=in.getBooleanOr("River",false);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        out.putFloat("RotorSpeed",rotation);out.putBoolean("Ocean",ocean);out.putBoolean("River",river);
    }
}
