package com.projectseele.world;

import static com.projectseele.world.LaunchBoardR66.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Run with AllChecks (R66): the cockpit's launch board. Every record of a Unit's launch maps to its word and its
 * place on its line: the cage's steps in their order, the transfer and the shaft by the route's real metres, back
 * down the same way on a recovery, the surface above the line with what the Unit is doing there. A job held on
 * something shows held only once it has stopped moving. Every word can be reached and is in both language files.
 * The sync to the pilots goes the first time at once, then only on a change and never more often than LEAST_TICKS.
 */
public final class LaunchBoardR66Test
{
    private static int checks;
    private static final Set<Status> SEEN = EnumSet.noneOf(Status.class);

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static Unit map(Consumer<Facts> set)
    {
        Facts f = new Facts();
        set.accept(f);
        Unit unit = LaunchBoardR66.map(f);
        SEEN.add(unit.status());
        return unit;
    }

    private static Unit fleet(String phase)
    {
        return map(f -> f.fleet = phase);
    }

    private static Unit job(String phase, Consumer<Facts> more)
    {
        return map(f ->
        {
            f.fleet = "PARKED";
            f.job = phase;
            more.accept(f);
        });
    }

    /** A launch route of 400 m to the bank and 600 m in all; a recovery of 300 m down the shaft and 800 m in all. */
    private static void launchRoute(Facts f, double at)
    {
        f.at = at;
        f.ready = 400;
        f.total = 600;
    }

    private static void recoveryRoute(Facts f, double at)
    {
        f.recovery = true;
        f.at = at;
        f.ready = 300;
        f.total = 800;
    }

    private static void is(Unit unit, Status status, float position, String why)
    {
        check(unit.status() == status, why + ": " + unit.status() + " where " + status + " was meant");
        check(unit.place() == place(position), why + ": at " + unit.position() + " where " + position + " was meant");
    }

    public static void main(String[] args) throws Exception
    {
        records();
        cage();
        outbound();
        surface();
        inbound();
        cancelled();
        held();
        words();
        rate();
        underWay();
        System.out.println("LaunchBoardR66Test: " + checks + " checks passed.");
    }

    private static void records()
    {
        check(STEPS * 3 == PLACES && PLACES < 256, "a place goes in one byte on the wire");
        check(place(Float.NaN) == 0 && place(-1) == 0 && place(9) == PLACES && place(1.5F) == STEPS * 3 / 2, "a position is kept on the line");
        check(new Unit(Status.STANDBY, 999, false, false, NO_FIGURE).place() == PLACES, "a unit's place is kept on the line");
        boolean refused = false;
        try
        {
            new Board(List.of(Board.NONE.unit(0)));
        }
        catch (IllegalArgumentException expected)
        {
            refused = true;
        }
        check(refused, "a board has three Units");
        Unit none = map(f -> f.registered = false);
        is(none, Status.NONE, CAGE, "a Unit the fleet does not have is not configured");
        check(Board.NONE.units().stream().allMatch(u -> u.status() == Status.NONE), "the empty board has none configured");

        // A world without the R52 routes, or a Unit with no job there: the fleet's phase.
        is(fleet(""), Status.STANDBY, CAGE, "no phase is standing by in the cage");
        is(fleet("PARKED"), Status.STANDBY, CAGE, "parked is standing by in the cage");
        is(fleet("BRIDGE_RETRACTING"), Status.PREPARING, 1 / 11F, "the bridge drawing back is the preparation");
        is(fleet("PLUG_INSERTING"), Status.ENTRY, 2 / 11F, "the plug going in");
        is(fleet("PLUG_LOCKING"), Status.ENTRY, 3 / 11F, "the plug locking");
        is(fleet("DRAINING"), Status.DRAINING, 4 / 11F, "the cage draining");
        is(fleet("PLUG_ABORT_RETURNING"), Status.RESETTING, 2 / 11F, "a plug called back resets");
        is(fleet("PLUG_ABORT_DOCKED"), Status.RESETTING, 2 / 11F, "a plug docked back resets");
        Unit fault = fleet("PLUG_FAULT");
        is(fault, Status.FAULT, 2 / 11F, "a plug fault");
        check(fault.held(), "a plug fault is held");
        is(fleet("TO_SILO"), Status.TRANSFER, 1.5F, "on the way to the silo is the transfer");
        is(fleet("SILO_READY"), Status.LAUNCH_STANDBY, BANK, "ready in the silo is launch standby at the bank");
        Unit out = fleet("DEPLOYED");
        check(out.status() == Status.DEPLOYED && out.surface(), "a deployed Unit is out on the surface");
        is(fleet("DESCENDING"), Status.RECOVERING, 2.5F, "coming down the shaft is the recovery");
        is(fleet("TO_HANGAR"), Status.RECOVERING, 1.5F, "the transfer back is the recovery");
        is(fleet("FILLING"), Status.STOWING, 1 - 7 / 9F, "refilling the cage is the stowing");
        is(fleet("CANCELLED"), Status.CANCELLED, CAGE, "a cancelled launch");
        is(job("SOMETHING_NEW", f -> {}), Status.STANDBY, CAGE, "a job phase this board does not know falls back on the fleet's");
    }

