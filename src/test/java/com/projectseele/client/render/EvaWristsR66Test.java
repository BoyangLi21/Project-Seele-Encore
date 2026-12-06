package com.projectseele.client.render;

/** The R66 wrist pass ({@link EvaWristsR66}): the turn about the forearm a hand is drawn with, for the turn asked.
 * It stays within the limit, follows the ask inside it, never jumps as the ask is carried on round, holds its side
 * through a half turn, and arrives on the far side where the ask comes back into range. (An earlier draft came back
 * to the side it had left, a jump of 173 degrees in one frame of a knocked-down body.) */
public final class EvaWristsR66Test
{
    private static int checks;
    private static void check(boolean value,String why){checks++;if(!value)throw new AssertionError(why);}
    public static void main(String[] args)
    {
        float pi=(float)Math.PI,step=(float)Math.toRadians(.5);
        for(float degrees:new float[]{45,75,90})
        {
            float most=(float)Math.toRadians(degrees),far=2*pi-most;
            for(int sign=-1;sign<=1;sign+=2)
            {
                float before=0;
                for(float asked=0;asked<=far+1e-4F;asked+=step)
                {
                    float kept=EvaWristsR66.kept(sign*asked,most);
                    check(Math.abs(kept)<=most+1e-5F,"Past the limit of "+degrees+" at "+Math.toDegrees(asked));
                    if(asked<=most)check(Math.abs(kept-sign*asked)<1e-5F,"Inside the limit the turn asked is not kept at "+Math.toDegrees(asked));
                    else if(asked<=pi)check(Math.abs(kept-sign*most)<1e-5F,"Left its side before a half turn at "+Math.toDegrees(asked));
                    // Crossing: the limit to the limit (twice it) over the ask from a half turn to the far limit.
                    check(Math.abs(kept-before)<=step*Math.max(1F,2*most/(far-pi))+1e-4F,"Jumps at "+Math.toDegrees(asked)+" for "+degrees);
                    before=kept;
                }
                // Where the ask is counted from the far side again (asked - 360), the hand is already there.
                check(Math.abs(EvaWristsR66.kept(sign*far,most)-sign*(far-2*pi))<1e-4F,"Not at the far limit for "+degrees);
            }
        }
        System.out.println("EvaWristsR66Test: " + checks + " checks passed.");
    }
}
