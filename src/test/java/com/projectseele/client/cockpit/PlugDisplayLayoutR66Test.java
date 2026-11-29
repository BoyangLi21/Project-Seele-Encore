package com.projectseele.client.cockpit;

import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.*;

import java.util.List;
import java.util.function.IntUnaryOperator;
import org.joml.Vector3f;

/**
 * Run with AllChecks (R66): the plug display's windows. At several fields of view and shapes of picture they are
 * whole on the picture at a level look, off the crosshair's zone over the whole ordinary look (and nearly gone
 * beyond it), off the yokes, the hands and the knees (every vertex CockpitMeshR64 builds for them, the yokes at
 * their extremes), side by side without overlapping, large enough to read at 1080p; on the cannon sight's housing
 * they keep above its window. A window is painted again only when it changes, ten times a second at most; a line
 * too long for its window is cut, and what is said is laid on rows that fit it.
 */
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
    private static final int[] ON_WALL = {POWER, UNIT, COMMS, ALERTS, EJECT, SEQUENCE};

    public static void main(String[] args)
    {
        float rest = framePitch(0);
        check(Math.abs(rest - .10F) < 1e-6F, "a level look keeps the cockpit's old pitch");
        check(Math.abs(windowPitch(rest) - rest) < 1e-6F && windowPitch(PITCH_HIGH) < PITCH_HIGH && windowPitch(PITCH_HIGH) > rest, "the windows follow half the plug's pitch from its rest");
        // A look 20 degrees down keeps the three windows above the aim whole on a 16:9 picture.
        for (int id : new int[]{POWER, UNIT, COMMS})
            check(onPicture(layout(70, 16 / 9F)[id], 70, 16 / 9F, windowPitch(framePitch(20)), 0), "window " + id + " stays on the picture looking 20 degrees down");
        check(Math.abs(framePitch(90) - PITCH_HIGH) < 1e-6F && Math.abs(framePitch(-90) - PITCH_LOW) < 1e-6F, "the pitch stops at its limits");
        check(Math.abs(frameYaw(0)) < 1e-6F && Math.abs(Math.toDegrees(frameYaw(200)) - -YAW_MOST) < 1e-3F, "the yaw wraps the lag and stops at its limit");

        for (float fov : FOVS)
            for (float aspect : ASPECTS)
            {
                Place[] places = layout(fov, aspect);
                String at = " (fov " + fov + ", aspect " + aspect + ")";
                for (int id : ON_WALL)
                {
                    Place place = places[id];
                    check(place != null && place.wide() > 0 && place.high() > 0, "window " + id + " is laid" + at);
                    check(onPicture(place, fov, aspect, rest, 0), "window " + id + " is whole on the picture at a level look" + at);
                    check(clearOfParts(place), "window " + id + " is off the yokes, the hands and the knees" + at);
                    check(clearance(place, rest, 0) > 0, "window " + id + " keeps off the aim at a level look" + at);
                    check(Math.abs(guard(place, rest, 0) - 1) < 1e-4F, "window " + id + " is whole at a level look" + at);
                    // The ordinary look: from 25 degrees up to 35 down, the plug turned by up to its limit either way.
                    if (fov >= 70)
                        for (float look = -ORDINARY_UP; look <= ORDINARY_DOWN; look += 2.5F)
                            for (float yaw : new float[]{0, -YAW_MOST, YAW_MOST})
                                check(clearance(place, windowPitch(framePitch(look)), (float) Math.toRadians(yaw)) > 0,
                                        "window " + id + " keeps off the aim looking " + look + " with the plug turned " + yaw + at);
                    // Beyond it a window that comes over the aim is nearly gone.
                    for (float look = -90; look <= 90; look += 5)
                        for (float yaw : new float[]{-YAW_MOST, 0, YAW_MOST})
                        {
                            float pitch = windowPitch(framePitch(look)), turn = (float) Math.toRadians(yaw);
                            if (clearance(place, pitch, turn) <= 0) check(guard(place, pitch, turn) <= GHOST + 1e-4F, "window " + id + " over the aim fades" + at);
                        }
                }
                // Side by side in the band above the aim, without overlapping.
                check(apart(places[UNIT], places[POWER]) && apart(places[POWER], places[COMMS]) && apart(places[UNIT], places[COMMS]), "the three windows above the aim do not overlap" + at);
                check(places[ALERTS].top() < places[POWER].bottom(), "the warnings are below the aim, the power above it" + at);

                // The cannon's sight housing: above the sight's window, inside the picture, apart, clear of the aim.
                Place[] visor = visor(fov, aspect, .60F);
                float tanHigh = (float) Math.tan(Math.toRadians(fov / 2)), tanWide = tanHigh * aspect;
                for (int id : new int[]{POWER, COMMS, ALERTS})
                {
                    Place place = visor[id];
                    check(place.flat(), "window " + id + " on the housing is in the view's space" + at);
                    check(place.bottom() >= .60F * tanHigh, "window " + id + " is above the sight's window" + at);
                    check(place.top() <= tanHigh && Math.abs(place.left()) <= tanWide + 1e-4F && Math.abs(place.right()) <= tanWide + 1e-4F, "window " + id + " on the housing is on the picture" + at);
                    check(clearance(place, 0, 0) > 0, "window " + id + " on the housing keeps off the aim" + at);
                }
                check(visor[COMMS].right() <= visor[ALERTS].left() + 1e-4F && visor[ALERTS].right() <= visor[POWER].left() + 1e-4F, "the housing's windows do not overlap" + at);
            }

        // Readable at 1080p: a row of text at least 17 pixels high where the picture is wide enough to keep the design.
        for (float aspect : new float[]{4 / 3F, 16 / 10F, 16 / 9F, 21 / 9F})
        {
            Place[] places = layout(70, aspect);
            float degreesPerUnit = places[POWER].wide() / WIDE[POWER];
            double pixelsPerDegree = 1080 / 2.0 / Math.tan(Math.toRadians(35)) * Math.PI / 180;
            check(degreesPerUnit * 10 * pixelsPerDegree >= 17, "a row of text is readable at 1080p, aspect " + aspect + ": " + degreesPerUnit * 10 * pixelsPerDegree + " px");
        }
        check(scale(1080, 70) == 2 && scale(1440, 70) == 3 && scale(2160, 70) == 4 && scale(480, 70) == 1, "the textures follow the picture's height");

        parts();
        throttle();
        text();
        System.out.println("PlugDisplayLayoutR66Test: " + checks + " checks passed.");
    }

    private static boolean apart(Place a, Place b)
    {
        return a.right() <= b.left() || b.right() <= a.left() || a.top() <= b.bottom() || b.top() <= a.bottom();
    }

    /** Every vertex of the yokes, the hands, the forearms, the knees and the seat lies in PARTS, the yokes pushed, pulled and tilted. */
    private static void parts()
    {
        CockpitMeshR64 mesh = new CockpitMeshR64();
        CockpitMeshR64.State state = new CockpitMeshR64.State();
        state.pitch = 0; state.lclAlpha = 0; state.visor = 0;
        int seen = 0;
        for (float push : new float[]{-1, 0, 1})
            for (float tilt : new float[]{-1, 0, 1})
                for (float trigger : new float[]{0, 1})
                {
                    state.leftPush = state.rightPush = push;
                    state.leftTilt = state.rightTilt = tilt;
                    state.leftTrigger = state.rightTrigger = trigger;
                    mesh.build(state);
                    for (int at = 0; at < mesh.solidCount; at += 7)
                    {
                        Vector3f p = new Vector3f(mesh.solid[at], mesh.solid[at + 1], mesh.solid[at + 2]);
                        float yaw = (float) Math.toDegrees(Math.atan2(p.x, -p.z));
                        float elevation = (float) Math.toDegrees(Math.atan2(p.y, Math.sqrt(p.x * p.x + p.z * p.z)));
                        boolean inside = false;
                        for (float[] part : PARTS) inside |= yaw >= part[0] && yaw <= part[2] && elevation >= part[1] && elevation <= part[3];
                        check(inside, "a cockpit vertex at yaw " + yaw + ", elevation " + elevation + " is outside the parts the windows keep off");
                        seen++;
                    }
                }
        check(seen > 1000, "the cockpit's parts were built: " + seen);
    }

    private static void throttle()
    {
        Throttle still = new Throttle(100, 125);
        int paints = 0;
        for (long now = 0; now < 1000; now += 16)
            if (still.due(now, 42, false)) { still.painted(now, 42); paints++; }
        check(paints == 1, "a window that does not change is painted once: " + paints);

        Throttle busy = new Throttle(100, 125);
        paints = 0;
        for (long now = 0; now < 1000; now += 1)
            if (busy.due(now, (int) now, false)) { busy.painted(now, (int) now); paints++; }
        check(paints <= 11 && paints >= 9, "a window that changes every millisecond is painted ten times a second: " + paints);

        Throttle moving = new Throttle(100, 125);
        paints = 0;
        for (long now = 0; now < 1000; now += 16)
            if (moving.due(now, 7, true)) { moving.painted(now, 7); paints++; }
        check(paints >= 7 && paints <= 9, "a fading window is painted eight times a second: " + paints);

        Throttle reset = new Throttle(100, 125);
        reset.painted(0, 1);
        check(!reset.due(10, 1, false), "nothing changed, nothing painted");
        reset.reset();
        check(reset.due(10, 1, false), "a texture made anew is painted at once");
        reset.painted(100, 1);
        check(reset.due(50, 1, false), "a clock that went back paints again rather than waiting");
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
