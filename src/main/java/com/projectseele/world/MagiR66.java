package com.projectseele.world;

import java.util.List;
import java.util.Locale;

/**
 * R66: what the command rooms' MAGI screen says, as values: the motion before the three computers, what each of them
 * reads and how it votes, and the result. MagiServerR66 fills it from the game's own records, ClientboundMagiR66 takes
 * it to the players in a command room, MagiScreenR66 stages it and MagiFaceR66 draws it.
 * <p>
 * It only shows: no order asks it, waits for it or is stopped by it. Every figure is a reading; a line with no reading
 * is left out.
 * <p>
 * Pure: MagiR66Test puts every motion through it.
 */
public final class MagiR66
{
    public static final String[] COMPUTERS = {"MELCHIOR-1", "BALTHASAR-2", "CASPER-3"};
    /** The scale round the ring. */
    public static final int TICKS = 72;
    /** The main screen carries an important vote so long (game ticks), and stays free so long after a Yashima shot. */
    public static final int MAIN_TICKS = 60, AFTER_SHOT_TICKS = 100;

    /** The order is the wire's. */
    public enum Vote { OK, NO, WAIT }

    /** What is being voted on. The order is the wire's. */
    public enum Motion { SELF_CHECK, ANGEL, LAUNCH, YASHIMA, CITY_DOWN, CITY_UP }

    public enum Result { NORMAL, ALERT, ANGEL, GO, WAIT, REFUSED }

    /** One computer: its vote, what it reads and the reading. */
    public record Computer(Vote vote, String reads, String value) {}

    /** A line of the main screen's table. */
    public record Row(String name, String value, Vote tone) {}

    /** {@code unit}: the Unit a launch is for, else 0. {@code done}: marks of the scale lit, 0 to TICKS. */
    public record State(Motion motion, int unit, int done, List<Computer> computers, List<Row> rows)
    {
        public State
        {
            if (computers.size() != COMPUTERS.length || rows.size() > 5 || unit < 0 || unit >= LaunchBoardR66.UNITS)
                throw new IllegalArgumentException("three computers, at most five lines, a Unit of three");
            done = Math.max(0, Math.min(TICKS, done));
            computers = List.copyOf(computers);
            rows = List.copyOf(rows);
        }

        /** The same question is put. */
        public boolean same(State other)
        {
            return other != null && motion == other.motion && unit == other.unit;
        }

        public int votes()
        {
            int votes = 0;
            for (Computer c : computers) if (c.vote() == Vote.OK) votes++;
            return votes;
        }

        /** One refusal refuses; a motion passes with all three. */
        public Result result()
        {
            boolean waiting = false;
            for (Computer c : computers)
            {
                if (c.vote() == Vote.NO) return Result.REFUSED;
                waiting |= c.vote() == Vote.WAIT;
            }
            return switch (motion)
            {
                case SELF_CHECK -> waiting ? Result.ALERT : Result.NORMAL;
                case ANGEL -> waiting ? Result.WAIT : Result.ANGEL;
                default -> waiting ? Result.WAIT : Result.GO;
            };
        }

        /** The motion in English, top right. */
        public String title()
        {
            return switch (motion)
            {
                case SELF_CHECK -> "SELF CHECK";
                case ANGEL -> "SIGNAL";
                case LAUNCH -> "EVA-0" + unit + " LAUNCH";
                case YASHIMA -> "YASHIMA SHOT";
                case CITY_DOWN -> "CITY DOWN";
                case CITY_UP -> "CITY UP";
            };
        }

        /** The motion in the headline. */
        public String headline()
        {
            return switch (motion)
            {
                case SELF_CHECK -> "定期自己診断";
                case ANGEL -> "目標 識別";
                case LAUNCH -> (unit == 0 ? "零" : unit == 1 ? "初" : "弐") + "号機 発進";
                case YASHIMA -> "陽電子砲 発射";
                case CITY_DOWN -> "戦闘形態 移行";
                case CITY_UP -> "通常形態 移行";
            };
        }
    }

    private MagiR66() {}

