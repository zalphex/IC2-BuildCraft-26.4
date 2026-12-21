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

/** IC2 water/steam loop. Pressure changes both the boiling point and the heat cost. */
public final class Steam extends IndustrialMachine implements Drive {
    private static final String NORMAL="ic2:steam",SUPER="ic2:superheated_steam",WATER="ic2:distilled_water";
    private static final float DEGREES_PER_HU=0.0005F;
    private static final Direction[] DIRECTIONS=Direction.values();
    private int inputMB,pressure,calcification,hu,condensed,ku;
    private float temperature;
    private String product="";
    private boolean blocked,venting;
    private static String externalSteam;
    Steam(BlockEntityType<Machine> type,BlockPos pos,BlockState state){
        super(type,pos,state);
        if(id.equals("steam_generator"))targetHeat=500;
    }
    public int pressure(){return pressure;}
    public int feed(){return inputMB;}
    public int scale(){return calcification;}
    public float temperature(){return temperature;}
    public int inputHeat(){return hu;}
    public String outputFluid(){return product;}
    public boolean venting(){return venting;}
    public boolean blocked(){return blocked;}
    public int kinetic(){return ku;}
    @Override public void action(int event,Player p){
        if(!id.equals("steam_generator"))return;
        if(Math.abs((long)event)<=2000)inputMB=Math.clamp(inputMB+event,0,1000);
        else pressure=Math.clamp((long)pressure+event-Integer.signum(event)*2000L,0,300);
        setChanged();
    }
    @Override public int slotLimit(int slot){
        if(id.equals("condenser")&&slot<4||id.equals("steam_kinetic_generator")&&slot==INPUT)return 1;
        return super.slotLimit(slot);
    }
    @Override public boolean canPlaceItem(int slot,ItemStack s){
        if(id.equals("condenser")&&slot<4)return s.is(ic("heat_vent"));
        if(id.equals("steam_kinetic_generator")&&slot==INPUT)return s.is(ic("steam_turbine"));
        return super.canPlaceItem(slot,s);
    }
    @Override public int bandwidth(Kind kind,Direction side){
        if(kind!=Kind.KU||side!=facing())return 0;
        return switch(id){case "steam_kinetic_generator"->ku;case "stirling_kinetic_generator"->2000;default->0;};
    }
    @Override public int draw(Kind kind,Direction side,int request,boolean simulate){
        int n=Math.min(ku,Math.min(request,bandwidth(kind,side)));
        if(!simulate&&n>0&&id.equals("stirling_kinetic_generator")){
            ku-=n;setChanged();if(level instanceof ServerLevel server)active(server);
        }
        return n;
    }
    private int collect(ServerLevel world,int requested,Direction skip){
        int left=requested;
        for(var direction:DIRECTIONS){
            if(direction==skip)continue;
            left-=Drive.heat(world,worldPosition,direction,left);
            if(left<=0)break;
        }
        return requested-left;
    }
    private void heatUp(ServerLevel world,float available){
        temperature+=available*DEGREES_PER_HU;
        if(temperature>500F&&!isRemoved()){
            world.removeBlock(worldPosition,false);
            IndustrialBlast.explode(world,worldPosition,10,0.01F,IndustrialBlast.Type.HEAT);
        }
    }
    private boolean blow(ServerLevel world){
        if(world.getRandom().nextInt(10)!=0)return false;
        IndustrialBlast.explode(world,worldPosition,1,1,IndustrialBlast.Type.HEAT);return true;
    }
    private boolean boiler(ServerLevel world) {
        float ambient=Environment.temperature(world,worldPosition);
        temperature=Math.max(temperature,ambient);
        hu=calcification>=Balance.SCALE_LIMIT.get()?0:collect(world,1200,null);
        produced=0;product="";venting=false;
        if(hu<=0){
            if(temperature>ambient){temperature=Math.max(ambient,temperature-0.01F);changed();}
            return false;
        }
        var tank=tank(0);
        int requested=Math.min(tank.amount(),inputMB);
        if(requested==0){heatUp(world,hu);return true;}
        String input=tank.fluid();
        float cost=100F+pressure/220F*100F;
        float target=100F+pressure/220F*100F*2.74F;
        float missing=target-temperature;
        float available=hu;
        if(missing>0.0001F) {
            int required=(int)Math.ceil(missing/DEGREES_PER_HU);
            if(hu<=required){
                heatUp(world,hu);
                if(pressure==0&&temperature<99.9999F){
                    produced=requested;product=input;
                    tank.drain(Liquids.distribute(world,worldPosition,input,requested,null),true);
                }
                return true;
            }
            heatUp(world,required);available-=required;missing=target-temperature;
        }
        float stored=Math.min(-missing/DEGREES_PER_HU,1200-hu);
        int steamed=Math.max(0,Math.min(requested,(int)((available+stored)/cost)));
        int spent=steamed;
        available-=steamed*cost;
        if(available<0){
            temperature=Math.max(ambient,temperature+available*DEGREES_PER_HU);
            missing=target-temperature;
        }
        if(missing<=-0.1001F){
            int cooling=Math.min(Math.min(requested,(int)(-missing/0.1F)),20);
            temperature=Math.max(ambient,temperature-cooling*0.1F);
            spent=Math.max(steamed,cooling);
        }
        if(available>0)heatUp(world,available);
        if(spent==0||isRemoved())return true;
        if(!input.equals(WATER))calcification+=spent;
        tank.drain(spent,true);
        if(steamed==0)return true;
        produced=steamed*100;
        product=temperature>=373.9999F?SUPER:NORMAL;
        int left=produced-Liquids.distribute(world,worldPosition,product,produced,null);
        venting=left>0;
        if(venting&&!blow(world)&&left>=100)tank.fill(input,left/100,true);
        return true;
    }
    private boolean condense(ServerLevel world){
        if(unloadTank(CAN,FILLED,1))active(world);
        if(tank(1).space()<100)return false;
        if(progress>=10000){
            tank(1).fill(WATER,100,true);progress-=10000;
        }
        if(tank(0).amount()==0)return false;
        int vents=0;
        for(int i=0;i<4;i++)if(getItem(i).is(ic("heat_vent")))vents++;
        if(!useEnergy(vents*2))return false;
        progress+=tank(0).drain(100+vents*100,true);
        return true;
    }
    private boolean turbine(ServerLevel world) {
        var steam=tank(0);var water=tank(1);
        if(water.space()>=1)blocked=false;
        if(steam.amount()==0||blocked||!getItem(INPUT).is(ic("steam_turbine"))){ku=0;venting=false;return false;}
        boolean hot=steam.is(SUPER);
        int volume=steam.drain(steam.amount(),true);
        int drops=hot?0:volume/10;
        condensed+=drops;
        int exhaust=volume-drops;
        int removed=Liquids.distribute(world,worldPosition,NORMAL,exhaust,
            m->m.id.equals("condenser")||hot&&m.id.equals("steam_kinetic_generator"));
        venting=removed<exhaust;
        if(venting)blow(world);
        float throttle=1F-(float)water.amount()/water.capacity();
        ku=(int)(volume*(hot?4:2)*throttle*Balance.KU_STEAM.get());
        if(condensed>=100){
            if(water.fill(WATER,1,true)==1)condensed-=100;
            else blocked=true;
        }
        // The Experimental turbine is a non-damageable crafting item. Only damageable replacements wear out.
        if(++cursor>20){
            var rotor=getItem(INPUT);
            if(ku>0&&rotor.isDamageableItem()){
                int v=rotor.getDamageValue()+(hot?1:2);
                if(v>=rotor.getMaxDamage())rotor.shrink(1);else rotor.setDamageValue(v);
            }
            cursor=0;
        }
        return true;
    }
    private boolean stirling(ServerLevel world){
        if(loadTank(FLUID,EMPTY,0)|unloadTank(CAN,FILLED,1))active(world);
        hu=collect(world,Math.max(0,1000-heat),facing());heat+=hu;
        if(hu>0)active(world);
        if(ku>=2000||tank(0).amount()==0||tank(1).space()==0)return false;
        int perMb=(int)Math.round(Balance.HX_WATER.get());
        if(perMb<=0||tank(1).fill("ic2:hot_water",1,false)!=1)return false;
        int room=Math.min(tank(0).amount(),tank(1).space());
        int units=Math.max(0,Math.min(Math.min(heat/4,(2000-ku)/3),room*perMb-aux));
        ku+=units*12;heat-=units*4;aux+=units;
        int water=Math.min(room,aux/perMb);
        if(water>0){
            tank(0).drain(water,true);tank(1).fill("ic2:hot_water",water,true);
            aux-=water*perMb;
        }
        return units>0||water>0;
    }
    public static String externalSteam(){
        if(externalSteam==null){
            externalSteam=net.minecraft.core.registries.BuiltInRegistries.FLUID.keySet().stream()
                .filter(key->key.getPath().equals("steam")&&!key.getNamespace().equals("ic2"))
                .map(Object::toString).sorted().findFirst().orElse("");
        }
        return externalSteam;
    }
    private boolean repress(ServerLevel world){
        if(externalSteam().isEmpty())return false;
        int demand=tank(0).amount()/10;
        if(demand<=0)return false;
        if(heat<demand)heat+=collect(world,demand,null);
        int rate=(tank(0).is(NORMAL)?Balance.STEAM_RATE:Balance.HOT_STEAM_RATE).get();
        int n=Math.min(Math.min(demand,heat),tank(1).space()/rate);
        if(n<=0||tank(1).fill(externalSteam(),n*rate,false)!=n*rate)return false;
        heat-=n;tank(0).drain(n*10,true);tank(1).fill(externalSteam(),n*rate,true);
        return true;
    }
    @Override boolean perform(ServerLevel server){
        return switch(id){
            case "steam_generator"->{boolean result=boiler(server);heat=(int)(temperature*100);targetHeat=50000;yield result;}
            case "condenser"->condense(server);
            case "steam_kinetic_generator"->turbine(server);
            case "stirling_kinetic_generator"->stirling(server);
            case "steam_repressurizer"->repress(server);
            default->false;
        };
    }
    @Override protected void loadAdditional(ValueInput in){
        super.loadAdditional(in);
        inputMB=Math.clamp(in.getIntOr("Flow",0),0,1000);pressure=Math.clamp(in.getIntOr("Pressure",0),0,300);
        calcification=Math.max(0,in.getIntOr("Scale",0));temperature=in.getFloatOr("Temperature",0);
        condensed=in.getIntOr("Condensed",0);ku=in.getIntOr("Kinetic",0);blocked=in.getBooleanOr("Blocked",false);
    }
    @Override protected void saveAdditional(ValueOutput out){
        super.saveAdditional(out);
        out.putInt("Flow",inputMB);out.putInt("Pressure",pressure);
        out.putInt("Scale",calcification);out.putFloat("Temperature",temperature);
        out.putInt("Condensed",condensed);out.putInt("Kinetic",ku);out.putBoolean("Blocked",blocked);
    }
}
