package com.projectseele.client.cinema;

import net.minecraft.world.phys.Vec3;

/** One frame of a shot's camera: eye position, Minecraft yaw and pitch (as F3 shows them), roll and vertical FOV in degrees. */
public record CinemaPose(double x, double y, double z, float yaw, float pitch, float roll, float fov)
{
    public Vec3 position()
    {
        return new Vec3(x, y, z);
    }

    /** Yaw and pitch that look from one point at another. */
    static float[] look(Vec3 from, Vec3 at)
    {
        Vec3 d = at.subtract(from);
        double horizontal = Math.sqrt(d.x * d.x + d.z * d.z);
        if (horizontal < 1.0E-6 && Math.abs(d.y) < 1.0E-6) return new float[] {0, 0};
        return new float[] {(float) Math.toDegrees(Math.atan2(-d.x, d.z)), (float) -Math.toDegrees(Math.atan2(d.y, horizontal))};
    }
}
