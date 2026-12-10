package com.projectseele.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.function.Predicate;
import net.minecraft.world.phys.Vec3;

/**
 * R66: where an NPC-piloted Unit should stand to be taken by an aircraft, and how far a held Unit may have wandered off
 * its held frame before it is put back. The aircraft takes a Unit where it stands (EvaMechanicalFrameR52.
 * prepareOccupiedRecovery); after the Sachiel battle of 2026-12-01 Unit-00 was taken perched on a 7x7 tower top 22 blocks
 * above the street, its soles over air, next to a street the Angel's blasts had holed.
 * Pure: the world is read through {@link Ground}, so the choice is tested offline (PickupGroundR66Test).
 */
public final class PickupGroundR66
{
    /** A held Unit's body at most this many blocks off its held frame is put back on it. */
    public static final double HELD_DRIFT_MOST=1.0;
    /** How long the pickup waits for a held Unit's body to come back to its frame by itself (ticks). */
    public static final long HELD_DRIFT_WAIT=100;
    /** Half the side of the square of ground under a standing Unit: its soles stand 7 blocks either side of its root. */
    public static final int FOOT_REACH=7;
    /** The share of that square that must bear the soles for the ground to count as full support. */
    public static final double FULL_SUPPORT=0.96;
    /** The most the bearing ground under the soles may rise and fall and still count as level: a curb, not a dent beside it. */
    public static final double LEVEL=1.05;
    /** A spot this many blocks above most of the ground around it is a roof or a tower top; spots this much lower are preferred. */
    public static final double RAISED=6;
    /** How far out the ground around a spot is looked at to tell whether the spot is raised. */
    static final int AROUND=20;
    /** How far from the Unit a spot to walk to is looked for. */
    public static final int SEARCH_MOST=40;

    /** The world as the choice reads it. */
    public interface Ground
    {
        /**
         * The top of the ground in column x,z that would bear a sole at height y: it tops out within a block of y and
         * nothing stands more than a block above y there (a curb, a slab or a one-block dent bears). NaN where nothing does:
         * a hole two blocks deep, an edge above air, a wall in the foot's way, a column not loaded.
         */
        double bearing(int x,int z,double y);
        /** The top of the ground open to the sky in column x,z, or NaN where that column is not loaded. */
        double surface(int x,int z);
    }

    /** The ground under a standing Unit: the share of its soles' square that bears them, how much that ground rises and falls, and whether it stands raised. */
    public record Assessment(double support,double spread,boolean raised)
    {
        public boolean good(){return support>=FULL_SUPPORT&&spread<=LEVEL&&!raised;}
        public String describe()
        {return String.format(java.util.Locale.ROOT,"%.0f%% of the ground under its soles bearing, %.1f blocks uneven%s",support*100,spread,raised?", raised above the ground around":"");}
    }

    /** Whether a held Unit that has wandered {@code drift} blocks off its frame is put back on it after waiting {@code waited} ticks. */
    public static boolean heldDriftSettles(double drift,long waited)
    {return drift*drift>=1e-10&&drift<=HELD_DRIFT_MOST&&waited>=HELD_DRIFT_WAIT;}

    /** The ground under a Unit standing at x,y,z. */
    public static Assessment assess(Ground ground,double x,double y,double z)
    {
        int cx=(int)Math.floor(x),cz=(int)Math.floor(z),borne=0,all=0;double low=Double.POSITIVE_INFINITY,high=Double.NEGATIVE_INFINITY;
        for(int dx=-FOOT_REACH;dx<=FOOT_REACH;dx++)for(int dz=-FOOT_REACH;dz<=FOOT_REACH;dz++)
        {
            all++;double top=ground.bearing(cx+dx,cz+dz,y);if(Double.isNaN(top))continue;
            borne++;low=Math.min(low,top);high=Math.max(high,top);
        }
        return new Assessment((double)borne/all,borne==0?0:high-low,raised(ground,cx,cz,y));
    }

    /** Most of the ground 20 blocks around lies RAISED or more below y. */
    static boolean raised(Ground ground,int cx,int cz,double y)
    {
        int seen=0,lower=0;
        for(int i=0;i<16;i++)
        {
            double angle=i*Math.PI/8,surface=ground.surface(cx+(int)Math.round(Math.cos(angle)*AROUND),cz+(int)Math.round(Math.sin(angle)*AROUND));
            if(Double.isNaN(surface))continue;
            seen++;if(surface<=y-RAISED)lower++;
        }
        return seen>=8&&lower*4>=seen*3;
    }

    /** Full, level support under the soles' square at height y, stopping at the first column too many. */
    static boolean full(Ground ground,int cx,int cz,double y)
    {
        int side=2*FOOT_REACH+1,missing=0,allowed=(int)Math.floor(side*side*(1-FULL_SUPPORT));double low=Double.POSITIVE_INFINITY,high=Double.NEGATIVE_INFINITY;
        for(int dx=-FOOT_REACH;dx<=FOOT_REACH;dx++)for(int dz=-FOOT_REACH;dz<=FOOT_REACH;dz++)
        {
            double top=ground.bearing(cx+dx,cz+dz,y);
            if(Double.isNaN(top)){if(++missing>allowed)return false;continue;}
            low=Math.min(low,top);high=Math.max(high,top);if(high-low>LEVEL)return false;
        }
        return true;
    }

    private record Candidate(Vec3 at,double distance){}

    /**
     * The spot within SEARCH_MOST blocks of x,z where a Unit would stand on full, level support, not raised above the ground
     * around it, with room for its body ({@code room}); null when there is none. Of those spots the lowest ground wins
     * (within RAISED of the lowest, so a roof never beats the street below it), and of that ground the nearest spot.
     * Rings outward from the Unit, one candidate column every 4 blocks along each ring.
     */
    public static Vec3 find(Ground ground,Predicate<Vec3> room,double x,double y,double z)
    {
        int cx=(int)Math.floor(x),cz=(int)Math.floor(z);var found=new ArrayList<Candidate>();double lowest=Double.POSITIVE_INFINITY;
        for(int radius=3;radius<=SEARCH_MOST;radius+=3)
        {
            int steps=Math.max(8,(int)Math.round(2*Math.PI*radius/4));
            for(int i=0;i<steps;i++)
            {
                double angle=2*Math.PI*i/steps;
                int px=cx+(int)Math.round(Math.cos(angle)*radius),pz=cz+(int)Math.round(Math.sin(angle)*radius);
                double top=ground.surface(px,pz);
                if(Double.isNaN(top)||!full(ground,px,pz,top)||raised(ground,px,pz,top))continue;
                var at=new Vec3(px+.5,top,pz+.5);found.add(new Candidate(at,Math.hypot(at.x-x,at.z-z)));lowest=Math.min(lowest,top);
            }
        }
        double ceiling=lowest+RAISED;
        return found.stream().filter(c->c.at().y<=ceiling).sorted(Comparator.comparingDouble(Candidate::distance))
                .map(Candidate::at).filter(room).findFirst().orElse(null);
    }

    private PickupGroundR66(){}
}
