package com.projectseele.entity;

import static com.projectseele.entity.UmbilicalRulesR66.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

/**
 * Run with AllChecks: the umbilical's automatic re-plug (owner 2026-12-01, "脐带电缆不会自己再接回去"). An unplugged
 * Unit that stands still or moves slowly with a socket the plug key would take plugs in after 3 s; not for 30 s after
 * a jettison with the key; never while held by a launch, the rack, transport, custody, the climb or the lance draw.
 */
public final class UmbilicalAutoPlugR66Test
{
    private static final Path JAVA = Path.of("src/main/java/com/projectseele");
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    /** One Unit's count and where it stands, so a later run goes on from where the last one left it. */
    private static final class Unit
    {
        final AutoPlug plug = new AutoPlug();
        double x;
    }

    /** Drives a Unit for {@code ticks} from {@code start}, moving {@code step} blocks a tick along x; the tick it plugs, or -1. */
    private static long run(Unit unit, long start, int ticks, double step, boolean enabled, boolean blocked, BooleanSupplier socket)
    {
        for (long t = start; t < start + ticks; t++)
        {
            byte result = unit.plug.tick(t, enabled, blocked, unit.x, 64, 0, socket);
            unit.x += step;
            if (result == AUTO_PLUG) return t;
        }
        return -1;
    }

    private static final BooleanSupplier SOCKET = () -> true, NONE_SEEN = () -> false;

    public static void main(String[] args) throws Exception
    {
        check(AUTO_PLUG_DELAY == 60 && AUTO_PLUG_KEY_HOLD == 600, "3 s to plug, 30 s after a key jettison");
        check(PLUG_REACH == 24, "the reach is the plug key's");

        // Standing beside a socket: in on the 60th tick, not before.
        check(run(new Unit(), 1000, 200, 0, true, false, SOCKET) == 1059, "standing still plugs in after 3 s");

        // The configuration turns it off.
        check(run(new Unit(), 1000, 2000, 0, false, false, SOCKET) < 0, "autoPlug=false never plugs");

        // Held: carried, launching, on the rack, in custody, climbing or drawing the lance.
        check(run(new Unit(), 1000, 2000, 0, true, true, SOCKET) < 0, "a held Unit never plugs");
        Unit released = new Unit();
        run(released, 1000, 50, 0, true, true, SOCKET);
        check(run(released, 1050, 200, 0, true, false, SOCKET) == 1109, "after it is let go the 3 s start again");

        // Moving: a walk or a run never plugs; a crouch or a crawl does.
        check(run(new Unit(), 1000, 2000, .42, true, false, SOCKET) < 0, "walking past never plugs");
        check(run(new Unit(), 1000, 2000, .78, true, false, SOCKET) < 0, "running past never plugs");
        check(run(new Unit(), 1000, 200, .18, true, false, SOCKET) == 1059, "crouch-walking counts as slow");
        check(run(new Unit(), 1000, 200, .10, true, false, SOCKET) == 1059, "crawling counts as slow");
        // A ridden Unit's server position comes in bursts: still and 0.6 by turns is a walk, never a stand.
        AutoPlug bursts = new AutoPlug();
        double x = 0;
        boolean plugged = false;
        for (long t = 0; t < 2000; t++)
        {
            plugged |= bursts.tick(t, true, false, x, 64, 0, SOCKET) == AUTO_PLUG;
            x += t % 2 == 0 ? 0 : .6;
        }
        check(!plugged, "bursty walking never plugs");
        // Coming to a stop after a run: the count starts once the Unit has slowed.
        Unit stop = new Unit();
        run(stop, 1000, 100, .78, true, false, SOCKET);
        long in = run(stop, 1100, 200, 0, true, false, SOCKET);
        check(in >= 1100 + AUTO_PLUG_DELAY - 1 && in <= 1100 + AUTO_PLUG_DELAY + 10, "plugs 3 s after it stops: " + in);

        // No socket in reach and sight: never; the sight test runs only every 10 ready ticks.
        int[] looks = {0};
        check(run(new Unit(), 1000, 600, 0, true, false, () -> { looks[0]++; return false; }) < 0, "no socket, no plug");
        check(looks[0] == 600 / AUTO_PLUG_LOOK, "one look in " + AUTO_PLUG_LOOK + " ticks: " + looks[0]);
        // A socket that comes free while the Unit waits: the 3 s run from when it is seen.
        long[] now = {0};
        AutoPlug late = new AutoPlug();
        long seen = -1;
        for (long t = 1000; t < 1300 && seen < 0; t++)
        {
            now[0] = t;
            if (late.tick(t, true, false, 0, 64, 0, () -> now[0] >= 1025) == AUTO_PLUG) seen = t;
        }
        check(seen >= 1025 + AUTO_PLUG_DELAY - AUTO_PLUG_LOOK && seen <= 1025 + AUTO_PLUG_DELAY + AUTO_PLUG_LOOK,
                "a socket that comes free is taken about 3 s later: " + seen);
        // A socket lost from sight mid-wait (another Unit took it, something in between) starts the wait again.
        long[] at = {0};
        AutoPlug lost = new AutoPlug();
        long again = -1;
        for (long t = 1000; t < 1400 && again < 0; t++)
        {
            at[0] = t;
            if (lost.tick(t, true, false, 0, 64, 0, () -> at[0] < 1030 || at[0] >= 1045) == AUTO_PLUG) again = t;
        }
        check(again >= 1045 + AUTO_PLUG_DELAY - AUTO_PLUG_LOOK, "losing the socket restarts the 3 s: " + again);

        // The pilot's own jettison with the key: 30 s with nothing, then the ordinary 3 s.
        Unit purged = new Unit();
        purged.plug.keyPurge(5000);
        check(purged.plug.holdLeft(5000) == AUTO_PLUG_KEY_HOLD && purged.plug.holdLeft(5600) == 0, "the hold runs 600 ticks");
        check(run(purged, 5001, 598, 0, true, false, SOCKET) < 0, "nothing plugs within the 30 s");
        check(run(purged, 5599, 200, 0, true, false, SOCKET) == 5600 + AUTO_PLUG_DELAY - 1, "then the ordinary 3 s");
        // A cut (by an Angel or a hull hit) or a pull-out at the cable's end is not a key jettison: the ordinary 3 s.
        Unit cut = new Unit();
        run(cut, 7000, 100, 0, true, true, SOCKET);
        check(cut.plug.holdLeft(7100) == 0, "a cut sets no hold");
        check(run(cut, 7200, 200, 0, true, false, SOCKET) == 7259, "after a cut the same 3 s apply");

        // A tick it is not asked (plugged in between, or held by the power tick) starts the count again.
        Unit gap = new Unit();
        run(gap, 1000, 40, 0, true, false, SOCKET);
        check(run(gap, 1100, 200, 0, true, false, SOCKET) == 1159, "a gap starts the 3 s again");
        // A plug that did not take (another Unit's cable got there first) starts again too.
        Unit failed = new Unit();
        check(run(failed, 1000, 200, 0, true, false, SOCKET) == 1059, "plugs");
        failed.plug.failed();
        check(failed.plug.ready() == 0, "a failed plug clears the count");
        check(run(failed, 1060, 200, 0, true, false, SOCKET) == 1119, "and waits another 3 s");

        wiring();
        System.out.println("UmbilicalAutoPlugR66Test: " + checks + " checks passed.");
    }

