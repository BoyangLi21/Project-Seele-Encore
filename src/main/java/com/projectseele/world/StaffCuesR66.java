package com.projectseele.world;

import com.projectseele.world.LaunchBoardR66.Status;
import java.util.ArrayList;
import java.util.List;

/**
 * R66: what the command room's people do when something happens (owner, 2026-12-07: the keys are pressed for show,
 * the launches run by themselves). A cue answers a change the records already show; nothing waits for one.
 * Pure: StaffConsoleR66Test walks a launch, a recovery and an operation through it.
 */
public final class StaffCuesR66
{
    /** Station roles of the table (StaffStationsR66). */
    public static final String LAUNCH = "launch", TRANSPORT = "transport", ENTRY = "entry", SCIENCE = "science",
            COMMAND = "command", DEPUTY = "deputy", COMMS = "comms", ARMAMENT = "armament", ALL = "*";
    public static final List<String> ROLES = List.of(LAUNCH, TRANSPORT, ENTRY, SCIENCE, COMMAND, DEPUTY, COMMS, ARMAMENT);
    public static final int CITY_STILL = 0, CITY_LOWERING = 1, CITY_RAISING = 2;

    /** One reading of the records. {@code mission} is the operation under way, "" without one. */
    public record Facts(List<Status> units, boolean alert, String mission, int city, int shots, boolean gunReady)
    {
        /**
         * Something is going on: the operators man their consoles. An alarm, an operation, the city on the move, and
         * any sortie from its first preparation to the end of its recovery: a Unit out on the surface counts, with or
         * without an operation (owner, 2026-12-07: "有时候没有任务玩家也会决定出击").
         */
        public boolean busy()
        {
            if (alert || !mission.isEmpty() || city != CITY_STILL) return true;
            for (Status s : units) if (sortie(s)) return true;
            return false;
        }

        /** A Unit that is not at rest in its cage: under way, out, fighting, or lying out there without power. */
        public static boolean sortie(Status s)
        {
            return s.underWay() || s == Status.DEPLOYED || s == Status.COMBAT || s == Status.BERSERK || s == Status.NO_POWER;
        }
    }

    public enum Event { UNIT, ALERT_ON, ALERT_OFF, CITY_DOWN, CITY_UP, CITY_SET, YASHIMA_BEGIN, YASHIMA_SHOT, YASHIMA_READY, OPERATION_OVER }

    /** What happened; {@code status} is the Unit's new state (Event.UNIT only). */
    public record Happening(Event event, Status status) {}

    /** A role's answer: a gesture of StaffGestureR66, so many ticks after the change was seen. */
    public record Cue(String role, int gesture, int delay) {}

    private StaffCuesR66() {}

    /** The changes between two readings; none before the first. */
    public static List<Happening> changes(Facts before, Facts now)
    {
        var out = new ArrayList<Happening>();
        if (before == null) return out;
        for (int i = 0; i < Math.min(before.units().size(), now.units().size()); i++)
            if (before.units().get(i) != now.units().get(i)) out.add(new Happening(Event.UNIT, now.units().get(i)));
        if (now.alert() != before.alert()) out.add(new Happening(now.alert() ? Event.ALERT_ON : Event.ALERT_OFF, null));
        if (now.city() != before.city())
            out.add(new Happening(now.city() == CITY_LOWERING ? Event.CITY_DOWN : now.city() == CITY_RAISING ? Event.CITY_UP : Event.CITY_SET, null));
        if (now.mission().equals("ramiel"))
        {
            if (!before.mission().equals("ramiel")) out.add(new Happening(Event.YASHIMA_BEGIN, null));
            else
            {
                if (now.shots() > before.shots()) out.add(new Happening(Event.YASHIMA_SHOT, null));
                if (now.gunReady() && !before.gunReady()) out.add(new Happening(Event.YASHIMA_READY, null));
            }
        }
        if (now.mission().isEmpty() && !before.mission().isEmpty()) out.add(new Happening(Event.OPERATION_OVER, null));
        return out;
    }

