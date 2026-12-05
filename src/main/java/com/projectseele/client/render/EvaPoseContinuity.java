package com.projectseele.client.render;

import java.util.HashMap;
import java.util.Map;

import com.projectseele.entity.EvaUnit01Entity;
import com.projectseele.util.WeakIdentityMap;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;

/**
 * Removes pose pops at every state change, whichever pose owner draws the
 * body.  A change of owner or of the pilot's pose key (walk -> strike,
 * stand -> prone, weapon swap, ...) captures the difference between the
 * last drawn pose and the new pose, fingers included, as an offset that
 * decays to zero, so the new motion keeps its own velocity instead of
 * cross-fading against a frozen frame.  Strike entries blend briefly to keep
 * their snap; stance and weapon changes take longer.  A body bone that jumps
 * far beyond its previous frame's motion without a key change is caught the
 * same way.
 */
final class EvaPoseContinuity
{
    private static final long OWNER_NANOS = 220_000_000L;
    private static final long POP_NANOS = 120_000_000L;
    /** A pop at 60 frames a second; longer frames are allowed their extra turn. */
    private static final float POP_DEGREES = 25.0F;
    /** The same for the root's offset (model pixels: two and a half blocks). A kick's own leap moves it five a frame. */
    private static final float POP_PIXELS = 8.0F;
    private static final long FRAME_NANOS = 16_666_667L;
    private static final long STALE_NANOS = 300_000_000L;
    /** Development diagnostic: log pose pops and tick-held bones (-Dprojectseele.poseDiag=true). */
    private static final boolean DIAG = Boolean.getBoolean("projectseele.poseDiag");
    private static final boolean PHYSICAL_GIVEN_R63 = !"false".equals(System.getProperty("projectseele.physicalSettleR63"));
    private static final java.util.Set<String> DIAG_BONES = java.util.Set.of("root", "torso_lower", "torso_upper", "neck", "head",
            "clavicle_l", "arm_l", "forearm_l", "hand_l", "clavicle_r", "arm_r", "forearm_r", "hand_r",
            "leg_l", "shin_l", "foot_l", "leg_r", "shin_r", "foot_r");
    private static final WeakIdentityMap<EvaUnit01Entity, State> STATES = new WeakIdentityMap<>();

    private static final class State
    {
        final Map<String, float[]> last = new HashMap<>();
        final Map<String, Float> step = new HashMap<>();
        final Map<String, Float> drawnStep = new HashMap<>();
        String key = "";
        long blendNanos;
        String trigger = "";
        String rawOwner = "";
        long diagWindow, diagUploads, diagDraws;
        long traceFrame;
        java.util.List<Object[]> trace = new java.util.ArrayList<>(), prevTrace = new java.util.ArrayList<>();
        int diagLines;
        final Map<String, int[]> diagCounts = new HashMap<>();
        Map<String, float[]> offsets;
        Map<String, float[]> kickEntry;
        /** The simulation owned the body on the last frame drawn. */
        boolean physical;
        /** R66 (settleLate): what the late layers added to each arm bone last frame, which of them worked, and the blend. */
        Map<String, float[]> lateAdded, lateOffsets;
        int lateWriters;
        long lateNanos, lateStart;
        /** The undamped pose of the last frame of a running blend. */
        Map<String, float[]> lastTarget;
        long blendStart;
        /** The frame a blend was last started on (blendStart itself lies a frame earlier). */
        long blendFrame;
        long lastNanos;
        long stepNanos;
        String owner;
    }

    private EvaPoseContinuity() {}

    /** Development: per drawn frame, the body origin and gait signals (-Dprojectseele.gaitTrace=file). */
    private static final String GAIT_TRACE = System.getProperty("projectseele.gaitTrace", "");
    private static java.io.PrintWriter gaitOut;
    private static int gaitLines;

    private static void gaitTrace(EvaUnit01Entity entity, BakedGeoModel model, float partialTick, long now)
    {
        try
        {
            if (gaitOut == null)
            {
                gaitOut = new java.io.PrintWriter(java.nio.file.Files.newBufferedWriter(java.nio.file.Path.of(GAIT_TRACE)));
            }
            var origin = entity.getPosition(partialTick);
            GeoBone root = model.getBone("root").orElse(null);
            GeoBone hips = model.getBone("torso_lower").orElse(null);
            gaitOut.printf(java.util.Locale.ROOT, "%d %d %d %.4f %.5f %.5f %.5f %.5f %.4f %.4f %.4f %.4f %s%n",
                    entity.getUnitVariant(), now, entity.level().getGameTime(), partialTick, origin.x, origin.y, origin.z,
                    entity.rifleGaitPhase(partialTick), entity.rifleMoveBlend(partialTick), entity.rifleRunBlend(partialTick),
                    root == null ? 0 : root.getPosY(), hips == null ? 0 : hips.getRotY(), entity.poseTransitionKey(partialTick));
            if (++gaitLines % 240 == 0)
            {
                gaitOut.flush();
            }
        }
        catch (Exception e)
        {
            com.projectseele.ProjectSeele.LOGGER.warn("gait trace failed", e);
        }
    }