    private static void cage()
    {
        String[] steps = {"HATCH", "BRIDGE", "INSERT", "SEAL", "DRAIN", "LOWER_FRAME_OPEN", "PIT_OPEN", "FRONT_SEAL_OPEN",
                "SERVICE_BRIDGE_OPEN", "RAISE", "RELEASE_CLAMPS", "READY"};
        Status[] words = {Status.PREPARING, Status.PREPARING, Status.ENTRY, Status.ENTRY, Status.DRAINING, Status.GATES,
                Status.GATES, Status.GATES, Status.GATES, Status.RELEASE, Status.RELEASE, Status.RELEASE};
        int last = -1;
        for (int i = 0; i < steps.length; i++)
        {
            String step = steps[i];
            Unit unit = job("PREPARING", f -> f.prepare = step);
            check(unit.status() == words[i], "preparation step " + step + " reads " + words[i] + ", not " + unit.status());
            check(unit.place() > last, "preparation step " + step + " is further up the cage than the one before");
            check(!unit.surface() && unit.place() <= place(TRANSFER), "preparation step " + step + " is on the cage's stretch");
            last = unit.place();
        }
        check(last == place(TRANSFER), "the cage's last step is where the transfer leaves it");
        is(job("PREPARING", f -> f.prepare = ""), Status.PREPARING, CAGE, "a preparation not yet stepped is at the cage's foot");

        // Called off at the front: the steps undone in their order, back down the cage.
        Unit clamps = job("PREPARING", f -> f.prepare = "FRONT_RECOVER_CLAMPS");
        Unit lower = job("PREPARING", f -> f.prepare = "FRONT_RECOVER_LOWER");
        Unit bridge = job("PREPARING", f -> f.prepare = "FRONT_RECOVER_BRIDGE");
        check(clamps.status() == Status.RESETTING && lower.status() == Status.RESETTING && bridge.status() == Status.RESETTING, "a preparation called off resets");
        check(clamps.place() > lower.place() && lower.place() > bridge.place(), "resetting walks back down the cage");

        // Stowing after a recovery: down the cage again, step by step.
        String[] stow = {"RECEIVE", "LOWER", "SERVICE_BRIDGE_CLOSE", "FRONT_SEAL_CLOSE", "PIT_CLOSE", "LOWER_FRAME_CLOSE",
                "EXTRACT", "REFILL", "BRIDGE", "DONE"};
        int above = place(TRANSFER) + 1;
        for (String step : stow)
        {
            Unit unit = job("FINISHING", f ->
            {
                f.returning = true;
                f.finish = step;
            });
            check(unit.status() == Status.STOWING, "stowing step " + step + " reads stowing");
            check(unit.place() < above, "stowing step " + step + " is further down the cage than the one before");
            above = unit.place();
        }
        check(above == place(CAGE), "the stowing ends at the cage's foot");
        is(job("PARKED", f -> {}), Status.STANDBY, CAGE, "a parked job stands by in the cage");
    }