    private static String read(String file) throws Exception
    {
        return Files.readString(JAVA.resolve(file), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static String method(String source, String signature)
    {
        int at = source.indexOf(signature);
        check(at >= 0, "found " + signature);
        int end = source.indexOf("\n    }\n", at);
        return source.substring(at, end < 0 ? source.length() : end);
    }

    private static void wiring() throws Exception
    {
        String link = read("entity/EvaUmbilicalR66.java");
        String request = method(link, "public void request(ServerPlayer pilot, int action)");
        check(request.contains("purge(level, \"msg.projectseele.umbilical.purged\");\n                // ")
                && request.contains("autoPlug.keyPurge(level.getGameTime());"), "the key's jettison holds the automatic plug");
        check(!method(link, "private void purge(").contains("keyPurge") && !method(link, "void cut(").contains("keyPurge"),
                "a pull-out at the length or a cut holds nothing");
        String held = method(link, "private boolean autoPlugHeld()");
        for (String hold : new String[] {"!operable()", "eva.isPassenger()", "EvaMechanicalFrameR52.flightCustody(eva)",
                "EvaMechanicalFrameR52.ballisticCustodyR52(eva)", "EvaGroundReceiverR50.active(eva)", "EvaDogmaClimbR66.active(eva)",
                "EvaLanceDrawR66.active(eva)"})
            check(held.contains(hold), "the automatic plug is held by " + hold);
        String operable = method(link, "private boolean operable()");
        for (String hold : new String[] {"!EvaAirTransportR31.active(eva)", "!eva.isNervLogisticsLocked()", "!eva.isLaunchSequenceActive()",
                "!eva.isCarrierPowerConnected()", "!eva.isBerserk()"})
            check(operable.contains(hold), "carried, custody, launch, rack and berserk hold it through operable(): " + hold);
        String auto = method(link, "private boolean autoPlug(ServerLevel level)");
        check(auto.contains("autoPlugEnabled(), autoPlugHeld()") && auto.contains("() -> autoChoice(level) != null"),
                "the automatic plug asks the configuration, the holds and the socket the key would take");
        check(auto.contains("plug(level, target, autoKind, true)"), "and plugs as the key does, telling the pilot");
        check(auto.contains("\"R66 cable auto-plugged: unit {}"), "one log line an automatic plug");
        check(method(link, "void unplugged(ServerLevel level, boolean surface)").contains("if (autoPlug(level)) return;"),
                "every unplugged tick runs the automatic plug");
        String choice = method(link, "private BlockPos autoChoice(ServerLevel level)");
        check(choice.contains("stationSocket(level, stations)") && choice.contains("socketInSight(level)"),
                "the key's choice: a mission station first, then reach and sight");
        check(choice.contains("!stations.isEmpty() && !com.projectseele.world.TvYashimaDirectorR50.stationAutoPlugR66(eva)"),
                "a station that keeps this Unit off its sockets (Unit-01 at Yashima before the gun) is left to the mission");
        String nearest = method(link, "private boolean plugNearest(ServerLevel level, boolean announce)");
        check(nearest.contains("socketInSight(level)"), "the key and the automatic plug share the reach and sight test");
        String sight = method(link, "private BlockPos socketInSight(ServerLevel level)");
        check(sight.contains("int reach = plugReach();") && sight.contains("p -> seen(level, chest, p)"), "within plugReach and in sight");

        String config = read("config/SeeleConfig.java");
        check(config.contains("UMBILICAL_AUTO_PLUG = common") && config.contains(".define(\"autoPlug\", true);"),
                "eva_power.autoPlug, on by default");
        check(link.contains("SeeleConfig.UMBILICAL_AUTO_PLUG.get()"), "and the link reads it");
    }
}