    /** Nothing going on: the city, the cages, the sky. {@code city} is how far it is lowered, 0 to 1, or below 0 unknown. */
    public static State selfCheck(float city, int caged, boolean alarm)
    {
        return new State(Motion.SELF_CHECK, 0, TICKS, List.of(
                new Computer(Vote.OK, "CITY", city < 0 ? "ON LINE" : city <= .02F ? "UP" : city >= .98F ? "DOWN" : percent(city)),
                new Computer(Vote.OK, "CAGE", caged <= 0 ? "EMPTY" : caged == 1 ? "1 UNIT" : caged + " UNITS"),
                new Computer(alarm ? Vote.WAIT : Vote.OK, "SKY", alarm ? "ALERT" : "CLEAR")), List.of());
    }

    /** An Angel is here: its field, its height, how far it is from the city's middle (blocks, taken as metres). */
    public static State angel(boolean fieldDown, double height, double range)
    {
        return new State(Motion.ANGEL, 0, TICKS, List.of(
                new Computer(Vote.OK, "FIELD", fieldDown ? "DOWN" : "ACTIVE"),
                new Computer(Vote.OK, "SIZE", Math.round(height) + " M"),
                new Computer(Vote.OK, "RANGE", kilometres(range))), List.of());
    }

    /** How the shaft's doors stand for a launch. */
    public enum Exit { CLOSED, OPENING, CLEAR }

    /**
     * What is known of a Unit's launch. {@code power} 0 to 1 of its battery; {@code external}: on its cable;
     * {@code occupied}: the job carries a pilot's plug (an empty Unit can be sent up); {@code place}: 0 the cage, 2 the
     * launch bank, 3 the outlet; {@code sync} below 0 without a reading; {@code angel} metres to the nearest one, NaN
     * without one; {@code city} as in selfCheck.
     */
    public record Launch(int unit, float power, boolean external, boolean pilot, boolean occupied, Exit exit, float place,
                         float sync, String route, double angel, float city) {}

    public static State launch(Launch l)
    {
        boolean powered = l.external || l.power > 0;
        // A caged Unit is dark until its pilot's plug is in: only one that stands on the launch bank without power is refused.
        Vote power = powered ? Vote.OK : l.place >= 2 ? Vote.NO : Vote.WAIT;
        Vote exit = l.exit == Exit.CLEAR ? Vote.OK : Vote.WAIT;
        List<Computer> computers = List.of(
                new Computer(power, "POWER", percent(l.power)),
                new Computer(l.pilot || !l.occupied ? Vote.OK : Vote.WAIT, "PILOT", l.pilot ? "ABOARD" : l.occupied ? "ENTRY" : "REMOTE"),
                new Computer(exit, "EXIT", l.exit.name()));
        var rows = new java.util.ArrayList<Row>();
        if (l.sync >= 0) rows.add(new Row("SYNC RATIO", String.format(Locale.ROOT, "%.1f%%", l.sync), Vote.OK));
        rows.add(new Row("INTERNAL POWER", percent(l.power), power));
        if (!l.route.isEmpty()) rows.add(new Row("ROUTE", l.route, Vote.OK));
        if (Double.isFinite(l.angel)) rows.add(new Row("ANGEL RANGE", kilometres(l.angel), Vote.WAIT));
        if (l.city >= 0) rows.add(new Row("CITY", l.city <= .02F ? "NORMAL FORM" : l.city >= .98F ? "COMBAT FORM" : "MOVING " + percent(l.city),
                l.city <= .02F || l.city >= .98F ? Vote.OK : Vote.WAIT));
        boolean go = powered && exit == Vote.OK && computers.get(1).vote() == Vote.OK;
        return new State(Motion.LAUNCH, l.unit, go ? TICKS : Math.round(TICKS * .95F * Math.max(0, Math.min(1, l.place / 2))), computers, rows);
    }

    /** Ticks after a shot until the fuse is in and until the barrel has cooled (TvYashimaDirectorR50's service). */
    public static final int FUSE_TICKS = 100, BARREL_TICKS = 120;