    static void settle(EvaUnit01Entity entity, BakedGeoModel model, String owner)
    {
        settle(entity, model, owner, owner, 0.0F);
    }

    static void settle(EvaUnit01Entity entity, BakedGeoModel model, String owner, String rawOwner, float partialTick)
    {
        long now = com.projectseele.client.AircraftRenderClockR21.frameNanos();
        trace(entity, model, "settle.in");
        String key = owner + "|" + entity.poseTransitionKey(partialTick);
        State state = STATES.get(entity);
        if (state == null)
        {
            state = new State();
            STATES.put(entity, state);
        }
        // A shader pack draws the body again for its shadow map within the same
        // frame: that pass reuses this frame's blend and must not re-trigger.
        boolean repeat = now == state.lastNanos;
        if (!GAIT_TRACE.isEmpty() && !repeat)
        {
            gaitTrace(entity, model, partialTick, now);
        }
        // While the simulation keeps a body no blend starts, and the frame it is handed back on is drawn as
        // given. The server moves the unit under the body as it tumbles and gets up, and ends the get-up on the
        // standing pose with the unit set under it in the same tick: the bones jump in the unit's own frame by
        // what the unit jumped in the world, and nothing moves. Blended from the bones of the frame before, a
        // body handed back was drawn 21 blocks off and 59 degrees round for a frame and came back over the next
        // two, and one getting up had a foot 8 blocks in the ground for a frame. The blend into the first
        // simulated frame stays: the fall starts from the server's pose of the body, not from the one drawn.
        boolean physical = PHYSICAL_GIVEN_R63 && com.projectseele.physics.CombatBodyDynamics.active(entity);
        boolean given = state.physical;
        if (!repeat)
        {
            if (given && !physical)
            {
                state.offsets = null;
                state.kickEntry = null;
                state.lastTarget = null;
            }
            state.physical = physical;
        }
        // R65: the arm a punch's own path has (EvaPunchPathR65) is kept continuous by the path: it begins where the
        // hand is and ends where it hangs. Watched here, its quick fold to the chamber and its way back were taken
        // for jumps and spread over 120 ms each: the fist never came to the chamber (off its path by 12 blocks).
        java.util.Set<String> own = EvaPunchPathR65.bones(entity);
        if (!repeat && !given && now - state.lastNanos < STALE_NANOS && !state.last.isEmpty())
        {
            long blend = !key.equals(state.key) ? transitionNanos(state.key, key)
                    : state.offsets == null && popped(model, state, now - state.lastNanos, own) ? POP_NANOS : 0L;
            if (blend > 0)
            {
                boolean kick=entity.getUnitVariant()==0&&!entity.isExperimentalUnit()
                        &&!key.equals(state.key)&&key.contains(":kick:");
                state.kickEntry=kick?new HashMap<>(state.last):null;
                if(kick)blend=Math.max(blend,180_000_000L);
                Map<String, float[]> offsets = new HashMap<>();
                State s = state;
                forEach(model, bone ->
                {
                    float[] prev = s.last.get(bone.getName());
                    if (prev == null || own.contains(bone.getName()))
                    {
                        return;
                    }
                    Quaternionf cur = rotation(bone);
                    Quaternionf before = new Quaternionf().rotationZYX(prev[2], prev[1], prev[0]);
                    Quaternionf delta = new Quaternionf(cur).conjugate().mul(before).normalize();
                    offsets.put(bone.getName(), new float[] {delta.x, delta.y, delta.z, delta.w,
                            prev[3] - bone.getPosX(), prev[4] - bone.getPosY(), prev[5] - bone.getPosZ()});
                });
                state.offsets = offsets;
                // The blend runs from the last frame drawn, not from this one. Started on this frame it
                // drew the old pose a second time: every change of action held one frame, then moved.
                state.blendStart = now - lead(now - state.lastNanos, blend);
                state.blendFrame = now;
                state.blendNanos = blend;
                state.trigger = !key.equals(state.key) ? state.key + "->" + key : "pop";
            }
        }
        Map<String, float[]> raw = null;
        if (state.offsets != null && !repeat)
        {
            Map<String, float[]> captured = new HashMap<>();
            forEach(model, bone -> captured.put(bone.getName(), new float[] {bone.getRotX(), bone.getRotY(), bone.getRotZ(),
                    bone.getPosX(), bone.getPosY(), bone.getPosZ()}));
            raw = captured;
        }
        if (state.offsets != null)
        {
            float t = (now - state.blendStart) / (float) state.blendNanos;
            if (t >= 1)
            {
                state.offsets = null;
                state.kickEntry = null;
            }
            else if(state.kickEntry!=null)blendKickEntry(model,state.kickEntry,t*t*(3-2*t));
            else
            {
                blend(model, state.offsets, 1 - t * t * (3 - 2 * t));
            }
        }
        // Pops were only caught with no blend running, so a target that jumped
        // mid-blend (a combo strike taking over the previous one) reached the
        // screen in one frame. Restart the blend from the last drawn pose.
        if (raw != null && state.kickEntry==null && state.offsets != null && now != state.blendFrame && !given && targetJumped(raw, state, now - state.lastNanos, own))
        {
            Map<String, float[]> offsets = new HashMap<>();
            for (var entry : raw.entrySet())
            {
                float[] prev = state.last.get(entry.getKey()), r = entry.getValue();
                if (prev == null || own.contains(entry.getKey()))
                {
                    continue;
                }
                Quaternionf before = new Quaternionf().rotationZYX(prev[2], prev[1], prev[0]);
                Quaternionf delta = new Quaternionf().rotationZYX(r[2], r[1], r[0]).conjugate().mul(before).normalize();
                offsets.put(entry.getKey(), new float[] {delta.x, delta.y, delta.z, delta.w, prev[3] - r[3], prev[4] - r[4], prev[5] - r[5]});
            }
            long remaining = state.blendStart + state.blendNanos - now;
            state.offsets = offsets;
            state.blendNanos = Math.max(POP_NANOS, remaining);
            state.blendStart = now - lead(now - state.lastNanos, state.blendNanos);
            state.blendFrame = now;
            state.trigger = state.trigger + "+pop";
            // From the new target, back toward the last drawn pose by what is left of the blend.
            Map<String, float[]> target = raw;
            forEach(model, bone ->
            {
                float[] r = target.get(bone.getName());
                if (r == null || !offsets.containsKey(bone.getName()))
                {
                    return;
                }
                bone.setRotX(r[0]);
                bone.setRotY(r[1]);
                bone.setRotZ(r[2]);
                bone.setPosX(r[3]);
                bone.setPosY(r[4]);
                bone.setPosZ(r[5]);
            });
            float t = (now - state.blendStart) / (float) state.blendNanos;
            blend(model, offsets, 1 - t * t * (3 - 2 * t));
        }
        if (!repeat)
        {
            state.lastTarget = state.offsets != null ? raw : null;
        }
        if (DIAG && !state.last.isEmpty())
        {
            if (repeat)
            {
                passMismatch(entity, model, state, rawOwner, partialTick);
            }
            else if (now - state.lastNanos < 100_000_000L)
            {
                diagnose(entity, model, state, rawOwner, partialTick, now);
            }
        }
        if (repeat)
        {
            return;
        }
        State s = state;
        for (String name : DIAG_BONES)
        {
            float[] prev = s.last.get(name);
            GeoBone bone = model.getBone(name).orElse(null);
            if (prev != null && bone != null)
            {
                s.drawnStep.put(name, degrees(rotation(bone), prev));
            }
        }
        forEach(model, bone -> s.last.put(bone.getName(), new float[] {bone.getRotX(), bone.getRotY(), bone.getRotZ(),
                bone.getPosX(), bone.getPosY(), bone.getPosZ()}));
        if (!STAGE_TRACE.isEmpty() && DIAG)
        {
            trace(entity, model, "settled");
            stageTrace(entity, state, now, partialTick);
        }
        state.key = key;
        state.owner = owner;
        state.rawOwner = rawOwner;
        state.stepNanos = now - state.lastNanos;
        state.lastNanos = now;
    }

