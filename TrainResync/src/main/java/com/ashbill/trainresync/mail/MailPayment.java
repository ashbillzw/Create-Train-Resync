package com.ashbill.trainresync.mail;

import com.ashbill.trainresync.currency.CashPayout;
import dev.ithundxr.createnumismatics.Numismatics;
import dev.ithundxr.createnumismatics.content.backend.BankAccount;
import dev.ithundxr.createnumismatics.content.backend.Coin;
import dev.ithundxr.createnumismatics.content.coins.CoinItem;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import static com.ashbill.trainresync.mail.Postage.Source;

final class MailPayment {
    private static final int[] VALUES = Arrays.stream(Coin.values()).mapToInt(c -> c.value).toArray();
    private final ServerPlayer player;
    private final BankAccount account;
    private final int fee;
    private int[] counts;
    private Map<Integer, ItemStack> reserved;
    private int change;
    final Source source;

    MailPayment(ServerPlayer player, int fee) {
        this.player = player;
        this.fee = fee;
        account = Numismatics.BANK.getAccount(player.getUUID());
        source = Postage.source(fee, account == null ? 0 : account.getBalance(), this::countCash);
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

    boolean charge() {
        if (source == Source.ACCOUNT) return account.deduct(fee);
        if (source != Source.CASH) return false;
        int[] take = Postage.plan(fee, VALUES, counts);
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

    void finish(boolean delivered) {
        if (!delivered) {
            if (source == Source.ACCOUNT) account.deposit(fee);
            else reserved.forEach(player.getInventory()::setItem);
        } else if (change > 0) {
            CashPayout.drop(player, change);
        }
        if (source == Source.CASH) player.containerMenu.broadcastChanges();
    }
}
