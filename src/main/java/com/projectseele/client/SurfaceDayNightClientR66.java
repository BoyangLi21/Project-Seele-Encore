package com.projectseele.client;

import com.projectseele.ProjectSeele;
import com.projectseele.config.SeeleConfig;
import com.projectseele.world.FacilitySchemaV2;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * R66, the surface's day and night on this client ({@link SurfaceDayNightR66}). Nothing is asked of the server and
 * the world's time is not changed: only what DimensionType.timeOfDay answers on the client thread for the GeoFront
 * dimension (GeoFrontMissionSunR54Mixin), the light map's night (YashimaBlackoutLightmapR64Mixin) and the shader
 * pack's worldTime (SurfaceDayNightOculusR66Mixin). The Yashima operation's night counts as the surface's angle, so it
 * is still midnight on the surface and fades like any night on the way down.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class SurfaceDayNightClientR66
{
    private static volatile boolean enabled = true;
    private static WeakReference<ClientLevel> world = new WeakReference<>(null);
    private static float fade, lastFade;
    private static volatile float night;
    private static boolean placed, reported;
    private static double lastX, lastY, lastZ;
    /** Inside a pass drawn from another camera (the command room's broadcast): that camera's fade, else NaN. */
    private static float passFade = Float.NaN, passNight;

    /** The owner's switch (screen_effects.surfaceDayNight), read once a tick. */
    public static boolean enabled()
    {
        return enabled;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        enabled = configured();
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level != world.get())
        {
            world = new WeakReference<>(level);
            placed = false; reported = false;
        }
        if (level == null || !level.dimension().equals(FacilitySchemaV2.DIMENSION))
        {
            fade = lastFade = 0; night = 0; placed = false;
            return;
        }
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        boolean snap = !placed || SurfaceDayNightR66.teleported(eye.x - lastX, eye.y - lastY, eye.z - lastZ);
        placed = true; lastX = eye.x; lastY = eye.y; lastZ = eye.z;
        float next = SurfaceDayNightR66.stepFade(fade, SurfaceDayNightR66.surface(eye.y), snap);
        lastFade = snap ? next : fade;
        fade = next;
        night = enabled ? SurfaceDayNightR66.nightDepth(surfaceAngle(level, level.getLevelData().getDayTime()), fade) : 0;
        if (enabled && !reported)
        {
            reported = true;
            ProjectSeele.LOGGER.info("Surface day/night R66: day time {}, camera y {}, surface fade {}, night depth {}",
                    Math.floorMod(level.getLevelData().getDayTime(), 24000L), Math.round(eye.y), fade, night);
        }
    }

    private static boolean configured()
    {
        try { return SeeleConfig.SURFACE_DAY_NIGHT.get(); }
        catch (IllegalStateException notLoaded) { return true; }
    }

    /** The surface's own angle: midnight while the Yashima night (or its restore) is on, else the real clock's. */
    private static float surfaceAngle(ClientLevel level, long dayTime)
    {
        return TvYashimaNightClientR54.missionSky(level) ? SurfaceDayNightR66.MIDNIGHT : SurfaceDayNightR66.timeOfDay(dayTime);
    }

    private static float shownFade()
    {
        if (!Float.isNaN(passFade)) return passFade;
        return lastFade + (fade - lastFade) * Minecraft.getInstance().getFrameTime();
    }

    /**
     * R66 broadcast: the fade above follows this client's own camera, sampled once a tick. The command room's news
     * camera stands on the surface while the operator drawing it stands in the cavern, so for the length of that pass
     * the news camera's height decides, at once (no lift fade): the sky, sun, light map and shader time are then those
     * of a player standing where the camera is.
     */
    public static void beginCameraPass(double cameraY)
    {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || level != world.get() || !level.dimension().equals(FacilitySchemaV2.DIMENSION)) return;
        float cameraFade = SurfaceDayNightR66.surface(cameraY) ? 1F : 0F;
        passNight = enabled ? SurfaceDayNightR66.nightDepth(surfaceAngle(level, level.getLevelData().getDayTime()), cameraFade) : 0;
        passFade = cameraFade;
    }

    public static void endCameraPass()
    {
        passFade = Float.NaN;
    }

    /** The fade and night depth the current pass draws, for the broadcast's log line. */
    public static String passState()
    {
        return String.format(java.util.Locale.ROOT, "fade %.2f night %.2f", shownFade(), lightmapNight());
    }

    /** This client draws the given dimension type's time itself (client thread, GeoFront dimension, switch on). */
    public static boolean handles(DimensionType type)
    {
        if (!enabled) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isSameThread()) return false;
        ClientLevel level = mc.level;
        return level != null && level == world.get() && level.dimensionType() == type && level.dimension().equals(FacilitySchemaV2.DIMENSION);
    }

    /** For a dimension type this client {@link #handles}: its time of day, or NaN for the type's own (the cavern's noon). */
    public static float timeOfDay(long dayTime)
    {
        float shown = shownFade();
        if (shown <= 0) return Float.NaN;
        return SurfaceDayNightR66.angle(surfaceAngle(Minecraft.getInstance().level, dayTime), shown);
    }

    /** The light map's ordinary night on the surface, 0 to 1 (0 underground, by day, or switched off). */
    public static float lightmapNight()
    {
        return Float.isNaN(passFade) ? night : passNight;
    }

    /**
     * Oculus's worldTime (it gives a dimension with a fixed time that time): the real clock on the surface, faded
     * like the sun. The Yashima night leaves it as it was.
     */
    public static int shaderDayTime(int original)
    {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !handles(level.dimensionType()) || TvYashimaNightClientR54.missionSky(level)) return original;
        float shown = shownFade();
        if (shown <= 0) return original;
        long dayTime = level.getLevelData().getDayTime();
        if (shown >= 1) return (int) Math.floorMod(dayTime, 24000L);
        return SurfaceDayNightR66.dayTimeOf(SurfaceDayNightR66.angle(SurfaceDayNightR66.timeOfDay(dayTime), shown));
    }

    private SurfaceDayNightClientR66() {}
}