    /**
     * A pop: a body bone turns far more in one frame than its previous frame
     * predicts.  A held bone: it stays exactly still for a frame between two
     * moving frames (sampled per tick instead of per frame).  Pops are logged
     * as they happen; counts per owner every ten seconds.
     */
    private static void diagnose(EvaUnit01Entity entity, BakedGeoModel model, State state, String rawOwner,
                                 float partialTick, long now)
    {
        if (now - state.diagWindow > 10_000_000_000L)
        {
            if (!state.diagCounts.isEmpty())
            {
                StringBuilder b = new StringBuilder();
                state.diagCounts.forEach((k, v) -> b.append(' ').append(k).append("=frames:").append(v[0])
                        .append("/pops:").append(v[1]).append("/held:").append(v[2]));
                com.projectseele.ProjectSeele.LOGGER.info("POSE DIAG summary eva={}{} skinUploads={} skinDraws={} totals: sharedDraws={} skinnedAhead={} in {} angelSkinned={} angelKept={}", entity.getUnitVariant(), b,
                        RigidCapsuleGpu.posedUploads - state.diagUploads, RigidCapsuleGpu.posedDrawCalls - state.diagDraws,
                        RigidCapsuleGpu.posedSharedDraws, SkinWorkersR66.parts, SkinWorkersR66.rounds, RiggedAngelLayer.skinnedDraws, RiggedAngelLayer.keptDraws);
                state.diagUploads = RigidCapsuleGpu.posedUploads;
                state.diagDraws = RigidCapsuleGpu.posedDrawCalls;
                state.diagCounts.clear();
            }
            state.diagWindow = now;
            state.diagLines = 0;
        }
        int[] counts = state.diagCounts.computeIfAbsent(rawOwner, k -> new int[3]);
        counts[0]++;
        String context = null;
        float worst = 0;
        String worstBone = null;
        float worstPrev = 0;
        boolean held = false;
        String heldBone = null;
        for (String name : DIAG_BONES)
        {
            GeoBone bone = model.getBone(name).orElse(null);
            float[] prev = state.last.get(name);
            if (bone == null || prev == null)
            {
                continue;
            }
            Quaternionf before = new Quaternionf().rotationZYX(prev[2], prev[1], prev[0]);
            float deg = (float) Math.toDegrees(rotation(bone).difference(before, new Quaternionf()).angle());
            if (deg > 180) deg = 360 - deg;
            Float last = state.step.put(name, deg);
            float expected = last == null ? 0 : last;
            if (deg > Math.max(9.0F, expected * 2.5F + 4.0F) && deg - expected > worst)
            {
                worst = deg - expected;
                worstBone = name;
                worstPrev = expected;
            }
            if (deg < 0.01F && expected > 0.6F)
            {
                held = true;
                heldBone = name;
            }
        }
        if (held)
        {
            counts[2]++;
            if (state.diagLines++ < 40)
            {
                com.projectseele.ProjectSeele.LOGGER.info("POSE HELD eva={} bone={} key={} dtMs={}", entity.getUnitVariant(), heldBone,
                        entity.poseTransitionKey(partialTick), String.format("%.1f", (now - state.lastNanos) / 1e6));
            }
        }
        if (worstBone != null)
        {
            counts[1]++;
            if (state.diagLines++ < 40)
            {
                context = "weapon=" + entity.getWeapon() + " crouch=" + entity.isPilotCrouching() + " prone=" + entity.isPilotProne()
                        + " stance=" + String.format("%.2f", entity.rifleStanceLevel(partialTick))
                        + " attack=" + entity.getOrdinaryAttackStage() + " heavy=" + entity.isHeavyMotionActive()
                        + " live=" + entity.hasLiveActionForRender(partialTick) + " key=" + entity.poseTransitionKey(partialTick);
                com.projectseele.ProjectSeele.LOGGER.info("POSE POP eva={} owner={} prevOwner={} bone={} jump={} prevStep={} {} stages:{}",
                        entity.getUnitVariant(), rawOwner, state.rawOwner, worstBone, String.format("%.1f", worst + worstPrev),
                        String.format("%.1f", worstPrev), context, traceDelta(state, worstBone)
                        + (state.offsets == null ? " blend=none" : " blend=" + state.trigger + "@" + String.format("%.2f",
                        (now - state.blendStart) / (float) state.blendNanos)));
            }
        }
    }

