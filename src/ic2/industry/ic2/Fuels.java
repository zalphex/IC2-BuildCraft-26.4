package industry.ic2;

import java.util.*;

/** IC2 Experimental per-mB and per-tick rates, including SubModule's BuildCraft fuels. */
public record Fuels(int euPerMb,int euPerTick,int heatAmount,int heatPerTick) {
    private static final Map<String,Fuels> TABLE=new HashMap<>();
    private static final Fuels OIL=new Fuels(16,8,10,32),FUEL=new Fuels(128,32,5,768),
        ALCOHOL=new Fuels(128,32,10,32);
    static {
        TABLE.put("ic2:biogas",new Fuels(32,16,10,32));
        TABLE.put("ic2:biomass",new Fuels(8,8,20,16));
        TABLE.put("ic2:creosote",new Fuels(3,8,0,0));
        for(String suffix:List.of("","_heat_1","_heat_2")) {
            for(String type:List.of("oil","oil_dense","oil_distilled","oil_heavy","oil_residue","fuel_light",
                    "fuel_dense","fuel_mixed_heavy","fuel_mixed_light","fuel_gaseous")){
                var fuel=switch(type){
                    case "oil"->new Fuels(16,8,10,32);
                    case "oil_residue"->new Fuels(3,8,10,6);
                    case "oil_dense","oil_distilled","oil_heavy"->new Fuels(10,16,10,32);
                    case "fuel_gaseous"->new Fuels(45,16,10,90);
                    default->new Fuels(128,32,10,768);
                };
                TABLE.put("buildcraft:"+type+suffix,fuel);
            }
        }
    }
    public static boolean accepted(String fluid){return get(fluid)!=null;}
    public static boolean heat(String fluid){var f=get(fluid);return f!=null&&f.heatAmount>0&&f.heatPerTick>0;}
    private static Fuels scaled(Fuels value,Balance.FuelType key){
        if(key.enabled.get()<=0)return null;
        double scale=key.heat.get();
        return scale==1?value:new Fuels(value.euPerMb,value.euPerTick,value.heatAmount,(int)Math.round(scale*value.heatPerTick));
    }
    public static Fuels get(String fluid){
        if(fluid.isEmpty())return null;
        // BuildCraft 8 registers each temperature grade explicitly in IC2's compatibility module.
        if(fluid.startsWith("buildcraft:"))return Balance.BC_FUELS.get()?TABLE.get(fluid):null;
        return switch(fluid){
            case "ic2:biomass"->scaled(TABLE.get(fluid),Balance.FuelType.BIOMASS);
            case "ic2:biogas"->scaled(TABLE.get(fluid),Balance.FuelType.BIOGAS);
            case "ic2:creosote"->TABLE.get(fluid);
            default->switch(fluid.substring(fluid.indexOf(':')+1)){
                case "oil"->scaled(OIL,Balance.FuelType.OIL);
                case "fuel"->scaled(FUEL,Balance.FuelType.FUEL);
                case "biomass"->scaled(TABLE.get("ic2:biomass"),Balance.FuelType.BIOMASS);
                case "bio.ethanol","bioethanol","bio_ethanol"->scaled(ALCOHOL,Balance.FuelType.ETHANOL);
                default->null;
            };
        };
    }
}
