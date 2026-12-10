package com.projectseele.client;

/**
 * R66 (12-04): the light the shader pack gives a block of the open cavity that has no sky light and no lamp, so the
 * far faces can be lit the way the real chunks beside them are. Taken from the pack as shipped
 * (SEELE_Local_Cavern, Complementary's DoLighting with the R39 bounce and the R66 cavern sun):
 * <pre>
 *   colour = albedo * sqrt(shade^2 * (direct^2 + block + minimum) + bounce * (1 + 0.24/0.54 x))
 *   direct = sun colour * (1 + 0.75 nx^2) * max(n.sun + 0.4, 0) * 0.714 * shadow time     (leaves: none)
 *   shade  = (0.75 + 0.25 ny) * (1 - 0.1 nx^2) * (1 + 0.075 |nz|)
 *   block  = (x^8 * (3.8 - 0.6 b) + x * (1.8 + 0.6 b))^2.25 * (0.1775, 0.108, 0.0775)     (x: block light, b: brightness)
 * </pre>
 * A far face knows no light level but its own block's (a lamp's faces carry the lamp's light, as Embeddium's flat
 * lighting gives them); what a lamp lights around it is not in the far view.
 * Before this the far faces had four fixed factors a side (top 1, sides 0.8 and 0.68, underside 0.55) at every hour:
 * the cavity's roof came out a third darker than the real roof next to it, treetops a third lighter (leaves get no
 * direct sun here: the pack ties it to sky light), and sunlit ground had none of the sun's warmth.
 */
public final class CavernLightR66
{
    /**
     * Offsets into of(): the unit vector toward the light, the sun's colour times shadow time, the bounce without
     * block light, the minimum, and the block light curve's two factors (steep, calm).
     */
    public static final int VECTOR = 0, SUN = 3, BOUNCE = 6, MINIMUM = 9, CURVE = 12, SIZE = 14;
    /** The bounce grows with block light: (0.54 + 0.24 x) in the pack, so by this much of itself a unit of x. */
    public static final float BOUNCE_BY_BLOCK = .24F / .54F;
    /** The pack's block light colour (blocklightColors.glsl, XLIGHT_* as shipped). */
    private static final float[] BLOCK_TINT = {.1775F, .108F, .0775F};

    private CavernLightR66() {}

