package com.projectseele.mixin.client;

import com.projectseele.mesh.MeshAssets;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A packed jar may carry a mesh JSON only as its binary twin; every client reader still gets the JSON bytes. */
@Mixin(MultiPackResourceManager.class)
public abstract class MeshBinaryResourceMixin
{
    @Inject(method = "getResource", at = @At("RETURN"), cancellable = true)
    private void projectseele$binaryMesh(ResourceLocation requested, CallbackInfoReturnable<Optional<Resource>> callback)
    {
        if (callback.getReturnValue().isPresent() || !MeshAssets.isMeshJson(requested)) return;
        var twin = MeshAssets.binaryTwin((MultiPackResourceManager) (Object) this, requested);
        if (twin.isPresent()) callback.setReturnValue(twin);
    }
}
