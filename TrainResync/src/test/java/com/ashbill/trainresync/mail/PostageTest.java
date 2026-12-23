package com.ashbill.trainresync.mail;

import static com.ashbill.trainresync.currency.CoinPlan.*;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import static com.ashbill.trainresync.mail.Postage.*;

public final class PostageTest {
    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }

    public static void main(String[] args) {
        Letter direct = new Letter("Player", "标题", "正文");
        Letter online = new Letter("@p", "标题", "正文");
        Letter global = new Letter("@a", "标题", "正文");
        check(direct.fee() == 32 && online.fee() == 32 && global.fee() == 512);
        check(online.valid() && global.valid() && direct.valid());
        check(!new Letter("@s", "标题", "正文").valid());
        check(!new Letter("Player", "标题", "§c红").valid());
        check(!new Letter("Player", "标题", "a".repeat(501)).valid());
        check(source(32, 20, () -> 20) == Source.INSUFFICIENT);
        check(source(32, 20, () -> 32) == Source.CASH);
        check(source(32, 32, () -> { throw new AssertionError("Unexpected cash scan"); }) == Source.ACCOUNT);
        LocalDate friday = LocalDate.of(2026, 12, 11);
        Usage usage = new Usage(0, 0, 0);
        for (int i = 0; i < 5; i++) {
            Letter letter = i % 2 == 0 ? direct : online;
            check(usage.check(letter, friday) == Result.QUOTE);
            usage = usage.used(letter, friday);
        }
        check(usage.check(online, friday) == Result.DAILY);
        check(usage.check(global, friday) == Result.QUOTE);
        usage = usage.used(global, friday);
        check(usage.check(direct, friday) == Result.DAILY);
        check(usage.check(online, friday.plusDays(1)) == Result.QUOTE);
        check(usage.check(global, friday.plusDays(2)) == Result.WEEKLY);
        check(usage.check(global, friday.plusDays(3)) == Result.QUOTE);
        var first = Set.of(UUID.randomUUID());
        var offer = new Offer(online, first, Source.CASH);
        check(!offer.equals(new Offer(online, Set.of(UUID.randomUUID()), Source.CASH)));
        check(!offer.equals(new Offer(online, first, Source.ACCOUNT)));
        check(offer.equals(new Offer(online, first, Source.CASH)));
        int[] values = {1, 8, 16, 64, 512, 4096};
        for (int fee : new int[]{32, 512}) {
            // Exhaust all small wallets and compare against a bounded subset-sum oracle.
            for (int mask = 0; mask < 4096; mask++) {
                int[] counts = new int[values.length];
                int total = 0;
                for (int i = 0; i < values.length; i++) {
                    counts[i] = (mask >> (2 * i)) & 3;
                    total += counts[i] * values[i];
                }
                if (total < fee) continue;
                int[] take = plan(fee, values, counts);
                int paid = 0;
                boolean[] possible = new boolean[fee + 4097];
                possible[0] = true;
                for (int i = 0; i < values.length; i++) {
                    check(take[i] >= 0 && take[i] <= counts[i]);
                    paid += take[i] * values[i];
                    for (int k = 0; k < counts[i]; k++)
                        for (int j = possible.length - 1; j >= values[i]; j--)
                            possible[j] |= possible[j - values[i]];
                }
                int best = fee;
                while (!possible[best]) best++;
                check(paid == best);
            }
        }
        System.out.println("Postage checks passed");
    }
}
