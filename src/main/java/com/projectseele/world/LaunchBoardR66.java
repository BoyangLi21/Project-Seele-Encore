package com.projectseele.world;

import java.util.List;
import java.util.Locale;

/**
 * R66: the cockpit's launch board (PlugLaunchBoardR66 draws it), as numbers: where each of the three Units is on its
 * line from the cage through the transfer to the launch shaft, and the word for its state, from the logistics' own
 * records (LaunchBoardServerR66 reads them and sends this to the pilots).
 * <p>
 * A line runs from 0 to 3: 0 the cage, 1 where the transfer leaves it (the cage's work is done), 2 the launch bank,
 * 3 the outlet at the top of the shaft. On the cage's stretch the Unit does not travel: it is the preparation's steps
 * in their order (or the stowing's, back down). The transfer and the shaft are the route's real metres. A Unit out on
 * the surface is off its line, above it.
 * <p>
 * Pure: LaunchBoardR66Test maps every state of a job and holds the sync to its rate.
 */
public final class LaunchBoardR66
{
    public static final int UNITS = 3;
    /** Places per stretch of a line: a position travels on the wire as so many of these. */
    public static final int STEPS = 64, PLACES = 3 * STEPS;
    public static final float CAGE = 0, TRANSFER = 1, BANK = 2, OUTLET = 3;
    /** No figure; a percentage is 0..100; a launch countdown's T-n is COUNTDOWN + n. */
    public static final int NO_FIGURE = -1, COUNTDOWN = 1000;
    /** A job that waits on something and has not moved for so long is shown held. */
    public static final int HOLD_TICKS = 60;
    /** The server reads the records every SAMPLE_TICKS, and tells one player at most once every LEAST_TICKS. */
    public static final int SAMPLE_TICKS = 5, LEAST_TICKS = 10;
    public static final int AIR_NONE = 0, AIR_INBOUND = 1, AIR_CARRYING = 2;

    /** NervAssemblyOwnerR52's preparation steps up to READY, and the stowing after a recovery up to DONE, in order. */
    private static final List<String> PREPARE = List.of("HATCH", "BRIDGE", "INSERT", "SEAL", "DRAIN", "LOWER_FRAME_OPEN",
            "PIT_OPEN", "FRONT_SEAL_OPEN", "SERVICE_BRIDGE_OPEN", "RAISE", "RELEASE_CLAMPS", "READY");
    private static final List<String> STOW = List.of("RECEIVE", "LOWER", "SERVICE_BRIDGE_CLOSE", "FRONT_SEAL_CLOSE",
            "PIT_CLOSE", "LOWER_FRAME_CLOSE", "EXTRACT", "REFILL", "BRIDGE", "DONE");

    private LaunchBoardR66() {}

    /** How a state's word is coloured on the board. */
    public enum Tone { CALM, WORK, READY, ALERT, OFF }

    /** The state words. Their order is the wire's: add at the end. */
    public enum Status
    {
        NONE(Tone.OFF), STANDBY(Tone.CALM), PREPARING(Tone.WORK), ENTRY(Tone.WORK), DRAINING(Tone.WORK), GATES(Tone.WORK),
        RELEASE(Tone.WORK), RESETTING(Tone.WORK), TRANSFER(Tone.WORK), LAUNCH_STANDBY(Tone.READY), LAUNCHING(Tone.READY),
        OUTLET(Tone.READY), DEPLOYED(Tone.CALM), COMBAT(Tone.ALERT), AIRLIFT_WAIT(Tone.WORK), AIRLIFT(Tone.WORK),
        RECOVERING(Tone.WORK), STOWING(Tone.WORK), CANCELLED(Tone.OFF), FAULT(Tone.ALERT), BERSERK(Tone.ALERT),
        NO_POWER(Tone.ALERT);

        public final Tone tone;

        Status(Tone tone)
        {
            this.tone = tone;
        }

        public String key()
        {
            return "hud.projectseele.launch_board.status." + name().toLowerCase(Locale.ROOT);
        }

