package com.projectseele.entity;

/**
 * A body the server moves 6 blocks a tick, its packets landing between client ticks with up to 12 ms of jitter
 * either way and handled at the start of a 60 fps frame: vanilla's third-of-the-way step against the playback.
 */
public final class EvaPacketPlaybackR66Test
{
    private static int checks;
    private static void check(boolean value, String why) { checks++; if (!value) throw new AssertionError(why); }

    /** Worst |step/6 - 1| over client ticks 60..460, and the steps as a sample. */
    private static double worst(boolean playback, long seed, int stallAt)
    {
        var random = new java.util.Random(seed);
        var player = new EvaPacketPlaybackR66();
        double[] point = new double[4];
        double x = 0, target = 0; int lerpSteps = 0;
        int serverTick = 0, clientTick = 0;
        double nextServer = 25 + (random.nextDouble() - .5) * 24;
        double previous = 0, worst = 0;
        for (double frame = 0; clientTick < 470; frame += 1000.0 / 60)
        {
            while (nextServer <= frame)
            {
                serverTick++;
                double pos = serverTick * 6.0;
                if (playback) player.accept(pos, 0, 0, 0, x, 0, 0, 0, (long) (nextServer * 1e6));
                else { target = pos; lerpSteps = 3; }
                // A server that stalls for three ticks and then runs them back to back, once.
                nextServer = serverTick == stallAt ? nextServer + 150 : serverTick > stallAt && serverTick < stallAt + 3 ? nextServer + 1
                        : 25 + (serverTick) * 50.0 + (random.nextDouble() - .5) * 24;
            }
            while (clientTick * 50.0 <= frame)
            {
                clientTick++;
                if (playback) { if (player.active()) { player.step(point); x = point[0]; } }
                else if (lerpSteps > 0) { x += (target - x) / lerpSteps; lerpSteps--; }
                double step = x - previous;
                previous = x;
                if (clientTick > 60 && clientTick < 460 && (stallAt < 0 || clientTick < stallAt - 2)) worst = Math.max(worst, Math.abs(step / 6 - 1));
            }
        }
        return worst;
    }

    public static void main(String[] args)
    {
        double vanilla = 0, played = 0;
        for (long seed = 1; seed <= 20; seed++)
        {
            vanilla = Math.max(vanilla, worst(false, seed, -1));
            played = Math.max(played, worst(true, seed, -1));
        }
        check(vanilla > .2, "the vanilla step stays even: " + vanilla);
        check(played < .02, "played back steps differ by " + played);

        // A three-tick stall: the playback holds at the newest packet, then takes the burst in at most 30% longer steps.
        var player = new EvaPacketPlaybackR66();
        double[] p = new double[4];
        long t = 0;
        double last = 0, most = 0;
        for (int tick = 1; tick <= 60; tick++)
        {
            boolean stalled = tick >= 30 && tick < 33;
            if (!stalled) for (int k = tick == 33 ? 30 : tick; k <= tick; k++) player.accept(k * 6.0, 0, 0, 0, last, 0, 0, 0, t);
            t += 50_000_000L;
            player.step(p);
            if (tick > 5) most = Math.max(most, p[0] - last);
            check(p[0] >= last - 1e-9, "the playback went backwards at tick " + tick);
            last = p[0];
        }
        check(most <= 6 * 1.3 + 1e-6, "a burst was played more than 30% fast: " + most);

        // A jump of more than 32 blocks (a teleport) and a silence both start over from the body's place, two ticks behind.
        var jump = new EvaPacketPlaybackR66();
        jump.accept(6, 0, 0, 0, 0, 0, 0, 0, 0);
        jump.step(p);
        jump.step(p);
        double before = p[0];
        jump.accept(500, 0, 0, 0, before, 0, 0, 0, 50_000_000L);
        check(jump.lag() == 2, "a teleport kept the old ring: lag " + jump.lag());
        jump.step(p);
        check(p[0] == before, "a teleport did not start from the body's place: " + p[0]);
        jump.step(p);
        check(p[0] > 450 && p[0] <= 500, "a teleport did not arrive within a tick: " + p[0]);
        jump.accept(506, 0, 0, 0, p[0], 0, 0, 0, 2_000_000_000L);
        check(jump.lag() == 2, "a packet after a silence kept the old ring");

        // The yaw follows a turn through the 180 degree seam.
        var turn = new EvaPacketPlaybackR66();
        for (int tick = 0; tick < 30; tick++)
        {
            turn.accept(tick, 0, 0, 170 + tick * 2 - (170 + tick * 2 > 180 ? 360 : 0), tick - 1, 0, 0, 170, tick * 50_000_000L);
            turn.step(p);
        }
        check(Math.abs(net.minecraft.util.Mth.wrapDegrees(p[3] - 225)) < 6, "the yaw lost the turn across the seam: " + p[3]);
        System.out.println("R66 EVA packet playback PASS checks=" + checks + " vanilla worst step " + vanilla + " playback " + played);
    }
}
