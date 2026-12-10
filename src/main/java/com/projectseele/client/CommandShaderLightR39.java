package com.projectseele.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import java.util.function.IntSupplier;

/** Optional Oculus binding; the server's real lever remains the source of truth. */
public final class CommandShaderLightR39
{
    private static final BlockPos LEVER=new BlockPos(26,-405,275);
    /** R66: the switch on the rebuilt commander's desk (DeckLampsR66.LIGHTS); where it stands the old lever is gone. */
    private static final BlockPos DESK_SWITCH=new BlockPos(29,-406,278);
    private static java.lang.ref.WeakReference<Object> previousLevel=new java.lang.ref.WeakReference<>(null);private static long tick=Long.MIN_VALUE;private static int value=1;
    public static int current()
    {
        var level=Minecraft.getInstance().level;
        if(level==null)return 1;
        if(level!=previousLevel.get()||level.getGameTime()!=tick)
        {
            previousLevel=new java.lang.ref.WeakReference<>(level);tick=level.getGameTime();value=1;
            var lever=FacilityFrameClientR52.headquarters(level,LEVER);
            if(level.dimension().location().toString().equals("projectseele:geofront")&&level.hasChunkAt(lever))
            {
                var state=level.getBlockState(lever);
                var desk=FacilityFrameClientR52.headquarters(level,DESK_SWITCH);
                if(level.hasChunkAt(desk)&&level.getBlockState(desk).getBlock() instanceof com.projectseele.world.DeckFittingsR66.LightSwitch)state=level.getBlockState(desk);
                if(state.hasProperty(BlockStateProperties.POWERED))value=state.getValue(BlockStateProperties.POWERED)?1:0;
            }
        }
        return value;
    }
    @SuppressWarnings({"rawtypes","unchecked"})
    public static void bind(Object uniforms)
    {
        try
        {
            var loader=uniforms.getClass().getClassLoader();
            var holder=Class.forName("net.irisshaders.iris.gl.uniform.UniformHolder",true,loader);
            var frequency=Class.forName("net.irisshaders.iris.gl.uniform.UniformUpdateFrequency",true,loader);
            Object perFrame=Enum.valueOf((Class)frequency,"PER_FRAME");
            holder.getMethod("uniform1i",frequency,String.class,IntSupplier.class).invoke(uniforms,perFrame,"seeleCommandLights",(IntSupplier)CommandShaderLightR39::current);
            for(int axis=0;axis<3;axis++)
            {
                final int component=axis;
                holder.getMethod("uniform1i",frequency,String.class,IntSupplier.class).invoke(uniforms,perFrame,"seeleHeadquarters"+"XYZ".charAt(axis),(IntSupplier)()->headquartersOffset(component));
            }
            holder.getMethod("uniform1f",frequency,String.class,java.util.function.DoubleSupplier.class).invoke(uniforms,perFrame,"seeleDhNearFill",(java.util.function.DoubleSupplier)DhNearFillR61::current);
            // R66 broadcast: the pack's entity program drops fragments behind dhDepthTex1, which Oculus copies only at
            // the translucent stage, so while entities draw it still holds the previous frame (the operator's, or a
            // texture just re-created at the broadcast's size) and hid the Angel wherever terrain lay behind it.
            holder.getMethod("uniform1i",frequency,String.class,IntSupplier.class).invoke(uniforms,perFrame,"seeleCavernOwnsDepth",
                    (IntSupplier)()->GeoFrontDomeFarViewR65.suppressDistantHorizons()||EvaCommandFeedClient.isBroadcastRenderPass() ? 1 : 0);
            FarShadowR66.register();
            holder.getMethod("uniform1i",frequency,String.class,IntSupplier.class).invoke(uniforms,perFrame,"seeleFarShadow",(IntSupplier)FarShadowR66::ready);
            holder.getMethod("uniform1f",frequency,String.class,java.util.function.DoubleSupplier.class).invoke(uniforms,perFrame,"seeleFarShadowX",(java.util.function.DoubleSupplier)FarShadowR66::cornerX);
            holder.getMethod("uniform1f",frequency,String.class,java.util.function.DoubleSupplier.class).invoke(uniforms,perFrame,"seeleFarShadowZ",(java.util.function.DoubleSupplier)FarShadowR66::cornerZ);
        }
        catch(ReflectiveOperationException failure){throw new IllegalStateException("Pinned Oculus command-light binding changed",failure);}
    }
    private static int headquartersOffset(int axis)
    {
        var level=Minecraft.getInstance().level;
        var p=level==null?BlockPos.ZERO:FacilityFrameClientR52.headquarters(level,BlockPos.ZERO);
        return axis==0?p.getX():axis==1?p.getY():p.getZ();
    }
    private CommandShaderLightR39(){}
}
