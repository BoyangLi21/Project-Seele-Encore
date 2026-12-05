package com.projectseele.world;

import com.projectseele.world.NervAirTransportStateR52.Phase;
import java.util.function.Predicate;

/**
 * R66: what one flight tells its commander (owner 12-05: "运输机整体通知太多了，减少一点").
 *
 * The chat hears four moments of a flight, each once: take-off, the Unit lifted, arrival at the receiver, and the Unit
 * handed over. A wait goes over the hotbar (in the plug, to the display's warnings window). It reaches the chat only
 * when it asks something of the player, or when it does not clear: a hold for five seconds, any other wait for fifteen
 * in the same words. The same words never reach the chat twice in one flight. The aircraft's own trip home is silent.
 */
public final class TransportReportR66
{
    public enum Moment { NONE, DEPART, LIFTED, ARRIVED, HANDED }

    /** A hold that lasts this long is told in the chat. */
    static final long HOLD_TICKS = 100;
    /** Any other wait in the same words: longer than the hatch (120 ticks) or any one step of a normal handover. */
    static final long WAIT_TICKS = 300;
    /** A wait that comes back within this gap is the same wait (a hold retries every ten ticks). */
    static final long GAP_TICKS = 40;
    /** The line over the hotbar fades after three seconds; a wait still standing is put up again. */
    static final long BAR_TICKS = 40;

    /** One flight's memory between ticks. Not saved: after a reload a wait is timed afresh. */
    public static final class Memory
    {
        String wait = "";
        long since, seen = Long.MIN_VALUE / 2;
        String bar = "";
        long barAt = Long.MIN_VALUE / 2;
    }

    /**
     * What to say on this tick: a moment for the chat (NONE: none), a wait for the chat (null: none), and a line for
     * over the hotbar (null: none).
     */
    public record Say(Moment moment, String note, String bar)
    {
        public boolean chat()
        {
            return moment != Moment.NONE || note != null;
        }
    }

    private TransportReportR66() {}

    /**
     * The moment a flight has reached, given the one already told. Moments only go forward: a pickup that steps back to
     * PREPARE or HOLD says nothing, and one skipped over is not told late.
     */
    static Moment reached(Moment told, Phase phase, boolean carrying)
    {
        Moment now = switch (phase)
        {
            case TAKEOFF, FERRY, APPROACH -> Moment.DEPART;
            case CLAMP -> carrying ? Moment.NONE : Moment.DEPART;
            case ASCEND, STOW, CRUISE -> carrying ? Moment.LIFTED : Moment.NONE;
            case UNSTOW, DESCEND, HANDOFF, RELEASE -> carrying ? Moment.ARRIVED : Moment.NONE;
            // After the receiver takes the Unit the aircraft retreats unladen; a cancelled pickup does too, but it
            // never lifted anything.
            case RETREAT, RETURN, LAND -> !carrying && told.ordinal() >= Moment.LIFTED.ordinal() ? Moment.HANDED : Moment.NONE;
            default -> Moment.NONE;
        };
        return now.ordinal() > told.ordinal() ? now : Moment.NONE;
    }

    /**
     * @param memory the flight's memory, updated
     * @param now    game time
     * @param told   the moment already told (saved with the flight)
     * @param plain  the wait as the player reads it; empty when there is none
     * @param said   the waits already put in the chat for this flight (saved with it)
     */
    public static Say step(Memory memory, long now, Phase phase, boolean carrying, Moment told, String plain, Predicate<String> said)
    {
        Moment moment = reached(told, phase, carrying);
        String note = null, bar = null;
        if (plain == null || plain.isEmpty())
        {
            memory.bar = "";
            return new Say(moment, null, null);
        }
        if (!plain.equals(memory.wait) || now - memory.seen > GAP_TICKS)
        {
            memory.wait = plain;
            memory.since = now;
        }
        memory.seen = now;
        boolean asks = plain.contains("请");
        long lasted = now - memory.since;
        if ((asks || lasted >= (phase == Phase.HOLD ? HOLD_TICKS : WAIT_TICKS)) && !said.test(plain)) note = plain;
        if (!plain.equals(memory.bar) || now - memory.barAt >= BAR_TICKS)
        {
            bar = plain;
            memory.bar = plain;
            memory.barAt = now;
        }
        return new Say(moment, note, bar);
    }
}
