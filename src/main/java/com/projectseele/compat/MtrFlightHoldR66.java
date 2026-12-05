package com.projectseele.compat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

/**
 * R66 (the owner, 2026-12-05): while a mission runs, MTR's airliners stand where they are, on the ground or in the air,
 * and go on from there when it ends. FlightHoldR66 (server) and FlightHoldClientR66 (client) decide;
 * MtrFlightHoldR66Mixin asks here at the head of every Vehicle.simulate.
 * <p>
 * A held airliner skips MTR's step whole: no progress, no change of speed, dwell, doors or delay, so nothing differs in
 * MTR's save and the airliner goes on exactly as it stood. It still writes its place every step: other vehicles keep
 * their distance, and MTR's clients keep it (a vehicle left out of one update is dropped by the client). Its client copy
 * skips the step too. MTR clients run each vehicle on its own speed between updates; a speed of 0 sent from the server
 * would stop it only after the client had run ahead, and then pull the picture back.
 * <p>
 * MTR is not on the compile classpath: all of it is reached by reflection, and whatever cannot be read lets the airliner
 * run as before.
 */
public final class MtrFlightHoldR66
{
    private static final Logger LOGGER = LoggerFactory.getLogger("projectseele/flight-hold");
    /** -Dprojectseele.flightHoldR66=false: airliners never hold. */
    public static final boolean ENABLED = !"false".equalsIgnoreCase(System.getProperty("projectseele.flightHoldR66"));
    /** -Dprojectseele.flightHoldTraceR66=true: every few seconds, each airliner's place and speed, server and client. */
    public static final boolean TRACE = Boolean.getBoolean("projectseele.flightHoldTraceR66");
    /** The hold outlasts the last mission participant going offline, or a start-up, by this much: 60 s. */
    public static final int GRACE_TICKS = 1200;

    private static volatile Set<String> serverHeld = Set.of();
    private static volatile boolean clientHeld, any;
    private static final AtomicLong SERVER_STEPS = new AtomicLong(), CLIENT_STEPS = new AtomicLong();
    private static volatile boolean failed, timesFailed;
    private static volatile Method transportMode, initPositions, timeAlongRoute, departureIndex, putTime;
    private static volatile Field clientside, data, speed, railProgress, sidingVehicles, smoothed;

    private MtrFlightHoldR66() {}

    // ------------------------------------------------------------------ when

    /**
     * Whether a mission keeps the airliners held: from the order (the alert, the Sachiel prologue inside it) until its
     * target falls, it fails or it is called off. Recovery after a victory, a failure or a cancel lets them go.
     */
    public static boolean missionHolds(String active, String phase, boolean targetGone)
    {
        if (active == null || active.isEmpty() || targetGone) return false;
        return "alert".equals(phase) || "approach".equals(phase) || "combat".equals(phase);
    }

    /**
     * One level's hold over time: on while its mission holds and one of its participants is online, and for
     * {@link #GRACE_TICKS} after the last of them was, so that a mission nobody comes back to cannot hold for good.
     */
    public static final class Clock
    {
        private static final long NEVER = Long.MIN_VALUE;
        private long lastSeen = NEVER;
        private boolean held;

        /** The server has just started: its participants have the grace from now to come back. */
        public void started(long now)
        {
            lastSeen = now;
        }

        public boolean update(long now, boolean mission, boolean present)
        {
            if (!mission)
            {
                lastSeen = NEVER;
                return held = false;
            }
            if (present) lastSeen = now;
            return held = lastSeen != NEVER && now - lastSeen <= GRACE_TICKS;
        }

        public boolean held()
        {
            return held;
        }
    }

    /** MTR's name for a level's simulator: "namespace/path". */
    public static String simulatorKey(String namespace, String path)
    {
        return namespace + "/" + path;
    }

    public static synchronized void serverHold(Set<String> simulators)
    {
        if (simulators.equals(serverHeld)) return;
        serverHeld = Set.copyOf(simulators);
        any = !serverHeld.isEmpty() || clientHeld;
    }

    public static synchronized void clientHold(boolean held)
    {
        clientHeld = held;
        any = !serverHeld.isEmpty() || clientHeld;
    }

    public static boolean anyHold()
    {
        return any;
    }

    public static boolean serverHolds(String simulator)
    {
        return simulator != null && serverHeld.contains(simulator);
    }

    public static boolean clientHolds()
    {
        return clientHeld;
    }

    public static void countHeldStep(boolean client)
    {
        (client ? CLIENT_STEPS : SERVER_STEPS).incrementAndGet();
    }

    /** Simulation steps the hook has skipped since the game started: 0 under a hold means the hook is missing. */
    public static long heldSteps(boolean client)
    {
        return (client ? CLIENT_STEPS : SERVER_STEPS).get();
    }

    // ------------------------------------------------------------------ MTR, by reflection

