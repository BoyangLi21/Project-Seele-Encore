package com.projectseele.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Invoker;

@Pseudo
@Mixin(targets = "xaero.map.MapProcessor", remap = false)
public interface AreaMapProcessorAccess
{
    @Invoker("getCurrentCaveLayer") int projectseele$currentLayer();
}
