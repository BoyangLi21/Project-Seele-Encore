package com.projectseele.mixin.client;

import java.util.HashSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * The Lake Ashi collectors are drawn as the surveyed mesh (DogmaScenery); their half-block collision cells
 * (collector_structure) render nothing. Distant Horizons 2.3.4 colours a block without quads by its particle sprite, so it
 * drew the cells as grey block towers, and DogmaScenery's DH depth test then hid the mesh behind them wherever a LOD was
 * drawn. The block joins DH's renderer-ignored list as if it were in ignoredRenderBlockCsv, every state; the owner's DH
 * config is left untouched.
 */
@Pseudo
@Mixin(targets = "loaderCommon.forge.com.seibel.distanthorizons.common.wrappers.block.BlockStateWrapper", remap = false)
public abstract class DhSurveyCollisionR66Mixin
{
    @ModifyArg(method = "getRendererIgnoredBlocks", index = 1, require = 0, at = @At(value = "INVOKE",
            target = "LloaderCommon/forge/com/seibel/distanthorizons/common/wrappers/block/BlockStateWrapper;getBlockWrappers(Lcom/seibel/distanthorizons/core/config/types/ConfigEntry;Ljava/util/HashSet;Lcom/seibel/distanthorizons/core/wrapperInterfaces/world/ILevelWrapper;)Ljava/util/HashSet;"))
    private static HashSet<String> projectSeele$ignoreSurveyCollision(HashSet<String> names)
    {
        names.add("projectseele:collector_structure");
        return names;
    }
}
