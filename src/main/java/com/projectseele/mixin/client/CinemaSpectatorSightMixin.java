package com.projectseele.mixin.client;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Lockstep capture only (applied with -Dprojectseele.cinema): the capture's camera is a spectator, and a spectator
 * sees invisible entities (helpers, markers, the invisible camera player itself) as ghosts. The film shows them as
 * the game's players see them.
 */
@Mixin(Entity.class)
public abstract class CinemaSpectatorSightMixin
{
    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true)
    private void seele$cinemaSight(Player player, CallbackInfoReturnable<Boolean> callback)
    {
        if (player != null && player.isSpectator()) callback.setReturnValue(((Entity) (Object) this).isInvisible());
    }
}