    public static List<Cue> cues(Happening h)
    {
        return switch (h.event())
        {
            case UNIT -> unit(h.status());
            // (comms: the lines and the scopes; armament: the armament buildings, which ride with the city)
            case ALERT_ON -> List.of(press(TRANSPORT, 0), press(COMMS, 6), press(ENTRY, 12), press(ARMAMENT, 18), press(LAUNCH, 24), look(SCIENCE, 4),
                    look(COMMAND, 0), look(DEPUTY, 8));
            case ALERT_OFF -> List.of(press(TRANSPORT, 0), press(COMMS, 8), look(COMMAND, 6));
            case CITY_DOWN, CITY_UP -> List.of(press(TRANSPORT, 0), press(ARMAMENT, 8), press(LAUNCH, 16), look(COMMAND, 10), look(DEPUTY, 0));
            case CITY_SET -> List.of(press(TRANSPORT, 0), report(ARMAMENT, 16), report(TRANSPORT, 30));
            case YASHIMA_BEGIN -> List.of(press(TRANSPORT, 0), press(COMMS, 6), press(LAUNCH, 10), press(ENTRY, 20), point(COMMAND, 0), report(SCIENCE, 12));
            case YASHIMA_SHOT -> List.of(press(LAUNCH, 0), look(ALL, 26));
            case YASHIMA_READY -> List.of(press(ENTRY, 0), press(TRANSPORT, 8), report(SCIENCE, 14), report(COMMS, 22));
            case OPERATION_OVER -> List.of(press(LAUNCH, 0), press(COMMS, 6), press(ENTRY, 14), press(ARMAMENT, 18), report(TRANSPORT, 20), look(COMMAND, 0),
                    look(DEPUTY, 10));
        };
    }

    private static List<Cue> unit(Status status)
    {
        return switch (status)
        {
            case PREPARING -> List.of(point(COMMAND, 0), press(LAUNCH, 4), look(SCIENCE, 8), press(COMMS, 12));
            case ENTRY -> List.of(press(ENTRY, 0), report(SCIENCE, 16));
            case DRAINING -> List.of(press(ENTRY, 0), look(SCIENCE, 6));
            case GATES -> List.of(press(TRANSPORT, 0), look(LAUNCH, 10));
            case RELEASE -> List.of(press(LAUNCH, 0), press(TRANSPORT, 14));
            case TRANSFER -> List.of(press(TRANSPORT, 0), look(LAUNCH, 8), look(COMMAND, 12));
            case LAUNCH_STANDBY -> List.of(press(LAUNCH, 0), report(ENTRY, 10), report(SCIENCE, 20));
            case LAUNCHING -> List.of(press(LAUNCH, 0), point(COMMAND, 0), look(ALL, 26));
            case OUTLET -> List.of(press(TRANSPORT, 0), look(COMMAND, 4));
            case DEPLOYED -> List.of(press(LAUNCH, 0), press(ARMAMENT, 8), report(TRANSPORT, 14), report(COMMS, 22));
            case COMBAT -> List.of(press(ENTRY, 0), press(ARMAMENT, 6), look(ALL, 26));
            case AIRLIFT_WAIT, AIRLIFT -> List.of(press(TRANSPORT, 0), press(COMMS, 6), look(LAUNCH, 10));
            case RECOVERING -> List.of(press(TRANSPORT, 0), press(COMMS, 6), press(LAUNCH, 12), look(COMMAND, 8));
            case STOWING -> List.of(press(ENTRY, 0), report(SCIENCE, 14));
            case RESETTING, CANCELLED -> List.of(press(LAUNCH, 0), press(ENTRY, 10));
            case FAULT, NO_POWER, BERSERK -> List.of(press(ENTRY, 0), press(TRANSPORT, 6), report(SCIENCE, 8), report(COMMS, 14), look(ALL, 34));
            case STANDBY -> List.of(press(ENTRY, 0));
            case NONE -> List.of();
        };
    }

    private static Cue press(String role, int delay)
    {
        return new Cue(role, StaffGestureR66.PRESS, delay);
    }

    private static Cue look(String role, int delay)
    {
        return new Cue(role, StaffGestureR66.LOOK, delay);
    }

    private static Cue report(String role, int delay)
    {
        return new Cue(role, StaffGestureR66.REPORT, delay);
    }

    private static Cue point(String role, int delay)
    {
        return new Cue(role, StaffGestureR66.POINT, delay);
    }
}
