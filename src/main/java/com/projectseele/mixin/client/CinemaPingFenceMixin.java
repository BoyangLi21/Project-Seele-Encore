package com.projectseele.mixin.client;

import com.projectseele.client.cinema.CinemaDirector;
import com.projectseele.cinema.CinemaServerSync;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPingPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lockstep capture only (applied with -Dprojectseele.cinema): the server's per-tick fence ping is handled on the main
 * thread in order with the tick's other packets; it is noted and not answered.
 */
@Mixin(ClientPacketListener.class)
public abstract class CinemaPingFenceMixin
{
    @Inject(method = "handlePing", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V"))
    private void seele$cinemaFence(ClientboundPingPacket packet, CallbackInfo callback)
    {
        if (CinemaServerSync.isFence(packet.getId()))
        {
            CinemaDirector.fence(packet.getId());
            callback.cancel();
        }
    }
}
