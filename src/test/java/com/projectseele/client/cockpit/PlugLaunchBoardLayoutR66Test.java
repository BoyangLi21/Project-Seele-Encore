package com.projectseele.client.cockpit;

import static com.projectseele.client.cockpit.PlugLaunchBoardLayoutR66.*;

import com.projectseele.client.cockpit.PlugDisplayLayoutR66.Place;
import org.joml.Vector3f;

/**
 * Run with AllChecks (R66): the launch board's console. An upright screen on the right, under the comms console,
 * within an arm's reach and turned to the pilot; whole on a 16:10 to 21:9 picture and off the aim at a level look
 * (over the aim as the pilot looks far round, nearly gone, like the other consoles); over none of them; a row of its
 * text readable at 1080p. On its screen the lines run from the cage at the foot up to the outlet, the surface above
 * the ground line, the rows of states under the lines, all inside the screen.
 */
public final class PlugLaunchBoardLayoutR66Test
{
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    private static boolean apart(Place a, Place b)
    {
        return a.right() <= b.left() || b.right() <= a.left() || a.top() <= b.bottom() || b.top() <= a.bottom();
    }

    public static void main(String[] args)
    {
        Place place = place();
        Place[] consoles = PlugConsolesR66.places();
        float rest = PlugDisplayLayoutR66.framePitch(0);

        // The console in the cabin.
        check(HIGH > WIDE && Math.abs(HEIGHT / WIDTH - HIGH / (float) WIDE) < 1e-4F, "an upright screen of its texture's shape");
        check(CENTRE.length() < 1F, "within an arm's reach of the pilot: " + CENTRE.length());
        check(NORMAL.dot(new Vector3f(CENTRE).normalize().negate()) > .9F, "turned to the pilot");
        check(Math.abs(RIGHT.dot(UP)) < 1e-4F && Math.abs(RIGHT.y) < 1e-4F, "standing level");
        check(place.left() > PlugDisplayLayoutR66.AIM_HALF_WIDE, "on the right of the aim");
        check(place.top() < consoles[PlugDisplayLayoutR66.COMMS].bottom(), "under the comms console");
        for (float aspect : new float[]{16 / 10F, 16 / 9F, 21 / 9F})
            check(PlugDisplayLayoutR66.onPicture(place, 70, aspect, rest, 0), "whole on the picture at a level look, aspect " + aspect);
        check(PlugDisplayLayoutR66.clearance(place, rest, 0) > 0, "off the aim at a level look");
        check(Math.abs(PlugDisplayLayoutR66.guard(place, rest, 0) - 1) < 1e-4F, "whole at a level look");
        for (float look = -90; look <= 90; look += 5)
            for (float yaw : new float[]{-PlugDisplayLayoutR66.YAW_MOST, 0, PlugDisplayLayoutR66.YAW_MOST})
            {
                float pitch = PlugDisplayLayoutR66.framePitch(look), turn = (float) Math.toRadians(yaw);
                if (PlugDisplayLayoutR66.clearance(place, pitch, turn) <= 0)
                    check(PlugDisplayLayoutR66.guard(place, pitch, turn) <= PlugDisplayLayoutR66.GHOST + 1e-4F, "over the aim it fades");
            }
        for (int id = 0; id < consoles.length; id++)
            if (consoles[id] != null) check(apart(place, consoles[id]), "over no other console: " + id);

        // Readable at 1080p, a row of text ten units high, like the comms console.
        double pixelsPerDegree = 1080 / 2.0 / Math.tan(Math.toRadians(35)) * Math.PI / 180;
        double degreesPerUnit = Math.toDegrees(WIDTH / CENTRE.length()) / WIDE;
        check(degreesPerUnit * 10 * pixelsPerDegree >= 22, "a row of text is readable at 1080p: " + degreesPerUnit * 10 * pixelsPerDegree + " px");

        // The screen.
        check(lineY(0) == CAGE_Y && lineY(1) == TRANSFER_Y && lineY(2) == BANK_Y && lineY(3) == OUTLET_Y && lineY(SURFACE) == SURFACE_DOT_Y,
                "the line's nodes are where the screen draws them");
        float last = Float.MAX_VALUE;
        for (float p = 0; p <= SURFACE + 1e-4F; p += .05F)
        {
            check(lineY(p) < last, "further along the line is higher on the screen");
            last = lineY(p);
        }
        check(lineY(-1) == CAGE_Y && lineY(9) == SURFACE_DOT_Y, "a place off the line is kept on it");
        check(TITLE_RULE_Y < SURFACE_DOT_Y - 3 && SURFACE_DOT_Y < GROUND_Y && GROUND_Y < OUTLET_Y, "the surface is above the ground line, under the title");
        check(CAGE_Y < ROWS_RULE_Y && ROWS_RULE_Y < ROW_Y && ROW_Y + 3 * ROW_HIGH <= HIGH - 1, "three rows of states under the lines, inside the screen");
        check(LINE_X.length == 3 && LINE_X[0] > 4 && LINE_X[2] < LABEL_X - 6, "three lines inside the screen, left of their names");
        for (int i = 1; i < LINE_X.length; i++) check(LINE_X[i] - LINE_X[i - 1] >= 10, "the lines are apart enough for their dots");
        check(LABEL_X + 4 * 6 <= WIDE - 2, "a stretch's name of four letters fits right of the lines");
        System.out.println("PlugLaunchBoardLayoutR66Test: " + checks + " checks passed.");
    }
}
