package com.projectseele.mixin;

import com.projectseele.entity.CarTrainPlatformEntityR66;
import com.projectseele.physics.FullCubeBoxesR53;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="com.atsuishio.superbwarfare.entity.vehicle.utils.VehicleMotionUtils", remap=false)
public abstract class SbwTerrainBoxesR53Mixin
{
    @Redirect(method="sampleTerrainTop", remap=false,
            at=@At(value="INVOKE", target="Lnet/minecraft/world/phys/shapes/VoxelShape;forAllBoxes(Lnet/minecraft/world/phys/shapes/Shapes$DoubleLineConsumer;)V", remap=true))
    private void seele$terrainBoxes(VoxelShape shape, Shapes.DoubleLineConsumer consumer)
    {
        FullCubeBoxesR53.visit(shape, consumer);
    }

    /** R66: the car train's deck is an entity; the wheels read it as ground (see CarTrainPlatformEntityR66.deckTerrainTop). */
    @Inject(method="sampleTerrainTop", remap=false, at=@At("RETURN"), cancellable=true)
    private void seele$carTrainDeck(Level level, double x, double y, double z, double up, double down, CallbackInfoReturnable<Double> result)
    {
        Double blocks = result.getReturnValue();
        Double top = CarTrainPlatformEntityR66.deckTerrainTop(level, x, y, z, up, down, blocks);
        if (top != blocks) result.setReturnValue(top);
    }
}
