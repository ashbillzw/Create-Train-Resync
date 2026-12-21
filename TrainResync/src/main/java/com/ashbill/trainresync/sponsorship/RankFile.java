package com.ashbill.trainresync.sponsorship;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** The primary is the sole writer. No world data or player objects on the IO thread. */
final class RankFile implements AutoCloseable {
    private final Path path;
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "TrainResync ranks");
        thread.setDaemon(true);
        return thread;
    });
    private Map<UUID, PlayerRank> last;
    private boolean failed;
    private volatile boolean reading;

    RankFile(Path path) {
        this.path = path;
    }

    void publish(Map<UUID, PlayerRank> ranks) {
        io.execute(() -> {
            try {
                if (!ranks.equals(last) || !Files.isRegularFile(path)) write(path, ranks);
                last = ranks;
                failed = false;
            } catch (IOException ex) {
                failure(ex);
            }
        });
    }

    void poll(Consumer<Map<UUID, PlayerRank>> updated) {
        if (reading) return;
        reading = true;
        io.execute(() -> {
            try {
                var ranks = read(path);
                if (!ranks.equals(last)) updated.accept(ranks);
                last = ranks;
                failed = false;
            } catch (IOException ex) {
                failure(ex);
            } finally {
                reading = false;
            }
        });
    }

    private void failure(IOException ex) {
        if (!failed) LogUtils.getLogger().warn("Could not synchronize player ranks at {}", path, ex);
        failed = true;
    }

    static void write(Path path, Map<UUID, PlayerRank> ranks) throws IOException {
        var root = new JsonObject();
        root.addProperty("version", 1);
        root.addProperty("source", "create-cn");
        var entries = new JsonObject();
        ranks.forEach((id, rank) -> entries.addProperty(id.toString(), rank.level));
        root.add("ranks", entries);
        Files.createDirectories(path.getParent());
        Path tmp = Files.createTempFile(path.getParent(), "ranks-", ".tmp");
        try {
            Files.writeString(tmp, root.toString());
            Files.move(tmp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    static Map<UUID, PlayerRank> read(Path path) throws IOException {
        try (var reader = Files.newBufferedReader(path)) {
            var json = JsonParser.parseReader(reader);
            if (!json.isJsonObject()) throw new IOException("Invalid rank snapshot");
            var root = json.getAsJsonObject();
            if (!"1".equals(String.valueOf(root.get("version"))) || !new JsonPrimitive("create-cn").equals(root.get("source"))
                    || !root.has("ranks") || !root.get("ranks").isJsonObject())
                throw new IOException("Unknown rank snapshot format or source");
            var ranks = new HashMap<UUID, PlayerRank>();
            for (var entry : root.getAsJsonObject("ranks").entrySet()) {
                UUID id = UUID.fromString(entry.getKey());
                if (!id.toString().equals(entry.getKey())) throw new IOException("Non-canonical player UUID");
                PlayerRank rank = switch (entry.getValue().toString()) {
                    case "1" -> PlayerRank.MEMBER;
                    case "2" -> PlayerRank.VETERAN;
                    default -> throw new IOException("Unknown player rank");
                };
                ranks.put(id, rank);
            }
            return Map.copyOf(ranks);
        } catch (JsonParseException | IllegalArgumentException ex) {
            throw new IOException("Invalid rank snapshot", ex);
        }
    }

    @Override
    public void close() {
        io.shutdown();
        try {
            if (!io.awaitTermination(5, TimeUnit.SECONDS)) io.shutdownNow();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
