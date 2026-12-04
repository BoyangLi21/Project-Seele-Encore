package com.projectseele.client.render;

import com.projectseele.ProjectSeele;
import com.projectseele.client.AircraftRenderClockR21;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Under a shader pack MTR draws every train it holds twice a frame: once into the shadow map and once into the
 * picture. The shadow map only covers a square of the pack's shadow distance round the eye (160 blocks with the
 * shipped pack), while MTR holds trains out to the render distance, so most of what it pushes into the shadow pass
 * can never land in the map. A train is left out of the shadow pass when every one of its cars stood clear of that
 * square, seen along the light, in the picture pass of the frame before; a train with a car inside is drawn whole,
 * as before (cars hand their gangway positions to the next car). MTR's own state is untouched: the occlusion task of
 * each car is still queued, and positions, doors and sounds are advanced outside the part that is skipped.
 */
public final class MtrShadowBoxR66
{
    /** Blocks added round a car for a frame of travel by the train and the eye, and for the shadow camera's snap. */
    private static final double MARGIN = 24;
    private static final double LEAST_RADIUS = 16;
    /** The eye may move this far between the picture pass that judged a train and the shadow pass that uses it. */
    private static final double EYE_SLACK_SQUARED = 8 * 8;
    private static final int PRUNE_EVERY_FRAMES = 2400;

    /** -Dprojectseele.mtrShadowBox.off=true gives MTR its full shadow pass back without a new jar. */
    public static volatile boolean enabled = !Boolean.getBoolean("projectseele.mtrShadowBox.off");

    private static final Map<Object, Judged> JUDGED = new IdentityHashMap<>();
    private static final Vector3f POINT = new Vector3f();
    private static boolean failed;
    private static long pruned;
    private static long lightFrame = -1;
    private static float lightX, lightY, lightZ, half;
    private static boolean lightKnown;

    private static final class Judged
    {
        long frame = -1;
        boolean inside;
        double eyeX, eyeY, eyeZ;
        float lightX, lightY, lightZ;
    }

    private static final class Api
    {
        static final Field MODELVIEW, PROJECTION;
        static final MethodHandle RIGHT, POSITION, X, Y, Z, PERSISTENT, LONGEST;
        static
        {
            Field modelView = null, projection = null;
            MethodHandle right = null, position = null, x = null, y = null, z = null, persistent = null, longest = null;
            try
            {
                Class<?> shadows = Class.forName("net.irisshaders.iris.shadows.ShadowRenderer");
                modelView = shadows.getField("MODELVIEW");
                projection = shadows.getField("PROJECTION");
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                Class<?> pair = Class.forName("org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair");
                Class<?> pose = Class.forName("org.mtr.mod.render.PositionAndRotation");
                Class<?> vector = Class.forName("org.mtr.core.tool.Vector");
                Class<?> vehicle = Class.forName("org.mtr.mod.data.VehicleExtension");
                Class<?> data = Class.forName("org.mtr.mod.data.PersistentVehicleData");
                right = lookup.unreflect(pair.getMethod("right"));
                position = lookup.unreflectGetter(pose.getField("position"));
                x = lookup.unreflectGetter(vector.getField("x"));
                y = lookup.unreflectGetter(vector.getField("y"));
                z = lookup.unreflectGetter(vector.getField("z"));
                persistent = lookup.unreflectGetter(vehicle.getField("persistentVehicleData"));
                longest = lookup.unreflectGetter(data.getField("longestDimensions"));
            }
            catch (ReflectiveOperationException | RuntimeException error)
            {
                ProjectSeele.LOGGER.warn("MTR shadow box: trains keep their full shadow pass", error);
                modelView = null;
            }
            MODELVIEW = modelView; PROJECTION = projection;
            RIGHT = right; POSITION = position; X = x; Y = y; Z = z; PERSISTENT = persistent; LONGEST = longest;
        }
    }