    /** Development: record the arm-end bones after one pose graph stage. */
    static void traceBegin(EvaUnit01Entity entity, BakedGeoModel model)
    {
        if (!DIAG)
        {
            return;
        }
        State state = STATES.get(entity);
        if (state == null)
        {
            state = new State();
            STATES.put(entity, state);
        }
        long now = com.projectseele.client.AircraftRenderClockR21.frameNanos();
        if (now != state.traceFrame)
        {
            state.prevTrace = state.trace;
            state.traceFrame = now;
        }
        state.trace = new java.util.ArrayList<>();
        trace(entity, model, "begin");
    }

    /** Development: per traced bone, the pose graph stages that turned it this frame. */
    static String writers(EvaUnit01Entity entity)
    {
        State state = DIAG ? STATES.get(entity) : null;
        if (state == null)
        {
            return "";
        }
        StringBuilder b = new StringBuilder();
        for (int column = 1; column <= TRACE_BONES.length; column++)
        {
            b.append(TRACE_BONES[column - 1]).append(':');
            float[] before = null;
            for (Object[] row : state.trace)
            {
                float[] now = (float[]) row[column];
                if (before != null && now != null
                        && degrees(new Quaternionf().rotationZYX(now[2], now[1], now[0]), before) > .5F)
                {
                    b.append(row[0]).append(',');
                }
                if (now != null)
                {
                    before = now;
                }
            }
            b.append(';');
        }
        return b.toString();
    }

