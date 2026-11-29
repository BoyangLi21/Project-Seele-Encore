package com.projectseele.mixin.client;

import com.projectseele.client.map.AreaMapAtlas;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Pseudo
@Mixin(targets = "xaero.map.MapWriter", remap = false)
abstract class AreaMapWriterMixin
{
    // Xaero uses MIN_VALUE both as the shared cave layer's ID and as a request to
    // scan down from the surface. Keep the ID for the cache, but bound its scan.
    @ModifyArgs(method = "writeMap", at = @At(value = "INVOKE", target = "Lxaero/map/MapWriter;writeChunk(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/Registry;IZLnet/minecraft/core/Registry;Lxaero/map/region/OverlayManager;ZZZZZLnet/minecraft/core/BlockPos$MutableBlockPos;Lxaero/map/biome/BlockTintProvider;IIIIIIIIILxaero/map/region/MapUpdateFastConfig;)Z"))
    private void projectseele$surveyCavernFloor(Args args)
    {
        if ((int)args.get(15) != Integer.MIN_VALUE) return;
        Level level = args.get(0);
        if (!level.dimension().location().toString().equals("projectseele:geofront")) return;
        var cave = AreaMapAtlas.byId("geofront");
        if (cave == null || cave.ground() == null || cave.ceiling() == null) return;
        int x = (int)args.get(20) * 16 + 8, z = (int)args.get(21) * 16 + 8;
        if (!cave.bounds().contains(x, cave.bounds().minY(), z)) return;
        args.set(14, cave.caveSurveyTop(x, z));
        args.set(13, 320);
    }
}
