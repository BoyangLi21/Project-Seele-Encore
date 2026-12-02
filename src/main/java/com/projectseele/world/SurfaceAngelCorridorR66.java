package com.projectseele.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * R66: the line Sachiel's folded, side-stepping body (SachielSqueezeR66) takes down the city route's street, measured
 * against the installed city's blocks (posed hulls of both side-step clips at every phase, offline, 2026-12-02). The
 * authored route runs down the middle at x 10.5. A bus stop stands out to x 16 from z 182 to 198 and a shop front comes
 * out to x -1 from z 211, so the body keeps 3 blocks west from z 175 until its trailing foot is past the bus stop
 * (z 215), then slants back. Elsewhere the middle is clear. Only that plan's own Sachiel line is moved; the buildings
 * are not touched.
 */
public final class SurfaceAngelCorridorR66
{
    static final String PLAN="r52/original_city_surface_approaches",STREET_CHAPTER="sachiel";
    static final double STREET_X=10.5;
    /** (z, x) knots of the line, straight between them; the route's own points outside them stay where they are. */
    static final double[][] LINE={{159.5,10.5},{175.5,7.5},{215.5,7.5},{239.5,10.5}};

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