    private static void outbound()
    {
        // Prepared: the transfer to the bank, by the route's metres.
        Unit start = job("PREPARING", f ->
        {
            f.prepared = true;
            f.motion = "PRELAUNCH";
            launchRoute(f, 0);
        });
        is(start, Status.TRANSFER, TRANSFER, "a prepared Unit leaving the cage is on the transfer");
        check(start.percent() && start.figure() == 0, "the transfer starts at 0%");
        Unit half = job("PREPARING", f ->
        {
            f.prepared = true;
            launchRoute(f, 200);
        });
        is(half, Status.TRANSFER, 1.5F, "half the transfer's metres is half its stretch");
        check(half.figure() == 50, "half the transfer is 50%");
        Unit atBank = job("PREPARING", f ->
        {
            f.prepared = true;
            f.motion = "PRELAUNCH";
            launchRoute(f, 400);
        });
        is(atBank, Status.LAUNCH_STANDBY, BANK, "arrived at the bank is launch standby");
        int last = -1;
        for (double at = 0; at < 400; at += 25)
        {
            double where = at;
            Unit unit = job("PREPARING", f ->
            {
                f.prepared = true;
                launchRoute(f, where);
            });
            check(unit.place() >= last, "the transfer only moves forward");
            last = unit.place();
        }

        // Ready at the bank, the PA counting down.
        Unit ready = job("READY", f -> launchRoute(f, 400));
        is(ready, Status.LAUNCH_STANDBY, BANK, "a ready job is launch standby at the bank");
        check(ready.figure() == NO_FIGURE && !ready.countdown(), "no countdown before the PA starts");
        int[][] calls = {{1, 3}, {20, 3}, {21, 2}, {40, 2}, {41, 1}, {59, 1}};
        for (int[] call : calls)
        {
            Unit unit = job("READY", f -> f.countdown = call[0]);
            check(unit.countdown() && unit.figure() == COUNTDOWN + call[1], "PA tick " + call[0] + " shows T-" + call[1] + ", not " + (unit.figure() - COUNTDOWN));
        }
        check(job("READY", f -> f.countdown = 60).figure() == NO_FIGURE, "the countdown called down shows no figure");

        // Departing: up the shaft, by its metres.
        Unit lift = job("DEPARTING", f -> launchRoute(f, 400));
        is(lift, Status.LAUNCHING, BANK, "departing from the bank is launching");
        Unit mid = job("DEPARTING", f -> launchRoute(f, 500));
        is(mid, Status.LAUNCHING, 2.5F, "half the shaft's metres is half its stretch");
        check(mid.figure() == 50, "half the shaft is 50%");
        is(job("DEPARTING", f -> launchRoute(f, 600)), Status.LAUNCHING, OUTLET, "the shaft's top is the outlet");
        is(job("PREPARING", f ->
        {
            f.prepared = true;
            f.motion = "ASCENT";
            launchRoute(f, 550);
        }), Status.LAUNCHING, 2.75F, "a job already ascending is launching");

        // Routes without the stopped bank, and routes still loading.
        is(job("PREPARING", f ->
        {
            f.prepared = true;
            f.at = 50;
            f.total = 100;
        }), Status.TRANSFER, 1.5F, "a route without the bank: the transfer by its share");
        is(job("DEPARTING", f ->
        {
            f.at = 50;
            f.total = 100;
        }), Status.LAUNCHING, 2.5F, "a route without the bank: the launch by its share");
        is(job("PREPARING", f -> f.prepared = true), Status.TRANSFER, TRANSFER, "a prepared job with no distance is on the transfer");
        is(job("DEPARTING", f -> {}), Status.LAUNCHING, BANK, "a departing job with no distance is launching");

        Unit outlet = job("FINISHING", f -> f.finish = "EJECT_LOWER");
        is(outlet, Status.OUTLET, OUTLET, "the launch's finish is the outlet releasing");
        check(!outlet.surface(), "the outlet is still on the line");
    }

