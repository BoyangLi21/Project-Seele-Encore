package com.projectseele.client.cockpit;

import java.util.Arrays;

import net.minecraft.Util;
import net.minecraft.client.player.LocalPlayer;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * R66: the hook the plug display's boot runs through, for whoever animates it (the motion session's boot: white
 * sparkles, the red wall, the flash, black with the rim's band, the panes coming on one by one through their ring
 * noise). Nothing here animates anything. The animation drives these numbers once a frame while it plays; the
 * cockpit (PilotCockpitR64, PlugDisplayR66) draws what they say. Nobody driving: {@link #booted()} is true and the
 * cockpit shows the live view with its windows, as it does without any animation at all.
 * <p>
 * <b>When.</b> {@link #connection} reads the activation the server already runs: the Unit's 120 activation ticks
 * (six seconds), of which PilotCockpitR64's steps are fractions: the capsule seated (STEP_INSERTED), the LCL from
 * STEP_LCL (0.14), the A10 nerve connection from STEP_NERVE (0.45), the synchronisation from STEP_SYNC (0.72, the
 * wall comes on: the capsule's own interior stops being drawn), the Unit the pilot's at 1. It returns -1 outside an
 * activation and 0..1 from STEP_NERVE to the end, the stretch the boot belongs in. The animation may run on its own
 * clock past the end; the cockpit waits for it.
 * <p>
 * <b>How.</b> Call {@link #drive} every frame (a RenderTickEvent START handler, or inside a {@link Painter}) with
 * the boot's progress; each call holds the boot for {@link #HOLD_MILLIS}, so an animation that stops calling (a
 * crash, a world left) lets the cockpit go back to booted by itself. While it is driven: the HUD windows and the aim
 * are not drawn; the frame, the yokes and the seat are; the capsule's interior is not (the boot owns the wall); the
 * existing nerve-connection bands (PilotSequenceDisplayR64) are not drawn either. Each pane is covered black by
 * 1 - its reveal ({@link #reveal(int, float)}, all 1 until set); the wall colour ({@link #wall}) lies over every
 * pane and under the frame, the windows and the seat; the flash ({@link #flash}) whites out the whole picture over
 * everything; the rim's band shows as much as {@link #rim} says. {@link #release} (or progress 1) ends it.
 * <p>
 * Panes are PlugFrameMeshR66.PANES, numbered from 0 (the forward pane) to {@link #panes()} - 1; their middles and
 * corners are unit vectors in the plug's space (the eye at the origin, -Z ahead, +Y up). A {@link Painter} draws in
 * that space: it is called inside the cockpit's pass with the plug-to-view matrix and the cockpit's projection,
 * after the panes' covers and before the frame's light, with the depth of the yokes and the frame already written.
 * Render thread only, like everything that draws.
 */
public final class PlugDisplayBootR66
{
    /** How long one {@link #drive} call holds the boot (milliseconds). */
    public static final long HOLD_MILLIS = 250;

    /** Draws the boot's own effects (ring noise on the panes, sparkles) in the plug's space, inside the cockpit's pass. */
    @FunctionalInterface
    public interface Painter
    {
        /**
         * @param plugToView the plug's space to the view's (the frame the panes and the beams are drawn with)
         * @param projection the cockpit's own projection (70 degrees, its own near plane)
         * @param partial    the frame's partial tick
         */
        void paint(Matrix4f plugToView, Matrix4f projection, float partial);
    }

    private static long heldUntil;
    private static float progress = 1, flash, rim = 1;
    private static int wall;
    private static final float[] REVEAL = new float[PlugFrameMeshR66.PANES.length];
    private static Painter painter;

    static
    {
        Arrays.fill(REVEAL, 1);
    }

    private PlugDisplayBootR66() {}

    // ----- for the animation -----

    /** The boot is playing, this far through (0..1); holds it for {@link #HOLD_MILLIS}. 1 ends it. */
    public static void drive(float progress)
    {
        drive(progress, Util.getMillis());
    }

    static void drive(float progress, long now)
    {
        PlugDisplayBootR66.progress = Math.max(0, Math.min(1, progress));
        heldUntil = now + HOLD_MILLIS;
    }

    /** How much of a pane shows the outside: 0 covered black, 1 the live view. */
    public static void reveal(int pane, float amount)
    {
        if (pane >= 0 && pane < REVEAL.length) REVEAL[pane] = Math.max(0, Math.min(1, amount));
    }

    /** Every pane at once. */
    public static void revealAll(float amount)
    {
        Arrays.fill(REVEAL, Math.max(0, Math.min(1, amount)));
    }

    /** A colour over every pane, under the frame, the windows and the seat (0xAARRGGBB; alpha 0 none). */
    public static void wall(int argb)
    {
        wall = argb;
    }

    /** White over the whole picture, 0..1. */
    public static void flash(float intensity)
    {
        flash = Math.max(0, Math.min(1, intensity));
    }

    /** How much of the rim's band shows, 0..1 (1 until set). */
    public static void rim(float amount)
    {
        rim = Math.max(0, Math.min(1, amount));
    }

    /** The animation's own drawing in the plug's space, or null for none. */
    public static void painter(Painter painter)
    {
        PlugDisplayBootR66.painter = painter;
    }

    /** Back to booted: every pane shows the outside, no wall colour, no flash, the rim whole, no painter. */
    public static void release()
    {
        heldUntil = 0;
        progress = 1;
        flash = 0;
        rim = 1;
        wall = 0;
        painter = null;
        Arrays.fill(REVEAL, 1);
    }

    // ----- for the cockpit -----

    /** Nobody drives the boot, or it has finished: the cockpit shows the live view and its windows. */
    public static boolean booted()
    {
        return booted(Util.getMillis());
    }

    static boolean booted(long now)
    {
        if (now <= heldUntil && progress < 1) return false;
        // Let go (or finished): what the animation left behind is not drawn any more.
        if (heldUntil != 0) release();
        return true;
    }

    /** The animation is driving the wall now. */
    public static boolean driven()
    {
        return !booted();
    }

    public static float progress() { return booted() ? 1 : progress; }

    /** What a pane was last set to, whatever the clock says (for the check). */
    static float revealSet(int pane) { return REVEAL[pane]; }

    public static float reveal(int pane) { return booted() || pane < 0 || pane >= REVEAL.length ? 1 : REVEAL[pane]; }

    public static int wallColour() { return booted() ? 0 : wall; }

    public static float flashAmount() { return booted() ? 0 : flash; }

    public static float rimAmount() { return booted() ? 1 : rim; }

    public static Painter currentPainter() { return booted() ? null : painter; }

    /** How many panes the display has. */
    public static int panes() { return PlugFrameMeshR66.PANES.length; }

    /** A pane's middle, a unit vector in the plug's space. */
    public static Vector3f paneMiddle(int pane) { return PlugFrameMeshR66.paneMiddle(pane); }

    /** A pane's corners, unit vectors in the plug's space, in order round it. */
    public static Vector3f[] paneCorners(int pane) { return PlugFrameMeshR66.paneCorners(pane); }

    /** The distance from the eye the panes lie at (blocks): the frame's front face. */
    public static float paneRadius() { return PlugFrameMeshR66.RADIUS; }

    /**
     * Where the activation is for the boot: -1 with none running (or before the nerve connection), 0..1 from the A10
     * nerve connection (STEP_NERVE) to the Unit's release to the pilot.
     */
    public static float connection(LocalPlayer player, float partial)
    {
        float sequence = player == null ? -1 : PilotCockpitR64.sequence(player, partial);
        if (sequence < PilotCockpitR64.STEP_NERVE) return -1;
        return Math.min(1, (sequence - PilotCockpitR64.STEP_NERVE) / (1 - PilotCockpitR64.STEP_NERVE));
    }
}
