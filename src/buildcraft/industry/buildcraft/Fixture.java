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


import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.*;
import net.minecraft.world.entity.decoration.painting.*;

/** Supported blueprint entities. No reflection, arbitrary EntityType creation, passengers or UUID copying. */
public final class Fixture {
    private static final Set<String> TYPES=Set.of("painting","item_frame","glow_item_frame","end_crystal","armor_stand",
        "minecart","chest_minecart","hopper_minecart","tnt_minecart","furnace_minecart");
    private static final EquipmentSlot[] SLOTS={EquipmentSlot.MAINHAND,EquipmentSlot.OFFHAND,EquipmentSlot.FEET,
        EquipmentSlot.LEGS,EquipmentSlot.CHEST,EquipmentSlot.HEAD};
    public static boolean allowed(Entity e){
        return valid(EntityType.getKey(e.getType()))&&!e.isVehicle()&&!e.isPassenger()&&e.isAlive()&&
            !(e instanceof ArmorStand stand&&stand.isMarker());
    }
    private static boolean valid(Identifier id){
        if(!id.getNamespace().equals("minecraft"))return false;
        String t=id.getPath();
        return TYPES.contains(t)||t.endsWith("_boat")||t.endsWith("_raft");
    }
    private final Identifier type;
    private final Vec3 offset;
    private final BlockPos anchor;
    private final Direction side;
    private final float yaw,pitch;
    private final List<ItemStackWithSlot> carried;
    private final List<Rotations> pose;
    private final int flags;
    private final Holder<PaintingVariant> picture;
    private final String name;
    private Fixture(Identifier type,Vec3 offset,BlockPos anchor,Direction side,float yaw,float pitch,int flags,
                    List<ItemStackWithSlot> carried,List<Rotations> pose,Holder<PaintingVariant> picture,String name){
        this.type=type;this.offset=offset;this.anchor=anchor;this.side=side;this.yaw=yaw;this.pitch=pitch;this.flags=flags;
        this.carried=carried;this.pose=pose;this.picture=picture;this.name=name;
    }
    public static Fixture capture(BlockPos origin,Entity e){
        if(!allowed(e))return null;
        var id=EntityType.getKey(e.getType());
        var pos=e.position().subtract(Vec3.atLowerCornerOf(origin));
        var anchor=e instanceof HangingEntity h?h.getPos().subtract(origin):BlockPos.containing(pos);
        var side=e instanceof HangingEntity h?h.getDirection():Direction.NORTH;
        var cargo=new ArrayList<ItemStackWithSlot>();
        List<Rotations> pose=List.of();
        int flags=0;
        if(e instanceof ArmorStand a){
            for(int i=0;i<SLOTS.length;i++)add(cargo,i,a.getItemBySlot(SLOTS[i]));
            pose=List.of(a.getHeadPose(),a.getBodyPose(),a.getLeftArmPose(),a.getRightArmPose(),a.getLeftLegPose(),a.getRightLegPose());
            flags=(a.showArms()?1:0)|(a.showBasePlate()?0:2)|(a.isSmall()?4:0);
        }else if(e instanceof ItemFrame frame){add(cargo,0,frame.getItem());flags=frame.getRotation();}
        else if(e instanceof Container c){
            for(int i=0;i<c.getContainerSize();i++)add(cargo,i,c.getItem(i));
        }else if(e instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal crystal)flags=crystal.showsBottom()?1:0;
        return new Fixture(id,pos,anchor,side,e.getYRot(),e.getXRot(),flags,List.copyOf(cargo),pose,
            e instanceof Painting p?p.getVariant():null,e.hasCustomName()?e.getCustomName().getString(128):"");
    }
    private static void add(List<ItemStackWithSlot> items,int slot,ItemStack s){if(!s.isEmpty())items.add(new ItemStackWithSlot(slot,s.copy()));}
    public List<ItemStack> bill(){
        var out=new ArrayList<ItemStack>();
        var item=BuiltInRegistries.ITEM.getOptional(type).orElseThrow();
        out.add(new ItemStack(item));
        for(var slot:carried)out.add(slot.stack().copy());return out;
    }
    public CompoundTag write(HolderGetter.Provider access){
        var v=new CompoundTag();v.putString("Type",type.toString());v.store("Offset",Vec3.CODEC,offset);
        v.store("Anchor",BlockPos.CODEC,anchor);v.putInt("Side",side.ordinal());
        v.putFloat("Yaw",yaw);v.putFloat("Pitch",pitch);v.putInt("Flags",flags);
        if(!name.isEmpty())v.putString("Name",name);
        var ops=access.createSerializationContext(NbtOps.INSTANCE);
        if(!carried.isEmpty())v.store("Items",ItemStackWithSlot.CODEC.listOf(),ops,carried);
        if(!pose.isEmpty())v.store("Pose",Rotations.CODEC.listOf(),pose);
        if(picture!=null)v.store("Painting",PaintingVariant.CODEC,ops,picture);
        return v;
    }
    public static Fixture read(CompoundTag v,HolderGetter.Provider access,Area local){
        var id=Identifier.parse(v.getStringOr("Type",""));
        if(!valid(id)||!BuiltInRegistries.ENTITY_TYPE.containsKey(id)||!BuiltInRegistries.ITEM.containsKey(id))
            throw new IllegalArgumentException("Invalid fixture");
        var offset=v.read("Offset",Vec3.CODEC).orElseThrow();
        var anchor=v.read("Anchor",BlockPos.CODEC).orElseThrow();
        if(!local.bounds().inflate(4).contains(offset)||!local.expand(4).contains(anchor)||offset.distanceToSqr(Vec3.atCenterOf(anchor))>25)
            throw new IllegalArgumentException("Fixture is outside the plan");
        var side=Duct.ALL[Math.clamp(v.getIntOr("Side",2),0,5)];
        var ops=access.createSerializationContext(NbtOps.INSTANCE);
        var stacks=v.read("Items",ItemStackWithSlot.CODEC.listOf(0,54),ops).orElse(List.of());
        for(var s:stacks)if(s.slot()<0||s.slot()>53||s.stack().getCount()>s.stack().getMaxStackSize())throw new IllegalArgumentException("Invalid fixture slot");
        var pose=v.read("Pose",Rotations.CODEC.listOf(6,6)).orElse(List.of());
        var picture=v.read("Painting",PaintingVariant.CODEC,ops).orElse(null);
        if(id.getPath().equals("painting")&&(picture==null||side.getAxis().isVertical()))throw new IllegalArgumentException("Painting is incomplete");
        float yaw=v.getFloatOr("Yaw",0),pitch=v.getFloatOr("Pitch",0);
        if(!Float.isFinite(yaw)||!Float.isFinite(pitch))throw new IllegalArgumentException("Fixture rotation");
        String name=v.getStringOr("Name","");
        return new Fixture(id,offset,anchor,side,yaw,pitch,v.getIntOr("Flags",0)&7,stacks,pose,picture,name.substring(0,Math.min(name.length(),128)));
    }
    Fixture rotate(Rotation r){
        if(r==Rotation.NONE)return this;
        var p=switch(r){
            case CLOCKWISE_90->new Vec3(1-offset.z,offset.y,offset.x);
            case CLOCKWISE_180->new Vec3(1-offset.x,offset.y,1-offset.z);
            case COUNTERCLOCKWISE_90->new Vec3(offset.z,offset.y,1-offset.x);
            default->offset;
        };
        return new Fixture(type,p,anchor.rotate(r),r.rotate(side),yaw+r.rotate(0,4)*90,pitch,flags,carried,pose,picture,name);
    }
    Vec3 at(BlockPos origin){return Vec3.atLowerCornerOf(origin).add(offset);}
    boolean matches(Entity e,BlockPos origin){return type.equals(EntityType.getKey(e.getType()))&&at(origin).distanceToSqr(e.position())<.01;}
    boolean spawn(ServerLevel w,BlockPos origin,Player owner){
        var mount=anchor.offset(origin);
        if(!w.isInWorldBounds(mount)||!w.isLoaded(mount)||!w.getWorldBorder().isWithinBounds(mount)||!w.mayInteract(owner,mount))return false;
        var e=instantiate(w,origin,true);
        return e!=null&&w.addFreshEntity(e);
    }
    /** Create an untracked model source only. No level insertion, command data or server inventory. */
    public Entity preview(Level client,BlockPos origin){
        if(!client.isClientSide())throw new IllegalArgumentException("Expected a client level");
        return instantiate(client,origin,false);
    }
    public int rotation(){return flags&7;}
    public Vec3 relativePosition(){return offset;}
    private Entity instantiate(Level w,BlockPos origin,boolean placing){
        var p=at(origin);var mount=anchor.offset(origin);
        Entity e=switch(type.getPath()){
            case "item_frame"->new ItemFrame(w,mount,side);
            case "glow_item_frame"->new GlowItemFrame(w,mount,side);
            case "painting"->new Painting(w,mount,side,picture);
            default->BuiltInRegistries.ENTITY_TYPE.getOptional(type).orElseThrow().create(w,EntitySpawnReason.STRUCTURE);
        };
        if(e==null)return null;
        if(!placing){
            // A 26.4 item model requires a nonzero seed even for an untracked entity.
            e.setId(Integer.MIN_VALUE|(31*anchor.hashCode()+type.hashCode()));
            e.setSilent(true);
        }
        if(e instanceof HangingEntity h){if(placing&&!h.survives())return null;}
        else e.snapTo(p,yaw,pitch);
        if(!name.isEmpty())e.setCustomName(Component.literal(name));
        if(e instanceof ArmorStand a){
            if((flags&4)!=0){
                var data=TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING,w.registryAccess());
                a.saveWithoutId(data);var v=data.buildResult();v.putBoolean("Small",true);
                a.load(TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING,w.registryAccess(),v));
            }
            a.setShowArms((flags&1)!=0);a.setNoBasePlate((flags&2)!=0);
            for(var slot:carried)if(slot.slot()<SLOTS.length)a.setItemSlot(SLOTS[slot.slot()],slot.stack().copy());
            if(pose.size()==6){
                a.setHeadPose(pose.get(0));a.setBodyPose(pose.get(1));a.setLeftArmPose(pose.get(2));
                a.setRightArmPose(pose.get(3));a.setLeftLegPose(pose.get(4));a.setRightLegPose(pose.get(5));
            }
        }else if(e instanceof ItemFrame frame){
            if(!carried.isEmpty())frame.setItem(carried.getFirst().stack().copyWithCount(1),false);
            if(placing)frame.setRotation(flags);
        }else if(placing&&e instanceof Container c){
            for(var slot:carried)if(slot.slot()<c.getContainerSize())c.setItem(slot.slot(),slot.stack().copy());
        }else if(e instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal crystal)crystal.setShowBottom((flags&1)!=0);
        if(!placing)e.setOldPosAndRot();
        return e;
    }
}
