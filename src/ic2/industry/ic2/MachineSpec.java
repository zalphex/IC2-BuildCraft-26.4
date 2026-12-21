package industry.ic2;

import java.util.*;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

record MachineSpec(String source,String facings,boolean rotate,String tool,String drop,float hardness,float blast,String rarity) {
    private static final Map<String,MachineSpec> TABLE=new HashMap<>();
    static final MachineSpec DEFAULT=new MachineSpec("","horizontalFacings",true,"Pickaxe","Self",3.5f,8,"COMMON");
    static {
        for(var r:Content.rows(MachineSpec.class,"ic2-machines.tsv"))
            TABLE.put(r[0],new MachineSpec(r[1],r[5],Boolean.parseBoolean(r[6]),r[7],r[8],Float.parseFloat(r[9]),Float.parseFloat(r[10]),r[11]));
    }
    static MachineSpec of(String mod,String id){return mod.equals("ic2")?forBlock(id):DEFAULT;}
    static MachineSpec forBlock(String id){return TABLE.getOrDefault(id,DEFAULT);}
    boolean canFace(Direction side) {
        return switch(facings){
            case "allFacings"->true;
            case "horizontalFacings"->side.getAxis().isHorizontal();
            case "downSideFacings"->side!=Direction.UP;
            default->side==Direction.NORTH;
        };
    }
    BlockBehaviour.Properties properties(BlockBehaviour.Properties p) {
        p.strength(hardness,blast).noOcclusion().sound(tool.equals("Axe") ? BlockSoundSets.WOOD:BlockSoundSets.METAL);
        if(source.equals("luminator_flat"))p.lightLevel(s->s.getValue(BlockStateProperties.LIT)?15:0);
        if(source.equals("crop"))p.noCollision().instabreak().sound(BlockSoundSets.GRASS).randomTicks();
        return p;
    }
}