    static void trace(EvaUnit01Entity entity, BakedGeoModel model, String stage)
    {
        if (!DIAG)
        {
            return;
        }
        State state = STATES.get(entity);
        if (state == null)
        {
            return;
        }
        Object[] row = new Object[TRACE_BONES.length + 1];
        row[0] = stage;
        for (int i = 0; i < TRACE_BONES.length; i++)
        {
            GeoBone bone = model.getBone(TRACE_BONES[i]).orElse(null);
            row[i + 1] = bone == null ? null : new float[] {bone.getRotX(), bone.getRotY(), bone.getRotZ(),
                    bone.getPosX(), bone.getPosY(), bone.getPosZ()};
        }
        state.trace.add(row);
    }

    private static final String[] TRACE_BONES = {"hand_l", "hand_r", "forearm_l", "forearm_r", "arm_l", "arm_r", "cannon", "torso_upper",
            "torso_lower", "leg_l", "leg_r", "shin_l", "shin_r", "foot_l", "foot_r", "root", "neck", "head", "clavicle_l", "clavicle_r"};

    /** Development: every frame, every stage's traced bones (-Dprojectseele.stageTrace=file). */
    private static final String STAGE_TRACE = System.getProperty("projectseele.stageTrace", "");
    private static java.io.PrintWriter stageOut;

    private static final StringBuilder EXTRA = new StringBuilder();

    /** Development: a labelled diagnostic row for this frame's stage trace. */
    static void extra(String row)
    {
        if (!STAGE_TRACE.isEmpty() && DIAG)
        {
            EXTRA.append("X ").append(row).append(System.lineSeparator());
        }
    }

