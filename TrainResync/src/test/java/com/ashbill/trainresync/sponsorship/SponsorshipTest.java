package com.ashbill.trainresync.sponsorship;

import com.ashbill.trainresync.config.TrainResyncConfig;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import static com.ashbill.trainresync.sponsorship.PlayerRank.*;

public final class SponsorshipTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void rejectClock(Path path, byte[] bytes) throws IOException {
        Files.write(path, bytes);
        try {
            SponsorshipTime.readChecked(path, false);
            throw new AssertionError("Accepted damaged player clock");
        } catch (IOException expected) {
            check(java.util.Arrays.equals(bytes, Files.readAllBytes(path)), "Damaged clock was overwritten");
        }
    }

    private static void clockStorage() throws IOException {
        Path dir = Files.createTempDirectory("sponsorship");
        Path file = dir.resolve("clock.dat");
        try {
            try {
                SponsorshipTime.readChecked(file, false);
                throw new AssertionError("Missing clock allowed in an initialized world");
            } catch (java.nio.file.NoSuchFileException expected) {
                check(Files.notExists(file), "Unexpected replacement file");
            }
            var fresh = SponsorshipTime.readChecked(file, true);
            check(fresh.isDirty(), "New world must save its first empty clock");
            var root = new CompoundTag();
            root.put("data", fresh.save(new CompoundTag()));
            NbtIo.writeCompressed(root, file.toFile());
            check(!SponsorshipTime.readChecked(file, false).isDirty(), "Saved empty world should load");
            var id = UUID.randomUUID();
            fresh.onLogin(id.toString()).putLong("playedTicks", 36000L);
            NbtIo.writeCompressed(root, file.toFile());
            var loaded = SponsorshipTime.readChecked(file, false);
            check(loaded.primaryRanks(java.time.Instant.now()).equals(Map.of(id, MEMBER)), "Load verified clock");
            var bytes = Files.readAllBytes(file);
            rejectClock(file, java.util.Arrays.copyOf(bytes, bytes.length - 1));
            bytes[bytes.length - 8] ^= 1;
            rejectClock(file, bytes);
            fresh.onLogin(id.toString()).putLong("playedTicks", -1L);
            NbtIo.writeCompressed(root, file.toFile());
            rejectClock(file, Files.readAllBytes(file));
            NbtIo.writeCompressed(new CompoundTag(), file.toFile());
            rejectClock(file, Files.readAllBytes(file));
        } finally {
            Files.deleteIfExists(file);
            Files.delete(dir);
        }
    }

    public static void main(String[] args) throws Exception {
        clockStorage();
        var first = ZonedDateTime.of(2026, 1, 31, 8, 0, 0, 0, ZoneId.systemDefault());
        var month = first.plusMonths(1).toInstant();
        var now = month.plusMillis(1);
        var record = new CompoundTag();
        record.putLong("firstSeen", first.toInstant().toEpochMilli());
        record.putLong("playedTicks", 35999);
        check(local(record, false, now) == NEWCOMER, "Before 30 minutes");
        record.putLong("playedTicks", 36000);
        check(local(record, false, now) == MEMBER && local(record, true, now) == NEWCOMER, "Primary only");
        record.putLong("playedTicks", 72000);
        check(local(record, false, now) == MEMBER, "Exactly an hour");
        record.putLong("playedTicks", 72001);
        check(local(record, false, month) == MEMBER && local(record, true, now) == VETERAN, "Strict calendar month");
        record.putLong("playedTicks", 7);
        record.putBoolean("sponsoredOnce", true);
        check(local(record, true, now) == MEMBER && local(record, false, now) == NEWCOMER, "One-time sponsor is creative only");
        record.remove("sponsoredOnce");
        for (String key : new String[]{"pre16Released", "adminReleased"}) {
            record.putBoolean(key, true);
            check(local(record, false, now) == MEMBER && local(record, true, now) == MEMBER
                    && record.getLong("playedTicks") == 7, key);
            record.remove(key);
        }
        PlayerRank[] ordered = {NEWCOMER, MEMBER, VETERAN};
        for (int a = 0; a < ordered.length; a++) for (int b = 0; b < ordered.length; b++)
            check(ordered[a].higher(ordered[b]) == ordered[Math.max(a, b)], "Two-server rank matrix");
        var file = Files.createTempFile("sponsorship", ".json");
        try {
            Files.writeString(file, "{\"playerSponsorship\":true}");
            var legacy = TrainResyncConfig.load(file).sponsorship();
            check(legacy.enabled() && !legacy.secondary() && legacy.ranksFile() == null, "Standalone");
            for (String mode : new String[]{"primary", "secondary", "disabled"}) {
                Files.writeString(file, "{\"playerSponsorship\":{\"mode\":\"" + mode + "\",\"ranksFile\":"
                        + new JsonPrimitive(file.toString()) + "}}");
                var cfg = TrainResyncConfig.load(file).sponsorship();
                check(cfg.enabled() != mode.equals("disabled") && cfg.secondary() == mode.equals("secondary")
                        && (!cfg.enabled() || file.equals(cfg.ranksFile())), mode);
            }
            var member = UUID.randomUUID();
            var veteran = UUID.randomUUID();
            var ranks = Map.of(member, MEMBER, veteran, VETERAN);
            RankFile.write(file, ranks);
            check(RankFile.read(file).equals(ranks), "Snapshot round trip");
            String valid = Files.readString(file);
            check(valid.contains("\"" + member + "\":1") && valid.contains("\"" + veteran + "\":2"), "Published v1 rank codes");
            for (String bad : new String[]{"{", valid.replace("create-cn", "train-cn"), valid.replace(":2", ":3"),
                    valid.replace("\"version\":1", "\"version\":2"), valid.replaceFirst("[0-9a-f-]{36}", "invalid")}) {
                Files.writeString(file, bad);
                try {
                    RankFile.read(file);
                    throw new AssertionError("Accepted invalid snapshot " + bad);
                } catch (IOException expected) {
                    // Never return a partially valid table.
                }
            }
            RankFile.write(file, Map.of());
            check(RankFile.read(file).isEmpty(), "Valid removal");
        } finally {
            Files.deleteIfExists(file);
        }
        System.out.println("Sponsorship rules, configuration and snapshot passed");
    }
}
