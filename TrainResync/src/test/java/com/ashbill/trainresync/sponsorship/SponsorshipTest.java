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

    private static void welcomeMail() throws IOException {
        Path dir = Files.createTempDirectory("welcome");
        Path file = dir.resolve("clock.dat");
        try {
            var clock = SponsorshipTime.readChecked(file, true);
            String id = UUID.randomUUID().toString();
            var player = clock.onLogin(id);
            java.util.function.Predicate<Boolean> noMail = returning -> {
                throw new AssertionError("Unexpected delivery");
            };
            clock.tryWelcome(player, noMail);
            player.putLong("playedTicks", INDEPENDENT - 1);
            clock.tryWelcome(player, noMail);
            player.putBoolean("adminReleased", true);
            clock.tryWelcome(player, returning -> !returning);
            check(player.getByte("welcomeMail") == 2, "Admin release sends starter");
            clock.tryWelcome(player, noMail);
            for (String flag : new String[]{"sponsoredOnce", "pre16Released", "playedTicks", "welcomeMail"}) {
                var candidate = clock.onLogin(UUID.randomUUID().toString());
                if (flag.equals("playedTicks")) candidate.putLong(flag, INDEPENDENT);
                else candidate.putByte(flag, (byte) 1);
                boolean veteranLetter = flag.equals("welcomeMail");
                clock.tryWelcome(candidate, returning -> false);
                check(candidate.getByte("welcomeMail") == (veteranLetter ? 1 : 0), "Keep pending");
                clock.tryWelcome(candidate, returning -> returning == veteranLetter);
                check(candidate.getByte("welcomeMail") == (veteranLetter ? 3 : 2), "Retry " + flag);
                candidate.putBoolean("sponsoredOnce", true);
                clock.tryWelcome(candidate, noMail);
            }
            var root = new CompoundTag();
            root.put("data", clock.save(new CompoundTag()));
            player.remove("welcomeMail");
            for (boolean returning : new boolean[]{false, true}) {
                for (boolean sent : new boolean[]{false, true}) {
                    player.remove("adminReleased");
                    player.putBoolean("pre16Profile", returning);
                    player.putBoolean("welcomePending", !sent);
                    player.putBoolean("welcomeSent", sent);
                    NbtIo.writeCompressed(root, file.toFile());
                    var loaded = SponsorshipTime.readChecked(file, false);
                    var record = loaded.find(id);
                    check(loaded.isDirty() && !record.contains("welcomeSent") && !record.contains("welcomePending")
                            && !record.contains("pre16Profile"), "Upgrade ep");
                    if (sent) loaded.tryWelcome(record, noMail);
                    else loaded.tryWelcome(record, kind -> kind == returning);
                    check(record.getByte("welcomeMail") == (returning ? 3 : 2), "Legacy receipt");
                    root.put("data", loaded.save(new CompoundTag()));
                    NbtIo.writeCompressed(root, file.toFile());
                    var restart = SponsorshipTime.readChecked(file, false);
                    restart.tryWelcome(restart.find(id), noMail);
                    root.put("data", clock.save(new CompoundTag()));
                }
            }
            player.putByte("welcomeMail", (byte) 4);
            NbtIo.writeCompressed(root, file.toFile());
            rejectClock(file, Files.readAllBytes(file));
        } finally {
            Files.deleteIfExists(file);
            Files.delete(dir);
        }
    }

    public static void main(String[] args) throws Exception {
        clockStorage();
        welcomeMail();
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
