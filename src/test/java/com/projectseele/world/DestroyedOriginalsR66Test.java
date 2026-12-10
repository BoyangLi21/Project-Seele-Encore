package com.projectseele.world;

import com.projectseele.event.TvCampaignDirector;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.UUID;

/**
 * R66 (owner 2026-12-02): after the Yashima operation Unit-00, Unit-01, Rei and Unit-00's plug had no entity left in the
 * save; /seele eva reset answered "not loaded" and the ended mission waited on Ramiel for good. A recorded loss brings
 * the same original back in its bay or at standby; an unloaded actor is never replaced; a gone target closes the mission.
 */
public final class DestroyedOriginalsR66Test
{
    private static int checked;
    private static void that(boolean ok, String message) { if (!ok) throw new AssertionError(message); checked++; }
    private static String read(String path) throws Exception
    { return Files.readString(Path.of("src/main/java/com/projectseele/" + path), StandardCharsets.UTF_8); }

    public static void main(String[] args) throws Exception
    {
        // The ledger: the owner's three lost Units and pilot, written and read back.
        var data = new DestroyedOriginalsR66();
        UUID eva00 = UUID.fromString("fbe61635-4d0e-42e7-b3d4-f08cf2061f74"), rei = UUID.fromString("142b7a38-691b-403d-8bee-183ac9f44862");
        UUID eva01 = UUID.fromString("66519c87-962b-4877-b553-f85cd3360a12");
        data.put(eva00, new DestroyedOriginalsR66.Loss(DestroyedOriginalsR66.EVA, 0, new BlockPos(-1192, 177, -1385), 9444000L, "KILLED"));
        data.put(rei, new DestroyedOriginalsR66.Loss(DestroyedOriginalsR66.PILOT, 0, new BlockPos(-1192, 177, -1385), 9444000L, "seed: absent from the save"));
        data.put(eva01, new DestroyedOriginalsR66.Loss(DestroyedOriginalsR66.EVA, 1, BlockPos.ZERO, 9444000L, "DISCARDED"));
        var round = DestroyedOriginalsR66.load(data.save(new CompoundTag()));
        that(round.losses().equals(data.losses()), "losses survive a save");
        that(round.losses().get(rei).kind().equals(DestroyedOriginalsR66.PILOT) && round.losses().get(eva01).variant() == 1, "kind and unit kept");
        round.remove(eva00);
        that(!round.losses().containsKey(eva00) && round.losses().size() == 2, "a rebuilt original leaves the ledger");

        // The reset keeps asking while a destroyed original's bay, standby or carrier frame loads.
        that(DestroyedOriginalsR66.loading(DestroyedOriginalsR66.LOADING_REFUSAL), "the loading refusal is recognised");
        that(UnitWhereaboutsR66.notLoaded(DestroyedOriginalsR66.LOADING_REFUSAL), "and the reset's retry loop treats it as a loading matter");
        that(!DestroyedOriginalsR66.loading("原机体或驾驶员未加载"), "an unloaded original is not a rebuild");

        // An ended mission closes once its target has been absent from its loaded last place for twenty seconds.
        var absent = new HashMap<String, Integer>();
        for (int i = 1; i < TvCampaignDirector.CANCEL_ABSENT_CHECKS_R66; i++)
            that(!TvCampaignDirector.targetGoneR66(true, absent, "geofront"), "not yet after " + i + " checks");
        that(!TvCampaignDirector.targetGoneR66(false, absent, "geofront") && absent.isEmpty(), "an unloaded last place starts the count again");
        for (int i = 1; i < TvCampaignDirector.CANCEL_ABSENT_CHECKS_R66; i++) TvCampaignDirector.targetGoneR66(true, absent, "geofront");
        that(TvCampaignDirector.targetGoneR66(true, absent, "geofront"), "gone after " + TvCampaignDirector.CANCEL_ABSENT_CHECKS_R66 + " checks");

        // Wiring: a recorded loss neither holds the restart nor commissioning, the reset rebuilds first, and losses get recorded.
        String install = read("world/NervRootAssemblyInstallationR52.java");
        that(install.contains("!EntryPlugDisposalR31.destroyed(level,actor.getKey())&&!DestroyedOriginalsR66.destroyed(level,actor.getKey()))return heldResultR52"),
                "a restart does not wait for an original whose loss is on record");
        String owner = read("world/NervAssemblyOwnerR52.java");
        that(owner.contains("instanceof EvaUnit01Entity)&&!evaLostR66(level,p))return commissioningHoldR52(\"unit_\"+p.variant()+\"/original_eva\""), "commissioning skips a lost Unit");
        that(owner.split("evaLostR66\\(level,p\\)&&!commissionOriginalCarrierR52").length == 3, "both carrier commissioning paths skip a lost Unit");
        int rebuild = owner.indexOf("if(p!=null)restoreDestroyedOriginalsR66(l,p);"), refusal = owner.indexOf("throw new IllegalStateException(\"原机体或驾驶员未加载\")");
        that(rebuild > 0 && rebuild < refusal, "the reset rebuilds destroyed originals before refusing an absent one");
        that(owner.contains("{return !(l.getEntity(p.eva()) instanceof EvaUnit01Entity)&&DestroyedOriginalsR66.destroyed(l,p.eva());}")
                && owner.contains("person=l.getEntity(p.npc())==null&&DestroyedOriginalsR66.destroyed(l,p.npc())"), "only an absent original with a recorded loss is rebuilt");
        String unit = read("entity/EvaUnit01Entity.java");
        that(unit.contains("protected void tickDeath()") && unit.contains("!this.operatorKillR66&&com.projectseele.world.DestroyedOriginalsR66.canonicalUnit(this)"),
                "a canonical Unit at zero health stays a wreck unless an operator killed it");
        that(unit.contains("com.projectseele.world.DestroyedOriginalsR66.removed(this,reason);"), "a removed Unit is recorded");
        that(read("entity/EntryPlugCarrierEntity.java").contains("DestroyedOriginalsR66.removed(this,reason)")
                && read("entity/TrainingPilotEntity.java").contains("DestroyedOriginalsR66.removed(this,reason)"), "a removed plug or pilot is recorded");
        that(read("world/EvaMaintenanceResetR53.java").contains("DestroyedOriginalsR66.loading(refusal)"), "the reset waits for a rebuild's chunks");
        System.out.println("R66 destroyed originals (" + checked + " checks) passed");
    }
}
