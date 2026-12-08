package com.projectseele.mixin.client;

import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.entity.IndustrialMemberEntity;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Large geometry can be visible while the section at its feet is outside the view. */
@Mixin(LevelRenderer.class)
public abstract class LargeStructureRenderMixin
{
    @Unique private Entity seele$renderCandidate;


    @Redirect(method="renderLevel",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;shouldRender(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/client/renderer/culling/Frustum;DDD)Z"))
    private boolean seele$rememberFrustumCandidate(EntityRenderDispatcher dispatcher,Entity entity,Frustum frustum,double x,double y,double z)
    {
        boolean visible=dispatcher.shouldRender(entity,frustum,x,y,z)
                &&!com.projectseele.client.GeoFrontCavernSightR66.hides(x,y,z,entity.getBoundingBox());
        this.seele$renderCandidate=visible?entity:null;
        if(com.projectseele.client.EvaCommandFeedClient.isBroadcastRenderPass())
            com.projectseele.client.BattleMapClientR66.noteBroadcastEntity(entity,visible);
        return visible;
    }

    @Redirect(method="renderLevel",at=@At(value="INVOKE",target="Lnet/minecraft/client/renderer/LevelRenderer;isChunkCompiled(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean seele$useLoadedGeometryForTallEntities(LevelRenderer renderer,BlockPos position)
    {
        Entity entity=this.seele$renderCandidate;
        if(entity instanceof EvaUnit01Entity eva&&eva.hasActiveCarrierMotion()&&entity.blockPosition().equals(position))return true;
        if((entity instanceof EvaUnit01Entity||entity instanceof IndustrialMemberEntity||entity instanceof com.projectseele.entity.Angel
                ||entity instanceof com.projectseele.entity.NervCarrierPlatformEntity
                ||entity instanceof com.projectseele.entity.NervHangarDoorEntity
                ||entity instanceof com.projectseele.entity.NervSiloDoorEntity
                ||entity instanceof com.projectseele.entity.EntryPlugCarrierEntity
                ||com.projectseele.client.CityBodiesR66.movingTower(entity))
                &&entity.blockPosition().equals(position))
        {
            // Tracking and the entity renderer's distance/frustum checks already
            // passed. These meshes have their own geometry; requiring a terrain
            // chunk here drops distant doors and their logos before render runs.
            return true;
        }
        return renderer.isChunkCompiled(position);
    }
}
