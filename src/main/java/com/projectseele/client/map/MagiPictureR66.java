package com.projectseele.client.map;

import com.projectseele.world.MagiR66;
import java.util.List;

/**
 * R66: one picture of the MAGI screen, everything MagiFaceR66 needs to draw it and nothing else. MagiStageR66 makes it
 * from the state (MagiR66) and the time, so another design only has to draw this.
 *
 * @param title    the motion in English
 * @param headline the motion in the headline
 * @param done     progress reported by the current operation, 0 to 1
 * @param tone     the result's phosphor colour
 * @param votes    votes cast for it so far, of three
 * @param result   the result's word, and in English
 * @param rows     the live readings beside the computers (the wide screen only)
 * @param lit      the linked outlines brighten together on an approval: 1 at once, fading to 0
 * @param alarm    a refused stamp briefly brightens
 */
public record MagiPictureR66(String title, String headline, float done, Tone tone, List<Sector> sectors, int votes, String result,
                             String resultEnglish, List<MagiR66.Row> rows, float lit, boolean alarm)
{
    public enum Tone
    {
        OK, NO, WAIT;

        public static Tone of(MagiR66.Vote vote)
        {
            return vote == MagiR66.Vote.OK ? OK : vote == MagiR66.Vote.NO ? NO : WAIT;
        }
    }

    /**
     * One named computer on the terminal. {@code word} is its vote, "" before it has voted; {@code reads} and {@code value} are its live input.
     * {@code stamp}: the inscription settles inside its seal, 1 as it starts, 0 when it has landed; {@code flash}: the
     * sector's own flash as it votes, 1 fading to 0.
     */
    public record Sector(String name, Tone tone, String word, String reads, String value, float stamp, float flash) {}
}