    private static void surface()
    {
        Unit out = job("DEPLOYED", f -> {});
        check(out.status() == Status.DEPLOYED && out.surface() && out.place() == place(OUTLET), "a deployed job is out over the outlet");
        check(job("DEPLOYED", f -> f.combat = true).status() == Status.COMBAT, "an Angel near is combat");
        check(job("DEPLOYED", f -> f.air = AIR_INBOUND).status() == Status.AIRLIFT_WAIT, "a transport on its way is waiting for the airlift");
        check(job("DEPLOYED", f -> f.air = AIR_CARRYING).status() == Status.AIRLIFT, "a transport carrying is the airlift");
        check(job("DEPLOYED", f -> f.noPower = true).status() == Status.NO_POWER, "no power is activity stopped");
        check(job("DEPLOYED", f -> f.berserk = true).status() == Status.BERSERK, "berserk");
        check(job("DEPLOYED", f ->
        {
            f.berserk = f.noPower = f.combat = true;
            f.air = AIR_CARRYING;
        }).status() == Status.BERSERK, "berserk before all else");
        check(job("DEPLOYED", f -> f.noPower = f.combat = true).status() == Status.NO_POWER, "no power before combat");
        check(job("DEPLOYED", f ->
        {
            f.combat = true;
            f.air = AIR_CARRYING;
        }).status() == Status.AIRLIFT, "the airlift before combat");
        check(map(f ->
        {
            f.fleet = "DEPLOYED";
            f.combat = true;
        }).status() == Status.COMBAT, "the fleet's deployed Unit near an Angel is combat");
        Unit caged = job("PREPARING", f ->
        {
            f.prepare = "DRAIN";
            f.combat = f.berserk = f.noPower = true;
        });
        check(caged.status() == Status.DRAINING && !caged.surface(), "what happens on the surface is not shown for a Unit in the cage");
    }

    private static void inbound()
    {
        is(job("RETURNING", f -> recoveryRoute(f, 0)), Status.RECOVERING, OUTLET, "a recovery starts at the outlet");
        Unit shaft = job("RETURNING", f -> recoveryRoute(f, 150));
        is(shaft, Status.RECOVERING, 2.5F, "half the shaft down is half its stretch");
        check(shaft.figure() == 50, "half the way down is 50%");
        is(job("RETURNING", f -> recoveryRoute(f, 300)), Status.RECOVERING, BANK, "down the shaft is the bank");
        is(job("RETURNING", f -> recoveryRoute(f, 550)), Status.RECOVERING, 1.5F, "half the transfer back is half its stretch");
        is(job("RETURNING", f -> recoveryRoute(f, 800)), Status.RECOVERING, TRANSFER, "the transfer back ends at the cage");
        int last = PLACES + 1;
        for (double at = 0; at <= 800; at += 40)
        {
            double where = at;
            Unit unit = job("RETURNING", f -> recoveryRoute(f, where));
            check(unit.place() <= last, "a recovery only moves down the line");
            last = unit.place();
        }
        is(job("RETURNING", f ->
        {
            f.at = 25;
            f.total = 100;
        }), Status.RECOVERING, 2.5F, "a recovery without the bank: down by its share");
        is(job("RETURNING", f -> {}), Status.RECOVERING, BANK, "a recovery with no distance is at the bank");
    }

