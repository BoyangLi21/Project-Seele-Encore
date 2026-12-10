package com.projectseele.item;

import com.projectseele.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.gameevent.GameEvent;

/** Puts Misato's Alpine on the clicked block, facing the way the player looks. */
public final class MisatoCarItemR66 extends Item
{
    public MisatoCarItemR66(Properties properties)
    {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context)
    {
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        var player = context.getPlayer();
        if (ModEntities.MISATO_CAR_R66 == null)
        {
            if (player != null) player.displayClientMessage(Component.translatable("message.projectseele.misato_car_needs_sbw"), true);
            return InteractionResult.FAIL;
        }
        BlockPos at = context.getClickedPos().relative(context.getClickedFace());
        Entity car = ModEntities.MISATO_CAR_R66.get().create(level);
        if (car == null) return InteractionResult.FAIL;
        float yaw = player == null ? 0 : player.getYRot();
        car.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
        if (!level.noCollision(car, car.getBoundingBox()))
        {
            if (player != null) player.displayClientMessage(Component.translatable("message.projectseele.misato_car_no_room"), true);
            return InteractionResult.FAIL;
        }
        com.projectseele.entity.MisatoCarR66.charge(car);
        level.addFreshEntity(car);
        level.gameEvent(player, GameEvent.ENTITY_PLACE, at);
        if (player == null || !player.getAbilities().instabuild) context.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }
}
