package com.projectseele.mixin.client;

import com.projectseele.ProjectSeele;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * SEELE_GreenGrassSide makes the sides of real grass blocks green all the way down, but Distant Horizons fades them to
 * dirt, so every grassy slope turned brown where the far view begins. With that pack on, the far sides are green too; the
 * player's DH config is left as it is.
 */
@Pseudo
@Mixin(targets = "com.seibel.distanthorizons.core.dataObjects.render.bufferBuilding.LodQuadBuilder", remap = false)
public abstract class DhGrassSideR66Mixin
{
    @Redirect(method = "<init>", require = 0, at = @At(value = "INVOKE", ordinal = 1,
            target = "Lcom/seibel/distanthorizons/core/config/types/ConfigEntry;get()Ljava/lang/Object;"))
    private Object projectSeele$greenSides(@Coerce Object entry)
    {
        try
        {
            Object value = entry.getClass().getMethod("get").invoke(entry);
            if (value instanceof Enum<?> mode && Minecraft.getInstance().getResourcePackRepository().getSelectedIds().contains("file/SEELE_GreenGrassSide.zip"))
                for (Object other : mode.getDeclaringClass().getEnumConstants())
                    if (((Enum<?>)other).name().equals("AS_GRASS")) return other;
            return value;
        }
        catch (ReflectiveOperationException changed)
        {
            ProjectSeele.LOGGER.error("Distant Horizons' grass side setting could not be read", changed);
            throw new IllegalStateException(changed);
        }
    }
}
