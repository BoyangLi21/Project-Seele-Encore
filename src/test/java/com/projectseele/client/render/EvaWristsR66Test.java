package com.projectseele.client.render;

/** The R66 wrist pass ({@link EvaWristsR66}): the turn about the forearm a hand is drawn with, for the turn asked.
 * It stays within the limit, follows the ask inside it, never jumps as the ask is carried on round, holds its side
 * through a half turn, and arrives on the far side where the ask comes back into range. (An earlier draft came back
 * to the side it had left, a jump of 173 degrees in one frame of a knocked-down body.) Under a hand that holds, the
 * forearm's share follows the hand's turn up to 36 degrees, never jumps, and is nothing at a half turn either way.
 * The hands that hold nothing are the ones the weapon leaves empty. */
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
        float last=EvaWristsR66.shared(-pi);
        check(Math.abs(last)<1e-6F&&Math.abs(EvaWristsR66.shared(pi))<1e-6F,"A forearm rolls under a hand held at a half turn");
        for(float turned=-pi;turned<=pi+1e-4F;turned+=step)
        {
            float share=EvaWristsR66.shared(turned);
            check(Math.abs(share)<=Math.toRadians(36)+1e-5F,"More than the forearm's share at "+Math.toDegrees(turned));
            check(share*turned>=0,"Against the hand's turn at "+Math.toDegrees(turned));
            // (36 degrees fade out over 25, at most one and a half times as steeply as evenly)
            check(Math.abs(share-last)<=step*2.5F,"The share jumps at "+Math.toDegrees(turned));
            if(Math.abs(turned)<=Math.toRadians(90))check(Math.abs(share-.4F*turned)<1e-5F,"Not the forearm's share at "+Math.toDegrees(turned));
            if(Math.abs(turned)>=Math.toRadians(175))check(Math.abs(share)<1e-6F,"A share left at "+Math.toDegrees(turned));
            last=share;
        }
        // Which hands hold nothing: weapons 0 bare, 1 knife, 2 cannon, 3 lance, 4 rifle, 5 N2, 6 Unit-02's sword, 7 Unit-00's shield.
        boolean[][] empty={{true,true},{true,false},{false,false},{false,false},{false,false},{false,false},{true,false},{false,true}};
        for(int weapon=0;weapon<empty.length;weapon++)for(int side=0;side<2;side++)
            check(EvaWristsR66.empty(weapon,side)==empty[weapon][side],"Weapon "+weapon+", hand "+side+": holds nothing is "+!empty[weapon][side]);
        System.out.println("EvaWristsR66Test: " + checks + " checks passed.");
    }
}
