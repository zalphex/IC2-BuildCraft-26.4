package industry.buildcraft.client;

import java.util.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import industry.ic2.*;
import industry.ic2.client.BoxFaces;
import industry.buildcraft.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.*;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.*;
import org.joml.Quaternionf;
import static industry.buildcraft.BuildCraft.key;
import static industry.buildcraft.client.Drawing.*;

final class PlantRenderer implements BlockEntityRenderer<Machine,Drawing> {
    private static final String[] ENGINES={"core/engine/wood","energy/engine/stone","energy/engine/iron",
        "core/engine/creative","energy/engine/rf","energy/mj_dynamo"};
    private static final Identifier CHAMBER=texture("lib/engine/chamber_base");
    private static final String[] BEAMS={"power_low","power_med","power_high","power_full"};
    private final Map<FactoryLaser,Spot> spots=new WeakHashMap<>();
    private static final class Spot {
        BlockPos target;Vec3 point;
        long expires;
        Vec3 get(FactoryLaser beam){
            var level=beam.getLevel();
            if(level.getGameTime()>=expires||!beam.target().equals(target)){
                target=beam.target();
                var rng=level.getRandom();
                expires=level.getGameTime()+5+rng.nextInt(11);
                point=Vec3.atLowerCornerOf(target.subtract(beam.getBlockPos()))
                    .add((5.5+rng.nextInt(6))/16,.5625,(5.5+rng.nextInt(6))/16);
            }
            return point;
        }
    }
    PlantRenderer(BlockEntityRendererProvider.Context ctx){}
    @Override public Drawing createRenderState(){return new Drawing();}
    @Override public boolean shouldRender(Machine m,Vec3 eye){
        boolean has=switch(m){
            case Engine _,Distiller _,Bore _,Quarry _,ZonePlanner _ -> true;
            case Architect a -> a.box()!=null;
            case Construction a -> a.site()!=null||a instanceof Builder b&&!b.path().isEmpty();
            case Tank v -> v.tank(0).amount()>0;
            case Exchanger v -> v.endpointSection();
            case FactoryLaser v -> ClientOptions.lasers.get()&&v.target()!=null&&v.rate()>200000;
            case Duct v -> PipeRenderer.dynamic(v);
            default -> false;
        };
        return has&&BlockEntityRenderer.super.shouldRender(m,eye);
    }
    @Override public int getViewDistance(){return 128;}
    @Override public AABB getRenderBoundingBox(Machine m){
        var box=new AABB(m.getBlockPos());
        if(m instanceof FactoryLaser l&&l.target()!=null)return box.minmax(new AABB(l.target()));
        if(m instanceof Exchanger x&&x.start())return box.inflate(x.length(),0,x.length());
        if(m instanceof Bore b)return box.expandTowards(0,-b.length(),0);
        if(m instanceof Architect a&&a.box()!=null)return box.minmax(a.box().bounds());
        if(m instanceof Builder b&&!b.path().isEmpty())box=box.minmax(Area.around(b.path()).bounds());
        if(m instanceof Construction c&&c.site()!=null)return box.minmax(c.site().bounds().inflate(0,4,0));
        if(m instanceof Quarry q&&q.frame()!=null){
            box=box.minmax(q.frame().bounds());
            if(q.drill()!=null)box=box.minmax(new AABB(BlockPos.containing(q.drill())));
            return box;
        }
        return m instanceof Duct?box.inflate(.4):box;
    }
    @Override public void extractRenderState(Machine m,Drawing s,float t,Vec3 eye,ModelFeatureRenderer.CrumblingOverlay damage){
        BlockEntityRenderer.super.extractRenderState(m,s,t,eye,damage);
        s.parts.clear();
        if(m.getLevel()==null)return;
        switch(m){
            case Engine e -> engine(s,e,t);
            case Tank v -> tank(s,v);
            case Exchanger v -> exchanger(s,v,t);
            case Distiller d -> distiller(s,d,t);
            case Bore b -> bore(s,b,t);
            case Quarry q -> QuarryRenderer.collect(s,q,t);
            case ZonePlanner z -> ZoneDisplay.collect(s,z);
            case Architect a -> ScanGrid.collect(s,a,eye);
            case Construction c -> ConstructionRenderer.collect(s,c,t);
            case FactoryLaser l -> {
                if(!ClientOptions.lasers.get()||l.target()==null||l.rate()<=200000)return;
                int color=(int)Math.clamp(l.rate()*3/FactoryLaser.PEAK,0,3);
                Vec3 from=Vec3.atCenterOf(BlockPos.ZERO).relative(l.facing(),.25);
                s.beam("core/lasers/"+BEAMS[color],from,spots.computeIfAbsent(l,k->new Spot()).get(l),.0625f,FULL,-1);
            }
            case Duct d -> PipeRenderer.collect(s,d,m.getLevel().getGameTime()+(double)t,eye);
            default -> {}
        }
    }
    @Override public void submit(Drawing s,PoseStack pose,SubmitNodeCollector out,CameraRenderState camera){
        for(var part:s.parts)part.draw(pose,out);
    }
    private static void engine(Drawing s,Engine e,float t){
        boolean dynamo=e.kind==Engine.Kind.DYNAMO;
        var path=ENGINES[e.kind.ordinal()];
        var back=texture(path+(dynamo?"/front":"/back"));
        var side=dynamo?back:texture(path+"/side");
        var stage=e.stage();
        var trunk=texture("lib/engine/trunk_"+(stage==Engine.Stage.BLACK?"overheat":stage.name().toLowerCase(Locale.ROOT)));
        float stroke=e.stroke(t),offset=Math.min(stroke,1-stroke)*.999375f;
        int light=s.lightCoords;
        int glow=LightCoordsUtil.lightCoordsWithEmission(light,switch(stage){
            case GREEN->4;case YELLOW->7;case RED,OVERHEAT->10;default->0;
        });
        var face=e.facing();
        s.parts.add((pose,out)->{
            pose.pushPose();facing(pose,Direction.UP,face);
            float a=dynamo?.125f:0,b=1-a,u=dynamo?.75f:1;
            out.submitCustomGeometry(pose,RenderTypes.entitySolid(trunk),(p,v)->{
                surfaces(p,v,glow,-1,3,.25f,.25f,.25f,.75f,1,.75f,0,0,.5f,.5f);
                surfaces(p,v,glow,-1,HORIZONTAL,.25f,.25f,.25f,.75f,1,.75f,.5f,0,1,.75f);
            });
            if(offset>0)out.submitCustomGeometry(pose,RenderTypes.entityCutout(CHAMBER),(p,v)->
                surfaces(p,v,light,-1,HORIZONTAL,.1875f,.25f,.1875f,.8125f,.25f+offset,.8125f,.1875f,offset,.8125f,0));
            out.submitCustomGeometry(pose,RenderTypes.entitySolid(back),(p,v)->
                surfaces(p,v,light,-1,3,a,.25f+offset,a,b,.5f+offset,b,0,0,u,u));
            out.submitCustomGeometry(pose,RenderTypes.entitySolid(side),(p,v)->
                surfaces(p,v,light,-1,HORIZONTAL,a,.25f+offset,a,b,.5f+offset,b,0,dynamo?.75f:0,u,dynamo?1:.25f));
            pose.popPose();
        });
    }
    private static void tank(Drawing s,Tank m){
        var level=m.getLevel();var p=m.getBlockPos();var fluid=m.tank(0).fluid();
        boolean above=level.getBlockEntity(p.above()) instanceof Tank high&&high.tank(0).fluid().equals(fluid);
        boolean below=level.getBlockEntity(p.below()) instanceof Tank low&&low.tank(0).fluid().equals(fluid);
        s.tank(m,0,null,.13f,below?0:.01f,.13f,.86f,above?.99999f:.99f,.86f);
    }
    private static void distiller(Drawing s,Distiller d,float t){
        var facing=d.facing();
        float b=.015625f;
        s.tank(d,0,facing,b,b,.25f+b,.5f-b,1-b,.75f-b);
        s.tank(d,1,facing,.5f+b,.5f+b,b,1-b,1-b,1-b);
        s.tank(d,2,facing,.5f+b,b,b,1-b,.5f-b,1-b);
        float phase=d.phase(t);
        int color=d.powerAverage()<=0?0:Math.clamp(d.powerAverage()*6/Distiller.MAX,1,6);
        var id=texture("factory/distiller/power_sprite_"+(char)('a'+color/2));
        int light=s.lightCoords;
        s.parts.add((pose,out)->{
            pose.pushPose();facing(pose,Direction.WEST,facing);
            out.submitCustomGeometry(pose,RenderTypes.entityCutout(id),(p,v)->{
                for(int i=0;i<2;i++){
                    float y=.75f-1.5f*Math.abs(Math.max(0,phase-.5f*i)%1-.5f);
                    float z=i==1?0:.75f,base=color%2*.5f;
                    surfaces(p,v,light,-1,3,0,y,z,.5f,y+.25f,z+.25f,.25f,base,.75f,base+.25f);
                    surfaces(p,v,light,-1,12,0,y,z,.5f,y+.25f,z+.25f,.25f,base+.25f,.75f,base+.5f);
                    surfaces(p,v,light,-1,48,0,y,z,.5f,y+.25f,z+.25f,0,base+.25f,.25f,base+.5f);
                }
            });
            pose.popPose();
        });
    }
    private static void exchanger(Drawing s,Exchanger x,float t){
        if(!x.endpointSection())return;
        if(!x.start()){
            s.tank(x,1,null,.140625f,.875f,.140625f,.859375f,1,.859375f);
            s.tank(x,0,x.input(),0,.265625f,.265625f,.125f,.734375f,.734375f);
            return;
        }
        s.tank(x,0,null,.140625f,0,.140625f,.859375f,.125f,.859375f);
        s.tank(x,1,x.output(),0,.265625f,.265625f,.125f,.734375f,.734375f);
        int len=x.length();
        float progress=x.phase(t);
        if(progress<=0||len<3||!(x.getLevel().getBlockEntity(x.getBlockPos().relative(x.output().getOpposite(),len-1)) instanceof Exchanger end))return;
        float offset=(x.getLevel().getGameTime()%31+t)/31;
        boolean preparing=x.process()==Exchanger.Process.PREPARING;
        stream(s,x,x.output(),0,len,progress,preparing,offset,2);
        stream(s,end,x.output(),0,len,progress,!preparing,1-offset,4);
    }
    private static void stream(Drawing s,Exchanger part,Direction side,int index,int len,float frac,boolean left,float offset,int point){
        var f=s.liquid(part,part.tank(index).fluid());if(f==null)return;
        float edge=(point+.1f)/16;
        float lo=left?.135f:len-.135f-(len-.27f)*frac;
        float hi=left?.135f+(len-.27f)*frac:len-.135f;
        s.parts.add((pose,out)->{
            pose.pushPose();facing(pose,Direction.WEST,side);
            for(int i=0;i<=len;i++){
                float a=i-offset,lower=Math.max(0,lo-a),upper=Math.min(1,hi-a);
                if(lower>=upper)continue;
                pose.pushPose();pose.translate(a,0,0);
                f.box(pose,out,lower,edge,edge,upper,1-edge,1-edge,15|(lower>0?16:0)|(upper<1?32:0),0);
                pose.popPose();
            }
            pose.popPose();
        });
    }
    private static void bore(Drawing s,Bore b,float t){
        boolean pump=b.isPump(),done=b.complete();
        var face=b.facing();
        int q=Math.clamp(b.micro()*15/Math.max(1,b.limit()),0,15);
        int c=q*4;
        int power=0xff000000|c<<16|c<<8|(pump?31+q*14:79+q*11);
        int status=done?-14741477:-8921737;
        int light=s.lightCoords;
        s.parts.add((pose,out)->{
            for(var side:Direction.Plane.HORIZONTAL){
                if(!pump&&side!=face)continue;
                pose.pushPose();facing(pose,Direction.NORTH,side);
                float y=pump?.84375f:.34375f,z=pump?.025f:.0125f;
                glow(pose,out,q>0?FULL:light,power,pump?.59375f:.65625f,y,z);
                glow(pose,out,done?light:FULL,status,pump?.71875f:.78125f,y,z);
                pose.popPose();
            }
        });
        if(!done&&b.extension(t)>0)
            s.beam("factory/"+(pump?"pump":"mining_well")+"/tube",new Vec3(.5,0,.5),new Vec3(.5,-b.extension(t),.5),.0625f,light,-1);
    }
}
