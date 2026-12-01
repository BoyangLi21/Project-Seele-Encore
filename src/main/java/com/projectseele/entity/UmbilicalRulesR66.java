package com.projectseele.entity;

import java.util.Collection;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * R66: the umbilical cable's rules as plain arithmetic, so the checks run without a world. {@link EvaUmbilicalR66}
 * applies them to a Unit. Defaults are the owner's 2026-11-29 decisions; the configured values replace them.
 */
public final class UmbilicalRulesR66
{
    /** The cable's state. Purged and cut differ only in what the pilot is told; both may plug in again. */
    public static final byte NONE = 0, CONNECTED = 1, PURGED = 2, CUT = 3;
    /** What the socket is: an ordinary one, or a mission station's (Yashima). */
    public static final byte KIND_SOCKET = 0, KIND_STATION = 1;

    public static final int CABLE_LENGTH = 256, PLUG_REACH = 24, RECHARGE_SECONDS = 5, FULL_COMBAT_DRAIN = 5;
    public static final double SEVER_HIT = .25, SEVER_REAR_HIT = .08;
    /** A rear hit cuts only within this far of the plug and inside this half-angle of the Unit's back (120 deg cone). */
    public static final double REAR_RANGE = 8, REAR_HALF_ANGLE = 60;
    public static final double WARN = .85, REARM = .80;
    /**
     * The launch exit plugs a released Unit into a free socket this near, during this many ticks after release. 40, not
     * 32: Tokyo-3's three exit sockets stand 39.2 blocks from the exits (r28_surface_power.json), and nothing may be
     * placed nearer inside the launch protection (R66 phase E survey).
     */
    public static final double LAUNCH_REACH = 40;
    public static final int LAUNCH_WINDOW = 200;
    /** Ticks the plug key is held before it jettisons the cable (0.4 s). */
    public static final int HOLD_TICKS = 8;
    /** Ticks over which the drain is averaged for the countdown (3 s). */
    public static final int DRAIN_WINDOW = 60;

    /**
     * Automatic re-plug (owner 2026-12-01, "脐带电缆不会自己再接回去"; 12-02, "也不会靠近了自己再接回去"): ticks an
     * unplugged Unit spends at a walk or slower with a free socket in reach and sight before it plugs in (1 s); how
     * often it looks for one; ticks after a jettison with the plug key during which it does not (30 s). A cut, by an
     * Angel or a hull hit, or a plug pulled out at the cable's length gets only the ordinary wait.
     */
    public static final int AUTO_PLUG_DELAY = 20, AUTO_PLUG_LOOK = 10, AUTO_PLUG_KEY_HOLD = 600;
    /**
     * Blocks a tick, smoothed: at or under it the Unit counts as walking up to the socket (an EVA walks at about 0.42
     * and runs at about 0.78). 12-01 it was 0.2, standing or crawling only, so a Unit walking up never plugged in.
     */
    public static final double AUTO_PLUG_WALK = .5;

    /**
     * How far the automatic plug reaches: as far as the launch exit's ({@link #LAUNCH_REACH}), or the plug key's when
     * that is configured longer. 12-01 it was the key's 24 blocks from the Unit's centre, so a Unit back where the
     * launch exit had plugged it (39.2 blocks from Tokyo-3's exit sockets) never plugged in again.
     */
    public static double autoPlugReach(int plugReach) { return Math.max(plugReach, LAUNCH_REACH); }
    /** {@link AutoPlug#tick} results. */
    public static final byte AUTO_IDLE = 0, AUTO_WAIT = 1, AUTO_PLUG = 2;

    /**
     * Whether one hit that reached the hull cuts the cable: a hit of {@code severFraction} of the maximum health, or
     * a hit of {@code rearFraction} landing near the plug from behind. Damage nobody dealt (a fall, drowning, a wall,
     * cramming) never cuts.
     *
     * @param impactToPlug distance from where the hit landed to the plug, in blocks
     * @param rearAngle    angle between the Unit's back and the direction the hit came from, in degrees
     */
    public static boolean severs(float maxHealth, float hullDamage, boolean attacker, double impactToPlug, double rearAngle,
            double severFraction, double rearFraction)
    {
        if (!attacker || hullDamage <= 0 || maxHealth <= 0) return false;
        if (hullDamage >= maxHealth * severFraction) return true;
        return hullDamage >= maxHealth * rearFraction && impactToPlug <= REAR_RANGE && rearAngle <= REAR_HALF_ANGLE;
    }

    /** 0 while the cable is well inside its length, 1 at the warning, 2 when the plug is pulled out. */
    public static int lengthState(double length, double limit)
    {
        double ratio = length / Math.max(1, limit);
        return ratio >= 1 ? 2 : ratio >= WARN ? 1 : 0;
    }

