package com.projectseele.world;

import com.projectseele.compat.MtrFlightHoldR66;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

/** The mission's airliner hold: when it holds, how long it outlasts the players, and what it reaches of MTR. */
public final class FlightHoldR66Test
{
    private static final int GRACE = MtrFlightHoldR66.GRACE_TICKS;
    private static int checked;

    private static void that(boolean condition, String message)
    {
        if (!condition) throw new AssertionError(message);
        checked++;
    }

    public static void main(String[] args) throws Exception
    {
        missionRule();
        clock();
        holdSets();
        if (mtrOnClasspath())
        {
            mtrMembers();
            mtrVehicles();
        }
        else System.out.println("FlightHoldR66Test: MTR is not on the classpath, its members are not checked");
        System.out.println("PASS flight hold R66: " + checked + " checks");
    }

    private static void missionRule()
    {
        for (String phase : new String[] {"alert", "approach", "combat"})
            that(MtrFlightHoldR66.missionHolds("sachiel", phase, false), "a mission in " + phase + " holds the airliners");
        that(MtrFlightHoldR66.missionHolds("ramiel", "alert", false), "every chapter holds, not only Sachiel's");
        that(!MtrFlightHoldR66.missionHolds("sachiel", "combat", true), "the target's confirmed death lets go before the phase changes");
        for (String phase : new String[] {"combat_victory", "cancel", "failure", "idle", "episode_archived", ""})
            that(!MtrFlightHoldR66.missionHolds("sachiel", phase, false), "phase '" + phase + "' lets the airliners go");
        that(!MtrFlightHoldR66.missionHolds("", "alert", false), "no active chapter, no hold");
        that(!MtrFlightHoldR66.missionHolds(null, "combat", false), "a missing chapter is no mission");
        that(!MtrFlightHoldR66.missionHolds("sachiel", null, false), "a missing phase is no mission");
    }

    private static void clock()
    {
        var clock = new MtrFlightHoldR66.Clock();
        that(!clock.held(), "a new clock holds nothing");
        that(clock.update(0, true, true) && clock.held(), "a mission with its pilot online holds");
        that(clock.update(GRACE, true, false), "the hold outlasts the last participant by the grace, to the tick");
        that(!clock.update(GRACE + 1, true, false) && !clock.held(), "one tick past the grace it lets go");
        that(clock.update(GRACE + 2, true, true), "the participant's return holds again");
        that(!clock.update(GRACE + 3, false, true), "the mission's end lets go at once, participants or not");
        that(!clock.update(GRACE + 4, true, false), "a later mission nobody is online for does not inherit the old sighting");

        var restarted = new MtrFlightHoldR66.Clock();
        restarted.started(100);
        that(restarted.update(100, true, false), "a mission saved mid-way holds from the server's start");
        that(restarted.update(100 + GRACE, true, false), "through the start-up grace");
        that(!restarted.update(101 + GRACE, true, false), "and not past it while nobody comes back");

        var idle = new MtrFlightHoldR66.Clock();
        idle.started(0);
        that(!idle.update(0, false, false), "a start without a mission holds nothing");
        that(!idle.update(1, true, false), "the start's grace is spent on the mission running at start, not on a later one");
        that(!new MtrFlightHoldR66.Clock().update(5, false, true), "players online without a mission hold nothing");
    }

    private static void holdSets()
    {
        String key = MtrFlightHoldR66.simulatorKey("projectseele", "geofront");
        that(key.equals("projectseele/geofront"), "MTR names a level's simulator namespace/path");
        try
        {
            MtrFlightHoldR66.serverHold(Set.of(key));
            that(MtrFlightHoldR66.anyHold() && MtrFlightHoldR66.serverHolds(key), "the held level's simulator holds");
            that(!MtrFlightHoldR66.serverHolds("minecraft/overworld"), "another level's airliners fly on");
            that(!MtrFlightHoldR66.serverHolds(null), "a vehicle whose simulator is unknown flies on");
            that(!MtrFlightHoldR66.clientHolds(), "the server's hold is not the client's");
            MtrFlightHoldR66.serverHold(Set.of());
            that(!MtrFlightHoldR66.anyHold(), "released, nothing holds");
            MtrFlightHoldR66.clientHold(true);
            that(MtrFlightHoldR66.anyHold() && MtrFlightHoldR66.clientHolds() && !MtrFlightHoldR66.serverHolds(key), "the client's hold alone");
            MtrFlightHoldR66.clientHold(false);
            that(!MtrFlightHoldR66.anyHold(), "both released");
        }
        finally
        {
            MtrFlightHoldR66.serverHold(Set.of());
            MtrFlightHoldR66.clientHold(false);
        }
        that(!MtrFlightHoldR66.airliner(null), "nothing is no airliner");
        that(MtrFlightHoldR66.keepPlace(new Object(), null, null), "a client step has no positions to write and still holds");
    }

