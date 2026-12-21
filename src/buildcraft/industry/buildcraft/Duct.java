package industry.buildcraft;

import industry.ic2.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.storage.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.*;
import static industry.buildcraft.BuildCraft.*;

import net.neoforged.neoforge.model.data.*;
public class Duct extends Station {
    public record Appearance(int dye,int paint,int shift,Direction selected){
        public static final Appearance DEFAULT=new Appearance(-1,0,0,null);
    }
    public static final ModelProperty<Appearance> VIEW=new ModelProperty<>();
    private ModelData baked=ModelData.EMPTY;
    private long wireKey;
    @Override public ModelData getModelData(){return baked;}
    private void updateMesh(){
        long wires=0;
        if(installed!=null){
            for(var side:ALL){
                var p=installed.plug(side);
                if(p!=null&&p.solid())wires|=1L<<(40+side.ordinal());
            }
            if(installed.wired())for(int i=0;i<8;i++)wires|=(long)(installed.wire(i)+1)<<(i*5);
        }
        if(wires!=wireKey){
            wireKey=wires;
            if(level!=null)for(var d:ALL){
                var next=pipe(d);
                if(next!=null&&next.mounted()!=null)next.mounted().invalidateShape();
            }
        }
        var fresh=new Appearance(color,paint,shift,selected);
        if(fresh.equals(baked.get(VIEW)))return;
        baked=ModelData.of(VIEW,fresh);
        if(level!=null&&level.isClientSide()){
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
        }
    }
    public enum Flow {ITEM,FLUID,POWER,RF,STRUCTURE}
    public record Spec(Flow flow,String material,int rate,int parameter,boolean input){}
    private static final Map<String,Spec> SPECS=new LinkedHashMap<>();
    static {
        for(var r:rows("pipes"))SPECS.put(r[0],new Spec(Flow.valueOf(r[1].toUpperCase(Locale.ROOT)),r[2],
            Integer.parseInt(r[3]),Integer.parseInt(r[4]),r[5].equals("1")));
    }
    private static final Set<String> SEPARATE=Set.of("cobblestone","stone","quartz");
    protected static final Direction[] ALL=Direction.values();
    protected Direction selected;
    private boolean refresh=true;
    private Mounts installed;
    public Mounts fittings(){if(installed==null)installed=new Mounts(this);return installed;}
    public Mounts mounted(){return installed;}
    public Mounts.Plug plug(Direction d){return installed==null||d==null?null:installed.plug(d);}
    public int outputSignal(Direction d){return installed==null?0:installed.signal(d);}
    public void setDye(int n){
        if(paint!=n&&n>=0&&n<16&&(material.equals("daizuli")||material.equals("lapis"))){paint=n;changed();sync();}
    }
    void rebuild(){
        if(installed!=null)installed.invalidateShape();
        reconnect();WireGrid.dirty(this);sync();
    }
    @Override public void onLoad(){super.onLoad();if(installed!=null)WireGrid.dirty(this);}
    @Override public void setRemoved(){if(installed!=null)WireGrid.dirty(this);super.setRemoved();}
    @Override public void addDrops(List<ItemStack> drops){
        super.addDrops(drops);if(installed!=null)installed.drops(drops);
    }
    @Override public InteractionResult interact(Player user,InteractionHand hand,BlockHitResult hit){
        var result=Mounts.interact(this,user,hand,hit);
        return result==InteractionResult.PASS?super.interact(user,hand,hit):result;
    }
    @Override public boolean open(Player user,BlockHitResult hit){
        if(installed!=null&&installed.activate(user,hit))return true;
        return super.open(user,hit);
    }
    protected int color=-1,paint,shift;
    public final Spec spec;
    public final String material;
    public static Spec spec(String id){return SPECS.get(id);}
    static Duct create(BlockPos pos,BlockState state){
        return switch(spec(Content.id(state)).flow()){
            case FLUID->new FluidDuct(pos,state);
            case POWER,RF->new PowerDuct(pos,state);
            case ITEM->switch(spec(Content.id(state)).material()){
                case "obsidian"->new Obsidian(pos,state);
                case "stripes"->new Stripes(pos,state);
                default->new ItemDuct(pos,state);
            };
            default->new Duct(pos,state);
        };
    }
    Duct(BlockPos pos,BlockState state){super(pos,state,0);spec=spec(id);material=spec.material();}
    public boolean connected(Direction d){return d!=null&&getBlockState().getValue(DuctBlock.arm(d));}
    public boolean wooden(){return material.equals("wood")||material.equals("diamond_wood")||material.equals("emzuli");}
    public boolean extractor(){return wooden()&&(spec.flow==Flow.ITEM||spec.flow==Flow.FLUID);}
    public boolean limiter(){return (spec.flow==Flow.POWER||spec.flow==Flow.RF)&&(material.equals("iron")||material.equals("diamond"));}
    public boolean iron(){return material.equals("iron")&&!limiter();}
    public int color(){return color;}
    public Direction selected(){return selected;}
    public int paint(){return paint;}
    public int shift(){return shift;}
    public ItemStack product(){return Brush.color(stack(id),color);}
    @Override public void placed(net.minecraft.world.entity.LivingEntity placer,ItemStack stack){
        super.placed(placer,stack);paint(Brush.color(stack));
    }
    public void paint(int color){
        if(color==this.color||color< -1||color>15)return;
        this.color=color;reconnect();sync();
    }
    protected void reconnect(){
        changed();refresh=true;invalidateCapabilities();
        if(level!=null&&!level.isClientSide())level.updateNeighborsAt(worldPosition,getBlockState().getBlock());
    }
    @Override public void neighbor(Block changed){refresh=true;if(installed!=null)installed.invalidateShape();}
    protected boolean blocked(Direction d){var plug=plug(d);return plug!=null&&plug.solid();}
    /** Establish pipe links for a detached schematic using only the blocks in that schematic. */
    public void preview(Map<BlockPos,BlockEntity> tiles,java.util.function.Function<BlockPos,BlockState> states){
        if(level!=null)throw new IllegalStateException("Preview must be detached");
        var state=getBlockState();
        for(var direction:ALL){
            var other=worldPosition.relative(direction);
            boolean link=false;
            if(!blocked(direction)){
                if(tiles.get(other) instanceof Duct pipe)link=!pipe.blocked(direction.getOpposite())&&links(pipe);
                else if(spec.flow==Flow.ITEM&&!material.equals("sandstone")){
                    var block=states.apply(other).getBlock();
                    link=tiles.get(other) instanceof Container||block instanceof HopperBlock||block instanceof BarrelBlock||
                        block instanceof AbstractFurnaceBlock||block instanceof DispenserBlock||block instanceof BrewingStandBlock||
                        block instanceof CrafterBlock||block instanceof ChiseledBookShelfBlock||block instanceof ComposterBlock;
                }
            }
            state=state.setValue(DuctBlock.arm(direction),link);
        }
        setBlockState(state);
        if(installed!=null)installed.preview(tiles);
        updateMesh();
    }
    public boolean links(Duct other){
        if(spec.flow!=other.spec.flow||spec.flow==Flow.RF&&!Settings.rfPipes()||color!=-1&&other.color!=-1&&color!=other.color)return false;
        if(SEPARATE.contains(material)&&SEPARATE.contains(other.material))return material.equals(other.material);
        if(wooden()&&other.wooden())return false;
        return !material.equals(other.material)||!material.equals("obsidian")&&!material.equals("stripes");
    }
    protected boolean connects(ServerLevel world,Direction dir,BlockPos pos){
        if(spec.flow==Flow.RF&&!Settings.rfPipes()||blocked(dir)||!world.isLoaded(pos))return false;
        var back=dir.getOpposite();
        if(world.getBlockEntity(pos) instanceof Duct pipe){
            if(!pipe.blocked(back))return links(pipe);
            return spec.flow==Flow.POWER&&pipe.receiver(back)!=null;
        }
        if(material.equals("sandstone"))return false;
        return switch(spec.flow){
            case ITEM->Transport.items(world,pos,back)!=null||world.getBlockEntity(pos) instanceof Station s&&s.providesItems(back);
            case FLUID->Transport.fluids(world,pos,back)!=null;
            case POWER->Joules.at(world,pos,back)!=null||spec.input&&world.getBlockEntity(pos) instanceof Engine engine
                &&engine.facing()==back&&engine.kind!=Engine.Kind.DYNAMO&&engine.kind!=Engine.Kind.REDSTONE;
            case RF->world.getCapability(net.neoforged.neoforge.capabilities.Capabilities.Energy.BLOCK,pos,back)!=null;
            default->false;
        };
    }
    protected Duct pipe(Direction dir){
        var next=worldPosition.relative(dir);
        return level.isLoaded(next)&&level.getBlockEntity(next) instanceof Duct pipe?pipe:null;
    }
    public boolean valid(Direction d){
        if(d==null)return false;
        if(material.equals("daizuli"))return true;
        if(material.equals("stripes"))return !connected(d)&&!blocked(d);
        if(!connected(d))return false;
        if(extractor())return pipe(d)==null;
        return iron();
    }
    public void select(Direction d){
        if(d==selected||d!=null&&!valid(d))return;
        selected=d;changed();sync();
    }
    private void rotate(){
        Direction d=selected;
        for(int i=0;i<6;i++)if(valid(d=next(d))){select(d);return;}
        select(null);
    }
    public void refresh(ServerLevel world){
        refresh=false;
        var old=getBlockState();var state=old;
        for(var d:ALL)state=state.setValue(DuctBlock.arm(d),connects(world,d,worldPosition.relative(d)));
        if(old!=state){
            world.setBlockAndUpdate(worldPosition,state);
            if(installed!=null){installed.invalidateShape();WireGrid.dirty(this);}
            invalidateCapabilities();
        }
        if((extractor()||iron()||material.equals("daizuli"))&&!valid(selected))rotate();
    }
    public static Direction part(BlockHitResult hit){
        var vec=hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos()));
        if(vec.x<.249)return Direction.WEST;if(vec.x>.751)return Direction.EAST;
        if(vec.y<.249)return Direction.DOWN;if(vec.y>.751)return Direction.UP;
        if(vec.z<.249)return Direction.NORTH;if(vec.z>.751)return Direction.SOUTH;
        return null;
    }
    @Override public boolean wrench(Player player,BlockHitResult hit){
        Direction side=part(hit);
        if(material.equals("lapis")||material.equals("daizuli")&&(side==null||side==selected)){
            paint=(paint+(player.isShiftKeyDown()?15:1))&15;
        }else if(limiter()){
            shift=(shift+1)%7;
            player.sendOverlayMessage(Component.translatable("legacy.buildcraft.chat.pipe."+(spec.flow==Flow.RF||Settings.displayRF()?"rf":"power")+".iron.mode",this instanceof PowerDuct power?power.displayLimit():0));
        }else if(extractor()||iron()||material.equals("daizuli")){
            if(side==null)rotate();else select(side);
        }else return false;
        changed();sync();return true;
    }
    @Override protected boolean work(ServerLevel world){
        if(refresh)refresh(world);
        boolean active=flow(world);
        if(installed!=null&&!isRemoved())installed.tick(world);
        return active;
    }
    protected boolean flow(ServerLevel world){return false;}
    @Override protected void loadAdditional(ValueInput in){super.loadAdditional(in);readState(in);refresh=true;}
    private void readState(ValueInput in){
        color=Math.clamp(in.getIntOr("Color",-1),-1,15);paint=in.getIntOr("Paint",0)&15;
        shift=Math.clamp(in.getIntOr("Shift",0),0,6);int side=in.getIntOr("Selected",-1);
        selected=side>=0&&side<6?ALL[side]:null;
        if(in.child("Mounts").isPresent())fittings().load(in.childOrEmpty("Mounts"));else installed=null;
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);out.putInt("Color",color);out.putInt("Paint",paint);out.putInt("Shift",shift);
        out.putInt("Selected",selected==null?-1:selected.ordinal());
        if(installed!=null)installed.save(out.child("Mounts"),false);
    }
    @Override protected void writeDisplay(CompoundTag tag,HolderGetter.Provider registries){
        tag.putInt("Color",color);tag.putInt("Paint",paint);tag.putInt("Shift",shift);
        tag.putInt("Selected",selected==null?-1:selected.ordinal());
        if(installed!=null){
            var out=TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,registries);
            installed.save(out,true);tag.put("Mounts",out.buildResult());
        }
    }
    @Override public void handleUpdateTag(ValueInput in){
        readState(in);
        updateMesh();
    }
}
