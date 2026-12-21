package com.ashbill.trainresync.disc.client;

import com.ashbill.trainresync.disc.VoiceCatalog;
import com.ashbill.trainresync.disc.DiscNetwork.Action;
import com.ashbill.trainresync.disc.DiscNetwork.Reply;
import com.ashbill.trainresync.disc.DiscNetwork.Request;
import com.github.tartaricacid.netmusic.inventory.ComputerMenu;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraftforge.fml.loading.FMLPaths;

/** Client state belongs to one connection and one open Net Music computer. */
public final class DiscClient {
    private static WeakReference<ClientPacketListener> connection = new WeakReference<>(null);
    private static long cooldownEnd;
    private static int sequence;
    private static String status = "";
    private static ComputerMenu owner;
    private static Object selected, previous;
    private record Speech(String text, String voice) {}
    private static Path file;
    private static CompletableFuture<?> transfer;

    public static boolean available() {
        var current = Minecraft.getInstance().getConnection();
        return current != null && current == connection.get();
    }
    public static int cooldown() {
        return (int) Math.max(0, (cooldownEnd - System.currentTimeMillis() + 999) / 1000);
    }
    public static String status() { return status; }

    public static void voices(int menu, VoiceCatalog catalog) {
        var mc = Minecraft.getInstance();
        if (available() && mc.player != null && mc.player.containerMenu.containerId == menu
                && mc.screen instanceof VoicePicker.Host host) host.trainresync$voices(catalog);
    }

    public static void speech(String text, String title, boolean readOnly, String voice) {
        selected = new Speech(text, voice);
        send(selected.equals(previous) ? Action.REPEAT : Action.SPEECH, text, title, readOnly);
    }

    public static void upload(Path path, String title, boolean readOnly) {
        selected = path;
        file = path.equals(previous) ? null : path;
        send(file == null ? Action.REPEAT : Action.FILE, "", title, readOnly);
    }

    public static void copy() { send(Action.SELECT, "", "", false); }
    public static void duplicate() { send(Action.DUPLICATE, "", "", false); }

    public static void cancel() {
        if (owner != null && current()) send(Action.CANCEL, "", "", false);
        clear();
    }

    public static void clear() {
        sequence++;
        if (transfer != null) transfer.cancel(true);
        transfer = null;
        owner = null;
        selected = previous = file = null;
        status = "";
    }

    private static boolean current() {
        var player = Minecraft.getInstance().player;
        return available() && player != null && player.containerMenu == owner;
    }

    private static void send(Action action, String text, String title, boolean readOnly) {
        var player = Minecraft.getInstance().player;
        if (!available() || player == null || !(player.containerMenu instanceof ComputerMenu menu)) return;
        owner = menu;
        status = action == Action.FILE ? "upload" : "busy";
        if (action == Action.SPEECH || action == Action.FILE) previous = null;
        new Request(menu.containerId, ++sequence, action, text, title, readOnly,
                action == Action.SPEECH ? ((Speech) selected).voice() : "").send();
    }

    public static void receive(Reply msg) {
        var mc = Minecraft.getInstance();
        if (msg.menu() == -1 && msg.state().equals("ready")) {
            clear();
            connection = new WeakReference<>(mc.getConnection());
            cooldownEnd = 0;
            return;
        }
        if (msg.id() != sequence || !current() || owner == null || msg.menu() != owner.containerId) return;
        switch (msg.state()) {
            case "upload" -> {
                if (file == null || !status.equals("upload")) return;
                Path local = file;
                file = null;
                try {
                    if (!DiscSourceRow.accepts(local) || !Files.isRegularFile(local))
                        throw new IOException("Expected an audio file");
                    URI target = target(msg.path(), mc.hasSingleplayerServer());
                    var body = HttpRequest.BodyPublishers.ofFile(local);
                    if (body.contentLength() <= 0 || body.contentLength() > 32L * 1024 * 1024)
                        throw new IOException("Invalid audio length");
                    HttpRequest request = HttpRequest.newBuilder(target).timeout(Duration.ofSeconds(180))
                            .header("Authorization", "Bearer " + msg.token()).PUT(body).build();
                    var response = Transport.CLIENT.sendAsync(request, HttpResponse.BodyHandlers.discarding());
                    transfer = response;
                    response.whenCompleteAsync((res, ex) -> {
                        if (sequence != msg.id() || !current() || !status.equals("upload")) return;
                        if (ex != null || res.statusCode() != 202) uploadFailed();
                        else status = "convert";
                    }, mc);
                } catch (IOException | RuntimeException ex) {
                    uploadFailed();
                }
            }
            case "selected" -> status = "";
            case "done" -> {
                previous = selected;
                status = "done";
            }
            case "cooldown" -> {
                cooldownEnd = System.currentTimeMillis() + 1000L * msg.cooldown();
                status = "";
            }
            case "upload_failed" -> status = status.equals("convert") ? "convert_failed" : "upload_failed";
            case "speech_failed" -> status = "speech_failed";
            default -> status = "failed";
        }
    }

    private static void uploadFailed() {
        cancel();
        status = "upload_failed";
    }

    private static final class Transport {
        static final HttpClient CLIENT = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    private static URI target(String path, boolean local) throws IOException {
        if (!path.equals("/api/discs/v1/upload?server=create-cn") && !path.equals("/api/discs/v1/upload?server=train-cn"))
            throw new IOException("Unexpected upload route");
        if (local) {
            var settings = FMLPaths.CONFIGDIR.get().resolve("trainresync/disc-burner.json");
            int port = JsonParser.parseString(Files.readString(settings)).getAsJsonObject().get("port").getAsInt();
            return URI.create("http://127.0.0.1:" + port + path);
        }
        URI origin = origin(System.getProperty("niijima.webBaseUrl", ""));
        if (origin == null) {
            var settings = FMLPaths.CONFIGDIR.get().resolve("trainresync/endpoints.json");
            origin = origin(JsonParser.parseString(Files.readString(settings)).getAsJsonObject().get("webBaseUrl").getAsString());
        }
        if (origin == null) throw new IOException("No trusted upload origin");
        return origin.resolve(path);
    }

    private static URI origin(String value) {
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getRawUserInfo() == null
                    && (uri.getRawPath().isEmpty() || uri.getRawPath().equals("/")) && uri.getRawQuery() == null
                    && uri.getRawFragment() == null && uri.getPort() != 0 && uri.getPort() <= 65535 ? uri : null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
