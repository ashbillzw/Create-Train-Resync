package com.ashbill.trainresync.currency;

import com.ashbill.trainresync.ItemPayout;
import dev.ithundxr.createnumismatics.Numismatics;
import dev.ithundxr.createnumismatics.content.backend.BankAccount;
import dev.ithundxr.createnumismatics.content.backend.Coin;
import dev.ithundxr.createnumismatics.content.coins.CoinItem;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import static com.ashbill.trainresync.currency.CoinPlan.Source;

public final class Payment {
    private static final int[] VALUES = Arrays.stream(Coin.values()).mapToInt(c -> c.value).toArray();
    private final ServerPlayer player;
    private final BankAccount account;
    private final int fee;
    private int[] counts;
    private Map<Integer, ItemStack> reserved;
    private int change;
    public final Source source;

    public Payment(ServerPlayer player, int fee) {
        this.player = player;
        this.fee = fee;
        account = Numismatics.BANK.getAccount(player.getUUID());
        source = CoinPlan.source(fee, account == null ? 0 : account.getBalance(), this::countCash);
    }

    private long countCash() {
        counts = new int[VALUES.length];
        long cash = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (stack.getItem() instanceof CoinItem item) {
                cash += (long) item.coin.value * stack.getCount();
                counts[item.coin.ordinal()] += stack.getCount();
            }
        }
        return cash;
    }

    /** Charge once per batch. Returns -1 for insufficient funds, otherwise the number delivered. */
    public <T> int transact(Iterable<T> targets, Predicate<T> deliver) {
        if (!charge()) return -1;
        int delivered = 0;
        try {
            // A cash payment that needs physical change must still be reversible.
            if (change > 0 && !ItemPayout.canDrop(player)) {
                player.displayClientMessage(Component.translatable("trainresync.payout.spectator"), true);
                return 0;
            }
            for (T target : targets) {
                if (deliver.test(target)) delivered++;
            }
            return delivered;
        } finally {
            finish(delivered > 0);
        }
    }

    private boolean charge() {
        if (source == Source.ACCOUNT) return account.deduct(fee);
        if (source != Source.CASH) return false;
        int[] take = CoinPlan.plan(fee, VALUES, counts);
        var inventory = player.getInventory();
        reserved = new HashMap<>();
        change = -fee;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            var stack = inventory.getItem(i);
            if (!(stack.getItem() instanceof CoinItem item)) continue;
            int index = item.coin.ordinal();
            int n = Math.min(stack.getCount(), take[index]);
            if (n == 0) continue;
            reserved.put(i, stack.copy());
            stack.shrink(n);
            take[index] -= n;
            change += n * item.coin.value;
        }
        inventory.setChanged();
        return true;
    }

    private void finish(boolean delivered) {
        if (!delivered) {
            if (source == Source.ACCOUNT) account.deposit(fee);
            else reserved.forEach(player.getInventory()::setItem);
        } else if (change > 0) {
            CashPayout.drop(player, change);
        }
        if (source == Source.CASH) player.containerMenu.broadcastChanges();
    }
}