    /** Whether an MTR vehicle (or siding) is an airliner. False when it cannot be told. */
    public static boolean airliner(Object mtrObject)
    {
        if (failed || mtrObject == null) return false;
        try
        {
            if (transportMode == null)
                transportMode = Class.forName("org.mtr.core.data.NameColorDataBase", false, mtrObject.getClass().getClassLoader()).getMethod("getTransportMode");
            return transportMode.invoke(mtrObject) instanceof Enum<?> mode && "AIRPLANE".equals(mode.name());
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e)
        {
            fail("read a vehicle's transport mode", e);
            return false;
        }
    }

    /** Whether an MTR vehicle is a client's copy (MTR's VehicleExtension); null when it cannot be told. */
    public static Boolean clientside(Object vehicle)
    {
        if (failed) return null;
        try
        {
            if (clientside == null) clientside = declared(vehicle, "org.mtr.core.data.Vehicle", "isClientside");
            return clientside.getBoolean(vehicle);
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e)
        {
            fail("tell a vehicle's side", e);
            return null;
        }
    }

    /** The simulator a server-side vehicle belongs to ("namespace/path"), or null (a client copy, or unreadable). */
    public static String simulatorOf(Object vehicle)
    {
        if (failed) return null;
        try
        {
            if (data == null) data = declared(vehicle, "org.mtr.core.generated.data.NameColorDataBaseSchema", "data");
            Object owner = data.get(vehicle);
            if (owner == null) return null;
            for (Field field : owner.getClass().getFields())
                if (field.getName().equals("dimension") && field.getType() == String.class) return (String) field.get(owner);
            return null;
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e)
        {
            fail("read a vehicle's simulator", e);
            return null;
        }
    }

    /**
     * Writes a held server-side vehicle's place for this step (Vehicle.initVehiclePositions into the step's map, what
     * its own simulate would have written). False if that cannot be done: the vehicle must then run its step, or the
     * clients would drop it. Its time along the route goes into the step's table as well, so that the boards count
     * the hold as delay instead of losing the flight's prediction.
     */
    public static boolean keepPlace(Object vehicle, Object vehiclePositions, Object vehicleTimesAlongRoute)
    {
        if (failed) return false;
        if (vehiclePositions instanceof List<?> maps && maps.size() >= 2)
        {
            try
            {
                if (initPositions == null)
                {
                    ClassLoader loader = vehicle.getClass().getClassLoader();
                    initPositions = Class.forName("org.mtr.core.data.Vehicle", false, loader).getMethod("initVehiclePositions",
                            Class.forName("org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap", false, loader));
                }
                initPositions.invoke(vehicle, maps.get(1));
            }
            catch (ReflectiveOperationException | RuntimeException | LinkageError e)
            {
                fail("keep a held airliner's place", e);
                return false;
            }
        }
        if (vehicleTimesAlongRoute != null && !timesFailed) keepTime(vehicle, vehicleTimesAlongRoute);
        return true;
    }

    private static void keepTime(Object vehicle, Object times)
    {
        try
        {
            if (putTime == null)
            {
                Class<?> type = Class.forName("org.mtr.core.data.Vehicle", false, vehicle.getClass().getClassLoader());
                Method time = type.getDeclaredMethod("getTimeAlongRoute", double.class);
                time.setAccessible(true);
                departureIndex = type.getMethod("getDepartureIndex");
                if (railProgress == null) railProgress = declared(vehicle, "org.mtr.core.generated.data.VehicleSchema", "railProgress");
                timeAlongRoute = time;
                putTime = times.getClass().getMethod("put", long.class, long.class);
            }
            long time = (Long) timeAlongRoute.invoke(vehicle, railProgress.getDouble(vehicle));
            if (time > 0) putTime.invoke(times, (Long) departureIndex.invoke(vehicle), time);
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e)
        {
            timesFailed = true;
            LOGGER.warn("R66 flight hold could not keep a held airliner's time along its route: boards lose its prediction while held", e);
        }
    }