    private static boolean mtrOnClasspath()
    {
        try
        {
            Class.forName("org.mtr.core.data.Vehicle", false, FlightHoldR66Test.class.getClassLoader());
            return true;
        }
        catch (ClassNotFoundException | LinkageError absent)
        {
            return false;
        }
    }

    private static ClassNode read(String internalName) throws IOException
    {
        try (InputStream stream = FlightHoldR66Test.class.getClassLoader().getResourceAsStream(internalName + ".class"))
        {
            that(stream != null, internalName + " is in the installed MTR");
            var node = new ClassNode();
            new ClassReader(stream).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static void method(ClassNode c, String name, String descriptor)
    {
        that(c.methods.stream().anyMatch(m -> m.name.equals(name) && m.desc.equals(descriptor)), c.name + "." + name + descriptor + " exists");
    }

    private static void field(ClassNode c, String name, String descriptor)
    {
        that(c.fields.stream().anyMatch(f -> f.name.equals(name) && f.desc.equals(descriptor)), c.name + "." + name + " " + descriptor + " exists");
    }

    /** Every member of MTR 4.0.5 the hold and its trace reach, read from the jar without loading MTR's client classes. */
    private static void mtrMembers() throws IOException
    {
        String lib = "Lorg/mtr/libraries/it/unimi/dsi/fastutil/";
        ClassNode vehicle = read("org/mtr/core/data/Vehicle");
        method(vehicle, "simulate", "(J" + lib + "objects/ObjectArrayList;" + lib + "longs/Long2LongAVLTreeMap;)V");
        method(vehicle, "initVehiclePositions", "(" + lib + "objects/Object2ObjectAVLTreeMap;)V");
        method(vehicle, "getTimeAlongRoute", "(D)J");
        method(vehicle, "getDepartureIndex", "()J");
        method(vehicle, "getHeadPosition", "()Lorg/mtr/core/tool/Vector;");
        method(vehicle, "isMoving", "()Z");
        field(vehicle, "isClientside", "Z");
        ClassNode schema = read("org/mtr/core/generated/data/VehicleSchema");
        field(schema, "speed", "D");
        field(schema, "railProgress", "D");
        field(read("org/mtr/core/generated/data/NameColorDataBaseSchema"), "data", "Lorg/mtr/core/data/Data;");
        ClassNode named = read("org/mtr/core/data/NameColorDataBase");
        method(named, "getTransportMode", "()Lorg/mtr/core/data/TransportMode;");
        method(named, "getId", "()J");
        method(named, "getName", "()Ljava/lang/String;");
        field(read("org/mtr/core/data/TransportMode"), "AIRPLANE", "Lorg/mtr/core/data/TransportMode;");
        field(read("org/mtr/core/data/Siding"), "vehicles", lib + "objects/ObjectArraySet;");
        field(read("org/mtr/core/data/Data"), "sidings", lib + "objects/ObjectArraySet;");
        ClassNode simulator = read("org/mtr/core/simulation/Simulator");
        field(simulator, "dimension", "Ljava/lang/String;");
        method(simulator, "run", "(Ljava/lang/Runnable;)V");
        field(read("org/mtr/mod/Init"), "main", "Lorg/mtr/core/Main;");
        field(read("org/mtr/core/Main"), "simulators", lib + "objects/ObjectImmutableList;");
        ClassNode clientData = read("org/mtr/mod/client/MinecraftClientData");
        method(clientData, "getInstance", "()Lorg/mtr/mod/client/MinecraftClientData;");
        field(clientData, "vehicles", lib + "objects/ObjectArraySet;");
        field(read("org/mtr/mod/data/VehicleExtension"), "persistentVehicleData", "Lorg/mtr/mod/data/PersistentVehicleData;");
        field(read("org/mtr/mod/data/PersistentVehicleData"), "smoothedRailProgress", "D");
        ClassNode vector = read("org/mtr/core/tool/Vector");
        for (String axis : new String[] {"x", "y", "z"}) field(vector, axis, "D");
        method(read("org/mtr/libraries/it/unimi/dsi/fastutil/longs/Long2LongAVLTreeMap"), "put", "(JJ)J");
    }

    private static Class<?> mtr(String name) throws ClassNotFoundException
    {
        return Class.forName(name, true, FlightHoldR66Test.class.getClassLoader());
    }

    private static Object reader(String transportMode) throws ReflectiveOperationException
    {
        Class<?> json = mtr("org.mtr.libraries.com.google.gson.JsonObject");
        Object object = json.getConstructor().newInstance();
        json.getMethod("addProperty", String.class, String.class).invoke(object, "transportMode", transportMode);
        json.getMethod("addProperty", String.class, Number.class).invoke(object, "railProgress", 123.5);
        json.getMethod("addProperty", String.class, Number.class).invoke(object, "speed", 0.05);
        return mtr("org.mtr.core.serializer.JsonReader").getConstructor(mtr("org.mtr.libraries.com.google.gson.JsonElement")).newInstance(object);
    }

    /** Real MTR vehicles: a client's airliner, a client's train, and a server airliner in a simulator of its own. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void mtrVehicles() throws Exception
    {
        Class<?> readerBase = mtr("org.mtr.core.serializer.ReaderBase");
        Class<?> vehicle = mtr("org.mtr.core.data.Vehicle");
        Object clientAirliner = vehicle.getConstructor(readerBase).newInstance(reader("AIRPLANE"));
        Object clientTrain = vehicle.getConstructor(readerBase).newInstance(reader("TRAIN"));
        that(MtrFlightHoldR66.airliner(clientAirliner), "an AIRPLANE vehicle is an airliner");
        that(!MtrFlightHoldR66.airliner(clientTrain), "a train is not");
        that(Boolean.TRUE.equals(MtrFlightHoldR66.clientside(clientAirliner)), "a vehicle outside a simulator is a client's copy");
        that(MtrFlightHoldR66.simulatorOf(clientAirliner) == null, "a client's copy belongs to no simulator");

        Path root = Files.createTempDirectory("projectseele-flight-hold");
        try
        {
            Class<?> simulatorType = mtr("org.mtr.core.simulation.Simulator");
            String key = MtrFlightHoldR66.simulatorKey("projectseele", "flight_hold_test");
            Object simulator = simulatorType.getConstructor(String.class, String[].class, Path.class, boolean.class)
                    .newInstance(key, new String[] {key}, root, false);
            Class<?> mode = mtr("org.mtr.core.data.TransportMode");
            Class<?> extra = mtr("org.mtr.core.data.VehicleExtraData");
            Object serverAirliner = vehicle.getConstructor(extra, mtr("org.mtr.core.data.Siding"), mode, mtr("org.mtr.core.data.Data"))
                    .newInstance(extra.getConstructor(readerBase).newInstance(reader("AIRPLANE")), null, Enum.valueOf((Class) mode, "AIRPLANE"), simulator);
            that(Boolean.FALSE.equals(MtrFlightHoldR66.clientside(serverAirliner)), "a simulator's vehicle is the server's");
            that(MtrFlightHoldR66.airliner(serverAirliner), "the server's airliner is an airliner");
            that(key.equals(MtrFlightHoldR66.simulatorOf(serverAirliner)), "the server's airliner names its simulator as the hold's key does");

            Class<?> treeMap = mtr("org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectAVLTreeMap");
            List<Object> positions = (List<Object>) mtr("org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList").getConstructor().newInstance();
            positions.add(treeMap.getConstructor().newInstance());
            positions.add(treeMap.getConstructor().newInstance());
            Object times = mtr("org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2LongAVLTreeMap").getConstructor().newInstance();
            Field progress = mtr("org.mtr.core.generated.data.VehicleSchema").getDeclaredField("railProgress");
            Field speed = mtr("org.mtr.core.generated.data.VehicleSchema").getDeclaredField("speed");
            progress.setAccessible(true);
            speed.setAccessible(true);
            double progressBefore = progress.getDouble(serverAirliner), speedBefore = speed.getDouble(serverAirliner);
            that(MtrFlightHoldR66.keepPlace(serverAirliner, positions, times), "a held server airliner writes its place");
            that(progress.getDouble(serverAirliner) == progressBefore && speed.getDouble(serverAirliner) == speedBefore,
                    "writing its place moves nothing and keeps its speed");
            that(!MtrFlightHoldR66.timesFailed(), "its time along the route is reachable");

            var look = MtrFlightHoldR66.describeServer(simulator, new HashMap<>());
            that(look.airliners() == 0 && look.moved() == 0 && !look.lines().contains("unreadable"), "an empty simulator's trace reads cleanly");
        }
        finally
        {
            try (Stream<Path> files = Files.walk(root))
            {
                files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
        that(!MtrFlightHoldR66.failed(), "nothing of MTR failed to read");
    }
}
