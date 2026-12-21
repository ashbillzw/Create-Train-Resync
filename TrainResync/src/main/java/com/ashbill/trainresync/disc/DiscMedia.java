package com.ashbill.trainresync.disc;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

import static java.nio.charset.StandardCharsets.UTF_8;

final class DiscMedia {
    private static final String FORMATS = "wav,mp3,flac,ogg,aac,mov,mp4,m4a,3gp,3g2,mj2,matroska,webm";
    private final String ffmpeg;
    private final URI api;
    private final Path key;
    private final HttpClient client = HttpClient.newBuilder()
            .proxy(ProxySelector.of(null)).connectTimeout(Duration.ofSeconds(4)).build();

    DiscMedia(String ffmpeg, int port, Path key) {
        this.ffmpeg = ffmpeg;
        this.api = URI.create("http://127.0.0.1:" + port);
        this.key = key;
    }

    private HttpRequest.Builder request(String path) throws IOException {
        return HttpRequest.newBuilder(api.resolve(path))
                .header("Authorization", "Bearer " + Files.readString(key, UTF_8).strip());
    }

    VoiceCatalog voices() throws IOException, InterruptedException {
        var query = request("/v1/voices").timeout(Duration.ofSeconds(5)).GET().build();
        var response = client.send(query, HttpResponse.BodyHandlers.ofString(UTF_8));
        if (response.statusCode() != 200) throw new IOException("Voice list HTTP " + response.statusCode());
        return VoiceCatalog.parse(response.body());
    }

    void synthesize(String voice, String text, Path output) throws IOException, InterruptedException {
        JsonObject body = new JsonObject();
        body.addProperty("model", "tts-1");
        body.addProperty("voice", voice);
        body.addProperty("input", text);
        body.addProperty("response_format", "wav");
        HttpRequest request = request("/v1/audio/speech").timeout(Duration.ofSeconds(100))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
        HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200) throw new IOException("TTS HTTP " + response.statusCode());
        Files.write(output, response.body());
    }

    int encode(Path input, Path output) throws IOException, InterruptedException {
        // ffmpeg reads only the inherited seekable file descriptor. No external references or playlists.
        Process process = new ProcessBuilder(ffmpeg, "-nostdin", "-v", "error", "-xerror", "-threads", "1",
                "-protocol_whitelist", "fd", "-format_whitelist", FORMATS, "-i", "fd:",
                "-map", "0:a:0", "-map_metadata", "-1", "-map_chapters", "-1", "-t", "901",
                "-ar", "44100", "-ac", "1", "-c:a", "libmp3lame", "-b:a", "64k",
                "-nostats", "-stats_period", "600", "-progress", "pipe:1", "-f", "mp3", "-y", output.toString())
                .redirectInput(input.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (InputStream progress = process.getInputStream()) {
            if (!process.waitFor(60, TimeUnit.SECONDS) || process.exitValue() != 0)
                throw new IOException("Disc transcoding failed");
            Properties result = new Properties();
            result.load(progress);
            long micros = Long.parseLong(result.getProperty("out_time_us", "0"));
            if (micros <= 0 || micros > 900_000_000) throw new IOException("Invalid disc duration");
            return (int) ((micros + 999_999) / 1_000_000);
        } finally {
            if (process.isAlive()) process.destroyForcibly().waitFor();
        }
    }

    static void discard(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ex) {
            System.getLogger("DiscLibrary").log(System.Logger.Level.WARNING, "Disc temporary file cleanup failed", ex);
        }
    }

    static String digest(Path file) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream stream = Files.newInputStream(file)) {
            byte[] buffer = new byte[32768];
            for (int count; (count = stream.read(buffer)) != -1;) digest.update(buffer, 0, count);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    static String digest(String text) {
        return HexFormat.of().formatHex(sha256().digest(text.getBytes(UTF_8)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
