package com.projectseele.entity;

/**
 * The timing of a Unit drawing the Lance of Longinus out of Lilith ({@link EvaLanceDrawR66}), free of game
 * classes so a plain check can run it: when the hand closes on the butt, how far the spear has come out of her
 * at a time, where each hand is on the shaft, and where the body's weight is. Times are ticks from the start.
 */
public final class LanceDrawPlanR66
{
    /** The hand closes on the butt; the fork leaves her chest; the Unit turns to her; the action ends. */
    public static final int GRIP_AT=20,FREE_AT=75,TURN_AT=86,END=112;
    /**
     * The lance as a Unit holds it (blocks): its length; from its butt to the right hand's grip; and to the left
     * hand's, behind the right at the butt.
     */
    public static final float HELD=68,GRIP=5.5F,REAR=1.9F;
    /**
     * Blocks of the spear at her size: where the right hand first takes it, how far one heave draws it, how far it
     * is drawn in all, and how much of it is in her (the fork is clear of her chest after that; 24.1 before the
     * spear was set 6.46 blocks farther out on 12-03, LilithSpearR66.PULL_SHARE).
     */
    public static final float FIRST=1.8F,SPAN=10,DRAWN=27,EMBEDDED=17.6F;

    /** Smooth from 0 to 1 over 0..1. */
    static float ease(float x)
    {
        x=Math.max(0,Math.min(1,x));
        return x*x*(3-2*x);
    }

    /** Blocks the spear has been drawn out of her. Stuck fast at first, it gives a little and springs back. */
    public static float drawn(float t)
    {
        float drawn=(DRAWN-2*SPAN)*ease((t-26)/14)+SPAN*ease((t-46)/14)+SPAN*ease((t-72)/14);
        if (t>GRIP_AT && t<28) drawn+=.3F*(float)Math.sin((t-GRIP_AT)*2.4F)*(1-ease((t-24)/4));
        return drawn;
    }

    /**
     * Where a hand ("l" or "r") is on the lance: {its place from the butt on the lance as held, how far it has
     * come to the shaft from where the body holds it (1: on the shaft), how far it is lifted off the shaft on its
     * way to another grip}. {@code full}: her spear's size over the held lance's.
     */
    public static float[] grip(String side,float t,float full)
    {
        if (side.equals("r"))
        {
            if (t<66) return new float[]{FIRST/full,ease((t-6)/14),0};
            float share=Math.max(0,Math.min(1,(t-66)/6));
            return new float[]{FIRST/full+(GRIP-FIRST/full)*ease(share),1,(float)Math.sin(Math.PI*share)};
        }
        if (t<60) return new float[]{(FIRST+SPAN)/full,ease((t-34)/12),0};
        // Its last move: the lance free and levelling, it lets go before the right hand and takes the butt behind it.
        float share=Math.max(0,Math.min(1,(t-60)/6)),last=Math.max(0,Math.min(1,(t-TURN_AT-2)/9));
        float heaving=(FIRST+SPAN)/full+(GRIP+SPAN/full-(FIRST+SPAN)/full)*ease(share);
        return new float[]{heaving+(REAR-heaving)*ease(last),1,(float)(Math.sin(Math.PI*share)+1.6*Math.sin(Math.PI*last))};
    }

    /** The body's weight between its feet: -1 forward on the foot towards her, 1 back on the other. */
    public static float weight(float t)
    {
        return -.8F*ease((t-6)/14)+1.3F*ease((t-26)/14)-1.2F*ease((t-36)/10)
                +1.6F*ease((t-46)/14)-1.6F*ease((t-60)/12)+1.7F*ease((t-72)/14)
                -1F*ease((t-TURN_AT)/14);
    }

    private LanceDrawPlanR66() {}
}
