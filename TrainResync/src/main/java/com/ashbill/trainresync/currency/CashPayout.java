package com.ashbill.trainresync.currency;

import com.mojang.logging.LogUtils;
import dev.ithundxr.createnumismatics.content.backend.Coin;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/** Physical currency rewards and change always spawn at the player's feet. */
public final class CashPayout {
    private CashPayout() {}

    public static List<ItemStack> stacks(long amount) {
        if (amount < 0) throw new IllegalArgumentException("Negative payout");
        List<ItemStack> stacks = new ArrayList<>();
        Coin[] coins = Coin.values();
        for (int i = coins.length - 1; i >= 0; i--) {
            Coin coin = coins[i];
            long count = amount / coin.value;
            amount %= coin.value;
            while (count > 0) {
                ItemStack stack = coin.asStack();
                int size = (int) Math.min(count, stack.getMaxStackSize());
                stack.setCount(size);
                stacks.add(stack);
                count -= size;
            }
        }
        return stacks;
    }

    public static void drop(ServerPlayer player, long amount) {
        drop(player, stacks(amount));
    }

    public static void drop(ServerPlayer player, List<ItemStack> money) {
        for (ItemStack stack : money) {
            var level = player.serverLevel();
            var entity = new ItemEntity(level, player.getX(), player.getY(), player.getZ(), stack);
            entity.setDefaultPickUpDelay();
            if (!level.addFreshEntity(entity)) LogUtils.getLogger().error("Cash drop rejected for {}: {}", player.getUUID(), stack);
        }
    }
}
