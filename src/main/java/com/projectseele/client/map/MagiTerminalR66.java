package com.projectseele.client.map;

import com.projectseele.client.map.MagiPictureR66.Sector;
import com.projectseele.client.map.MagiPictureR66.Tone;
import com.projectseele.world.MagiR66;

/** Shared drawing for the two command-room phosphor displays. The side panel is laid out in
 * 710 units across. The wide panel uses the same machine diagram at a uniform scale. */
abstract class MagiTerminalR66
{
    static final int MINT = 0x78B9A7, AMBER = 0xC67B48, RED = 0xC5372E;
    private static final int FRAME = 0xA64426, LABEL = 0xB77648, DARK_MINT = 0x355F55;
    enum Face { LABEL, NAME, SEAL, MARK }

    abstract void stroke(float width, int rgb, float... points);
    abstract void type(String text, float x, float y, float em, float width, int rgb, Face face);

    private static int blend(int a, int b, float t)
    {
        int r = Math.round((a >> 16) * (1-t) + (b >> 16) * t);
        int g = Math.round(((a >> 8) & 255) * (1-t) + ((b >> 8) & 255) * t);
        int blue = Math.round((a & 255) * (1-t) + (b & 255) * t);
        return (r << 16) | (g << 8) | blue;
    }

    private static int ink(Tone tone)
    {
        return switch (tone) { case OK -> MINT; case NO -> RED; case WAIT -> AMBER; };
    }

    private void label(String value, float x, float y, float em, float width, int rgb)
    {
        type(value, x, y, em, width, rgb, Face.LABEL);
    }

    /** Corners are lightly clipped like a CRT-drawn round-ended stroke. */
    private void frame(float x, float y, float w, float h, float r, float line, int rgb)
    {
        stroke(line, rgb, x+r,y, x+w-r,y, x+w,y+r, x+w,y+h-r, x+w-r,y+h,
                x+r,y+h, x,y+h-r, x,y+r, x+r,y);
    }

    private void header(MagiPictureR66 p, float x, float y, float k)
    {
        frame(x,y,315*k,78*k,4*k,2.8F*k,FRAME);
        label("DIRECT LINK CONNECTION: MAGI 01", x+9*k,y+22*k,25*k,298*k,AMBER);
        label("ACCESS MODE:", x+9*k,y+57*k,28*k,137*k,AMBER);
        type("SUPERUSER",x+230*k,y+55*k,40*k,151*k,AMBER,Face.NAME);

        float top = y+96*k;
        for (float a : new float[]{x, x+349*k})
        {
            frame(a,top,24*k,76*k,5*k,4*k,FRAME);
            stroke(14*k, 0x8A321F, a+12*k,top+9*k, a+12*k,top+67*k);
            stroke(2*k, FRAME, a+12*k,top+6*k, a+12*k,top+70*k);
        }
        label("RESULT OF THE DELIBERATION",x+30*k,top+19*k,30*k,313*k,AMBER);
        label("MOTION: " + p.title(),x+30*k,top+57*k,42*k,313*k,AMBER);
    }

    final void tall(MagiPictureR66 p)
    {
        header(p,42,82,1);
        label("CODE: " + p.resultEnglish(),42,281,22,146,AMBER);
        label("FILE:",42,306,24,126,LABEL);
        label("MAGI.SYS",42,333,26,126,AMBER);
        label("PROGRESS:",42,367,24,126,LABEL);
        label(Math.round(p.done()*100) + "%",42,395,26,126,AMBER);
        label("VOTES:",42,431,24,126,LABEL);
        label(p.votes() + " / 3",42,459,26,126,AMBER);
        label("RESULT:",42,495,24,126,LABEL);
        type(p.result(),92,532,32,103,ink(p.tone()),Face.SEAL);

        // The narrow space alongside Balthasar carries one live input per machine.
        for (int i = 0; i < p.sectors().size(); i++)
        {
            int layer = 3 - i;
            Sector s = p.sectors().get(layer - 1);
            float y = 383 + i*82;
            label("LAYER " + layer + ":",537,y,21,152,LABEL);
            label(s.reads(),537,y+24,23,154,AMBER);
            label(s.value(),537,y+48,22,154,AMBER);
        }
        machines(p,47,332,1.03F);
    }