        /**
         * A launch or a recovery under way: the cage's preparation (and its fault or reset), the transfer, the bank,
         * the shaft and the outlet; the airlift home, the way back down and the stowing. The cockpit shows its board
         * only then (the owner, 2026-12-06: "仅仅在发射以及回收时候出现").
         */
        public boolean underWay()
        {
            return switch (this)
            {
                case PREPARING, ENTRY, DRAINING, GATES, RELEASE, RESETTING, TRANSFER, LAUNCH_STANDBY, LAUNCHING, OUTLET,
                        FAULT, AIRLIFT_WAIT, AIRLIFT, RECOVERING, STOWING -> true;
                default -> false;
            };
        }

        public static Status of(int ordinal)
        {
            Status[] all = values();
            return ordinal >= 0 && ordinal < all.length ? all[ordinal] : NONE;
        }
    }

    /** One Unit on the board: its word, its place on its line (0..PLACES), out on the surface, held, its figure. */
    public record Unit(Status status, int place, boolean surface, boolean held, int figure)
    {
        public Unit
        {
            place = Math.max(0, Math.min(PLACES, place));
        }

        public float position()
        {
            return place / (float) STEPS;
        }

        public boolean countdown()
        {
            return figure > COUNTDOWN && figure <= COUNTDOWN + 3;
        }

        public boolean percent()
        {
            return figure >= 0 && figure <= 100;
        }
    }

    /** The three Units, EVA-00 first. Equal boards are not sent twice. */
    public record Board(List<Unit> units)
    {
        public Board
        {
            if (units.size() != UNITS) throw new IllegalArgumentException("three Units, not " + units.size());
            units = List.copyOf(units);
        }

        public Unit unit(int variant)
        {
            return units.get(variant);
        }

        /** Some Unit is launching or being recovered (Status.underWay). */
        public boolean underWay()
        {
            for (Unit unit : units) if (unit.status().underWay()) return true;
            return false;
        }

        public static final Board NONE = new Board(List.of(none(), none(), none()));
    }

    private static Unit none()
    {
        return new Unit(Status.NONE, 0, false, false, NO_FIGURE);
    }

    /** A position on the line as its place on the wire. */
    public static int place(float position)
    {
        if (!Float.isFinite(position)) return 0;
        return Math.max(0, Math.min(PLACES, Math.round(position * STEPS)));
    }

    /**
     * What the records say of one Unit, as LaunchBoardServerR66 reads them. Strings are the records' own names
     * ("" where a record has none); distances are metres along the job's route, NaN where they are not known.
     */
    public static final class Facts
    {
        /** The fleet has the Unit at all (EvaFleetSavedData). */
        public boolean registered = true;
        /** EvaFleetSavedData.Phase: the only record of a world without the R52 routes, or of a Unit with no job there. */
        public String fleet = "";
        /** NervRouteRuntimeStateR52.Phase of the Unit's job; "" without one. */
        public String job = "";
        /** The job's owner data: Prepare and Finish steps, Prepared, Returning, the motion stage (NervLaunchPhasesR53). */
        public String prepare = "", finish = "", motion = "";
        public boolean prepared, returning;
        /** The job's route is a recovery (from a surface port down to the cage). */
        public boolean recovery;
        public double at = Double.NaN, ready = Double.NaN, total = Double.NaN;
        /** The job says it waits for something, and how long it has gone without moving on. */
        public boolean waiting;
        public int stalled;
        /** PaCountdownTicksR53: 1, 21, 41 as the PA calls 3, 2, 1; 60 when it has been called down; -1 none. */
        public int countdown = -1;
        public int air = AIR_NONE;
        public boolean combat, berserk, noPower;
    }

    /** The board's line and word for one Unit. */
    public static Unit map(Facts f)
    {
        if (!f.registered) return none();
        Unit unit = f.job.isEmpty() ? fleet(f.fleet) : job(f);
        if (!unit.surface) return unit;
        // Out on the surface: what the Unit is doing there.
        Status status = f.berserk ? Status.BERSERK : f.noPower ? Status.NO_POWER : f.air == AIR_CARRYING ? Status.AIRLIFT
                : f.air == AIR_INBOUND ? Status.AIRLIFT_WAIT : f.combat ? Status.COMBAT : unit.status;
        return new Unit(status, unit.place, true, unit.held, unit.figure);
    }

