package com.ashbill.trainresync.disc;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

public final class DiscLibrary implements AutoCloseable {
    public record Track(String url, int seconds) {}
    public record Upload(String token, String path, CompletableFuture<Track> result) {}
    private record Source(UUID owner, String voice, String text, Path file) {}

    private static final class Config {
        String serverId, playbackBaseUrl, directory, indexDirectory, ttsKeyFile;
        String ffmpeg = "ffmpeg";
        int port, ttsPort = 18791, ttsCooldownSeconds;
        String ttsVoice = "shizuka";
    }

    private static final class Recording {
        String hash;
        int seconds;
        Set<String> sources = new HashSet<>();
        Set<UUID> uploaders = new HashSet<>();
        long bytes, plays, lastPlayed;
    }

    private static final Gson GSON = new Gson();
    private final Config config;
    private final DiscMedia media;
    private final DiscHttp http;
    private final Path index, tracks, staging;
    private final String prefix;
    private final Set<CompletableFuture<Track>> pending = ConcurrentHashMap.newKeySet();
    // One writer per server. Only the worker touches these maps after startup.
    private final HashMap<String, Recording> byHash = new HashMap<>(), bySource = new HashMap<>();
    private boolean savePending;
    private CompletableFuture<VoiceCatalog> catalog;
    private long refreshAt;
    private final ThreadPoolExecutor worker = executor("Disc burner", 1);

    public static DiscLibrary open(Path file) throws IOException {
        if (Files.notExists(file)) return null;
        try {
            Config c = GSON.fromJson(Files.readString(file), Config.class);
            if (c == null || c.serverId == null || !Set.of("create-cn", "train-cn").contains(c.serverId)
                    || c.directory == null || c.directory.isBlank() || c.playbackBaseUrl == null
                    || c.ttsKeyFile == null || c.ttsKeyFile.isBlank()
                    || c.port < 1 || c.port > 65535 || c.ttsPort < 1 || c.ttsPort > 65535
                    || !("shizuka".equals(c.ttsVoice) || "shizuka-zh".equals(c.ttsVoice))
                    || c.ttsCooldownSeconds < 0 || c.ffmpeg == null || c.ffmpeg.isBlank())
                throw new IOException("Invalid disc burner settings");
            URI base = URI.create(c.playbackBaseUrl);
            boolean local = c.playbackBaseUrl.equals("http://127.0.0.1:" + c.port + "/discs/");
            if (!local && (!"https".equals(base.getScheme()) || base.getHost() == null
                    || base.getUserInfo() != null || base.getQuery() != null || base.getFragment() != null
                    || !"/discs/".equals(base.getRawPath())))
                throw new IOException("Disc playback requires HTTPS or local test origin");
            return new DiscLibrary(file.toAbsolutePath().getParent(), c, local);
        } catch (JsonParseException | IllegalArgumentException ex) {
            throw new IOException("Invalid disc burner configuration or library", ex);
        }
    }

    private DiscLibrary(Path root, Config c, boolean local) throws IOException {
        config = c;
        Path dir = root.resolve(c.directory);
        tracks = Files.createDirectories(dir.resolve("tracks"));
        staging = Files.createDirectories(dir.resolve("staging"));
        Path privateDir = c.indexDirectory == null ? dir : Files.createDirectories(root.resolve(c.indexDirectory));
        index = privateDir.resolve("library.json");
        prefix = c.playbackBaseUrl + c.serverId + "/";
        if (Files.exists(index)) {
            Recording[] records = GSON.fromJson(Files.readString(index), Recording[].class);
            if (records == null) throw new IOException("Empty disc index");
            for (Recording record : records) {
                if (record == null || record.hash == null || !record.hash.matches("[0-9a-f]{64}")
                        || record.seconds <= 0 || record.uploaders == null || record.sources == null)
                    throw new IOException("Invalid disc index");
                byHash.put(record.hash, record);
                for (String source : record.sources) bySource.put(source, record);
            }
        }
        media = new DiscMedia(c.ffmpeg, c.ttsPort, root.resolve(c.ttsKeyFile));
        http = new DiscHttp(c.port, c.serverId, local ? tracks : null, staging,
                (owner, file, result) -> submit(new Source(owner, null, null, file), result));
    }

    static ThreadPoolExecutor executor(String name, int size) {
        return new ThreadPoolExecutor(size, size, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(32),
                task -> {
                    Thread thread = new Thread(task, name);
                    thread.setDaemon(true);
                    return thread;
                });
    }

    public int cooldownSeconds() { return config.ttsCooldownSeconds; }

