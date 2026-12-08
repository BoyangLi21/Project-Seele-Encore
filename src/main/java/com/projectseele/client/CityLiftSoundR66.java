package com.projectseele.client;

import com.projectseele.ProjectSeele;
import com.projectseele.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * R66 (owner, 2026-12-08): the city going up or down is heard. The towers' own movement (the offsets the far skyline
 * is drawn from) drives it: one machinery loop, as loud as the moving towers are near and many and lying where they
 * are, a clunk where a tower's locks let go and a heavy blow where one is set down. It only listens to the movement.
 */
@Mod.EventBusSubscriber(modid = ProjectSeele.MODID, value = Dist.CLIENT)
public final class CityLiftSoundR66
{
    private static final int TOWERS = 100;
    /** A tower is heard this far; the blows come at most this often. */
    static final double REACH = 420;
    private static final int BLOW_GAP = 5, STILL_TICKS = 25;
    private static final float LOOP_VOLUME = .85F, BLOW_VOLUME = .9F;

    private static final float[] last = new float[TOWERS];
    private static final int[] movedAt = new int[TOWERS];
    private static final boolean[] moving = new boolean[TOWERS];
    private static ClientLevel level;
    private static int clock, nextBlow;
    private static Machinery loop;

    private CityLiftSoundR66() {}

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event)
    {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        float[] offsets = mc.level == null ? null : CityNightLightsR65.skylineOffsets(mc.level, mc.level.getGameTime());
        if (offsets == null || mc.level != level)
        {
            level = offsets == null ? null : mc.level;
            java.util.Arrays.fill(moving, false);
            if (offsets != null) System.arraycopy(offsets, 0, last, 0, TOWERS);
            if (loop != null) loop.wanted = 0;
            return;
        }
        clock++;
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        double energy = 0, x = 0, y = 0, z = 0;
        for (int i = 0; i < TOWERS; i++)
        {
            float step = offsets[i] - last[i];
            boolean known = offsets[i] >= 0 && last[i] >= 0;
            last[i] = offsets[i];
            // A jump is a correction or the first word of a tower, not travel.
            if (known && Math.abs(step) > 1e-5F && Math.abs(step) < .05F)
            {
                movedAt[i] = clock;
                if (!moving[i])
                {
                    moving[i] = true;
                    blow(mc, i, ear, ModSounds.CITY_LIFT_UNLOCK.get());
                }
            }
            else if (moving[i] && clock - movedAt[i] > (known && ended(offsets[i]) ? 2 : STILL_TICKS))
            {
                moving[i] = false;
                if (known && ended(offsets[i])) blow(mc, i, ear, ModSounds.CITY_LIFT_LOCK.get());
            }
            double[] at = moving[i] ? CitySkylineR66.towerMiddle(i) : null;
            if (at == null) continue;
            double dx = at[0] - ear.x, dy = at[1] - ear.y, dz = at[2] - ear.z;
            double near = nearness(Math.sqrt(dx * dx + dy * dy + dz * dz));
            energy += near * near;
            x += dx * near;
            y += dy * near;
            z += dz * near;
        }
        float wanted = LOOP_VOLUME * (float) Math.min(1, Math.sqrt(energy));
        if (loop != null && loop.isStopped()) loop = null;
        if (loop == null && wanted > .01F) mc.getSoundManager().play(loop = new Machinery());
        if (loop == null) return;
        loop.wanted = wanted;
        // Near at hand in the towers' direction: the volume is already the distance's.
        double length = Math.sqrt(x * x + y * y + z * z);
        if (length > 1e-3) loop.place(ear.add(x / length * 4, y / length * 4, z / length * 4));
    }

    private static boolean ended(float offset)
    {
        return offset < .002F || offset > .998F;
    }

    /** 1 beside a tower, 0 at REACH. */
    static double nearness(double distance)
    {
        double t = Mth.clamp(1 - distance / REACH, 0, 1);
        return t * t;
    }

    private static void blow(Minecraft mc, int tower, Vec3 ear, SoundEvent sound)
    {
        double[] at = CitySkylineR66.towerMiddle(tower);
        if (at == null || clock < nextBlow) return;
        Vec3 to = new Vec3(at[0], at[1], at[2]).subtract(ear);
        double distance = to.length(), near = nearness(distance);
        if (near < .02) return;
        nextBlow = clock + BLOW_GAP;
        Vec3 from = ear.add(to.scale(Math.min(1, 6 / Math.max(distance, .1))));
        float pitch = .9F + mc.level.random.nextFloat() * .2F;
        var take = new SimpleSoundInstance(sound.getLocation(), SoundSource.BLOCKS, (float) (BLOW_VOLUME * near), pitch,
                SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, from.x, from.y, from.z, false);
        // Sound takes its time over the city.
        mc.getSoundManager().playDelayed(take, (int) (distance / 17));
    }

    private static final class Machinery extends AbstractTickableSoundInstance
    {
        float wanted;

        Machinery()
        {
            super(ModSounds.CITY_LIFT_LOOP.get(), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.looping = true;
            this.delay = 0;
            this.attenuation = SoundInstance.Attenuation.NONE;
            this.volume = .001F;
        }

        void place(Vec3 at)
        {
            this.x = at.x;
            this.y = at.y;
            this.z = at.z;
        }

        @Override
        public boolean canStartSilent()
        {
            return true;
        }

        @Override
        public void tick()
        {
            this.volume += Mth.clamp(this.wanted - this.volume, -.02F, .02F);
            if (this.wanted <= 0 && this.volume < .005F) this.stop();
        }
    }
}