    private static Field declared(Object instance, String className, String name) throws ReflectiveOperationException
    {
        Field field = Class.forName(className, false, instance.getClass().getClassLoader()).getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Object call(Object target, String method) throws ReflectiveOperationException
    {
        return target.getClass().getMethod(method).invoke(target);
    }

    private static void fail(String what, Throwable e)
    {
        if (failed) return;
        failed = true;
        LOGGER.error("R66 flight hold could not {}: airliners run as before until restart", what, e);
    }

    public static boolean failed()
    {
        return failed;
    }

    /** Whether held airliners' times along their routes could not be written (they are then held without them). */
    public static boolean timesFailed()
    {
        return timesFailed;
    }

    // ------------------------------------------------------------------ trace

    /** One look at the airliners: how many, how many moved since the last look, the largest move, a line each. */
    public record Snapshot(int airliners, int moved, double largestStep, String lines) {}

    /** MTR's simulator of a level ("namespace/path") on this server, or null. */
    public static Object simulator(String key)
    {
        try
        {
            Field main = Class.forName("org.mtr.mod.Init").getDeclaredField("main");
            main.setAccessible(true);
            Object instance = main.get(null);
            if (instance == null) return null;
            Field simulators = instance.getClass().getDeclaredField("simulators");
            simulators.setAccessible(true);
            for (Object simulator : (Iterable<?>) simulators.get(instance))
                if (key.equals(simulator.getClass().getField("dimension").get(simulator))) return simulator;
            return null;
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e)
        {
            return null;
        }
    }

    /** Runs a task on a simulator's own thread, between its steps (Simulator.run). False if it cannot be queued. */
    public static boolean runOn(Object simulator, Runnable task)
    {
        try
        {
            simulator.getClass().getMethod("run", Runnable.class).invoke(simulator, task);
            return true;
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e)
        {
            return false;
        }
    }

    /** The server's airliners of one simulator. Run on its thread ({@link #runOn}); {@code last} holds each one's progress. */
    public static Snapshot describeServer(Object simulator, Map<Long, Double> last)
    {
        var lines = new StringBuilder();
        int count = 0, moved = 0;
        double largest = 0;
        try
        {
            for (Object siding : (Iterable<?>) simulator.getClass().getField("sidings").get(simulator))
            {
                if (!airliner(siding)) continue;
                if (sidingVehicles == null) sidingVehicles = declared(siding, "org.mtr.core.data.Siding", "vehicles");
                String name = String.valueOf(call(siding, "getName"));
                for (Object vehicle : (Iterable<?>) sidingVehicles.get(siding))
                {
                    double step = line(lines, name, vehicle, Double.NaN, last);
                    count++;
                    if (Math.abs(step) > 1e-3) moved++;
                    if (Double.isFinite(step)) largest = Math.max(largest, Math.abs(step));
                }
            }
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e)
        {
            lines.append(" (unreadable: ").append(e).append(')');
        }
        return new Snapshot(count, moved, largest, lines.toString());
    }

    /** The client's airliners (MTR's MinecraftClientData), with the progress each is drawn at. Client thread only. */
    public static Snapshot describeClient(Map<Long, Double> last)
    {
        var lines = new StringBuilder();
        int count = 0, moved = 0;
        double largest = 0;
        try
        {
            Class<?> type = Class.forName("org.mtr.mod.client.MinecraftClientData");
            Object instance = type.getMethod("getInstance").invoke(null);
            for (Object vehicle : (Iterable<?>) type.getField("vehicles").get(instance))
            {
                if (!airliner(vehicle)) continue;
                Object persistent = vehicle.getClass().getField("persistentVehicleData").get(vehicle);
                if (smoothed == null) smoothed = declared(persistent, "org.mtr.mod.data.PersistentVehicleData", "smoothedRailProgress");
                double step = line(lines, "", vehicle, smoothed.getDouble(persistent), last);
                count++;
                if (Math.abs(step) > 1e-3) moved++;
                if (Double.isFinite(step)) largest = Math.max(largest, Math.abs(step));
            }
        }
        catch (ReflectiveOperationException | RuntimeException | LinkageError e)
        {
            lines.append(" (unreadable: ").append(e).append(')');
        }
        return new Snapshot(count, moved, largest, lines.toString());
    }

    /** Appends one airliner; returns how far it went since the last look (the drawn progress where there is one). */
    private static double line(StringBuilder out, String siding, Object vehicle, double shown, Map<Long, Double> last) throws ReflectiveOperationException
    {
        if (speed == null)
        {
            if (railProgress == null) railProgress = declared(vehicle, "org.mtr.core.generated.data.VehicleSchema", "railProgress");
            speed = declared(vehicle, "org.mtr.core.generated.data.VehicleSchema", "speed");
        }
        long id = ((Number) call(vehicle, "getId")).longValue();
        double progress = railProgress.getDouble(vehicle), tracked = Double.isNaN(shown) ? progress : shown;
        Double before = last.put(id, tracked);
        double step = before == null ? Double.NaN : tracked - before;
        Object head = call(vehicle, "getHeadPosition");
        out.append(String.format(Locale.ROOT, "%n  %s#%04x progress=%.3f%s step=%s speed=%.1fkm/h moving=%s",
                siding.isEmpty() ? "" : siding + " ", id & 0xffff, progress,
                Double.isNaN(shown) ? "" : String.format(Locale.ROOT, " shown=%.3f", shown),
                Double.isNaN(step) ? "-" : String.format(Locale.ROOT, "%.3f", step),
                speed.getDouble(vehicle) * 3600, call(vehicle, "isMoving")));
        if (head != null)
            out.append(String.format(Locale.ROOT, " head=(%.2f, %.2f, %.2f)", head.getClass().getField("x").getDouble(head),
                    head.getClass().getField("y").getDouble(head), head.getClass().getField("z").getDouble(head)));
        return step;
    }
}