    /**
     * Called for every car of every train in both passes, after MTR has queued the car's occlusion task.
     * @param car the car's pair as MTR hands it on: (car, (bogie poses, car pose))
     * @return true in the shadow pass when the whole train stood clear of the shadow map a frame ago
     */
    public static boolean skip(Object vehicle, int index, Object car)
    {
        if (!enabled || failed || !ShaderShadowPassR44.enabled()) return false;
        try
        {
            if (Api.MODELVIEW == null) { failed = true; return false; }
            long frame = AircraftRenderClockR21.frame;
            Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            Judged judged = JUDGED.get(vehicle);
            if (ShaderShadowPassR44.active())
            {
                // judged a frame ago, clear of the map, and neither the light nor the eye has turned or jumped since
                return judged != null && !judged.inside && judged.frame == frame - 1 && light(frame)
                        && judged.lightX * lightX + judged.lightY * lightY + judged.lightZ * lightZ >= 0.99995F
                        && square(eye.x - judged.eyeX, eye.y - judged.eyeY, eye.z - judged.eyeZ) <= EYE_SLACK_SQUARED;
            }
            if (!light(frame)) return false;
            if (judged == null)
            {
                JUDGED.put(vehicle, judged = new Judged());
                if (frame - pruned > PRUNE_EVERY_FRAMES)
                {
                    pruned = frame;
                    JUDGED.values().removeIf(old -> frame - old.frame > PRUNE_EVERY_FRAMES);
                }
            }
            if (judged.frame != frame || square(eye.x - judged.eyeX, eye.y - judged.eyeY, eye.z - judged.eyeZ) > 1e-6)
            {
                judged.frame = frame;
                judged.inside = false;
                judged.eyeX = eye.x; judged.eyeY = eye.y; judged.eyeZ = eye.z;
                judged.lightX = lightX; judged.lightY = lightY; judged.lightZ = lightZ;
            }
            if (!judged.inside) judged.inside = inside(vehicle, index, car, eye);
            return false;
        }
        catch (Throwable error)
        {
            failed = true;
            ProjectSeele.LOGGER.warn("MTR shadow box: trains keep their full shadow pass", error);
            return false;
        }
    }

    /** This frame's shadow camera: the light's direction and half the side of the square it covers. */
    private static boolean light(long frame) throws IllegalAccessException
    {
        if (lightFrame == frame && lightKnown) return true;
        Matrix4f modelView = (Matrix4f) Api.MODELVIEW.get(null), projection = (Matrix4f) Api.PROJECTION.get(null);
        lightKnown = false;
        if (modelView == null || projection == null) return false;
        // an orthographic shadow camera only: the square's half side is 1 / m00
        if (projection.m23() != 0 || projection.m00() <= 0 || projection.m00() != projection.m11()) return false;
        half = 1 / projection.m00();
        lightX = modelView.m02(); lightY = modelView.m12(); lightZ = modelView.m22();
        lightFrame = frame;
        lightKnown = true;
        return true;
    }

    private static boolean inside(Object vehicle, int index, Object car, Vec3 eye) throws Throwable
    {
        Object at = Api.POSITION.invoke(Api.RIGHT.invoke(Api.RIGHT.invoke(car)));
        double[] longest = (double[]) Api.LONGEST.invoke(Api.PERSISTENT.invoke(vehicle));
        double radius = Math.max(LEAST_RADIUS, index >= 0 && index < longest.length ? longest[index] : 0) + MARGIN;
        POINT.set((float) ((double) Api.X.invoke(at) - eye.x), (float) ((double) Api.Y.invoke(at) - eye.y),
                (float) ((double) Api.Z.invoke(at) - eye.z));
        ((Matrix4f) Api.MODELVIEW.get(null)).transformPosition(POINT);
        return Math.max(Math.abs(POINT.x), Math.abs(POINT.y)) <= half + radius;
    }

    private static double square(double x, double y, double z) { return x * x + y * y + z * z; }

    private MtrShadowBoxR66() {}
}
