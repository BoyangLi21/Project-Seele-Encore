package com.projectseele.entity;

import com.projectseele.registry.ModBlocks;
import com.projectseele.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A patient rests on a mattress while remaining awake. The mount is the bed's occupancy record. */
public final class ClinicalRestEntity extends NervCommandSeatEntity {
    public ClinicalRestEntity(EntityType<? extends ClinicalRestEntity> type, Level level) {
        super(type, level);
    }

    public static InteractionResult lieDown(Level level, Player patient, BlockPos clicked, BlockState state) {
        Direction headward = state.getValue(BedBlock.FACING);
        BlockPos head = state.getValue(BedBlock.PART) == BedPart.HEAD ? clicked : clicked.relative(headward);
        BlockState pillow = level.getBlockState(head);
        if (!pillow.is(ModBlocks.CLINICAL_BED.get()) || pillow.getValue(BedBlock.PART) != BedPart.HEAD)
            return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (patient.isPassenger() || patient.isSleeping() || patient.getForcedPose() != null)
            return InteractionResult.CONSUME;
        if (!level.getEntitiesOfClass(ClinicalRestEntity.class, new AABB(head).inflate(1),
                rest -> rest.blockPosition().equals(head) && rest.isVehicle()).isEmpty()) {
            patient.displayClientMessage(Component.translatable("block.minecraft.bed.occupied"), true);
            return InteractionResult.CONSUME;
        }
        ClinicalRestEntity rest = ModEntities.CLINICAL_REST.get().create(level);
        if (rest == null) return InteractionResult.FAIL;
        double surface = pillow.getCollisionShape(level, head).max(Direction.Axis.Y);
        rest.moveTo(head.getX() + 0.5 + 0.15 * headward.getStepX(), head.getY() + surface + 0.04,
                head.getZ() + 0.5 + 0.15 * headward.getStepZ(), headward.toYRot(), 0);
        if (!level.addFreshEntity(rest)) return InteractionResult.FAIL;
        if (!patient.startRiding(rest, true)) {
            rest.discard();
            return InteractionResult.FAIL;
        }
        return InteractionResult.CONSUME;
    }

    public Direction headward() {
        BlockState bed = level().getBlockState(blockPosition());
        return bed.is(ModBlocks.CLINICAL_BED.get()) ? bed.getValue(BedBlock.FACING) : getDirection();
    }

    @Override public void tick() {
        super.tick();
        if (!level().isClientSide && tickCount > 5
                && (!isVehicle() || !level().getBlockState(blockPosition()).is(ModBlocks.CLINICAL_BED.get()))) {
            ejectPassengers();
            discard();
        }
    }

    @Override public boolean shouldRiderSit() { return false; }

    @Override protected void positionRider(Entity rider, MoveFunction move) {
        if (rider instanceof Player patient && hasPassenger(patient)) {
            // The visual pose is independent of Minecraft's sleeping position, timer, spawn and screen.
            patient.setForcedPose(Pose.SLEEPING);
            if (!patient.hasPose(Pose.SLEEPING)) patient.setPose(Pose.SLEEPING);
        }
        super.positionRider(rider, move);
    }

    @Override protected void removePassenger(Entity rider) {
        super.removePassenger(rider);
        if (rider instanceof Player patient && patient.getForcedPose() == Pose.SLEEPING) {
            patient.setForcedPose(null);
            patient.setPose(Pose.STANDING);
        }
    }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity rider) {
        BlockPos head = blockPosition();
        Direction towardHead = headward();
        Direction side = towardHead.getCounterClockWise();
        BlockPos foot = head.relative(towardHead.getOpposite());
        for (BlockPos cell : new BlockPos[]{head.relative(side),head.relative(side.getOpposite()),
                foot.relative(side),foot.relative(side.getOpposite()),foot.relative(towardHead.getOpposite()),head.relative(towardHead)}) {
            Vec3 feet = DismountHelper.findSafeDismountLocation(rider.getType(), level(), cell, true);
            if (feet != null && Math.abs(feet.y - head.getY()) < 0.125
                    && level().noCollision(rider, rider.getDimensions(Pose.STANDING).makeBoundingBox(feet))) return feet;
        }
        return position().add(0, 0.08, 0);
    }
}