    /**
     * @param skyAngle        Level.getTimeOfDay: 0 at noon, 0.5 at midnight
     * @param rain            rain level, 0 to 1
     * @param brightness      the brightness option, 0 to 1
     * @param sunPathRotation the pack's tilt of the sun's path in degrees (-40 as shipped)
     * @param precipitation   the camera's biome: 0 none, 1 rain, 2 snow (a rainy day's light leans on it)
     * @param interior        the pack's SEELE_INTERIOR_LIGHT option, in percent
     * @param cavity          how far the camera is inside the cavity, 0 to 1 (cavity)
     */
    public static float[] of(float skyAngle, float rain, float brightness, float sunPathRotation, int precipitation,
                             float interior, float cavity)
    {
        float sunAngle = skyAngle < .75F ? skyAngle + .25F : skyAngle - .75F;
        float tAmin = fract(sunAngle - .033333333F);
        float tAlin = tAmin < .433333333F ? tAmin * 1.15384615385F : tAmin * .882352941176F + .117647058824F;
        float half = tAlin > .5F ? 1F : 0F, frc = fract(tAlin * 2F), frs = frc * frc * (3F - 2F * frc), mix = half < .5F ? .3F : -.1F;
        float timeAngle = (frc * (1F - mix) + frs * mix + half) * .5F;

        float angle = fract(timeAngle - .25F);
        angle = (float) ((angle + (Math.cos(angle * Math.PI) * -.5 + .5 - angle) / 3.0) * (Math.PI * 2.0));
        double tilt = Math.toRadians(sunPathRotation);
        float sunX = (float) -Math.sin(angle), sunY = (float) (Math.cos(angle) * Math.cos(tilt)), sunZ = (float) (Math.cos(angle) * -Math.sin(tilt));
        float length = (float) Math.sqrt(sunX * sunX + sunY * sunY + sunZ * sunZ);
        sunX /= length;
        sunY /= length;
        sunZ /= length;

        float visibility = clamp(sunY + .0625F, 0F, .125F) / .125F, visibility2 = visibility * visibility;
        float shadowTime = (float) Math.pow(Math.abs(visibility - .5F) * 2F, 4.0);
        float noon = (float) Math.sqrt(Math.max(Math.sin(timeAngle * Math.PI * 2.0), 0.0)), notNoon = 1F - noon;
        float side = timeAngle < .5325F || timeAngle > .9675F ? 1F : -1F;
        float snowy = precipitation == 2 ? 1F : 0F, dry = precipitation == 0 ? 1F : 0F;

        float[] noonClear = {.7F * 1.9F, .55F * 1.9F, .4F * 1.9F};
        float[] sunsetClear = {(float) Math.pow(.64, 1.5 + notNoon) * 5F, (float) Math.pow(.45, 1.5 + notNoon) * 5F, (float) Math.pow(.3, 1.5 + notNoon) * 5F};
        float night = .4F + brightness * .4F, nightRain = .5F + .5F * brightness;
        float[] nightClear = {.15F * night, .14F * night, .20F * night};
        float[] dayRain = {.21F * .85F + rain * (snowy * -.06F), .16F * .85F + noon * .02F + rain * (dry * -.03F),
                .13F * .85F + noon * .06F + rain * (snowy * .04F + dry * -.05F)};
        float[] nightRainy = {.03F * nightRain, .035F * nightRain, .05F * nightRain};

        float[] out = new float[SIZE];
        out[VECTOR] = sunX * side;
        out[VECTOR + 1] = sunY * side;
        out[VECTOR + 2] = sunZ * side;
        float bounce = .65F * .54F * interior * .01F;
        float minimum = .005625F + brightness * .043F;
        float[] bounceTint = {.86F, .93F, 1F}, minimumTint = {.45F, .475F, .6F};
        for (int c = 0; c < 3; c++)
        {
            float day = lerp(sunsetClear[c], noonClear[c], noon);
            float clear = lerp(nightClear[c], day, visibility2);
            float rainy = lerp(nightRainy[c], dayRain[c], visibility2) * 2.5F;
            out[SUN + c] = lerp(clear, rainy, rain) * shadowTime * cavity;
            out[BOUNCE + c] = bounceTint[c] * bounce;
            out[MINIMUM + c] = minimumTint[c] * minimum;
        }
        out[CURVE] = 3.8F - .6F * brightness;
        out[CURVE + 1] = 1.8F + .6F * brightness;
        return out;
    }

    /**
     * The pack's block light for light level x (0 to 1) with of()'s curve, one colour channel: what
     * geofront_dome_far.vsh adds for a face of a block that gives light itself.
     */
    public static float block(float[] light, float x, int channel)
    {
        float x2 = x * x, x8 = x2 * x2 * x2 * x2;
        return (float) Math.pow(x8 * light[CURVE] + x * light[CURVE + 1], 2.25) * BLOCK_TINT[channel];
    }

    /**
     * The pack's own test of the camera for the cavern sun (seeleCavity in mainLighting.glsl): inside the dome's
     * radius around (32, 320) and between the cavity floor and the ground above.
     */
    public static float cavity(double cameraX, double cameraY, double cameraZ)
    {
        double dx = cameraX - 32.0, dz = cameraZ - 320.0;
        return (1F - smoothstep(1868F, 1900F, (float) Math.sqrt(dx * dx + dz * dz)))
                * smoothstep(-530F, -514F, (float) cameraY) * (1F - smoothstep(40F, 56F, (float) cameraY));
    }

    private static float fract(float value)
    {
        return value - (float) Math.floor(value);
    }

    private static float clamp(float value, float low, float high)
    {
        return Math.max(low, Math.min(high, value));
    }

    private static float lerp(float from, float to, float amount)
    {
        return from + (to - from) * amount;
    }

    private static float smoothstep(float low, float high, float value)
    {
        float t = clamp((value - low) / (high - low), 0F, 1F);
        return t * t * (3F - 2F * t);
    }
}