    // Called on the game thread. Share simultaneous lookups without queueing behind transcoding.
    CompletableFuture<VoiceCatalog> voices() {
        long now = System.nanoTime();
        if (catalog == null || (catalog.isDone() && now >= refreshAt)) {
            refreshAt = now + TimeUnit.SECONDS.toNanos(30);
            catalog = CompletableFuture.supplyAsync(() -> {
                try {
                    return media.voices();
                } catch (Exception ex) {
                    System.getLogger("DiscLibrary").log(System.Logger.Level.WARNING, "Voice list unavailable", ex);
                    return VoiceCatalog.EMPTY;
                }
            });
        }
        return catalog;
    }

    CompletableFuture<Track> synthesize(UUID owner, String voice, String text) {
        if (text == null || text.isBlank() || text.codePointCount(0, text.length()) > 400)
            return CompletableFuture.failedFuture(new IOException("Invalid speech request"));
        CompletableFuture<Track> result = request();
        submit(new Source(owner, voice.isEmpty() ? config.ttsVoice : voice, text, null), result);
        return result;
    }

    public Upload upload(UUID owner) {
        return http.accept(owner, request());
    }

    private CompletableFuture<Track> request() {
        CompletableFuture<Track> result = new CompletableFuture<>();
        pending.add(result);
        result.whenComplete((track, error) -> pending.remove(result));
        if (worker.isShutdown()) result.cancel(false);
        return result.orTimeout(240, TimeUnit.SECONDS);
    }

    private void submit(Source source, CompletableFuture<Track> result) {
        FutureTask<Void> job = new FutureTask<>(() -> {
            try {
                if (!result.isDone()) result.complete(produce(source));
            } catch (Exception ex) {
                result.completeExceptionally(ex);
            }
            return null;
        });
        result.whenComplete((track, error) -> {
            if (error != null) job.cancel(true);
        });
        try {
            worker.execute(() -> {
                job.run();
                // Also runs for a cancelled queue entry, after ffmpeg has released the input.
                if (source.file != null) DiscMedia.discard(source.file);
            });
        } catch (RejectedExecutionException busy) {
            if (source.file != null) DiscMedia.discard(source.file);
            result.completeExceptionally(busy);
        }
    }

    private Track produce(Source source) throws Exception {
        String key = source.file == null
                ? "v1:tts:" + DiscMedia.digest(source.voice + "\n" + source.text)
                : "v1:file:" + DiscMedia.digest(source.file);
        Recording existing = bySource.get(key);
        if (existing != null && Files.isRegularFile(tracks.resolve(existing.hash + ".mp3"))) {
            if (existing.uploaders.add(source.owner) || savePending) save();
            return track(existing);
        }
        Path input = source.file == null ? Files.createTempFile(staging, "voice-", ".wav") : source.file;
        try {
            if (source.file == null) media.synthesize(source.voice, source.text, input);
            Path output = Files.createTempFile(staging, "encode-", ".mp3");
            try {
                int seconds = media.encode(input, output);
                String hash = DiscMedia.digest(output);
                if (Thread.interrupted()) throw new InterruptedException();
                Path target = tracks.resolve(hash + ".mp3");
                if (Files.notExists(target)) Files.move(output, target, ATOMIC_MOVE);
                Recording record = byHash.computeIfAbsent(hash, h -> new Recording());
                record.hash = hash;
                record.seconds = seconds;
                record.bytes = Files.size(target);
                record.sources.add(key);
                record.uploaders.add(source.owner);
                bySource.put(key, record);
                save();
                return track(record);
            } finally {
                DiscMedia.discard(output);
            }
        } finally {
            if (source.file == null) DiscMedia.discard(input);
        }
    }

    private Track track(Recording record) {
        return new Track(prefix + record.hash + ".mp3", record.seconds);
    }

    public void played(String url) {
        if (url == null || !url.startsWith(prefix) || !url.endsWith(".mp3")) return;
        String hash = url.substring(prefix.length(), url.length() - 4);
        try {
            worker.execute(() -> {
                Recording recording = byHash.get(hash);
                if (recording == null) return;
                recording.plays++;
                recording.lastPlayed = System.currentTimeMillis();
                try {
                    save();
                } catch (IOException ex) {
                    System.getLogger("DiscLibrary").log(System.Logger.Level.WARNING, "Disc statistics save failed", ex);
                }
            });
        } catch (RejectedExecutionException ignored) {
            // A statistics update must never block playback.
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
        worker.shutdown();
        pending.forEach(future -> future.cancel(true));
        http.close();
    }
}