    private static Unit job(Facts f)
    {
        boolean stuck = f.waiting && f.stalled >= HOLD_TICKS;
        switch (f.job)
        {
            case "PARKED":
                // A parked Unit has nothing to move on to: a reason on its job is its bay's readback disagreeing.
                return at(Status.STANDBY, CAGE, f.waiting, NO_FIGURE);
            case "PREPARING":
                if (!f.prepared) return cage(f.prepare, stuck);
                return outbound(f, stuck);
            case "READY":
                return at(Status.LAUNCH_STANDBY, BANK, stuck, f.countdown >= 1 && f.countdown < 60 ? COUNTDOWN + 3 - (f.countdown - 1) / 20 : NO_FIGURE);
            case "DEPARTING":
                return outbound(f, stuck);
            case "FINISHING":
                if (f.returning) return at(Status.STOWING, TRANSFER - step(STOW, f.finish, 0), stuck, NO_FIGURE);
                return at(Status.OUTLET, OUTLET, stuck, NO_FIGURE);
            case "DEPLOYED":
                return new Unit(Status.DEPLOYED, place(OUTLET), true, false, NO_FIGURE);
            case "RETURNING":
                return inbound(f, Status.RECOVERING, stuck);
            case "CANCELLED":
            {
                if (!Double.isFinite(f.at)) return f.prepared ? at(Status.CANCELLED, TRANSFER, false, NO_FIGURE)
                        : new Unit(Status.CANCELLED, cage(f.prepare, false).place, false, false, NO_FIGURE);
                Unit where = f.recovery ? inbound(f, Status.CANCELLED, false) : outbound(f, false);
                return new Unit(Status.CANCELLED, where.place, false, false, NO_FIGURE);
            }
            default:
                return fleet(f.fleet);
        }
    }

    /** The cage's stretch: the preparation's step, or the walk back out of it after a preparation was called off. */
    private static Unit cage(String prepare, boolean stuck)
    {
        Status status = switch (prepare)
        {
            case "INSERT", "SEAL" -> Status.ENTRY;
            case "DRAIN" -> Status.DRAINING;
            case "LOWER_FRAME_OPEN", "PIT_OPEN", "FRONT_SEAL_OPEN", "SERVICE_BRIDGE_OPEN" -> Status.GATES;
            case "RAISE", "RELEASE_CLAMPS", "READY" -> Status.RELEASE;
            case "FRONT_RECOVER_CLAMPS", "FRONT_RECOVER_LOWER", "FRONT_RECOVER_BRIDGE" -> Status.RESETTING;
            default -> Status.PREPARING;
        };
        float position = switch (prepare)
        {
            // Undoing RELEASE_CLAMPS, RAISE and the bridge, in that order (NervAssemblyOwnerR52).
            case "FRONT_RECOVER_CLAMPS" -> step(PREPARE, "RELEASE_CLAMPS", 0);
            case "FRONT_RECOVER_LOWER" -> step(PREPARE, "RAISE", 0);
            case "FRONT_RECOVER_BRIDGE" -> step(PREPARE, "SERVICE_BRIDGE_OPEN", 0);
            default -> step(PREPARE, prepare, 0);
        };
        return at(status, position, stuck, NO_FIGURE);
    }

    /** Out from the cage: the transfer to the bank, then up the shaft. */
    private static Unit outbound(Facts f, boolean stuck)
    {
        if (!Double.isFinite(f.at)) return at(f.job.equals("DEPARTING") ? Status.LAUNCHING : Status.TRANSFER,
                f.job.equals("DEPARTING") ? BANK : TRANSFER, stuck, NO_FIGURE);
        boolean phased = Double.isFinite(f.ready) && Double.isFinite(f.total) && f.ready > 0 && f.total > f.ready;
        if (phased)
        {
            if (f.at < f.ready - 1e-3)
            {
                double share = f.at / f.ready;
                return at(Status.TRANSFER, TRANSFER + (float) share, stuck, percent(share));
            }
            if (f.job.equals("DEPARTING") || f.motion.equals("ASCENT"))
            {
                double share = (f.at - f.ready) / (f.total - f.ready);
                return at(Status.LAUNCHING, BANK + (float) share, stuck, percent(share));
            }
            return at(Status.LAUNCH_STANDBY, BANK, stuck, NO_FIGURE);
        }
        // A route without the stopped bank: the transfer while it is prepared, the launch once it departs.
        double share = Double.isFinite(f.total) && f.total > 0 ? f.at / f.total : .5;
        return f.job.equals("DEPARTING") ? at(Status.LAUNCHING, BANK + (float) share, stuck, percent(share))
                : at(Status.TRANSFER, TRANSFER + (float) share, stuck, percent(share));
    }

