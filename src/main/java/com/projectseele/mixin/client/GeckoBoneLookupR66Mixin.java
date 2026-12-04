package com.projectseele.mixin.client;

import com.projectseele.client.render.GeckoBoneLookupR66;
import java.util.Optional;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import software.bernie.geckolib.cache.object.GeoBone;

/** R66: a bone asked for by name is found in the model's tree once (see {@link GeckoBoneLookupR66}). */
@Pseudo
@Mixin(targets = "software.bernie.geckolib.cache.object.BakedGeoModel", remap = false)
public abstract class GeckoBoneLookupR66Mixin
{
    @Inject(method = "getBone", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void projectseele$knownBone(String name, CallbackInfoReturnable<Optional<GeoBone>> callback)
    {
        if (!GeckoBoneLookupR66.on() || name == null) return;
        Optional<GeoBone> known = GeckoBoneLookupR66.known(this, name);
        if (known != null) callback.setReturnValue(known);
    }

    @Inject(method = "getBone", at = @At("RETURN"), remap = false, require = 0)
    private void projectseele$rememberBone(String name, CallbackInfoReturnable<Optional<GeoBone>> callback)
    {
        if (GeckoBoneLookupR66.on() && name != null) GeckoBoneLookupR66.remember(this, name, callback.getReturnValue());
    }
}
