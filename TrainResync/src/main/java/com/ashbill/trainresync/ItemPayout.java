package com.ashbill.trainresync;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

public final class ItemPayout {
    private ItemPayout() {}

    public static boolean drop(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return false;
        var level = player.serverLevel();
        var entity = new ItemEntity(level, player.getX(), player.getY(), player.getZ(), stack);
        entity.setDefaultPickUpDelay();
        return level.addFreshEntity(entity);
    }
}
