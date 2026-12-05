package com.projectseele.mixin;

import com.projectseele.compat.MtrFlightHoldR66;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * R66: a held airliner skips MTR's simulation step (MtrFlightHoldR66). Both copies run through here: the server's, on
 * MTR's simulation thread, and the client's (VehicleExtension), every frame. Not required, and no shadowed member:
 * another MTR build only loses the hold.
 */
@Pseudo
@Mixin(targets = "org.mtr.core.data.Vehicle", remap = false)
public abstract class MtrFlightHoldR66Mixin
{
    /** 0 not yet asked, 1 a server airliner, 2 a client's airliner, 3 anything else (never changes for a vehicle). */
    @Unique private byte projectSeele$holdKind;
    @Unique private String projectSeele$simulator;

    @Inject(method = "simulate(JLorg/mtr/libraries/it/unimi/dsi/fastutil/objects/ObjectArrayList;Lorg/mtr/libraries/it/unimi/dsi/fastutil/longs/Long2LongAVLTreeMap;)V",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void projectSeele$holdAirliner(long millisElapsed, @Coerce Object vehiclePositions, @Coerce Object vehicleTimesAlongRoute, CallbackInfo callback)
    {
        if (!MtrFlightHoldR66.anyHold()) return;
        if (projectSeele$holdKind == 0)
        {
            Boolean client = MtrFlightHoldR66.airliner(this) ? MtrFlightHoldR66.clientside(this) : null;
            projectSeele$holdKind = client == null ? (byte) 3 : client ? (byte) 2 : (byte) 1;
            if (projectSeele$holdKind == 1) projectSeele$simulator = MtrFlightHoldR66.simulatorOf(this);
        }
        boolean held = switch (projectSeele$holdKind)
        {
            case 1 -> MtrFlightHoldR66.serverHolds(projectSeele$simulator) && MtrFlightHoldR66.keepPlace(this, vehiclePositions, vehicleTimesAlongRoute);
            case 2 -> MtrFlightHoldR66.clientHolds();
            default -> false;
        };
        if (!held) return;
        MtrFlightHoldR66.countHeldStep(projectSeele$holdKind == 2);
        callback.cancel();
    }
}
