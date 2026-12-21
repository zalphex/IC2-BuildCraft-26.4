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


import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/** Six face attachments and eight separately addressable wire corners on one pipe. */
public final class Mounts {
    private static final Direction[] ALL=Direction.values();
    final Duct parent;
    private final Plug[] plugs=new Plug[6];
    private final int[] wires=new int[8];
    private int powered,emitted,wireCount,gateCount;
    private int[] redstone=new int[6],nextRedstone=new int[6];
    private VoxelShape outline,base;
    private List<Segment> segments;
    public record Segment(AABB box,int a,int b){}
    Mounts(Duct duct){parent=duct;Arrays.fill(wires,-1);}
    public Plug plug(Direction d){return d==null?null:plugs[d.ordinal()];}
    public int signal(Direction d){return redstone[d.ordinal()];}
    void output(Direction d,int strength){
        if(d==null)Arrays.fill(nextRedstone,strength);else nextRedstone[d.ordinal()]=strength;
    }
    public boolean has(String id){for(var plug:plugs)if(plug!=null&&plug.id.equals(id))return true;return false;}
    public boolean has(Direction d,String id){return plug(d)!=null&&plug(d).id.equals(id);}
    public int wire(int i){return i>=0&&i<8?wires[i]:-1;}
    public boolean wired(){return wireCount!=0;}
    public boolean on(int i){return (powered&1<<i)!=0;}
    public boolean color(int dye,boolean active){
        for(int i=0;i<8;i++)if(wires[i]==dye&&(!active||on(i)))return true;
        return false;
    }
    void power(int i,boolean high){
        if(on(i)!=high){powered^=1<<i;parent.sync();}
    }
    boolean emits(int dye){return (emitted&1<<dye)!=0;}
    public boolean addWire(int i,int dye){
        if(i<0||i>7||dye<0||dye>15||wires[i]!=-1)return false;
        wires[i]=dye;wireCount++;parent.rebuild();return true;
    }
    public ItemStack removeWire(int i){
        var stack=wireItem(i);if(stack.isEmpty())return stack;
        wires[i]=-1;wireCount--;powered&=~(1<<i);parent.rebuild();return stack;
    }
    private ItemStack wireItem(int i){return wire(i)<0?ItemStack.EMPTY:stack(DyeColor.byId(wires[i]).getName()+"_wire");}
    static int corner(Vec3 v){return (v.x>.5?0:4)|(v.y>.5?0:2)|(v.z>.5?0:1);}
    static int bit(Direction d){return 4>>d.getAxis().ordinal();}
    static boolean external(int i,Direction d){return ((i&bit(d))==0)==(d.getAxisDirection()==Direction.AxisDirection.POSITIVE);}
    private Map<BlockPos,BlockEntity> preview;
    void preview(Map<BlockPos,BlockEntity> entries){preview=entries;invalidateShape();}
    Mounts adjacent(int i,Direction d){
        if(!external(i,d))return this;
        Duct other=preview==null?parent.pipe(d):preview.get(parent.getBlockPos().relative(d)) instanceof Duct next?next:null;
        if(other==null||other.isRemoved()||other.mounted()==null||parent.blocked(d)||other.blocked(d.getOpposite()))return null;
        if(!parent.connected(d)){
            if(parent.spec.flow()!=Duct.Flow.STRUCTURE&&other.spec.flow()!=Duct.Flow.STRUCTURE)return null;
            if(parent.color()!=-1&&other.color()!=-1&&parent.color()!=other.color())return null;
        }
        return other.mounted();
    }
    public static boolean valid(String name){
        return name.equals("pulsar")||name.equals("timer")||name.equals("light_sensor")
            ||name.equals("pipe_plug")||name.equals("power_adapter")||name.endsWith("_filter")||name.endsWith("_lens")
            ||name.endsWith("_gate")&&!name.equals("flood_gate");
    }
    public boolean attach(Direction side,ItemStack item){
        if(!owns(item)||side==null||plug(side)!=null)return false;
        String id=Stacks.path(item);
        if(!valid(id))return false;
        if((id.endsWith("_lens")||id.endsWith("_filter"))&&!(parent instanceof ItemDuct))return false;
        if((id.equals("power_adapter")||id.equals("pulsar"))&&(!(parent instanceof ResourceDuct r)||!r.drawsPower()))return false;
        var plug=new Plug(side,item);plugs[side.ordinal()]=plug;
        if(plug.gate!=null)gateCount++;
        parent.rebuild();return true;
    }
    public ItemStack detach(Direction side){
        var plug=plug(side);if(plug==null)return ItemStack.EMPTY;
        plugs[side.ordinal()]=null;
        if(plug.gate!=null)gateCount--;
        parent.rebuild();return plug.stack.copy();
    }
    public final class Plug {
        public final String id;
        public final Direction side;
        public final ItemStack stack;
        public final int dye;
        public final boolean lens,filter;
        public final LogicGate gate;
        public final AABB box;
        private boolean manual,showPulsing,showActive;
        private int stage,enabled,queued;
        private long changedAt;
        Plug(Direction side,ItemStack stack){
            this.side=side;this.stack=stack.copyWithCount(1);id=Stacks.path(stack);
            lens=id.endsWith("_lens");filter=id.endsWith("_filter");
            var shade=lens||filter?DyeColor.byName(id.substring(0,id.lastIndexOf('_')),null):null;
            dye=shade==null?-1:shade.getId();
            gate=id.endsWith("_gate")?new LogicGate(parent,side,id):null;
            if(lens||filter)box=plate(side,0,2,3);
            else if(id.equals("power_adapter"))box=plate(side,0,4,3);
            else box=plate(side,2,4,id.equals("pipe_plug")?4:5);
        }
        public boolean solid(){return !lens&&!filter;}
        public boolean running(){return gate!=null?gate.active():showPulsing;}
        public boolean manual(){return manual;}
        public boolean automatic(){return showActive;}
        public double phase(double time){return running()?(stage+Math.max(0,time-changedAt))%20/20:0;}
        public void toggle(){manual=!manual;parent.changed();parent.sync();}
        public void pulse(boolean single){
            if(!id.equals("pulsar"))return;
            if(single)queued=Math.min(Integer.MAX_VALUE-1,queued)+1;else enabled=10;
            parent.changed();
        }
        private void tick(ServerLevel w){
            if(!id.equals("pulsar")||!(parent instanceof ResourceDuct r))return;
            boolean auto=enabled>0||queued>0,on=manual||auto;
            if(enabled>0)enabled--;
            if(on)stage++;else stage=0;
            if(stage>=20){
                stage=0;
                long used=0;
                if(queued==0)used=r.accept(Station.MJ,false);
                else{
                    long n=parent instanceof FluidDuct?Settings.mjPerMillibucket.get()*1000L:Settings.mjPerItem.get();
                    if(r.accept(n,true)==n){used=r.accept(n,false);if(used==n)queued--;}
                }
                if(used>0)ActiveChunks.working(w,parent.getBlockPos());
            }
            if(showPulsing!=on||auto!=showActive){
                showPulsing=on;showActive=auto;parent.sync();parent.changed();
            }else if(on)parent.changed();
        }
        void save(ValueOutput v,boolean display){
            v.store("Plug",ItemStack.CODEC,stack);
            if(gate!=null)gate.save(v,display);
            if(id.equals("pulsar")){
                v.putBoolean("Manual",manual);v.putInt("Stage",stage);v.putInt("Auto",enabled);
                v.putInt("Pulse",queued);v.putBoolean("Running",showPulsing);v.putBoolean("Active",showActive);
            }
        }
        void read(ValueInput v){
            if(gate!=null)gate.load(v);
            if(id.equals("pulsar")){
                manual=v.getBooleanOr("Manual",false);stage=Math.clamp(v.getIntOr("Stage",0),0,19);
                enabled=Math.clamp(v.getIntOr("Auto",0),0,10);queued=Math.max(0,v.getIntOr("Pulse",0));
                showPulsing=v.getBooleanOr("Running",false);showActive=v.getBooleanOr("Active",false);
                changedAt=parent.getLevel()==null?0:parent.getLevel().getGameTime();
            }
        }
    }
    void tick(ServerLevel w){
        int broadcast=0;
        var pos=parent.getBlockPos();
        Arrays.fill(nextRedstone,0);
        for(var plug:plugs)if(plug!=null){
            if(plug.gate!=null)broadcast|=plug.gate.tick(w);
            else plug.tick(w);
        }
        if(broadcast!=emitted){emitted=broadcast;WireGrid.dirty(parent);}
        if(!Arrays.equals(nextRedstone,redstone)){
            int[] last=redstone;redstone=nextRedstone;nextRedstone=last;
            var block=parent.getBlockState().getBlock();
            w.updateNeighborsAt(pos,block);
            for(var side:ALL)if(redstone[side.ordinal()]!=last[side.ordinal()])w.updateNeighborsAt(pos.relative(side),block);
        }
    }
    void drops(List<ItemStack> into){
        for(var p:plugs)if(p!=null)into.add(p.stack.copy());
        for(int i=0;i<8;i++)if(wires[i]!=-1)into.add(wireItem(i));
    }
    void save(ValueOutput out,boolean display){
        for(var p:plugs)if(p!=null)p.save(out.child(p.side.getName()),display);
        if(wired())out.putIntArray("Wires",wires.clone());
        out.putInt("Powered",powered);
    }
    void load(ValueInput in){
        invalidateShape();Arrays.fill(plugs,null);gateCount=wireCount=emitted=0;
        for(var side:ALL)in.child(side.getName()).ifPresent(v->{
            var stack=v.read("Plug",ItemStack.CODEC).orElse(ItemStack.EMPTY);
            if(!owns(stack)||!valid(Stacks.path(stack)))return;
            var plug=new Plug(side,stack);plugs[side.ordinal()]=plug;plug.read(v);
            if(plug.gate!=null)gateCount++;
        });
        var a=in.getIntArray("Wires").orElseGet(()->new int[0]);
        for(int i=0;i<8;i++){
            wires[i]=i<a.length?Math.clamp(a[i],-1,15):-1;
            if(wires[i]>=0)wireCount++;
        }
        powered=in.getIntOr("Powered",0)&255;
    }

