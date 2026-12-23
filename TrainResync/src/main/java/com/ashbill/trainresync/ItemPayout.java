package com.ashbill.trainresync;

import com.ashbill.trainresync.chat.PlayerNotice;
import com.mojang.logging.LogUtils;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class ItemPayout {
    private ItemPayout() {}

    // Callers that must consume inputs first can check this before committing.
    // The actual drop always enforces the same rule, even for a single stack.
    public static boolean canDrop(Player player) {
        return !player.isSpectator();
    }

    public static boolean drop(ServerPlayer player, ItemStack stack) {
        return drop(player, List.of(stack));
    }

    public static boolean drop(ServerPlayer player, List<ItemStack> stacks) {
        if (!canDrop(player)) return false;
        var level = player.serverLevel();
        boolean complete = true;
        for (ItemStack stack : stacks) {
            // An entity event can mutate the stack even if it rejects the spawn.
            var item = stack.getItem();
            int count = stack.getCount();
            if (!stack.isEmpty()) {
                var entity = new ItemEntity(level, player.getX(), player.getY(), player.getZ(), stack);
                entity.setDefaultPickUpDelay();
                if (level.addFreshEntity(entity)) continue;
            }
            complete = false;
            LogUtils.getLogger().error("Item payout failed: player={} uuid={} item={} count={}",
                    player.getGameProfile().getName(), player.getUUID(), BuiltInRegistries.ITEM.getKey(item), count);
        }
        if (!complete) PlayerNotice.chat(player, Component.translatable("trainresync.payout.failed"));
        return complete;
    }
}
