package com.projectseele.client;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Run with AllChecks: which towers carry roof beacons, where, their flash phases, and the alert window blackout (R66). */
public final class CityRoofBeaconsR66Test
{
    private static int checks;
    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private record Quad(int face, int plane, int u, int w, int width, int height) {}

    /** A ten by ten grid at the city's 40-block spacing; towers 0-4 are special shapes, the rest plain. */
    private static byte[] survey() throws IOException
    {
        var bytes = new ByteArrayOutputStream();
        var out = new DataOutputStream(bytes);
        out.writeInt(0x54333636);
        out.writeShort(100);
        for (int i = 0; i < 100; i++)
        {
            List<Quad> quads = new ArrayList<>();
            quads.add(new Quad(0, 9, -9, 0, 18, 40));
            int top;
            switch (i)
            {
                case 0 -> { // Main roof at 57 with a one-block mast, a podium below.
                    quads.add(new Quad(4, 9, -9, -9, 19, 19));
                    quads.add(new Quad(4, 57, -7, -6, 15, 15));
                    quads.add(new Quad(4, 58, 0, 0, 1, 1));
                    top = 58;
                }
                case 1 -> { quads.add(new Quad(4, 27, -7, -7, 15, 15)); top = 27; } // 26 above the street
                case 2 -> { quads.add(new Quad(4, 31, -7, -7, 15, 15)); top = 31; } // exactly 30
                case 3 -> { // Parapet ring at 46 without its corners, posts at 47 on them, a ledge at 45.
                    quads.add(new Quad(4, 45, -7, -8, 15, 1));
                    quads.add(new Quad(4, 45, -7, 8, 15, 1));
                    quads.add(new Quad(4, 45, -6, -6, 13, 13));
                    quads.add(new Quad(4, 46, -6, -7, 13, 1));
                    quads.add(new Quad(4, 46, -6, 7, 13, 1));
                    quads.add(new Quad(4, 46, -7, -6, 1, 13));
                    quads.add(new Quad(4, 46, 7, -6, 1, 13));
                    for (int u : new int[] {-7, 7}) for (int w : new int[] {-7, 7}) quads.add(new Quad(4, 47, u, w, 1, 1));
                    top = 47;
                }
                case 4 -> { // Round crown: |u|+|w| <= 3 on a square tier.
                    quads.add(new Quad(4, 112, -6, -6, 13, 13));
                    for (int w = -3; w <= 3; w++) quads.add(new Quad(4, 118, -(3 - Math.abs(w)), w, 2 * (3 - Math.abs(w)) + 1, 1));
                    top = 118;
                }
                default -> { top = i % 7 == 0 ? 20 : 40 + i; quads.add(new Quad(4, top, -8, -8, 17, 17)); }
            }
            int x = -200 + 40 * (i % 10), z = 40 * (i / 10), y = 80;
            for (int v : new int[] {x, y, z, y - top - 40, -9, 9, -9, 9}) out.writeShort(v);
            out.writeInt(quads.size());
            for (Quad q : quads)
            {
                out.writeByte(q.face); out.writeShort(q.plane); out.writeShort(q.u); out.writeShort(q.w);
                out.writeByte(q.width); out.writeByte(q.height);
                out.write(new byte[] {(byte) 157, (byte) 162, (byte) 160, 0});
            }
        }
        return bytes.toByteArray();
    }

    private static List<float[]> lights(CityRoofBeaconsR66 plan, int tower)
    {
        List<float[]> list = new ArrayList<>();
        for (int k = 0; k < plan.count; k++)
        {
            int j = k * CityRoofBeaconsR66.STRIDE;
            if ((int) plan.points[j + 3] == tower) list.add(new float[] {plan.points[j], plan.points[j + 1], plan.points[j + 2], plan.points[j + 4]});
        }
        return list;
    }

    private static boolean has(List<float[]> lights, float x, float y, float z)
    {
        for (float[] p : lights) if (Math.abs(p[0] - x) < 1e-4 && Math.abs(p[1] - y) < 1e-4 && Math.abs(p[2] - z) < 1e-4) return true;
        return false;
    }

