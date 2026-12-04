package com.projectseele.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * R66: the line Sachiel walks face first, arms let down (SachielSqueezeR66), down the city route's street, measured
 * against the installed city's blocks with the city raised (posed hulls of the advance clip at every step, 2026-12-03).
 * The authored route runs down the middle at x 10.5. A bus stop stands out to x 16 from z 182 to 198, so the 14-wide
 * box keeps 3 west from z 175 until it is past it (z 205); from z 223 to 311 the line takes the open ground east at
 * x 19.5, where nothing stands within reach of its hands, and comes back to the middle by z 335 for the beam at the
 * armour plate. The turns are diagonals of up to some 35 degrees. The canyons between the towers are 21 to 25 blocks
 * wide and its hands are 34 apart, so north of z 185 and south of z 320 they still graze the tower fronts, up to 6
 * blocks deep (the legs and trunk keep 2 clear everywhere); with the city lowered nothing is touched. Only that plan's
 * own Sachiel line is moved; the buildings are not touched.
 */
public final class SurfaceAngelCorridorR66
{
    static final String PLAN="r52/original_city_surface_approaches",STREET_CHAPTER="sachiel";
    static final double STREET_X=10.5;
    /** (z, x) knots of the line, straight between them; the route's own points outside them stay where they are. */
    static final double[][] LINE={{159.5,10.5},{167.5,8.5},{175.5,7.5},{199.5,7.5},{207.5,8.5},{215.5,14},{223.5,19.5},{311.5,19.5},{319.5,16},{327.5,12.5},{335.5,10.5}};

    /** The route as walked: the plan's points with the measured line's x where they lie on its stretch of the street. */
    public static List<Vec3> route(String plan,String chapter,List<Vec3> route)
    {
        if(!PLAN.equals(plan)||!STREET_CHAPTER.equals(chapter))return route;
        var walked=new ArrayList<Vec3>(route.size());
        for(var p:route)walked.add(Math.abs(p.x-STREET_X)<1e-6?new Vec3(x(p.z),p.y,p.z):p);
        return List.copyOf(walked);
    }
    static double x(double z)
    {
        if(z<=LINE[0][0]||z>=LINE[LINE.length-1][0])return STREET_X;
        for(int i=1;i<LINE.length;i++)if(z<=LINE[i][0])
        {double k=(z-LINE[i-1][0])/(LINE[i][0]-LINE[i-1][0]);return LINE[i-1][1]+(LINE[i][1]-LINE[i-1][1])*k;}
        return STREET_X;
    }
    private SurfaceAngelCorridorR66(){}
}
