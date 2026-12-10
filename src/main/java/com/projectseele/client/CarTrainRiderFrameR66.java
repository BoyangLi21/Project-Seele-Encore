package com.projectseele.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.projectseele.ProjectSeele;
import com.projectseele.entity.CarTrainPlatformEntityR66;
import com.projectseele.entity.SbwStaticShapesR24;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaterniond;
import org.joml.Quaternionf;

/**
 * Owner 12-10: locked on the car train, the driver's head came out through the Alpine's roof. Superb Warfare draws a
 * rider in its seat frame (the car's pitch and roll) and at the vehicle's PassengerRenderScale from its own
 * LivingEntityRenderer.setupRotations hook, but only when rider.getRootVehicle() is a Superb Warfare vehicle. On the
 * moving deck the car is a passenger of the deck, so the root is the deck: the rider was drawn upright at full size
 * whatever the car's tilt.
 *
 * This puts the same frame back for riders of a Superb Warfare vehicle that rides the deck: Superb Warfare's turn
 * (seat rotation times the inverse of the seat's world yaw) and scale go on before vanilla's setupRotations, which
 * then adds the same 180 - body yaw turn Superb Warfare adds; a uniform scale commutes with that turn, so the result
 * is Superb Warfare's own. Taken off again before the name tag; a render cancelled after Pre is cleaned up by the
 * dispatcher's popPose.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class CarTrainRiderFrameR66
{
    private record Frame(LivingEntity rider, PoseStack.Pose top, Quaternionf turn, float scale) {}

    private record Api(Method computed, Method seats, Method seatIndex, Method direction, Method rotation, Method scale, Field transform, Field zoom)
    {
        static Api find()
        {
            try
            {
                ClassLoader loader = CarTrainRiderFrameR66.class.getClassLoader();
                Class<?> vehicle = Class.forName("com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity", false, loader);
                Method computed = vehicle.getMethod("computed");
                Field zoom;
                try
                {
                    zoom = Class.forName("com.atsuishio.superbwarfare.event.ClientEventHandler", false, loader).getField("zoomVehicle");
                }
                catch (ReflectiveOperationException | LinkageError absent)
                {
                    zoom = null;
                }
                return new Api(computed, computed.getReturnType().getMethod("seats"), vehicle.getMethod("getSeatIndex", Entity.class),
                        vehicle.getMethod("getTransformDirectionNoOrientation", float.class, Entity.class),
                        vehicle.getMethod("getRotationFromString", String.class, float.class), vehicle.getMethod("getPassengerRenderScale"),
                        Class.forName("com.atsuishio.superbwarfare.data.vehicle.subdata.SeatInfo", false, loader).getField("transform"), zoom);
            }
            catch (ReflectiveOperationException | LinkageError absent)
            {
                return null;
            }
        }
    }

    private static Api api;
    private static boolean looked;
    private static boolean failed;
    private static final ArrayDeque<Frame> OPEN = new ArrayDeque<>();

    private CarTrainRiderFrameR66() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderLivingEvent.Pre<?, ?> event)
    {
        LivingEntity rider = event.getEntity();
        Entity car = rider.getVehicle();
        if (car == null || failed || !(car.getVehicle() instanceof CarTrainPlatformEntityR66) || !SbwStaticShapesR24.vehicle(car)) return;
        if (!looked)
        {
            looked = true;
            api = Api.find();
            if (api == null) ProjectSeele.LOGGER.warn("R66 CAR TRAIN rider frame: Superb Warfare's seat API not found; riders of carried vehicles draw upright");
        }
        if (api == null) return;
        float partial = event.getPartialTick();
        Quaternionf turn;
        float scale;
        try
        {
            int seat = (int) api.seatIndex.invoke(car, rider);
            List<?> seats = (List<?>) api.seats.invoke(api.computed.invoke(car));
            if (seat < 0 || seat >= seats.size()) return;
            String transform = (String) api.transform.get(seats.get(seat));
            Vec3 forward = (Vec3) api.direction.invoke(car, partial, rider);
            // VehicleVecUtils.getYRotFromVector
            float yaw = (float) (Mth.atan2(forward.x, forward.z) * Mth.RAD_TO_DEG);
            Quaterniond frame = new Quaterniond((Quaterniond) api.rotation.invoke(car, transform, partial)).mul(new Quaterniond(Axis.YP.rotationDegrees(-yaw)));
            turn = new Quaternionf((float) frame.x, (float) frame.y, (float) frame.z, (float) frame.w);
            scale = (float) api.scale.invoke(car);
            var player = Minecraft.getInstance().player;
            // Superb Warfare hides the riders of the vehicle the local player zooms from; "same vehicle" here, as every
            // rider on the deck shares the deck as root.
            if (api.zoom != null && player != null && api.zoom.getBoolean(null) && player.getVehicle() == car) scale = 0;
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError error)
        {
            failed = true;
            ProjectSeele.LOGGER.warn("R66 CAR TRAIN rider frame: Superb Warfare's seat API failed; riders of carried vehicles draw upright", error);
            return;
        }
        if (scale <= 0)
        {
            event.setCanceled(true);
            return;
        }
        PoseStack pose = event.getPoseStack();
        PoseStack.Pose top = pose.last();
        pose.mulPose(turn);
        pose.scale(scale, scale, scale);
        if (OPEN.size() > 16) OPEN.clear();
        OPEN.push(new Frame(rider, top, turn, scale));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void nameTag(RenderNameTagEvent event)
    {
        close(event.getEntity(), event.getPoseStack());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void post(RenderLivingEvent.Post<?, ?> event)
    {
        close(event.getEntity(), event.getPoseStack());
    }

    /** Taken off before the name tag, flame and shadow, which vanilla draws after the body in the same entry. */
    private static void close(Entity rider, PoseStack pose)
    {
        Frame frame = OPEN.peek();
        if (frame == null || frame.rider != rider) return;
        OPEN.pop();
        // A render cancelled after Pre left a stale frame whose entry the dispatcher has already popped.
        if (pose.last() != frame.top) return;
        float back = 1F / frame.scale;
        pose.scale(back, back, back);
        pose.mulPose(new Quaternionf(frame.turn).conjugate());
    }
}