    private static void cancelled()
    {
        is(job("CANCELLED", f -> f.prepare = "DRAIN"), Status.CANCELLED, 4 / 11F, "a cancelled preparation stays where it stopped");
        is(job("CANCELLED", f -> f.prepared = true), Status.CANCELLED, TRANSFER, "a cancelled prepared job with no distance is at the transfer");
        is(job("CANCELLED", f -> launchRoute(f, 200)), Status.CANCELLED, 1.5F, "a cancelled launch stays where it stopped");
        is(job("CANCELLED", f -> recoveryRoute(f, 550)), Status.CANCELLED, 1.5F, "a cancelled recovery stays where it stopped");
        check(!job("CANCELLED", f ->
        {
            f.waiting = true;
            f.stalled = 9999;
        }).held(), "a cancelled job is not held: it is not going anywhere");
    }

    private static void held()
    {
        Consumer<Facts> drain = f -> f.prepare = "DRAIN";
        check(!job("PREPARING", drain.andThen(f ->
        {
            f.waiting = true;
            f.stalled = HOLD_TICKS - 1;
        })).held(), "a job that waits but moved lately is not held");
        check(job("PREPARING", drain.andThen(f ->
        {
            f.waiting = true;
            f.stalled = HOLD_TICKS;
        })).held(), "a job that waits and has not moved for HOLD_TICKS is held");
        check(!job("PREPARING", drain.andThen(f -> f.stalled = 99999)).held(), "a job that is not waiting is never held");
        check(job("READY", f ->
        {
            f.waiting = true;
            f.stalled = 500;
        }).held(), "a ready job held at the bank");
        check(job("RETURNING", f ->
        {
            recoveryRoute(f, 100);
            f.waiting = true;
            f.stalled = 500;
        }).held(), "a recovery held in the shaft");
        check(job("PARKED", f -> f.waiting = true).held(), "a parked job with a reason shows it held");
    }

    private static void words() throws Exception
    {
        check(SEEN.containsAll(EnumSet.allOf(Status.class)), "every word on the board can be reached from some record; never: "
                + EnumSet.complementOf(EnumSet.copyOf(SEEN)));
        Set<String> keys = new HashSet<>();
        for (Status status : Status.values())
        {
            check(Status.of(status.ordinal()) == status, "a word survives its number");
            check(keys.add(status.key()), "each word has its own key");
        }
        check(Status.of(-1) == Status.NONE && Status.of(Status.values().length) == Status.NONE, "an unknown number reads not configured");
        check(Status.values().length < 128, "a word goes in one byte");
        List<String> others = List.of("title", "stretch.surface", "stretch.shaft", "stretch.transfer", "stretch.cage", "held", "countdown", "on", "off");
        for (String language : new String[]{"zh_cn", "en_us"})
        {
            String file = Files.readString(Path.of("src/main/resources/assets/projectseele/lang/" + language + ".json"), StandardCharsets.UTF_8);
            for (String key : keys) check(file.contains("\"" + key + "\":"), language + ".json has no " + key);
            for (String key : others) check(file.contains("\"hud.projectseele.launch_board." + key + "\":"), language + ".json has no launch_board." + key);
            check(file.contains("\"key.projectseele.launch_board\":"), language + ".json has no name for the board's key");
        }
    }

    /** The server's loop as LaunchBoardServerR66 runs it: a sample every SAMPLE_TICKS, a send when due. */
    private static List<Long> sends(Board[] boards, long ticks, long joinAt, Board[] lastSent)
    {
        List<Long> sent = new ArrayList<>();
        Board last = null;
        long lastAt = 0;
        for (long tick = joinAt; tick < ticks; tick++)
        {
            if (tick % SAMPLE_TICKS != 0) continue;
            Board board = boards[(int) Math.min(boards.length - 1, tick / SAMPLE_TICKS)];
            if (!due(board, last, lastAt, tick)) continue;
            sent.add(tick);
            last = board;
            lastAt = tick;
        }
        lastSent[0] = last;
        return sent;
    }