    /** The cable's used length as thousandths of its limit, for the gauge. */
    public static int permille(double length, double limit)
    {
        return (int) Math.max(0, Math.min(2000, Math.round(length * 1000 / Math.max(1, limit))));
    }

    /** Energy a tick on the cable or the rack: empty to full in the configured seconds. */
    public static int rechargePerTick(int capacity, int seconds)
    {
        return Math.max(1, (int) Math.ceil(capacity / (Math.max(1, seconds) * 20.0)));
    }

    /**
     * Energy one tick of activity costs: 1 at economy (standing or walking), +1 sprinting or dashing, +1 with the
     * A.T. Field up, +2 in a melee, knife or smash, +1 charging or firing a gun, capped at {@code cap}. A frozen
     * drain (berserk, no pilot, the scripted Dogma climb or lance draw) costs nothing.
     */
    public static int drain(boolean frozen, boolean sprint, boolean field, boolean melee, boolean gun, int cap)
    {
        if (frozen) return 0;
        int weight = 1 + (sprint ? 1 : 0) + (field ? 1 : 0) + (melee ? 2 : 0) + (gun ? 1 : 0);
        return Math.min(Math.max(1, cap), weight);
    }

    /** The drain of the last {@link #DRAIN_WINDOW} ticks, for the countdown: it jumps down when the pilot goes all out. */
    public static final class DrainWindow
    {
        private final byte[] ring = new byte[DRAIN_WINDOW];
        private int at, sum;

        /** Starts as if the Unit had stood at economy for the whole window. */
        public DrainWindow()
        {
            java.util.Arrays.fill(ring, (byte) 1);
            sum = DRAIN_WINDOW;
        }

        /** Records one tick's cost; returns the window's sum. */
        public int add(int cost)
        {
            int clamped = Math.max(0, Math.min(Byte.MAX_VALUE, cost));
            sum += clamped - ring[at];
            ring[at] = (byte) clamped;
            at = (at + 1) % DRAIN_WINDOW;
            return sum;
        }

        public int sum() { return sum; }
        public float mean() { return sum / (float) DRAIN_WINDOW; }
    }

    /**
     * The automatic re-plug's count for one Unit. Called each tick the Unit is unplugged; a tick it is not called
     * (plugged, or held by the launch, the rack or custody) starts the count again.
     */
    public static final class AutoPlug
    {
        private long lastTick = Long.MIN_VALUE, holdUntil = Long.MIN_VALUE;
        private double x, y, z, motion;
        private int ready;

        /** The pilot jettisoned the cable with the plug key: nothing plugs it in by itself for {@link #AUTO_PLUG_KEY_HOLD}. */
        public void keyPurge(long now)
        {
            holdUntil = now + AUTO_PLUG_KEY_HOLD;
            ready = 0;
        }

        /** Ticks the key hold still has to run, 0 when none. */
        public long holdLeft(long now) { return now >= holdUntil ? 0 : holdUntil - now; }

        /** Ticks the Unit has stood ready with a socket in sight. */
        public int ready() { return ready; }

        /** The smoothed speed, blocks a tick (for the log). */
        public double motion() { return motion; }

        /**
         * One unplugged tick.
         *
         * @param enabled the configuration allows it
         * @param blocked carried, in a launch, on the rack, in custody, in the scripted climb or lance draw, or not
         *                operable by its pilot
         * @param socket  whether a free socket is in reach and sight; asked only every {@link #AUTO_PLUG_LOOK} ticks
         *                of standing ready, as it costs a ray
         * @return {@link #AUTO_PLUG} when the Unit plugs in now, {@link #AUTO_WAIT} while it counts, else {@link #AUTO_IDLE}
         */
        public byte tick(long now, boolean enabled, boolean blocked, double px, double py, double pz, BooleanSupplier socket)
        {
            boolean continued = lastTick != Long.MIN_VALUE && now == lastTick + 1;
            double step = continued ? Math.sqrt((px - x) * (px - x) + (py - y) * (py - y) + (pz - z) * (pz - z)) : 0;
            // Server positions of a ridden Unit arrive in bursts of move packets: a short average evens them out.
            motion = continued ? motion * .75 + step * .25 : 0;
            if (!continued) ready = 0;
            lastTick = now;
            x = px;
            y = py;
            z = pz;
            if (!enabled || blocked || now < holdUntil || motion > AUTO_PLUG_WALK)
            {
                ready = 0;
                return AUTO_IDLE;
            }
            ready++;
            if (ready % AUTO_PLUG_LOOK != 0) return AUTO_WAIT;
            if (!socket.getAsBoolean())
            {
                ready = 0;
                return AUTO_IDLE;
            }
            return ready >= AUTO_PLUG_DELAY ? AUTO_PLUG : AUTO_WAIT;
        }

        /** The plug did not take (another Unit got the socket first): the count starts again. */
        public void failed() { ready = 0; }
    }