    /** Back from a surface port: down the shaft to the bank, then the transfer back to the cage. */
    private static Unit inbound(Facts f, Status status, boolean stuck)
    {
        if (!Double.isFinite(f.at)) return at(status, BANK, stuck, NO_FIGURE);
        boolean phased = Double.isFinite(f.ready) && Double.isFinite(f.total) && f.ready > 0 && f.total > f.ready;
        if (phased)
        {
            if (f.at <= f.ready)
            {
                double share = f.at / f.ready;
                return at(status, OUTLET - (float) share, stuck, percent(share));
            }
            double share = (f.at - f.ready) / (f.total - f.ready);
            return at(status, BANK - (float) share, stuck, percent(share));
        }
        double share = Double.isFinite(f.total) && f.total > 0 ? f.at / f.total : .5;
        return at(status, OUTLET - 2 * (float) share, stuck, percent(share));
    }

    /** A world without the R52 routes, or a Unit with no job there: the fleet's own phase, its step only. */
    private static Unit fleet(String phase)
    {
        return switch (phase)
        {
            case "BRIDGE_RETRACTING" -> at(Status.PREPARING, step(PREPARE, "BRIDGE", 0), false, NO_FIGURE);
            case "PLUG_INSERTING" -> at(Status.ENTRY, step(PREPARE, "INSERT", 0), false, NO_FIGURE);
            case "PLUG_LOCKING" -> at(Status.ENTRY, step(PREPARE, "SEAL", 0), false, NO_FIGURE);
            case "DRAINING" -> at(Status.DRAINING, step(PREPARE, "DRAIN", 0), false, NO_FIGURE);
            case "PLUG_ABORT_RETURNING", "PLUG_ABORT_DOCKED" -> at(Status.RESETTING, step(PREPARE, "INSERT", 0), false, NO_FIGURE);
            case "PLUG_FAULT" -> at(Status.FAULT, step(PREPARE, "INSERT", 0), true, NO_FIGURE);
            case "TO_SILO" -> at(Status.TRANSFER, 1.5F, false, NO_FIGURE);
            case "SILO_READY" -> at(Status.LAUNCH_STANDBY, BANK, false, NO_FIGURE);
            case "DEPLOYED" -> new Unit(Status.DEPLOYED, place(OUTLET), true, false, NO_FIGURE);
            case "DESCENDING" -> at(Status.RECOVERING, 2.5F, false, NO_FIGURE);
            case "TO_HANGAR" -> at(Status.RECOVERING, 1.5F, false, NO_FIGURE);
            case "FILLING" -> at(Status.STOWING, TRANSFER - step(STOW, "REFILL", 0), false, NO_FIGURE);
            case "CANCELLED" -> at(Status.CANCELLED, CAGE, false, NO_FIGURE);
            default -> at(Status.STANDBY, CAGE, false, NO_FIGURE);
        };
    }

    /** A step's share of the cage's stretch: the first step at its foot, the last at its head. */
    private static float step(List<String> steps, String name, float fallback)
    {
        int index = steps.indexOf(name);
        return index < 0 ? fallback : index / (float) (steps.size() - 1);
    }

    private static int percent(double share)
    {
        return (int) Math.round(Math.max(0, Math.min(1, share)) * 100);
    }

    private static Unit at(Status status, float position, boolean held, int figure)
    {
        return new Unit(status, place(position), false, held, figure);
    }

    // ----- the sync's rate -----

    /**
     * Whether a player is told the board now: always the first time (they have just sat in a plug), then only when
     * it has changed and at least LEAST_TICKS after the last time. A change in between is not lost: it is still
     * different from what the player was last sent, and goes at the next sample after the interval.
     */
    public static boolean due(Board board, Board sent, long sentAt, long tick)
    {
        if (sent == null) return true;
        return !board.equals(sent) && tick - sentAt >= LEAST_TICKS;
    }
}
