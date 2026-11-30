package com.projectseele.client.cockpit;

import static com.projectseele.client.cockpit.PlugDisplayLayoutR66.*;

import java.util.List;
import java.util.function.IntUnaryOperator;
import org.joml.Vector3f;

/**
 * Run with AllChecks (R66): the plug display's consoles. Each readout is a screen in the cabin, within an arm's
 * reach of the pilot, turned to them, of its texture's shape; whole on a 16:10 to 21:9 picture and off the
 * crosshair's zone at a level look (one that comes over the aim as the pilot looks far up or down is nearly gone);
 * the Unit's state at the lower left, what is said at the upper right, the power overhead in the middle, none over
 * another; large enough to read at 1080p. On the cannon sight's housing the windows keep above its window. A window
 * is painted again only when it changes, ten times a second at most; a line too long for its window is cut, and
 * what is said is laid on rows that fit it.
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
    private static final int[] ON_WALL = {POWER, UNIT, COMMS, ALERTS, EJECT, SEQUENCE, MAP};

    public static void main(String[] args)
    {
        float rest = framePitch(0);
        check(Math.abs(rest - .10F) < 1e-6F, "a level look keeps the cockpit's old pitch");
        check(Math.abs(framePitch(90) - PITCH_HIGH) < 1e-6F && Math.abs(framePitch(-90) - PITCH_LOW) < 1e-6F, "the pitch stops at its limits");
        check(Math.abs(frameYaw(0)) < 1e-6F && Math.abs(Math.toDegrees(frameYaw(200)) - -YAW_MOST) < 1e-3F, "the yaw wraps the lag and stops at its limit");

        // The consoles: each readout a screen in the cabin.
        Place[] consoles = PlugConsolesR66.places();
        for (int id : ON_WALL)
        {
            Place place = consoles[id];
            PlugConsolesR66.Console console = PlugConsolesR66.console(id);
            check(place != null && place.wide() > 0 && place.high() > 0, "console " + id + " is laid");
            check(Math.abs(console.high / console.wide - HIGH[id] / (float) WIDE[id]) < 1e-4F, "console " + id + " has its texture's shape");
            check(console.centre.length() < 1F, "console " + id + " is within an arm's reach of the pilot: " + console.centre.length());
            check(console.normal.dot(new Vector3f(console.centre).normalize().negate()) > .9F, "console " + id + " is turned to the pilot");
            check(Math.abs(console.right.dot(console.up)) < 1e-4F && Math.abs(console.right.y) < 1e-4F, "console " + id + " stands level");
            for (float aspect : new float[]{16 / 10F, 16 / 9F, 21 / 9F})
                check(onPicture(place, 70, aspect, rest, 0), "console " + id + " is whole on the picture at a level look, aspect " + aspect);
        }
        for (int id : new int[]{POWER, UNIT, COMMS, ALERTS, MAP})
        {
            check(PlugConsolesR66.console(id).cased, "console " + id + " has a casing");
            check(clearance(consoles[id], rest, 0) > 0, "console " + id + " keeps off the aim at a level look");
            check(Math.abs(guard(consoles[id], rest, 0) - 1) < 1e-4F, "console " + id + " is whole at a level look");
            // Looking far up or down the cabin turns against the view: a console that comes over the aim is nearly gone.
            for (float look = -90; look <= 90; look += 5)
                for (float yaw : new float[]{-YAW_MOST, 0, YAW_MOST})
                {
                    float pitch = framePitch(look), turn = (float) Math.toRadians(yaw);
                    if (clearance(consoles[id], pitch, turn) <= 0) check(guard(consoles[id], pitch, turn) <= GHOST + 1e-4F, "console " + id + " over the aim fades");
                }
        }
        // As the owner asked (2026-11-30): the Unit's state at the lower left, what is said at the upper right, the power overhead.
        check(consoles[UNIT].right() < -AIM_HALF_WIDE && consoles[UNIT].top() < 0, "the Unit's console is at the lower left");
        check(consoles[COMMS].left() > AIM_HALF_WIDE && consoles[COMMS].bottom() > 0, "the comms console is at the upper right");
        check(Math.abs(consoles[POWER].left() + consoles[POWER].right()) < 1e-3F && consoles[POWER].bottom() > AIM_HALF_HIGH, "the power console is overhead, in the middle");
        check(Math.abs(consoles[ALERTS].left() + consoles[ALERTS].right()) < 1e-3F && consoles[ALERTS].top() < -AIM_HALF_HIGH, "the warnings are low, in the middle");
        check(apart(consoles[UNIT], consoles[POWER]) && apart(consoles[POWER], consoles[COMMS]) && apart(consoles[UNIT], consoles[COMMS])
                && apart(consoles[ALERTS], consoles[UNIT]) && apart(consoles[ALERTS], consoles[POWER]), "no console over another");
        // The map in the cabin (the owner, 2026-11-30): at the upper left, the comms console's fellow.
        check(consoles[MAP].right() < -AIM_HALF_WIDE && consoles[MAP].bottom() > 0, "the map's console is at the upper left");
        check(consoles[MAP].top() >= consoles[COMMS].top() - 1F && consoles[MAP].left() <= -consoles[COMMS].right() + 3F,
                "the map is as far up and out to the left as the comms console is up and out to the right");
        check(consoles[MAP].wide() < consoles[COMMS].wide() * .6F, "the map is the small one of the two");
        check(apart(consoles[MAP], consoles[POWER]) && apart(consoles[MAP], consoles[UNIT]) && apart(consoles[MAP], consoles[ALERTS]), "the map's console over no other");

        for (float fov : FOVS)
            for (float aspect : ASPECTS)
            {
                String at = " (fov " + fov + ", aspect " + aspect + ")";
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

        // Readable at 1080p: a row of text at least 22 pixels high on every console (it was 17 on the wall).
        double pixelsPerDegree = 1080 / 2.0 / Math.tan(Math.toRadians(35)) * Math.PI / 180;
        for (int id : new int[]{POWER, UNIT, COMMS, ALERTS, MAP})
        {
            PlugConsolesR66.Console console = PlugConsolesR66.console(id);
            double degreesPerUnit = Math.toDegrees(console.wide / console.centre.length()) / WIDE[id];
            // (the map is a picture with a caption, and the Unit's console: the owner asked for both small, 2026-11-30)
            check(degreesPerUnit * 10 * pixelsPerDegree >= (id == MAP ? 17 : id == UNIT ? 19 : 22), "a row of text is readable at 1080p on console " + id + ": " + degreesPerUnit * 10 * pixelsPerDegree + " px");
        }
        check(scale(1080, 70) == 3 && scale(1440, 70) == 4 && scale(2160, 70) == 4 && scale(480, 70) == 2, "the textures follow the picture's height");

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