    /** Seconds the energy lasts at a drain per tick; never more than at economy. */
    public static float secondsLeft(int energy, float drainPerTick)
    {
        return Math.max(0, energy) / Math.max(1F, drainPerTick) / 20F;
    }

    /**
     * The battery when a pilot closes the control circuit. Only a battery that a cage or rack has not set yet starts
     * full (a cage zeroes it and lets the next boarding fill it); boarding again in the field keeps what is left,
     * and a Unit at 0 stays at 0.
     */
    public static int boardingBattery(int current, int capacity, boolean initialised)
    {
        return initialised ? Math.max(0, Math.min(capacity, current)) : capacity;
    }

    /**
     * The nearest free socket within {@code reach} horizontally that the Unit can see, or null. Sockets out of reach
     * or occupied are skipped before the sight test, which is the only one that costs a ray.
     */
    public static <T> T nearestFree(Collection<T> sockets, ToDoubleFunction<T> horizontal, ToDoubleFunction<T> distanceSqr,
            Predicate<T> free, Predicate<T> sight, double reach)
    {
        T best = null;
        double bestDistance = Double.MAX_VALUE;
        for (T socket : sockets)
        {
            if (horizontal.applyAsDouble(socket) > reach || !free.test(socket)) continue;
            double distance = distanceSqr.applyAsDouble(socket);
            if (distance < bestDistance && sight.test(socket))
            {
                best = socket;
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * The heading that faces from one point to another, as the cockpit heading reads it (the view's yaw: 0 south,
     * 90 west, 180 north, 270 east).
     */
    public static int bearing(double fromX, double fromZ, double toX, double toZ)
    {
        double degrees = Math.toDegrees(Math.atan2(-(toX - fromX), toZ - fromZ));
        return (int) Math.floorMod(Math.round(degrees), 360);
    }

    /** One of eight arrows pointing at a heading, seen from a view heading: up is straight ahead. */
    public static String arrow(int bearing, float viewYaw)
    {
        int relative = Math.floorMod(bearing - Math.round(viewYaw), 360);
        return String.valueOf("↑↗→↘↓↙←↖".charAt(Math.round(relative / 45F) % 8));
    }

    // ----- saved state -----

    public static final String TAG = "SeeleUmbilicalR66", OLD_SEVERED = "SeeleUmbilicalSevered", OLD_ANCHOR = "SeeleUmbilicalAnchor";

    /**
     * The saved cable. {@code trail} holds the points after the socket as half-block offsets from it, three ints a
     * point. {@code migrated} marks a link read from a save older than R66: its first check purges it silently when
     * it is longer than the cable.
     */
    public record Saved(byte state, boolean hasSocket, long socket, byte kind, String dimension, int[] trail, boolean migrated)
    {
        public static final Saved EMPTY = new Saved(NONE, false, 0, KIND_SOCKET, "", new int[0], false);
    }

    public static Saved read(CompoundTag tag)
    {
        if (tag.contains(TAG, Tag.TAG_COMPOUND))
        {
            CompoundTag link = tag.getCompound(TAG);
            byte state = link.getByte("State");
            if (state < NONE || state > CUT) state = NONE;
            boolean socket = state == CONNECTED && link.contains("Socket", Tag.TAG_LONG);
            if (state == CONNECTED && !socket) state = NONE;
            int[] trail = link.getIntArray("Trail");
            if (trail.length % 3 != 0) trail = new int[0];
            return new Saved(state, socket, socket ? link.getLong("Socket") : 0, link.getByte("Kind"), link.getString("Dim"), trail, false);
        }
        // Before R66 a cut lasted until the hangar; it is now one the pilot can plug in after.
        if (tag.getBoolean(OLD_SEVERED)) return new Saved(CUT, false, 0, KIND_SOCKET, "", new int[0], true);
        if (tag.contains(OLD_ANCHOR, Tag.TAG_LONG))
            return new Saved(CONNECTED, true, tag.getLong(OLD_ANCHOR), KIND_SOCKET, "", new int[0], true);
        return Saved.EMPTY;
    }

    /** Writes the R66 compound and, for one release, the old keys an R66 jar still reads. */
    public static void write(CompoundTag tag, Saved saved)
    {
        CompoundTag link = new CompoundTag();
        link.putInt("V", 66);
        link.putByte("State", saved.state());
        if (saved.state() == CONNECTED && saved.hasSocket())
        {
            link.putLong("Socket", saved.socket());
            link.putByte("Kind", saved.kind());
            if (!saved.dimension().isEmpty()) link.putString("Dim", saved.dimension());
            link.putIntArray("Trail", saved.trail());
        }
        tag.put(TAG, link);
        tag.putBoolean(OLD_SEVERED, saved.state() == CUT);
        if (saved.state() == CONNECTED && saved.hasSocket()) tag.putLong(OLD_ANCHOR, saved.socket());
        else tag.remove(OLD_ANCHOR);
    }

    private UmbilicalRulesR66() {}
}
