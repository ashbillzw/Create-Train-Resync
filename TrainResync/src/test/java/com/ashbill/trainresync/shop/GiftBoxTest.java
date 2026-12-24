package com.ashbill.trainresync.shop;

import com.ashbill.trainresync.shop.GiftBox.Kind;

public final class GiftBoxTest {
    public static void main(String[] args) {
        for (Kind kind : Kind.values()) {
            int[] counts = new int[4];
            for (int roll = 0; roll < 100; roll++) counts[kind.tier(roll)]++;
            if (!java.util.Arrays.equals(counts, kind.percentages()))
                throw new AssertionError("JEI chances differ from rolls for " + kind);
        }
        for (int size = 1; size <= 64; size++) {
            var stack = new GiftBox.TenDrawGuarantee();
            for (int i = 1; i <= size; i++) {
                int expected = i % 10 == 0 ? 1 : 0;
                if (stack.apply(Kind.NORMAL.tier(79)) != expected)
                    throw new AssertionError("All R: size " + size + ", box " + i);
            }
        }
        for (int roll : new int[]{80, 95, 99}) {
            for (int special = 0; special < 20; special++) {
                var stack = new GiftBox.TenDrawGuarantee();
                for (int i = 0; i < 20; i++) {
                    int tier = Kind.NORMAL.tier(i == special ? roll : 0);
                    boolean promote = i % 10 == 9 && i / 10 != special / 10;
                    if (stack.apply(tier) != (promote ? 1 : tier))
                        throw new AssertionError("Mixed group: roll " + roll + " at " + special);
                }
            }
        }
        for (var kind : new Kind[]{Kind.SR, Kind.SSR}) {
            var stack = new GiftBox.TenDrawGuarantee();
            for (int roll = 0; roll < 100; roll++) {
                int tier = kind.tier(roll);
                if (stack.apply(tier) != tier) throw new AssertionError(kind);
            }
        }
    }
}