    private static void stageTrace(EvaUnit01Entity entity, State state, long now, float partialTick)
    {
        try
        {
            if (stageOut == null)
            {
                stageOut = new java.io.PrintWriter(java.nio.file.Files.newBufferedWriter(java.nio.file.Path.of(STAGE_TRACE)));
                stageOut.println("bones " + String.join(" ", TRACE_BONES));
            }
            var origin = entity.getPosition(partialTick);
            StringBuilder b = new StringBuilder();
            b.append("F ").append(now).append(' ').append(entity.getUnitVariant()).append(' ').append(entity.level().getGameTime())
                    .append(' ').append(String.format(java.util.Locale.ROOT, "%.4f %.5f %.5f %.5f %.3f", partialTick, origin.x, origin.y, origin.z,
                            net.minecraft.util.Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot)))
                    .append(' ').append(entity.poseTransitionKey(partialTick).replace(' ', '_')).append(System.lineSeparator());
            for (Object[] row : state.trace)
            {
                b.append("S ").append(row[0]);
                for (int i = 1; i < row.length; i++)
                {
                    float[] v = (float[]) row[i];
                    if (v == null)
                    {
                        b.append(" n n n n n n");
                        continue;
                    }
                    for (float f : v)
                    {
                        b.append(' ').append(String.format(java.util.Locale.ROOT, "%.5f", f));
                    }
                }
                b.append(System.lineSeparator());
            }
            b.append(EXTRA);
            EXTRA.setLength(0);
            stageOut.print(b);
            stageOut.flush();
        }
        catch (Exception e)
        {
            com.projectseele.ProjectSeele.LOGGER.warn("stage trace failed", e);
        }
    }

    /** Per stage, how far the popped bone moved since the same stage last frame. */
    private static String traceDelta(State state, String boneName)
    {
        int column = java.util.Arrays.asList(TRACE_BONES).indexOf(boneName) + 1;
        if (column <= 0)
        {
            return "";
        }
        StringBuilder b = new StringBuilder();
        for (Object[] row : state.trace)
        {
            Object[] before = null;
            for (Object[] candidate : state.prevTrace)
            {
                if (candidate[0].equals(row[0]))
                {
                    before = candidate;
                }
            }
            if (before == null || row[column] == null || before[column] == null)
            {
                b.append(' ').append(row[0]).append("=new");
                continue;
            }
            float[] now = (float[]) row[column];
            b.append(' ').append(row[0]).append('=').append(String.format("%.1f",
                    degrees(new Quaternionf().rotationZYX(now[2], now[1], now[0]), (float[]) before[column])));
        }
        return b.toString();
    }

    /** Development: a second render pass of one frame posing a body bone differently from the first. */
    private static void passMismatch(EvaUnit01Entity entity, BakedGeoModel model, State state, String rawOwner, float partialTick)
    {
        for (String name : DIAG_BONES)
        {
            float[] prev = state.last.get(name);
            GeoBone bone = model.getBone(name).orElse(null);
            if (prev == null || bone == null)
            {
                continue;
            }
            float deg = degrees(rotation(bone), prev);
            if (deg > 2.0F && state.diagLines++ < 40)
            {
                com.projectseele.ProjectSeele.LOGGER.info("POSE PASS MISMATCH eva={} owner={} bone={} deg={} key={}",
                        entity.getUnitVariant(), rawOwner, name, String.format("%.1f", deg), entity.poseTransitionKey(partialTick));
            }
        }
    }

    /**
     * R66: the layers that pose the arms after the blend above (the arms kept out of a wall, the release from the
     * rack, the hold on the shaft wall, the lance drawn and held, the climbing hands) were outside every blend. One
     * of them starting or stopping changed the arms within one frame: a Unit standing at a wall with its rifle
     * drawn in, told to lie down, had its left forearm turned 107 degrees and its upper arm 69 in the frame the
     * wall layer stopped (transition tour, tick 941, 30 frames a second; the frames beside it turned 1 degree).
     * Here each arm bone's turn since the blend (what those layers added this frame) is kept, and in the frame the
     * set of layers at work changes, what they added the frame before is carried over and let go over LATE_NANOS.
     * So it is where the same layers throw an arm LATE_POP or more in a frame, except in a blow: a blow stopped by
     * a wall still stops in its frame.
     * A throw that comes while one is still being let go is laid over what is left of that one.
     * -Dprojectseele.lateBlendR66=false: as before.
     * @param writers the layers at work this frame, a bit each
     * @return whether a bone was turned here
     */
    static boolean settleLate(EvaUnit01Entity entity, BakedGeoModel model, int writers)
    {
        State state = LATE ? STATES.get(entity) : null;
        if (state == null || state.last.isEmpty())
        {
            return false;
        }
        long now = com.projectseele.client.AircraftRenderClockR21.frameNanos();
        boolean repeat = now == state.lateNanos;
        if (!repeat)
        {
            Map<String, float[]> added = new HashMap<>();
            for (String name : LATE_BONES)
            {
                GeoBone bone = model.getBone(name).orElse(null);
                float[] base = state.last.get(name);
                if (bone == null || base == null)
                {
                    continue;
                }
                Quaternionf turn = new Quaternionf().rotationZYX(base[2], base[1], base[0]).conjugate().mul(rotation(bone)).normalize();
                added.put(name, new float[] {turn.x, turn.y, turn.z, turn.w});
            }
            boolean follows = state.lateAdded != null && now - state.lateNanos < STALE_NANOS;
            // The layers at work unchanged: one of them may still throw an arm (rising from the ground beside a
            // wall, a hand came into the wall and was drawn in to the belly at once, the forearm 112 degrees in
            // the frame). Taken for a jump like any other, but not in a blow, which a wall stops where it meets it.
            String[] parts = state.key.split("\\|", 2);
            boolean changed = writers != state.lateWriters, blow = parts.length > 1 && strike(parts[1]);
            if (follows && !state.physical && (changed || !blow))
            {
                Map<String, float[]> offsets = new HashMap<>();
                float most = 0;
                // A blend still running: what is left of it is kept under the new one. (A second throw inside the
                // 180 ms of the first went through whole: rising beside the wall, the upper arm 89 degrees in a frame,
                // two ticks after the first throw had been taken up.)
                float left = 0;
                if (state.lateOffsets != null)
                {
                    float u = (now - state.lateStart) / (float) LATE_NANOS;
                    left = u >= 1 ? 0 : 1 - u * u * (3 - 2 * u);
                }
                for (var entry : added.entrySet())
                {
                    float[] was = state.lateAdded.get(entry.getKey()), is = entry.getValue();
                    if (was == null)
                    {
                        continue;
                    }
                    // The bone stands at settled * is; turned on by this it stands at settled * was.
                    Quaternionf delta = new Quaternionf(is[0], is[1], is[2], is[3]).conjugate().mul(new Quaternionf(was[0], was[1], was[2], was[3])).normalize();
                    float degrees = (float) Math.toDegrees(delta.angle());
                    most = Math.max(most, degrees > 180 ? 360 - degrees : degrees);
                    float[] old = left > 0 ? state.lateOffsets.get(entry.getKey()) : null;
                    if (old != null)
                    {
                        delta.mul(new Quaternionf().slerp(new Quaternionf(old[0], old[1], old[2], old[3]), left)).normalize();
                    }
                    offsets.put(entry.getKey(), new float[] {delta.x, delta.y, delta.z, delta.w, 0, 0, 0});
                }
                if (most > (changed ? LATE_LEAST : LATE_POP * Math.max(1.0F, (now - state.lateNanos) / (float) FRAME_NANOS)))
                {
                    state.lateOffsets = offsets;
                    state.lateStart = now - lead(now - state.lateNanos, LATE_NANOS);
                    if (DIAG)
                    {
                        com.projectseele.ProjectSeele.LOGGER.info("POSE LATE eva={} layers {} -> {} most {} key={}", entity.getUnitVariant(),
                                state.lateWriters, writers, String.format("%.1f", most), state.key);
                    }
                }
            }
            state.lateAdded = added;
            state.lateWriters = writers;
            state.lateNanos = now;
        }
        if (state.lateOffsets == null)
        {
            return false;
        }
        float t = (now - state.lateStart) / (float) LATE_NANOS;
        if (t >= 1)
        {
            state.lateOffsets = null;
            return false;
        }
        Quaternionf identity = new Quaternionf();
        float w = 1 - t * t * (3 - 2 * t);
        for (var entry : state.lateOffsets.entrySet())
        {
            GeoBone bone = model.getBone(entry.getKey()).orElse(null);
            if (bone == null)
            {
                continue;
            }
            float[] o = entry.getValue();
            Vector3f euler = QuaternionChannels.euler(rotation(bone).mul(new Quaternionf(identity).slerp(new Quaternionf(o[0], o[1], o[2], o[3]), w)));
            bone.setRotX(euler.x);
            bone.setRotY(euler.y);
            bone.setRotZ(euler.z);
        }
        return true;
    }

    private static final boolean LATE = !"false".equals(System.getProperty("projectseele.lateBlendR66"));
    private static final String[] LATE_BONES = {"clavicle_l", "clavicle_r", "arm_l", "arm_r", "forearm_l", "forearm_r", "hand_l", "hand_r"};
    /** How long what a late layer added is let go over, and the least turn (degrees) worth doing it for. */
    private static final long LATE_NANOS = 180_000_000L;
    private static final float LATE_LEAST = 4.0F;
    /** With the same layers at work: what they add turning this far in a sixtieth of a second is a jump (degrees). */
    private static final float LATE_POP = 30.0F;

    /** Blend length for a change of pose key "owner|weapon:pose[:...]". */
    /** How far before this frame a blend starts: the time since the last frame, and no more than a third of the blend. */
    private static long lead(long sinceLast, long blend)
    {
        return Math.max(0L, Math.min(sinceLast, blend / 3));
    }

    /** Draw each bone its share {@code w} of the way back from the pose it holds to the pose the blend left. */
    private static void blend(BakedGeoModel model, Map<String, float[]> offsets, float w)
    {
        Quaternionf identity = new Quaternionf();
        forEach(model, bone ->
        {
            float[] o = offsets.get(bone.getName());
            if (o == null)
            {
                return;
            }
            Quaternionf delta = new Quaternionf(o[0], o[1], o[2], o[3]);
            Quaternionf q = rotation(bone).mul(new Quaternionf(identity).slerp(delta, w));
            // JOML 1.10.5 getEulerAnglesZYX does not invert rotationZYX (up to 75
            // degrees off); the project's channel conversion does.
            Vector3f euler = QuaternionChannels.euler(q);
            bone.setRotX(euler.x);
            bone.setRotY(euler.y);
            bone.setRotZ(euler.z);
            bone.setPosX(bone.getPosX() + o[4] * w);
            bone.setPosY(bone.getPosY() + o[5] * w);
            bone.setPosZ(bone.getPosZ() + o[6] * w);
        });
    }

    private static long transitionNanos(String from, String to)
    {
        String[] a = from.split("\\|", 2), b = to.split("\\|", 2);
        if (a.length < 2 || b.length < 2 || !a[0].equals(b[0]))
        {
            return OWNER_NANOS;
        }
        String oldPose = a[1], newPose = b[1];
        if (oldPose.equals("firstbattle") || newPose.equals("firstbattle"))
        {
            return 300_000_000L;
        }
        String oldWeapon = oldPose.split(":", 2)[0], newWeapon = newPose.split(":", 2)[0];
        if (!oldWeapon.equals(newWeapon))
        {
            return 250_000_000L;
        }
        if (strike(newPose))
        {
            return 90_000_000L;
        }
        if (strike(oldPose))
        {
            return 160_000_000L;
        }
        if (newPose.contains("prone") != oldPose.contains("prone") || newPose.contains("crouch") != oldPose.contains("crouch")
                || newPose.contains("airborne") != oldPose.contains("airborne"))
        {
            return 200_000_000L;
        }
        return 150_000_000L;
    }

    /** Interpolate to the current kick sample. An offset from its first sample follows every later
     * turn at full speed, even when the entry blend had barely begun. */
    private static void blendKickEntry(BakedGeoModel model,Map<String,float[]> previous,float weight)
    {
        forEach(model,bone->{
            float[] p=previous.get(bone.getName());
            if(p==null)return;
            var q=new Quaternionf().rotationZYX(p[2],p[1],p[0]).slerp(rotation(bone),weight);
            var angles=QuaternionChannels.euler(q);
            bone.setRotX(angles.x);bone.setRotY(angles.y);bone.setRotZ(angles.z);
            bone.setPosX(p[3]+(bone.getPosX()-p[3])*weight);
            bone.setPosY(p[4]+(bone.getPosY()-p[4])*weight);
            bone.setPosZ(p[5]+(bone.getPosZ()-p[5])*weight);
        });
    }

    private static boolean strike(String pose)
    {
        return pose.contains(":ordinary") || pose.contains(":kick") || pose.contains(":knife") || pose.contains(":smash")
                || pose.contains(":melee");
    }

    /** A body bone turned far more since the last drawn frame than that frame's own motion predicts. */
    private static boolean popped(BakedGeoModel model, State state, long elapsed, java.util.Set<String> own)
    {
        // A whole pose can be swapped without any one bone turning that far. Standing beside an
        // Angel, the full guard stance replaced the walking legs in the frame the gait blend
        // reached nought: no key changed, no bone turned fifty degrees, and the body dropped five
        // blocks, stepped back five and turned 37 degrees at once. The root's offset is watched too.
        float[] before = state.last.get("root");
        GeoBone base = model.getBone("root").orElse(null);
        if (before != null && base != null)
        {
            float x = base.getPosX() - before[3], y = base.getPosY() - before[4], z = base.getPosZ() - before[5];
            if (Math.sqrt(x * x + y * y + z * z) > POP_PIXELS * Math.max(1.0F, elapsed / (float) FRAME_NANOS))
            {
                return true;
            }
        }
        float limit = POP_DEGREES * Math.max(1.0F, elapsed / (float) FRAME_NANOS);
        float stretch = Math.max(1.0F, elapsed / (float) Math.max(1L, state.stepNanos));
        for (String name : DIAG_BONES)
        {
            float[] prev = state.last.get(name);
            GeoBone bone = model.getBone(name).orElse(null);
            if (prev == null || bone == null || own.contains(name))
            {
                continue;
            }
            float deg = degrees(rotation(bone), prev);
            float expected = state.drawnStep.getOrDefault(name, 0.0F) * stretch;
            if (deg > limit && deg > expected * 3.0F + 8.0F)
            {
                return true;
            }
        }
        return false;
    }

    /**
     * Mid-blend the drawn pose trails a moving target by design, so only the
     * target's own step can say it jumped. Measured against the drawn pose a
     * fast stride restarted the blend every frame, which held the body still
     * until the dash ended.
     */
    private static boolean targetJumped(Map<String, float[]> target, State state, long elapsed, java.util.Set<String> own)
    {
        Map<String, float[]> before = state.lastTarget;
        if (before == null)
        {
            return false;
        }
        float limit = POP_DEGREES * Math.max(1.0F, elapsed / (float) FRAME_NANOS);
        for (String name : DIAG_BONES)
        {
            float[] was = before.get(name), is = target.get(name);
            if (was != null && is != null && !own.contains(name) && degrees(new Quaternionf().rotationZYX(is[2], is[1], is[0]), was) > limit)
            {
                return true;
            }
        }
        return false;
    }

    private static float degrees(Quaternionf current, float[] prev)
    {
        Quaternionf before = new Quaternionf().rotationZYX(prev[2], prev[1], prev[0]);
        float deg = (float) Math.toDegrees(current.difference(before, new Quaternionf()).angle());
        return deg > 180 ? 360 - deg : deg;
    }

    private static Quaternionf rotation(GeoBone bone)
    {
        return new Quaternionf().rotationZYX(bone.getRotZ(), bone.getRotY(), bone.getRotX());
    }

    private static void forEach(BakedGeoModel model, java.util.function.Consumer<GeoBone> action)
    {
        for (GeoBone bone : model.topLevelBones())
        {
            walk(bone, action);
        }
    }

    private static void walk(GeoBone bone, java.util.function.Consumer<GeoBone> action)
    {
        action.accept(bone);
        for (GeoBone child : bone.getChildBones())
        {
            walk(child, action);
        }
    }
}
