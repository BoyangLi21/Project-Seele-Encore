package com.projectseele.client.cockpit;

import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.*;

import java.util.List;
import java.util.function.IntUnaryOperator;
import org.joml.Vector3f;

/** Project the actual instrument corners through the cockpit perspective at each supported aspect. */
public final class PlugDisplayLayoutR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static final float[] FOVS = {60, 70, 80, 90};
    private static final float[] ASPECTS = {1.0F, 1.25F, 4 / 3F, 16 / 10F, 16 / 9F, 21 / 9F, 32 / 9F, 9 / 16F};
    private static final int[] ON_WALL = {POWER, UNIT, COMMS, ALERTS, EJECT, SEQUENCE, MAP};

    public static void main(String[] args)
    {
        float rest = framePitch(0);
        check(Math.abs(rest - .10F) < 1e-6F, "a level look keeps the cockpit's old pitch");
        check(Math.abs(framePitch(90) - PITCH_HIGH) < 1e-6F && Math.abs(framePitch(-90) - PITCH_LOW) < 1e-6F, "pitch limits");
        check(Math.abs(frameYaw(0)) < 1e-6F && Math.abs(Math.toDegrees(frameYaw(200)) + YAW_MOST) < 1e-3F, "yaw wraps and clamps");
        for (float fov : FOVS)
            for (float aspect : ASPECTS)
            {
                float h = (float) Math.tan(Math.toRadians(fov / 2)), w = h * aspect;
                Place[] wall = layout(fov, aspect), sight = visor(fov, aspect, .6F);
                for (int id : ON_WALL)
                {
                    Place p = wall[id];
                    for (float u : new float[]{0,1})
                        for (float v : new float[]{0,1})
                        {
                            Vector3f eye = p.point(u,v,0,new Vector3f()).rotateX(rest);
                            check(eye.z < -.4F && eye.z > -1.3F, "instrument is within reach");
                            float x = eye.x / -eye.z, y = eye.y / -eye.z;
                            check(Math.abs(x) < w && Math.abs(y) < h, "whole face fits at "+fov+" / "+aspect+" / "+id);
                            if (id == UNIT) check(x < 0 && y < 0, "status below left");
                            if (id == COMMS) check(x > 0 && y > 0, "voice above right");
                            if (id == POWER || id == MAP) check(x < 0 && y > .40F*h, "map and power share upper-left console");
                            check(Math.abs(x) > .24F*w && Math.abs(y) > .32F*h, "central forward window stays clear");
                            if (id == UNIT || id == COMMS)
                            {
                                Vector3f other = p.mirror().point(1-u,v,0,new Vector3f()).rotateX(rest);
                                check(Math.abs(eye.x+other.x)+Math.abs(eye.y-other.y)+Math.abs(eye.z-other.z) < 1e-5F, "symmetric mount");
                            }
                        }
                }
                for (Place p : wall)
                {
                    Vector3f origin = p.point(0, 0, 0, new Vector3f());
                    Vector3f along = p.point(1, 0, 0, new Vector3f()).sub(origin);
                    Vector3f down = p.point(0, 1, 0, new Vector3f()).sub(origin);
                    check(Math.abs(along.normalize().dot(down.normalize())) < .0001F, "rectangular glass has orthogonal edges");
                }
                check(wall[MAP].right() < wall[POWER].left(), "navigation and power have independent pixels");
                for (int id : new int[]{COMMS,POWER,ALERTS})
                    check(sight[id].flat() && sight[id].bottom() >= .6F*h && sight[id].left() >= -w && sight[id].right() <= w && sight[id].wide() > 0, "sight readout fits");
                check(sight[COMMS].left() >= sight[POWER].right() && sight[ALERTS].right() <= sight[POWER].left(), "sight readouts separated");
                if (aspect >= 1.25F)
                {
                    Place p = wall[UNIT];
                    Vector3f top = p.point(.5F,0,0,new Vector3f()).rotateX(rest);
                    Vector3f bottom = p.point(.5F,1,0,new Vector3f()).rotateX(rest);
                    float pixels = (top.y/-top.z-bottom.y/-bottom.z)*540/h*10/HIGH[UNIT];
                    check(pixels >= 15, "status row legible at 1080p: "+pixels);
                    Vector3f along = p.point(1,.5F,0,new Vector3f()).sub(p.point(0,.5F,0,new Vector3f()));
                    check(Math.abs(along.z / along.x) > .08F, "side face inclines toward the pilot");
                }
            }
        throttle();
        text();
        System.out.println("PlugDisplayLayoutR66Test: " + checks + " checks passed.");
    }

    private static void throttle()
    {
        Throttle panel = new Throttle();
        int samples = 0, paints = 0;
        for (int now = 0; now < 1000; now++)
        {
            if (!panel.sample(now)) continue;
            samples++;
            int key = now < 357 ? 42 : 43;
            if (!panel.changed(key)) continue;
            panel.painted(key);
            paints++;
        }
        check(samples == 10 && paints == 2, "sample at ten Hz, repaint only changed content");
        check(panel.sample(50), "clock rollback can sample immediately");
        panel.reset();
        check(panel.sample(51) && panel.changed(43), "reallocated target gets a first paint");
    }

    /** The game's font, near enough: nine to a Chinese character, six to the rest. */
    private static final IntUnaryOperator ADVANCE = sign -> sign < 0x2E80 ? 6 : 9;

    private static int width(String text)
    {
        int width = 0;
        for (int i = 0; i < text.length(); i++) width += ADVANCE.applyAsInt(text.charAt(i));
        return width;
    }

    private static void text()
    {
        check(fit("SOCKET → 42m", 96, ADVANCE).equals("SOCKET → 42m"), "a line that fits is left whole");
        String cut = fit("INTERNAL POWER / CABLE PURGED / NO FREE SOCKET", 96, ADVANCE);
        check(width(cut) <= 96 && cut.endsWith("…"), "a long line is cut to its window with an ellipsis: " + cut);
        check(width(fit("内部电源不足，请立即连接电缆插座", 60, ADVANCE)) <= 60, "Chinese is cut to its width");
        check(fit("ABC", 3, ADVANCE).isEmpty(), "no room, nothing");

        // What is said, on the comms window's rows: no wider than the window, no more rows than it has.
        int rowWidth = WIDE[COMMS] - 10, most = Math.min(3, (HIGH[COMMS] - 13) / 10);
        for (String said : List.of("同步率稳定。LCL 电荷正常。目标已确认消失。先别急着动，检查供电和机体状态，我们准备接你回来。",
                "Pilot, the umbilical cable is cut. You have five minutes of internal power, find a socket on the east side.",
                "短句"))
        {
            List<String> rows = PlugChatRowsR64.split(said, width("(葛城美里): "), rowWidth, most, ADVANCE);
            check(!rows.isEmpty() && rows.size() <= most, "a line takes one to " + most + " rows: " + rows);
            for (int i = 0; i < rows.size(); i++)
                check(width(rows.get(i)) <= (i == 0 ? rowWidth - width("(葛城美里): ") : rowWidth), "a row fits the window: " + rows.get(i));
        }
    }
}
