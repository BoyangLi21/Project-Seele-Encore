package com.projectseele.entity;

import com.projectseele.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Immobile, invulnerable Terminal Dogma specimen and local mesh anchor. */
public class LilithEntity extends PathfinderMob implements GeoEntity
{
    private static final net.minecraft.network.syncher.EntityDataAccessor<Float> CONTAINMENT_SCALE=net.minecraft.network.syncher.SynchedEntityData.defineId(LilithEntity.class,net.minecraft.network.syncher.EntityDataSerializers.FLOAT);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> SPEAR_SHOWN=net.minecraft.network.syncher.SynchedEntityData.defineId(LilithEntity.class,net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);
    /** How the sealing spear is shown: "auto" follows the TV story (taken in episode 22, chapter "arael"),
     *  "present" and "removed" fix it for reviews and custom maps. Drawing the spear sets "removed". */
    public static final java.util.List<String> SPEAR_MODES=LilithSpearR66.MODES;
    private static final String SPEAR_TAKEN_CHAPTER="arael";
    private String spearMode="auto";
    @Override protected void defineSynchedData(){super.defineSynchedData();this.entityData.define(CONTAINMENT_SCALE,1F);this.entityData.define(SPEAR_SHOWN,true);}
    public boolean isSpearShown(){return this.entityData.get(SPEAR_SHOWN);}
    public String getSpearMode(){return spearMode;}
    public void setSpearMode(String mode){spearMode=LilithSpearR66.readMode(mode);refreshSpear();}
    private void refreshSpear()
    {
        boolean shown=LilithSpearR66.shown(spearMode,this::spearTakenInStory);
        if(shown!=isSpearShown())this.entityData.set(SPEAR_SHOWN,shown);
    }
    private boolean spearTakenInStory()
    {
        if(!(this.level() instanceof net.minecraft.server.level.ServerLevel level))return false;
        var campaign=com.projectseele.world.TvCampaignSavedData.peek(level.getServer().overworld());
        return campaign!=null&&campaign.completed.contains(SPEAR_TAKEN_CHAPTER);
    }
    public float getContainmentScale(){return this.entityData.get(CONTAINMENT_SCALE);}
    public void setContainmentScale(float value){this.entityData.set(CONTAINMENT_SCALE,net.minecraft.util.Mth.clamp(value,.5F,2F));}
    @Override public void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag){super.addAdditionalSaveData(tag);tag.putFloat("ContainmentScale",getContainmentScale());tag.putString("SpearMode",spearMode);}
    @Override public void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag){super.readAdditionalSaveData(tag);setContainmentScale(tag.contains("ContainmentScale")?tag.getFloat("ContainmentScale"):1F);spearMode=LilithSpearR66.readMode(tag.getString("SpearMode"));}

    /** Server: whether the spear is there to draw, after re-reading the story flag. */
    public boolean canDrawSpear()
    {
        if (this.level().isClientSide)
        {
            return false;
        }
        this.refreshSpear();
        return this.isSpearShown();
    }

    /** Draws the spear: the saved mode becomes "removed", which hides it on every client. */
    public boolean drawSpear()
    {
        if (!this.canDrawSpear())
        {
            return false;
        }
        // A stray second specimen must not keep a drawable copy of the same spear.
        for (LilithEntity specimen : this.level().getEntitiesOfClass(LilithEntity.class,
                this.getBoundingBox().inflate(LilithSpearR66.SEARCH_RADIUS)))
        {
            specimen.setSpearMode(LilithSpearR66.WITHDRAWN);
        }
        return true;
    }

    /** A player draws the spear and carries the Lance of Longinus away. */
    public boolean drawSpear(Player player)
    {
        if (player.isSpectator() || !player.isAlive() || !this.drawSpear())
        {
            return false;
        }
        ItemStack lance = new ItemStack(ModItems.LANCE_OF_LONGINUS.get());
        if (!player.getInventory().add(lance)) player.drop(lance, false);
        player.displayClientMessage(Component.translatable("message.projectseele.lilith.spear_drawn"), true);
        return true;
    }

    /** The specimen whose shown spear passes through or beside a piloted EVA's hull. */
    @org.jetbrains.annotations.Nullable
    public static LilithEntity spearNearEva(Level level, EvaUnit01Entity eva)
    {
        net.minecraft.world.phys.AABB hull = eva.getBoundingBox();
        for (LilithEntity lilith : level.getEntitiesOfClass(LilithEntity.class,
                hull.inflate(LilithSpearR66.SEARCH_RADIUS)))
        {
            // About the stance its butt is taken from, up the ramp from under the shaft, no hull is near it.
            if (lilith.isSpearShown() && (EvaLanceDrawR66.about(eva, lilith) || LilithSpearR66.hullReaches(
                    hull.minX - lilith.getX(), hull.minY - lilith.getY(), hull.minZ - lilith.getZ(),
                    hull.maxX - lilith.getX(), hull.maxY - lilith.getY(), hull.maxZ - lilith.getZ(),
                    lilith.getContainmentScale())))
            {
                return lilith;
            }
        }
        return null;
    }

    /** Episode 22 has Unit-00 draw the spear here. The unit, not the pilot, takes the lance. */
    public static boolean drawSpearWithEva(net.minecraft.server.level.ServerPlayer pilot, EvaUnit01Entity eva)
    {
        LilithEntity lilith = spearNearEva(eva.level(), eva);
        if (lilith == null || eva.isNervLogisticsLocked() || !lilith.canDrawSpear())
        {
            return false;
        }
        if (EvaLanceDrawR66.stance(lilith) != null)
        {
            // The unit draws it in an action of 5.6 seconds (EvaLanceDrawR66), which takes the lance and her spear
            // as its hand closes on the butt; away from where that action stands, the pilot is told where.
            if (EvaLanceDrawR66.begin(eva, lilith)) return true;
            String hint = EvaLanceDrawR66.active(eva) ? null : EvaLanceDrawR66.hint(eva, lilith);
            if (hint != null) pilot.displayClientMessage(Component.translatable(hint), true);
            return hint != null;
        }
        if (!eva.installLonginusFromLilithR66())
        {
            return false;
        }
        lilith.drawSpear();
        pilot.displayClientMessage(Component.translatable("message.projectseele.lilith.spear_drawn_eva"), true);
        return true;
    }

    /**
     * Distance along the player's view to the shown spear, or -1; blocks in between hide it. The shaft
     * runs far outside the 1x1 hitbox, so ClientForgeEvents and ServerboundLilithSpearR66 both use this.
     */
    public double spearHitDistance(Player player, double reach, double slack)
    {
        if (!this.isSpearShown())
        {
            return -1;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        double distance = LilithSpearR66.rayHit(eye.x - this.getX(), eye.y - this.getY(), eye.z - this.getZ(),
                look.x, look.y, look.z, this.getContainmentScale(), reach, slack);
        if (distance < 0)
        {
            return -1;
        }
        Vec3 point = eye.add(look.scale(distance));
        BlockHitResult wall = this.level().clip(new ClipContext(eye, point,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return wall.getType() == HitResult.Type.MISS
                || wall.getLocation().distanceToSqr(point) <= 1.5D * 1.5D ? distance : -1;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand)
    {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !this.isSpearShown())
        {
            return InteractionResult.PASS;
        }
        if (!this.level().isClientSide)
        {
            this.drawSpear(player);
        }
        return InteractionResult.sidedSuccess(this.level().isClientSide);
    }
    private final AnimatableInstanceCache geoCache =
            GeckoLibUtil.createInstanceCache(this);

    public LilithEntity(EntityType<? extends LilithEntity> type, Level level)
    {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes()
    {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 1000.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D);
    }

    @Override
    protected void registerGoals()
    {
        // Lilith is an architectural containment specimen, not an AI actor.
    }

    @Override
    public void tick()
    {
        super.tick();
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setDeltaMovement(Vec3.ZERO);
        this.fallDistance = 0.0F;
        // The imported south-wall mesh faces arrivals at zero yaw.
        this.setYRot(0.0F);
        this.yBodyRot = 0.0F;
        this.yHeadRot = 0.0F;
        if (!this.level().isClientSide && this.tickCount % 40 == 0)
        {
            refreshSpear();
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount)
    {
        return false;
    }

    @Override
    public boolean isPushable()
    {
        return false;
    }

    @Override
    public boolean canBeCollidedWith()
    {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer)
    {
        return false;
    }

    @Override
    public void registerControllers(
            AnimatableManager.ControllerRegistrar controllers)
    {
        // The reviewed model is intentionally static on the crucifix.
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache()
    {
        return this.geoCache;
    }
}
