package com.ashbill.trainresync.sponsorship;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.zip.GZIPInputStream;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.LevelResource;

/** One play clock per UUID for all dimensions of a world. */
final class SponsorshipTime extends SavedData {
    private static final String NAME = "trainresync_sponsorship";
    private static final String WELCOME = "welcomeMail";
    private static final byte NEW = 0, RETURNING = 1, NEW_SENT = 2, RETURNING_SENT = 3;
    private final CompoundTag players;

    private SponsorshipTime(CompoundTag players) {
        this.players = players;
    }

    // Read before loadLevel changes the world's initialized flag. Vanilla treats failed reads as missing data.
    static SponsorshipTime prepare(MinecraftServer server) {
        Path path = server.getWorldPath(LevelResource.ROOT).resolve("data/" + NAME + ".dat");
        try {
            return readChecked(path, !server.getWorldData().overworldData().isInitialized());
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException("Cannot start with missing or invalid player clock: " + path, ex);
        }
    }

    static SponsorshipTime readChecked(Path path, boolean newWorld) throws IOException {
        if (newWorld && Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
            var clock = new SponsorshipTime(new CompoundTag());
            clock.setDirty(); // Save an empty clock even if nobody joins before the first restart.
            return clock;
        }
        CompoundTag root;
        try (var stream = Files.newInputStream(path);
             var input = new DataInputStream(new BufferedInputStream(new GZIPInputStream(stream)))) {
            root = NbtIo.read(input);
            if (input.read() != -1) throw new IOException("Trailing player data"); // Also verify the gzip trailer.
        }
        var data = root.getCompound("data");
        if (!data.contains("players", Tag.TAG_COMPOUND)) throw new IOException("Missing player table");
        var players = data.getCompound("players");
        var clock = new SponsorshipTime(players);
        for (String key : players.getAllKeys()) {
            var record = players.getCompound(key);
            if (!UUID.fromString(key).toString().equals(key)
                    || !record.contains("firstSeen", Tag.TAG_LONG) || record.getLong("firstSeen") <= 0
                    || !record.contains("playedTicks", Tag.TAG_LONG) || record.getLong("playedTicks") < 0)
                throw new IOException("Invalid player clock record");
            for (String flag : new String[]{"adminReleased", "sponsoredOnce", "pre16Released",
                    "pre16Profile", "welcomePending", "welcomeSent"}) {
                if (record.contains(flag) && (!record.contains(flag, Tag.TAG_BYTE)
                        || (record.getByte(flag) != 0 && record.getByte(flag) != 1)))
                    throw new IOException("Invalid player release flag: " + flag);
            }
            if (record.contains(WELCOME) && (!record.contains(WELCOME, Tag.TAG_BYTE)
                    || record.getByte(WELCOME) < NEW || record.getByte(WELCOME) > RETURNING_SENT))
                throw new IOException("Invalid welcome mail state");
            if (record.contains("pre16Profile") || record.contains("welcomePending") || record.contains("welcomeSent")) {
                // Upgrade ep clocks, including failed first sponsorship deliveries.
                boolean returning = record.getBoolean("pre16Profile");
                if (record.getBoolean("welcomeSent"))
                    record.putByte(WELCOME, returning ? RETURNING_SENT : NEW_SENT);
                else if (!record.contains(WELCOME))
                    record.putByte(WELCOME, returning ? RETURNING : NEW);
                if (!returning && record.getBoolean("welcomePending")) record.putBoolean("sponsoredOnce", true);
                record.remove("pre16Profile");
                record.remove("welcomePending");
                record.remove("welcomeSent");
                clock.setDirty();
            }
        }
        return clock;
    }

    void tryWelcome(CompoundTag record, Predicate<Boolean> deliver) {
        byte state = record.getByte(WELCOME);
        if (state != NEW && state != RETURNING) return;
        if (state == NEW && !record.getBoolean("sponsoredOnce")
                && PlayerRank.local(record, false, Instant.now()) == PlayerRank.NEWCOMER) return;
        if (deliver.test(state == RETURNING)) {
            record.putByte(WELCOME, state == RETURNING ? RETURNING_SENT : NEW_SENT);
            setDirty();
        }
    }

    void install(MinecraftServer server) {
        server.overworld().getDataStorage().set(NAME, this);
    }

    static SponsorshipTime get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                root -> new SponsorshipTime(root.getCompound("players")),
                () -> new SponsorshipTime(new CompoundTag()), NAME);
    }

    CompoundTag find(String uuid) {
        return players.contains(uuid) ? players.getCompound(uuid) : null;
    }

    Map<UUID, PlayerRank> primaryRanks(Instant now) {
        var ranks = new HashMap<UUID, PlayerRank>();
        for (String uuid : players.getAllKeys()) {
            PlayerRank rank = PlayerRank.local(find(uuid), false, now);
            if (rank != PlayerRank.NEWCOMER) ranks.put(UUID.fromString(uuid), rank);
        }
        return ranks;
    }

    CompoundTag onLogin(String uuid) {
        CompoundTag record = find(uuid);
        if (record == null) {
            record = new CompoundTag();
            record.putLong("firstSeen", System.currentTimeMillis());
            record.putLong("playedTicks", 0L);
            record.putByte(WELCOME, NEW);
            players.put(uuid, record);
            setDirty();
        }
        return record;
    }

    @Override public CompoundTag save(CompoundTag root) {
        root.put("players", players);
        return root;
    }
}
