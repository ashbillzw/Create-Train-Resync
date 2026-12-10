package com.ashbill.trainresync.mail;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

final class Postage {
    enum Source { ACCOUNT, CASH, INSUFFICIENT }
    enum Result { QUOTE, SENT, PARTIAL, FAILED, EMPTY, DAILY, WEEKLY, FUNDS }

    record Letter(String to, String title, String body) {
        boolean valid() {
            return plain(to, 32) && plain(title, 64) && plain(body, 500)
                    && !to.contains("\n") && !title.contains("\n")
                    && (!to.startsWith("@") || to.equals("@p") || all());
        }

        private static boolean plain(String value, int limit) {
            return !value.isBlank() && value.length() <= limit && value.codePoints().noneMatch(c ->
                    c == '§' || c != '\n' && Character.isISOControl(c) || Character.getType(c) == Character.FORMAT);
        }

        boolean all() { return to.equals("@a"); }
        int fee() { return all() ? 512 : 32; }
    }

    record Usage(long day, int count, long week) {
        private static long monday(LocalDate date) {
            return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toEpochDay();
        }

        Result check(Letter letter, LocalDate today) {
            if (letter.all()) return week == monday(today) ? Result.WEEKLY : Result.QUOTE;
            return day == today.toEpochDay() && count >= 5 ? Result.DAILY : Result.QUOTE;
        }

        Usage used(Letter letter, LocalDate today) {
            if (letter.all()) return new Usage(day, count, monday(today));
            return new Usage(today.toEpochDay(), day == today.toEpochDay() ? count + 1 : 1, week);
        }
    }

    record Offer(Letter letter, Set<UUID> targets, Source source) {
        Offer { targets = Set.copyOf(targets); }
    }

    // Denominations divide one another. Use exact change first, otherwise break one larger coin.
    static int[] plan(int fee, int[] values, int[] available) {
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

    static Source source(int fee, int balance, LongSupplier cash) {
        if (balance >= fee) return Source.ACCOUNT;
        return cash.getAsLong() >= fee ? Source.CASH : Source.INSUFFICIENT;
    }
}