    private static AABB plate(Direction side,int start,int end,int margin){
        int axis=side.getAxis().ordinal();
        double[] a={margin,margin,margin},b={16-margin,16-margin,16-margin};
        boolean positive=side.getAxisDirection()==Direction.AxisDirection.POSITIVE;
        a[axis]=positive?16-end:start;b[axis]=positive?16-start:end;
        return new AABB(a[0]/16,a[1]/16,a[2]/16,b[0]/16,b[1]/16,b[2]/16);
    }
    private static AABB cable(int i,Direction d,boolean outside){
        double[] a={(i&4)==0?12:3,(i&2)==0?12:3,(i&1)==0?12:3},b={a[0]+1,a[1]+1,a[2]+1};
        if(d!=null){
            int k=d.getAxis().ordinal();boolean positive=(i&bit(d))==0;
            a[k]=outside?(positive?13:0):4;b[k]=outside?(positive?16:3):12;
        }
        return new AABB(a[0]/16,a[1]/16,a[2]/16,b[0]/16,b[1]/16,b[2]/16);
    }
    void invalidateShape(){segments=null;outline=null;}
    public List<Segment> segments(){
        if(!wired())return List.of();
        if(segments!=null)return segments;
        var all=new ArrayList<Segment>();
        for(int i=0;i<8;i++)if(wires[i]>=0){
            all.add(new Segment(cable(i,null,false),i,-1));
            for(var d:ALL){
                int j=i^bit(d);
                boolean external=external(i,d);
                if(!external&&i>j)continue;
                var m=adjacent(i,d);
                if(m!=null&&m.wire(j)==wires[i])all.add(new Segment(cable(i,d,external),i,external?-1:j));
            }
        }
        return segments=List.copyOf(all);
    }
    VoxelShape shape(VoxelShape plain){
        if(outline!=null&&base==plain)return outline;
        VoxelShape result=plain;
        for(var plug:plugs)if(plug!=null)result=Shapes.or(result,Shapes.create(plug.box));
        for(var wire:segments())result=Shapes.or(result,Shapes.create(wire.box));
        base=plain;return outline=result;
    }
    private static Vec3 local(BlockHitResult hit){return hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos()));}
    private Plug at(BlockHitResult hit){
        var v=local(hit);
        for(var p:plugs)if(p!=null&&p.box.inflate(.0001).contains(v))return p;
        return null;
    }
    private Segment segment(BlockHitResult hit){
        var v=local(hit);
        for(var wire:segments())if(wire.box.inflate(.0001).contains(v))return wire;
        return null;
    }
    public ItemStack pick(BlockHitResult hit){
        var plug=at(hit);if(plug!=null)return plug.stack.copy();
        var wire=segment(hit);return wire==null?ItemStack.EMPTY:wireItem(wire.a);
    }
    public boolean remove(Player player,BlockHitResult hit){
        var plug=at(hit);var wire=segment(hit);
        if(plug==null&&wire==null)return false;
        if(parent.getLevel() instanceof ServerLevel w){
            ItemStack item;
            if(plug!=null)item=detach(plug.side);
            else{
                item=removeWire(wire.a);
                if(wire.b>=0&&!removeWire(wire.b).isEmpty())item.grow(1);
            }
            if(!player.hasInfiniteMaterials())Block.popResource(w,parent.getBlockPos(),item);
        }
        return true;
    }
    boolean activate(Player player,BlockHitResult hit){
        var plug=at(hit);
        if(plug==null)return false;
        if(plug.gate!=null){
            if(!player.level().isClientSide())plug.gate.open(player);
            return true;
        }
        if(!plug.id.equals("pulsar"))return false;
        if(parent.getLevel() instanceof ServerLevel w){
            plug.toggle();
            w.playSound(null,parent.getBlockPos(),SoundEvents.LEVER_CLICK,SoundSource.BLOCKS,.3f,plug.manual?.6f:.5f);
        }
        return true;
    }
    public static InteractionResult interact(Duct pipe,Player user,InteractionHand hand,BlockHitResult hit){
        var s=user.getItemInHand(hand);
        var mounted=pipe.mounted();
        if(mounted!=null&&mounted.activate(user,hit))return InteractionResult.SUCCESS;
        if(!owns(s))return InteractionResult.PASS;
        String id=Stacks.path(s);
        Direction side=Duct.part(hit);if(side==null)side=hit.getDirection();
        var w=user.level();boolean ok;
        if(!user.mayUseItemAt(pipe.getBlockPos(),side,s))return InteractionResult.FAIL;
        if(id.endsWith("_wire")){
            if(w.isClientSide())return InteractionResult.SUCCESS;
            int color=DyeColor.byName(id.substring(0,id.length()-5),DyeColor.WHITE).getId();
            int corner=corner(local(hit));
            var piece=mounted==null?null:mounted.segment(hit);
            if(piece!=null&&piece.b<0){
                corner=piece.a;
                var dir=hit.getDirection();
                if(external(corner,dir)){
                    pipe=pipe.pipe(dir);
                    if(pipe==null||!user.mayUseItemAt(pipe.getBlockPos(),dir.getOpposite(),s))return InteractionResult.FAIL;
                }
                corner^=bit(dir);
            }
            ok=pipe.fittings().addWire(corner,color);
        }else if(valid(id)){
            if(w.isClientSide())return InteractionResult.SUCCESS;
            ok=pipe.fittings().attach(side,s);
        }else return InteractionResult.PASS;
        if(!ok)return InteractionResult.FAIL;
        Milestones.fitted(user,id);
        if(!user.hasInfiniteMaterials())s.shrink(1);
        var at=pipe.getBlockPos();
        Blocks.STONE.defaultBlockState().getSounds(w).placeSound().ifPresent(sound->w.playSound(null,at,sound.value(),SoundSource.BLOCKS,1,.8f));
        return InteractionResult.SUCCESS;
    }
}
