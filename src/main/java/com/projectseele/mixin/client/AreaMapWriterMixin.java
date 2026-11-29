package com.projectseele.mixin.client;

import com.projectseele.client.map.AreaMapAtlas;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "xaero.map.MapWriter", remap = false)
abstract class AreaMapWriterMixin
{
    private static final String WRITE_CHUNK = "Lxaero/map/MapWriter;writeChunk(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/Registry;IZLnet/minecraft/core/Registry;Lxaero/map/region/OverlayManager;ZZZZZLnet/minecraft/core/BlockPos$MutableBlockPos;Lxaero/map/biome/BlockTintProvider;IIIIIIIIILxaero/map/region/MapUpdateFastConfig;)Z";

    @Shadow private int writingLayer;
    @Shadow private int startTileChunkX, startTileChunkZ;
    @Shadow private int X, Z;
    @Shadow private int insideX, insideZ;

    // Keep Xaero's shared cave layer ID, but sample its floor instead of the surface.
    // Use primitive argument hooks: Forge cannot load Mixin's synthetic Args class here.
    @ModifyArg(method = "writeMap", at = @At(value = "INVOKE", target = WRITE_CHUNK), index = 14, require = 0)
    private int projectseele$surveyStart(int original)
    {
        int top = projectseele$surveyTop();
        return top == Integer.MIN_VALUE ? original : top;
    }

    @ModifyArg(method = "writeMap", at = @At(value = "INVOKE", target = WRITE_CHUNK), index = 13, require = 0)
    private int projectseele$surveyDepth(int original)
    {
        // Xaero keeps the depth a tile was written with in one byte and compares it with this argument to tell
        // whether the tile is up to date: 320 was kept as 64, never matched, and every cavern chunk was scanned
        // again on every pass of the writer. 255 is the deepest it can keep; the scan starts at most 218 over the
        // surveyed floor, so the floor and 37 blocks under it are still read.
        return projectseele$surveyTop() == Integer.MIN_VALUE ? original : 255;
    }

    @Unique
    private int projectseele$surveyTop()
    {
        if (writingLayer != Integer.MIN_VALUE) return Integer.MIN_VALUE;
        var level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().toString().equals("projectseele:geofront")) return Integer.MIN_VALUE;
        var cave = AreaMapAtlas.byId("geofront");
        if (cave == null || cave.ground() == null || cave.ceiling() == null) return Integer.MIN_VALUE;
        // Xaero visits four chunks per tile along each axis.
        int x = ((startTileChunkX + X) * 4 + insideX) * 16 + 8;
        int z = ((startTileChunkZ + Z) * 4 + insideZ) * 16 + 8;
        return cave.bounds().contains(x, cave.bounds().minY(), z) ? cave.caveSurveyTop(x, z) : Integer.MIN_VALUE;
    }
}
