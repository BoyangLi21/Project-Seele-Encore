package com.projectseele.client.render;

/** The command sliding door's pressure seal stays inside the jamb and lintel blocks, clear of their faces (door frame
 * x = +-1.5, y = 2). A seal face on a block face z-fights the terrain and flickers once the leaves have retracted
 * (owner 2026-12-06). The margin covers depth precision out to the renderer's 96-block cut-off. */
public final class CommandDoorSealR66Test
{
    private static final double JAMB = 1.5, LINTEL = 2.0, MARGIN = .01;
    private static int checks;
    private static void check(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
    public static void main(String[] args)
    {
        double[][] seals=NervPressureDoorFinishR45.SEAL_BOXES;
        check(seals.length==3,"Expected two jamb strips and one lintel strip");
        int jambs=0,lintels=0;
        for(double[] b:seals)
        {
            check(b.length==6&&b[3]>0&&b[4]>0&&b[5]>0,"Seal box is not {x,y,z,w,h,d}");
            double x0=b[0],x1=b[0]+b[3],y0=b[1];
            boolean inJamb=x0>=JAMB+MARGIN||x1<=-JAMB-MARGIN;
            boolean inLintel=y0>=LINTEL+MARGIN;
            check(inJamb||inLintel,"Seal box at x "+x0+".."+x1+", y "+y0+" reaches a jamb or lintel face");
            if(inJamb)jambs++;
            else lintels++;
        }
        check(jambs==2&&lintels==1,"Seal strips are not one per jamb plus the lintel");
        System.out.println("CommandDoorSealR66Test: "+checks+" checks");
    }
}
