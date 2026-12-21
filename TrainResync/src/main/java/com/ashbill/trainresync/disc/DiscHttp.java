package com.ashbill.trainresync.disc;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class DiscHttp implements AutoCloseable {
    private static final int MAX_BYTES = 32 * 1024 * 1024;
    private static final Pattern RANGE = Pattern.compile("bytes=([0-9]{1,12})-([0-9]{0,12})");

    interface Receiver {
        void submit(UUID player, Path file, CompletableFuture<DiscLibrary.Track> result);
    }

    private record Ticket(UUID player, CompletableFuture<DiscLibrary.Track> result) {}

    private final String uploadPath;
    private final Path staging;
    private final Receiver receiver;
    private final ConcurrentHashMap<String, Ticket> tickets = new ConcurrentHashMap<>();
    private final HttpServer http;
    private final ExecutorService threads = DiscLibrary.executor("Disc upload", 4);

    DiscHttp(int port, String serverId, Path localTracks, Path staging, Receiver receiver) throws IOException {
        uploadPath = "/api/discs/v1/upload?server=" + serverId;
        this.staging = staging;
        this.receiver = receiver;
        http = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 16);
        http.createContext("/api/discs/v1/upload", this::put);
        // Public playback is served by Nginx. Only enable this fallback in loopback test mode.
        if (localTracks != null) {
            String base = "/discs/" + serverId + "/";
            http.createContext(base, request -> play(request, localTracks, base));
        }
        http.setExecutor(threads);
        http.start();
    }

    DiscLibrary.Upload accept(UUID owner, CompletableFuture<DiscLibrary.Track> result) {
        String token = UUID.randomUUID().toString();
        String auth = "Bearer " + token;
        tickets.put(auth, new Ticket(owner, result));
        result.whenComplete((value, error) -> tickets.remove(auth));
        return new DiscLibrary.Upload(token, uploadPath, result);
    }

    private void put(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!"PUT".equals(exchange.getRequestMethod()) || !exchange.getRequestURI().toString().equals(uploadPath)) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            Ticket ticket = auth == null ? null : tickets.remove(auth);
            if (ticket == null || ticket.result.isDone()) {
                exchange.sendResponseHeaders(403, -1);
                return;
            }
            Path input = null;
            try {
                ticket.result.whenCompleteAsync((value, error) -> {
                    if (error != null) exchange.close();
                });
                input = Files.createTempFile(staging, "upload-", ".tmp");
                try (OutputStream sink = Files.newOutputStream(input)) {
                    InputStream source = exchange.getRequestBody();
                    byte[] buffer = new byte[32768];
                    int total = 0;
                    for (int count; (count = source.read(buffer)) >= 0;) {
                        if (ticket.result.isDone()) return;
                        total += count;
                        if (total > MAX_BYTES) {
                            exchange.sendResponseHeaders(413, -1);
                            ticket.result.completeExceptionally(new IOException("Disc upload too large"));
                            return;
                        }
                        sink.write(buffer, 0, count);
                    }
                }
                exchange.sendResponseHeaders(202, -1);
                receiver.submit(ticket.player, input, ticket.result);
                input = null; // The queue now owns this file.
            } catch (IOException ex) {
                ticket.result.completeExceptionally(ex);
                throw ex;
            } finally {
                if (input != null) DiscMedia.discard(input);
            }
        }
    }

    private static void play(HttpExchange exchange, Path tracks, String base) throws IOException {
        try (exchange) {
            boolean head = exchange.getRequestMethod().equals("HEAD");
            String name = exchange.getRequestURI().getRawPath().substring(base.length());
            if ((!head && !exchange.getRequestMethod().equals("GET"))
                    || !name.matches("[0-9a-f]{64}\\.mp3") || !Files.isRegularFile(tracks.resolve(name))) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            Path file = tracks.resolve(name);
            long size = Files.size(file), start = 0, end = size - 1;
            String range = exchange.getRequestHeaders().getFirst("Range");
            if (range != null) {
                Matcher match = RANGE.matcher(range);
                if (match.matches()) {
                    start = Long.parseLong(match.group(1));
                    if (!match.group(2).isEmpty()) end = Math.min(end, Long.parseLong(match.group(2)));
                } else {
                    start = size;
                }
                if (start > end) {
                    exchange.getResponseHeaders().set("Content-Range", "bytes */" + size);
                    exchange.sendResponseHeaders(416, -1);
                    return;
                }
                exchange.getResponseHeaders().set("Content-Range", "bytes " + start + "-" + end + "/" + size);
            }
            exchange.getResponseHeaders().set("Accept-Ranges", "bytes");
            exchange.getResponseHeaders().set("Content-Type", "audio/mpeg");
            exchange.getResponseHeaders().set("Content-Length", Long.toString(end - start + 1));
            exchange.sendResponseHeaders(range == null ? 200 : 206, head ? -1 : end - start + 1);
            if (!head) try (InputStream input = Files.newInputStream(file)) {
                input.skipNBytes(start);
                byte[] buffer = new byte[32768];
                long left = end - start + 1;
                while (left > 0) {
                    int n = input.read(buffer, 0, (int) Math.min(left, buffer.length));
                    if (n < 0) break;
                    exchange.getResponseBody().write(buffer, 0, n);
                    left -= n;
                }
            }
        }
    }

    @Override
    public void close() {
        http.stop(0);
        threads.shutdownNow();
    }
}