    public static void main(String[] args) throws IOException
    {
        byte[] data = survey();
        var plan = CityRoofBeaconsR66.plan(data);

        // Which towers: roofs 30 or more above the street (y 81) only.
        int litTowers = 0, plainTall = 0;
        for (int i = 0; i < 100; i++)
        {
            if (plan.lit[i]) litTowers++;
            if (i > 4 && i % 7 != 0) plainTall++;
            if (i > 4) check(plan.lit[i] == (i % 7 != 0), "Plain tower " + i + " lit only when tall");
        }
        check(!plan.lit[1] && lights(plan, 1).isEmpty(), "A roof 26 above the street has no beacons");
        check(plan.lit[2] && lights(plan, 2).size() == 4, "A roof exactly 30 above the street has four");
        check(litTowers == plainTall + 4, "Towers 0, 2, 3 and 4 plus the tall plain ones are lit: " + litTowers);

        // Where: the four roof corners just outboard of the corner block's centre, half a block above it, and the mast tip.
        var mast = lights(plan, 0);
        check(mast.size() == 5, "Roof corners plus mast: " + mast.size());
        check(has(mast, -200 + 7.75F, 80 + 57.55F, 8.75F), "+x+z corner of the 57 roof");
        check(has(mast, -200 - 6.75F, 80 + 57.55F, -5.75F), "-x-z corner of the 57 roof");
        check(has(mast, -200 + .5F, 80 + 58.55F, .5F), "Mast tip light");
        for (float[] p : mast) check(p[3] == -58 - 40, "Each light carries its tower's full drop");

        var posts = lights(plan, 3);
        check(posts.size() == 4, "One light per parapet post: " + posts.size());
        for (float[] p : posts) check(Math.abs(p[1] - (80 + 47.55F)) < 1e-4, "Posts win over the ledge one block lower and further out");
        check(has(posts, -80 + 7.75F, 80 + 47.55F, 7.75F), "The +x+z post");

        var crown = lights(plan, 4);
        check(crown.size() == 4, "A round crown still gets four lights: " + crown.size());
        boolean[] quadrant = new boolean[4];
        for (float[] p : crown)
        {
            check(Math.abs(p[1] - (80 + 118.55F)) < 1e-4, "Crown lights sit on the crown top");
            float dx = p[0] - (-40 + .5F), dz = p[2] - .5F;
            quadrant[(dx > 0 ? 0 : 2) + (dz > 0 ? 0 : 1)] = true;
        }
        check(quadrant[0] && quadrant[1] && quadrant[2] && quadrant[3], "One crown light in each quadrant");
        check(lights(plan, 2).stream().noneMatch(p -> p[1] > 80 + 31.6F), "A flat roof has no mast light");

        // Phases: fixed, inside one cycle, and adjacent towers never flash together.
        var again = CityRoofBeaconsR66.plan(data);
        int pairs = 0;
        for (int i = 0; i < 100; i++)
        {
            check(plan.phase[i] == again.phase[i], "Phases do not change between loads");
            check(plan.phase[i] >= 0 && plan.phase[i] < 1, "Phase within one cycle");
            for (int j = i + 1; j < 100; j++)
            {
                if (!plan.lit[i] || !plan.lit[j] || Math.max(Math.abs(plan.x[i] - plan.x[j]), Math.abs(plan.z[i] - plan.z[j])) > 40) continue;
                pairs++;
                check(CityRoofBeaconsR66.apart(plan.phase[i], plan.phase[j]) >= CityRoofBeaconsR66.MIN_SEPARATION - 1e-6F,
                        "Neighbours " + i + " and " + j + " flash apart");
            }
        }
        check(pairs > 200, "The grid has many neighbour pairs: " + pairs);
        check(CityRoofBeaconsR66.apart(.95F, .05F) > .099F && CityRoofBeaconsR66.apart(.95F, .05F) < .101F, "Phase distance wraps around");

        // Flash: about one second on, one off, no jumps.
        check(CityRoofBeaconsR66.PERIOD_TICKS == 40, "Two-second cycle");
        check(CityRoofBeaconsR66.blink(.25) == 1F && CityRoofBeaconsR66.blink(.75) == 0F, "Lit in the first half, dark in the second");
        check(CityRoofBeaconsR66.blink(3.25) == CityRoofBeaconsR66.blink(.25), "Repeats every cycle");
        int on = 0; float previous = CityRoofBeaconsR66.blink(0), jump = 0;
        for (int s = 1; s <= 1000; s++)
        {
            float b = CityRoofBeaconsR66.blink(s / 1000.0);
            if (b > .5F) on++;
            jump = Math.max(jump, Math.abs(b - previous));
            previous = b;
        }
        check(on > 470 && on < 540, "Lit about half the cycle: " + on);
        check(jump < .05F, "Rises and falls without a pop: " + jump);

        // Night, retraction and supply.
        check(CityRoofBeaconsR66.night(.2F) == 1F && CityRoofBeaconsR66.night(1F) == 0F, "Full at night, off at noon");
        check(CityRoofBeaconsR66.night(.5F) > 0 && CityRoofBeaconsR66.night(.5F) < 1, "Dusk in between");
        int[] district = new int[100];
        float[] power = {1, 1, 1, 1, 1, 1, 1, 1}, raised = new float[100], out = new float[100];
        district[5] = 3;
        double cycle = .25 - plan.phase[0];
        plan.levels(out, raised, cycle, 1F, power, district);
        check(Math.abs(out[0] - 1F) < 1e-5, "A raised tall tower in its lit half shines fully");
        check(out[1] == 0 && out[7] == 0, "Short towers stay dark");
        plan.levels(out, raised, cycle, 0F, power, district);
        check(out[0] == 0, "No beacons in daylight");
        float[] moving = new float[100];
        moving[0] = 1F; moving[2] = .05F; moving[5] = -2F;
        moving[3] = (40 - plan.roof[3]) / plan.drop[3];
        plan.levels(out, moving, .25 - plan.phase[3], 1F, power, district);
        check(out[0] == 0, "A fully lowered tower shows no beacons");
        check(out[2] < .1F, "A 30-block tower dims as soon as it starts down");
        check(Math.abs(out[3] - 1F) < 1e-5, "A tall tower's beacons ride its roof down while it is still 40 up");
        check(out[5] == 0, "Unknown retraction draws nothing");
        float[] cut = power.clone(); cut[3] = 0;
        plan.levels(out, raised, .25 - plan.phase[5], 1F, cut, district);
        check(out[5] == 0, "A blacked-out service area takes its beacons with it");
        check(CityRoofBeaconsR66.retracted(30) == 1F && CityRoofBeaconsR66.retracted(26) == 0F, "Fade band 26 to 30 above the street");

        // Alert: windows out within a second, back within two, tower by tower.
        int dark = 0, full = CityRoofBeaconsR66.DARK_STEPS;
        float[] windows = new float[100];
        for (int t = 0; t < 10; t++) dark = CityRoofBeaconsR66.stepDark(dark, true);
        CityRoofBeaconsR66.windowLevels(windows, dark / (float) full);
        float lo = 1, hi = 0;
        for (float w : windows) { lo = Math.min(lo, w); hi = Math.max(hi, w); }
        check(hi - lo > .5F, "Half a second in, some towers are out and some still lit");
        for (int t = 10; t < 20; t++) dark = CityRoofBeaconsR66.stepDark(dark, true);
        check(dark == full, "Fully dark after one second");
        CityRoofBeaconsR66.windowLevels(windows, dark / (float) full);
        for (float w : windows) check(w == 0F, "Every window out during the alert");
        dark = CityRoofBeaconsR66.stepDark(dark, true);
        check(dark == full, "Stays dark while the alarm holds");
        int back = 0;
        while (dark > 0) { dark = CityRoofBeaconsR66.stepDark(dark, false); back++; }
        check(back == 40, "Lit again two seconds after the alarm ends: " + back);
        CityRoofBeaconsR66.windowLevels(windows, dark / (float) full);
        for (float w : windows) check(w == 1F, "Every window back after the alert");
        for (int i = 0; i < 100; i++)
        {
            float last = 2;
            for (int s = 0; s <= 20; s++)
            {
                float w = CityRoofBeaconsR66.windowLevel(s / 20F, i);
                check(w <= last, "Tower " + i + " only darkens as the alert deepens");
                last = w;
            }
        }
        System.out.println("CityRoofBeaconsR66Test: " + checks + " checks passed.");
    }
}