    private static Board board(int step)
    {
        Unit moving = new Unit(Status.TRANSFER, STEPS + step % STEPS, false, false, step % 101);
        return new Board(List.of(moving, Board.NONE.unit(1), Board.NONE.unit(2)));
    }

    private static void rate()
    {
        long ticks = 20 * 60;
        int samples = (int) (ticks / SAMPLE_TICKS);
        Board[] last = {null};

        // A board that changes at every sample, for a minute: never two sends closer than LEAST_TICKS.
        Board[] changing = new Board[samples];
        for (int i = 0; i < samples; i++) changing[i] = board(i);
        List<Long> busy = sends(changing, ticks, 0, last);
        for (int i = 1; i < busy.size(); i++) check(busy.get(i) - busy.get(i - 1) >= LEAST_TICKS, "two sends " + (busy.get(i) - busy.get(i - 1)) + " ticks apart");
        check(busy.size() <= ticks / LEAST_TICKS + 1, "a board changing at every sample is sent at most twice a second: " + busy.size() + " in a minute");
        check(busy.get(0) == 0, "the first send goes at once");
        check(last[0].equals(changing[samples - 1]) || ticks - busy.get(busy.size() - 1) < LEAST_TICKS + SAMPLE_TICKS, "the last change is not lost");

        // A board that does not change: sent once, when the pilot sits in.
        Board[] still = new Board[samples];
        java.util.Arrays.fill(still, board(7));
        check(sends(still, ticks, 0, last).size() == 1, "a board that does not change is sent once");
        check(sends(still, ticks, 333, last).get(0) == 335, "a pilot who sits in later is told at the next sample");

        // One change just after a send: it waits out the interval, then goes; nothing is lost.
        Board[] once = new Board[samples];
        java.util.Arrays.fill(once, board(7));
        for (int i = 1; i < samples; i++) once[i] = board(8);
        List<Long> two = sends(once, ticks, 0, last);
        check(two.size() == 2 && two.get(1) - two.get(0) >= LEAST_TICKS && two.get(1) <= SAMPLE_TICKS + LEAST_TICKS, "a change right after a send goes after the interval: " + two);
        check(last[0].equals(board(8)), "the pilot ends with the board as it is");

        // A change every second, as a transfer creeping along: one send each, no more.
        Board[] creeping = new Board[samples];
        for (int i = 0; i < samples; i++) creeping[i] = board(i * SAMPLE_TICKS / 20);
        check(sends(creeping, ticks, 0, last).size() == ticks / 20, "a board changing once a second is sent once a second");
    }

    /** The cockpit shows its board only while a launch or a recovery is under way (owner, 2026-12-06). */
    private static void underWay()
    {
        Set<Status> launch = EnumSet.of(Status.PREPARING, Status.ENTRY, Status.DRAINING, Status.GATES, Status.RELEASE,
                Status.RESETTING, Status.TRANSFER, Status.LAUNCH_STANDBY, Status.LAUNCHING, Status.OUTLET, Status.FAULT);
        Set<Status> recovery = EnumSet.of(Status.AIRLIFT_WAIT, Status.AIRLIFT, Status.RECOVERING, Status.STOWING);
        for (Status status : Status.values())
            check(status.underWay() == (launch.contains(status) || recovery.contains(status)),
                    status + " under way " + status.underWay());
        Unit parked = new Unit(Status.STANDBY, 0, false, false, NO_FIGURE), out = new Unit(Status.COMBAT, PLACES, true, false, NO_FIGURE);
        check(!new Board(List.of(parked, out, parked)).underWay(), "parked and fighting Units bring no board up");
        check(new Board(List.of(parked, out, new Unit(Status.TRANSFER, 40, false, false, NO_FIGURE))).underWay(), "one Unit in its transfer brings it up");
        check(new Board(List.of(new Unit(Status.RECOVERING, 120, false, false, NO_FIGURE), parked, parked)).underWay(), "a recovery brings it up");
        check(!Board.NONE.underWay(), "no board, no board up");
    }
}
