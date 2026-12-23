package com.ashbill.trainresync.disc;

import com.ashbill.trainresync.disc.DiscLibrary.Track;
import com.google.gson.Gson;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

final class DiscIndex implements AutoCloseable {
    private static final class Recording {
        String hash;
        int seconds;
        Set<String> sources = new HashSet<>();
        Set<UUID> uploaders = new HashSet<>();
        long bytes, plays, lastPlayed;
    }

    private static final Gson GSON = new Gson();
    private final Path index;
    private final Path tracks;
    private final String prefix;
    private final ConcurrentHashMap<String, Recording> byHash = new ConcurrentHashMap<>();
    private final HashMap<String, Recording> bySource = new HashMap<>();
    private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "Disc statistics");
        thread.setDaemon(true);
        return thread;
    });
    private boolean savePending;

    private static final class Plays {
        long count, last;
    }

    private final HashMap<Recording, Plays> pending = new HashMap<>();

    DiscIndex(Path index, Path tracks, String prefix) throws IOException {
        this.index = index;
        this.tracks = tracks;
        this.prefix = prefix;
        if (Files.exists(index)) {
            Recording[] records = GSON.fromJson(Files.readString(index), Recording[].class);
            if (records == null) throw new IOException("Empty disc index");
            for (Recording record : records) {
                if (record == null || record.hash == null || !record.hash.matches("[0-9a-f]{64}")
                        || record.seconds <= 0 || record.uploaders == null || record.sources == null)
                    throw new IOException("Invalid disc index");
                byHash.put(record.hash, record);
                // Older indexes can point at both a missing track and its replacement.
                for (var it = record.sources.iterator(); it.hasNext();) {
                    String key = it.next();
                    Recording prior = bySource.putIfAbsent(key, record);
                    if (prior == null) continue;
                    if (available(prior) || !available(record)) it.remove();
                    else {
                        prior.sources.remove(key);
                        bySource.put(key, record);
                    }
                    savePending = true;
                }
            }
        }
    }

    void start() {
        timer.scheduleAtFixedRate(this::flush, 1, 1, TimeUnit.MINUTES);
    }

    private boolean available(Recording record) {
        return Files.isRegularFile(tracks.resolve(record.hash + ".mp3"));
    }

    synchronized Track reuse(String key, UUID owner) throws IOException {
        if (timer.isShutdown()) throw new IOException("Disc library closed");
        Recording existing = bySource.get(key);
        if (existing == null || !available(existing)) return null;
        if (existing.uploaders.add(owner) || savePending) save();
        return track(existing);
    }

    synchronized Track register(String key, UUID owner, String hash, int seconds, long bytes) throws IOException {
        if (timer.isShutdown()) throw new IOException("Disc library closed");
        Recording record = byHash.computeIfAbsent(hash, h -> new Recording());
        record.hash = hash;
        record.seconds = seconds;
        record.bytes = bytes;
        record.sources.add(key);
        record.uploaders.add(owner);
        Recording prior = bySource.put(key, record);
        if (prior != null && prior != record) prior.sources.remove(key);
        save();
        return track(record);
    }

    private Track track(Recording record) {
        return new Track(prefix + record.hash + ".mp3", record.seconds);
    }

    // The playback callback never waits for disk IO or a conversion slot.
    void played(String url) {
        if (url == null || !url.startsWith(prefix) || !url.endsWith(".mp3")) return;
        Recording record = byHash.get(url.substring(prefix.length(), url.length() - 4));
        if (record == null) return;
        synchronized (pending) {
            if (timer.isShutdown()) return;
            Plays plays = pending.computeIfAbsent(record, ignored -> new Plays());
            plays.count++;
            plays.last = System.currentTimeMillis();
        }
    }

    synchronized void flush() {
        synchronized (pending) {
            if (pending.isEmpty() && !savePending) return;
            pending.forEach((record, plays) -> {
                record.plays += plays.count;
                record.lastPlayed = plays.last;
            });
            pending.clear();
        }
        try {
            save();
        } catch (IOException ex) {
            System.getLogger("DiscLibrary").log(System.Logger.Level.WARNING, "Disc statistics save failed", ex);
        }
    }

    private void save() throws IOException {
        savePending = true;
        Path next = index.resolveSibling("library.tmp");
        Files.writeString(next, GSON.toJson(byHash.values()));
        if (Files.exists(index)) Files.copy(index, index.resolveSibling("library.previous.json"), REPLACE_EXISTING);
        Files.move(next, index, ATOMIC_MOVE, REPLACE_EXISTING);
        savePending = false;
    }

    @Override
    public void close() {
        timer.shutdown();
        flush();
    }
}
