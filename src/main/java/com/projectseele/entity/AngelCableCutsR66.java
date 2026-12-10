package com.projectseele.entity;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * R66 phase F (audit UMBILICAL_AUDIT_R66 4.3): an Angel's attack that sweeps across a plugged Unit's cable cuts it
 * where it crosses. Each Angel keeps one of these and hands it the attack's own volume on the attack's live ticks
 * only: a box, a beam (a segment with a radius) or a whip or blade moving between two samples. Every plugged cable in
 * the level is tested, each first against its bounds. The Unit's own hull is left out, so a blow on the body never
 * cuts the cable (the hull rules of phase A judge that). One cut per Unit per attack, through the ordinary cut: any
 * free socket takes the cable again.
 */
public final class AngelCableCutsR66
{
    /** A swept volume is tested as boxes no longer than this along it (or than its width). */
    static final double PIECE = 3;
    /** The most boxes one volume is cut into: a beam the full length of Ramiel's range. */
    static final int MAX_PIECES = 128;
    /** Drawn half-widths: Ramiel's beam core, and the cannon beam that Zeruel's eyes and Sachiel's face fire. */
    public static final double RAMIEL_BEAM_RADIUS = 2.2, CANNON_BEAM_RADIUS = 1.0;

    private final String angel;
    private final Set<UUID> cut = new HashSet<>();
    private long stamp = Long.MIN_VALUE;

    public AngelCableCutsR66(String angel)
    {
        this.angel = angel;
    }

    /**
     * The attack this stamp names: a counter the Angel bumps for each attack, or the tick the attack began. A new
     * stamp forgets the Units the last attack cut.
     */
    public AngelCableCutsR66 attack(long stamp)
    {
        if (stamp != this.stamp)
        {
            this.stamp = stamp;
            cut.clear();
        }
        return this;
    }

    /** The Units this attack has cut. */
    Set<UUID> cutThisAttack() { return cut; }

    /** Whether a plugged cable lies near this box: an Angel works out an attack's volume for cables only then. */
    public static boolean armed(ServerLevel level, AABB around)
    {
        return EvaUmbilicalR66.anyNear(level, around);
    }

    /** An attack box: a blow's zone, a blast, the drill's column. Returns the cables cut. */
    public int box(ServerLevel level, String attack, AABB box)
    {
        int count = 0;
        for (EvaUmbilicalR66 link : EvaUmbilicalR66.plugged(level)) if (link.cutBy(level, box, angel, attack, cut)) count++;
        return count;
    }

    /** A straight volume at one instant: a beam, a lance, a blade from hilt to tip. Returns the cables cut. */
    public int beam(ServerLevel level, String attack, Vec3 from, Vec3 to, double radius)
    {
        return swept(level, attack, from, to, from, to, radius);
    }

    /**
     * The volume a segment of this radius sweeps moving from a0-b0 to a1-b1 (a whip segment or a blade between two
     * samples). Returns the cables cut.
     */
    public int swept(ServerLevel level, String attack, Vec3 a0, Vec3 b0, Vec3 a1, Vec3 b1, double radius)
    {
        List<EvaUmbilicalR66> links = EvaUmbilicalR66.plugged(level);
        if (links.isEmpty()) return 0;
        AABB[] boxes = pieces(a0, b0, a1, b1, radius);
        int count = 0;
        for (EvaUmbilicalR66 link : links)
            for (AABB box : boxes)
                if (link.cutBy(level, box, angel, attack, cut))
                {
                    count++;
                    break;
                }
        return count;
    }

    /**
     * The swept volume as boxes: the segment cut into pieces no longer than {@link #PIECE} (or twice the radius), each
     * piece's box round where it was and where it is, grown by the radius. A long diagonal beam is then a row of
     * small boxes, not one box over half the street.
     */
    static AABB[] pieces(Vec3 a0, Vec3 b0, Vec3 a1, Vec3 b1, double radius)
    {
        double length = Math.max(a0.distanceTo(b0), a1.distanceTo(b1));
        int n = (int) Math.max(1, Math.min(MAX_PIECES, Math.ceil(length / Math.max(PIECE, radius * 2))));
        AABB[] boxes = new AABB[n];
        for (int k = 0; k < n; k++)
        {
            double s = k / (double) n, e = (k + 1) / (double) n;
            Vec3 p0 = a0.lerp(b0, s), q0 = a0.lerp(b0, e), p1 = a1.lerp(b1, s), q1 = a1.lerp(b1, e);
            boxes[k] = new AABB(p0, q0).minmax(new AABB(p1, q1)).inflate(radius);
        }
        return boxes;
    }
}