    final void wide(MagiPictureR66 p)
    {
        machines(p,58,62,1.58F);
        header(p,1086,46,1.69F);
        type(p.headline(),1439,410,62,690,AMBER,Face.SEAL);
        for (int i = 0; i < p.sectors().size(); i++)
        {
            Sector s = p.sectors().get(i);
            float y = 499 + i*45;
            label(s.name(),1093,y,35,280,LABEL);
            label(s.reads() + " " + s.value(),1405,y,37,420,AMBER);
        }
        for (int i = 0; i < p.rows().size(); i++)
        {
            MagiR66.Row row = p.rows().get(i);
            float y = 654 + i*39;
            label(row.name(),1093,y,30,295,LABEL);
            label(row.value(),1405,y,32,418,ink(Tone.of(row.tone())));
        }
        label("RESULT",1093,898,34,170,AMBER);
        type(p.result(),1438,907,80,320,ink(p.tone()),Face.SEAL);
        label(p.votes()+" / 3",1715,902,49,130,AMBER);
    }

    // Origins are the top left of the complete diagram, not of the three individual housings.
    private void machines(MagiPictureR66 p, float x, float y, float k)
    {
        int hull = blend(MINT,0xDCF9EB,p.lit()*.60F);
        trace(x,y,k,7,hull, 140,0, 459,0, 459,177, 356,250, 228,250, 140,177, 140,0);
        trace(x,y,k,7,hull, 228,250, 191,306, 0,306, 0,555, 280,555, 280,380, 191,306);
        trace(x,y,k,7,hull, 356,250, 408,306, 598,306, 598,555, 320,555, 320,380, 408,306);
        trace(x,y,k,7,hull, 280,400, 320,400);
        type("ＭＡＧＩ",x+300*k,y+306*k,49*k,121*k,hull,Face.MARK);

        // Protocol order is Melchior, Balthasar, Casper. Physical order is top, lower left, lower right.
        machine(p.sectors().get(1),x+299*k,y+54*k,y+153*k,299*k,k,p.alarm());
        machine(p.sectors().get(2),x+140*k,y+507*k,y+405*k,264*k,k,p.alarm());
        machine(p.sectors().get(0),x+459*k,y+507*k,y+405*k,260*k,k,p.alarm());
    }

    private void trace(float x, float y, float k, float weight, int rgb, float... points)
    {
        for (int i = 0; i < points.length; i+=2)
        {
            points[i] = x + k*points[i];
            points[i+1] = y + k*points[i+1];
        }
        stroke(weight*k,rgb,points);
    }

    private void machine(Sector sector, float x, float nameY, float sealY, float width, float k, boolean alarm)
    {
        type(sector.name().replace('-','·'),x,nameY,61*k,width,MINT,Face.NAME);
        boolean incoming = sector.word().isEmpty();
        int phosphor = incoming ? DARK_MINT : ink(sector.tone());
        if (alarm && sector.tone() == Tone.NO) phosphor = blend(phosphor,0xFF9A74,.40F);
        int edge = blend(phosphor,0xE6FFF0,.48F*sector.flash());
        // The outline energises first. The characters come to rest within the stationary stamp.
        frame(x-80*k,sealY-39*k,160*k,78*k,5*k,3.1F*k,edge);
        if (!incoming)
        {
            float settle = sector.stamp()*sector.stamp();
            type(sector.word(),x,sealY-3*k*settle,65*k,145*k,
                    blend(phosphor,0x10271F,.78F*settle),Face.SEAL);
        }
    }
}
