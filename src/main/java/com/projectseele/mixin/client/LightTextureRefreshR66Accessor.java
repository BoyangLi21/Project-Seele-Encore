package com.projectseele.mixin.client;

import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** R66: the light map is rebuilt once a tick; a pass drawn from another camera asks for it before and after. */
@Mixin(LightTexture.class)
public interface LightTextureRefreshR66Accessor
{
    @Accessor("updateLightTexture")
    void seele$setUpdateLightTexture(boolean update);
}