    /**
     * The Yashima gun. {@code grid} of {@code lines} supply switches closed, {@code feed}: the gun has its power;
     * {@code raised}: up and manned; {@code service} ticks since the last shot; {@code charge} 0 to 1 of its charge, and
     * the ticks it has left; {@code exposed}: the target's core is open; {@code opens}: ticks until it opens, 0 when it
     * is not about to; {@code range} metres to the target.
     */
    public record Yashima(int grid, int lines, boolean feed, boolean raised, boolean cooled, boolean loaded, int service,
                          float charge, int chargeLeft, boolean exposed, int opens, int opensTotal, double range) {}

    public static State yashima(Yashima y)
    {
        String grid = y.grid + "/" + y.lines;
        boolean served = y.cooled && y.loaded;
        // A core that opens before the gun is charged counts as open: the shot leaves into it.
        boolean inTime = y.exposed || y.opens > 0 && y.opens <= y.chargeLeft;
        String core = y.exposed ? "EXPOSED" : y.opens > 0 ? "OPENS " + seconds(y.opens) : "CLOSED";
        int barrel = Math.max(0, BARREL_TICKS - y.service), fuse = Math.max(0, FUSE_TICKS - y.service);
        List<Computer> computers = List.of(
                new Computer(y.feed ? Vote.OK : Vote.NO, "GRID", grid),
                new Computer(!served ? Vote.NO : y.raised ? Vote.OK : Vote.WAIT, "GUN", !y.cooled ? "COOLING" : !y.loaded ? "LOADING"
                        : !y.raised ? "STANDBY" : y.charge >= 1 ? "CHARGED" : y.charge > 0 ? "CHARGE " + Math.round(y.charge * 10) * 10 + "%" : "READY"),
                new Computer(inTime ? Vote.OK : Vote.WAIT, "CORE", core));
        List<Row> rows = List.of(
                new Row("GRID SUPPLY", grid, y.feed ? Vote.OK : Vote.NO),
                new Row("BARREL", y.cooled ? "COOL" : "COOLING " + seconds(barrel), y.cooled ? Vote.OK : Vote.NO),
                new Row("FUSE", y.loaded ? "LOADED" : "LOADING " + seconds(fuse), y.loaded ? Vote.OK : Vote.NO),
                new Row("TARGET RANGE", kilometres(y.range), Vote.OK),
                new Row("CORE", core, inTime ? Vote.OK : Vote.WAIT));
        float done = !served ? Math.min(1, y.service / (float) BARREL_TICKS) : y.exposed ? 1
                : y.opens > 0 && y.opensTotal > 0 ? 1 - Math.min(1, y.opens / (float) y.opensTotal) : 0;
        return new State(Motion.YASHIMA, 0, Math.round(TICKS * done), computers, rows);
    }

    /** The city on the move: how far it has come, its lifts and its streets ({@code phase} is the retraction's own). */
    public static State city(boolean down, float lowered, String phase)
    {
        boolean fault = phase.contains("FAULT") || phase.contains("BLOCKED"), occupied = phase.contains("OCCUPIED");
        boolean held = occupied || phase.contains("HOLD");
        float done = lowered < 0 ? 0 : down ? lowered : 1 - lowered;
        return new State(down ? Motion.CITY_DOWN : Motion.CITY_UP, 0, Math.round(TICKS * done), List.of(
                new Computer(Vote.OK, "BLOCKS", lowered < 0 ? "MOVING" : percent(done)),
                new Computer(fault ? Vote.NO : held ? Vote.WAIT : Vote.OK, "LIFTS", fault ? "FAULT" : held ? "HELD" : "RUNNING"),
                new Computer(occupied ? Vote.WAIT : Vote.OK, "STREETS", occupied ? "OCCUPIED" : "CLEAR")), List.of());
    }

    static String percent(float part)
    {
        return Math.round(Math.max(0, Math.min(1, part)) * 100) + "%";
    }

    static String seconds(int ticks)
    {
        return (ticks + 19) / 20 + " S";
    }

    static String kilometres(double metres)
    {
        return String.format(Locale.ROOT, "%.1f KM", Math.max(0, metres) / 1000);
    }
}
