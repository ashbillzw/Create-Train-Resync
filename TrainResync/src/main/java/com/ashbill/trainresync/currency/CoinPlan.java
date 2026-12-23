package com.ashbill.trainresync.currency;

import java.util.function.LongSupplier;
import net.minecraft.network.chat.Component;

public final class CoinPlan {
    public enum Source {
        ACCOUNT, CASH, INSUFFICIENT;

        public Component receipt(int amount) {
            return Component.translatable(this == ACCOUNT ? "trainresync.payment.account" : "trainresync.payment.cash", amount);
        }
    }

    // Denominations divide one another. Use exact change first, otherwise break one larger coin.
    public static int[] plan(int fee, int[] values, int[] available) {
        int[] take = new int[values.length];
        for (int i = values.length - 1; i >= 0; i--) {
            take[i] = Math.min(available[i], fee / values[i]);
            fee -= take[i] * values[i];
        }
        if (fee > 0) {
            for (int i = 0; i < values.length; i++) {
                if (take[i] < available[i] && values[i] >= fee) {
                    java.util.Arrays.fill(take, 0, i, 0);
                    take[i]++;
                    return take;
                }
            }
            throw new IllegalArgumentException("Insufficient cash");
        }
        return take;
    }

    public static Source source(int fee, int balance, LongSupplier cash) {
        if (balance >= fee) return Source.ACCOUNT;
        return cash.getAsLong() >= fee ? Source.CASH : Source.INSUFFICIENT;
    }
}
