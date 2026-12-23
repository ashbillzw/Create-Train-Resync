package com.ashbill.trainresync.client;

import com.cinemamod.mcef.MCEF;
import com.ashbill.trainresync.config.TrainResyncConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.GameShuttingDownEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.browser.CefMessageRouter;
import org.cef.callback.CefQueryCallback;
import org.cef.handler.CefMessageRouterHandlerAdapter;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Client-side status pings leased by the visible game-entry panel. */
@Mod.EventBusSubscriber(modid = "trainresync", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class GameMenuStatus {
    private static final List<Node> NODES = List.of(
            new Node("mc1", 25591), new Node("mc5", 25591),
            new Node("mc2", 25590), new Node("mc6", 25590));
    private static volatile long lastRead = Long.MIN_VALUE;
    private static final ScheduledExecutorService PROBES = Executors.newScheduledThreadPool(4, task -> {
        Thread thread = new Thread(task, "Niijima menu ping");
        thread.setDaemon(true);
        return thread;
    });
    private static TrainResyncConfig.GameMenu settings = TrainResyncConfig.GameMenu.DEFAULT;

    private GameMenuStatus() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        if (!ModList.get().isLoaded("mcef") || !ModList.get().isLoaded("fancymenu")) return;
        event.enqueueWork(() -> {
            try {
                settings = TrainResyncConfig.load(TrainResyncConfig.file(FMLPaths.CONFIGDIR.get(), "trainresync.json")).gameMenu();
            } catch (java.io.IOException failure) {
                com.mojang.logging.LogUtils.getLogger().warn("Using default game menu timings", failure);
            }
            MinecraftForge.EVENT_BUS.addListener(GameMenuStatus::stop);
            Bridge.install();
        });
    }

    // Minecraft's Util clock can call GLFW after the window has shut down.
    private static long nowMs() {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
    }

    private static synchronized void stop(GameShuttingDownEvent event) {
        PROBES.shutdownNow();
    }

    private static synchronized void schedule(Node node, long delayMs) {
        if (!PROBES.isShutdown()) PROBES.schedule(node::probe, delayMs, TimeUnit.MILLISECONDS);
    }

    private static boolean active() {
        return !PROBES.isShutdown() && lastRead != Long.MIN_VALUE && nowMs() - lastRead < settings.inactiveTimeoutMs()
                && Minecraft.getInstance().level == null;
    }

    // Keep optional MCEF linkage out of setup when the mod is absent.
    private static final class Bridge {
        private static final String SAVE_HISTORY = "openingHistory:";
        private static final int MAX_TRACKS = 64;
        private static final int MAX_BYTES = 8192;
        private static final Pattern TRACK = Pattern.compile("bg-video-[0-9]{2,6}-[a-z]{1,96}\\.mp4");

        private static void install() {
            if (MCEF.isInitialized()) register();
            else MCEF.scheduleForInit(ok -> { if (ok) register(); });
        }

        private static void register() {
            for (Node node : NODES) schedule(node, 0);
            var config = new CefMessageRouter.CefMessageRouterConfig("niijimaServerStatus", "niijimaCancelServerStatus");
            MCEF.getClient().getHandle().addMessageRouter(CefMessageRouter.create(config, new CefMessageRouterHandlerAdapter() {
                @Override
                public boolean onQuery(CefBrowser browser, CefFrame frame, long id, String request,
                                       boolean persistent, CefQueryCallback callback) {
                    if ("firstOpening".equals(request) || "openingPlayed".equals(request)
                            || "openingHistory".equals(request) || (request != null && request.startsWith(SAVE_HISTORY))) {
                        if (persistent || !isPage(frame, "/v3/opening.html")) return false;
                        CefFrame home = frame.getParent();
                        if (!isPage(home, "/v3/") || !isMenuShell(home.getParent())) return false;
                        // The original empty marker alone controls first play, including for older pages.
                        Path played = FMLPaths.GAMEDIR.get().resolve(".niijima-opening-1.6");
                        Path history = played.resolveSibling(".niijima-opening-1.6.history");
                        try {
                            if ("firstOpening".equals(request)) {
                                callback.success(Boolean.toString(Files.notExists(played)));
                            } else if ("openingPlayed".equals(request)) {
                                if (Files.notExists(played)) Files.createFile(played);
                                callback.success("");
                            } else if ("openingHistory".equals(request)) {
                                callback.success(readHistory(history));
                            } else {
                                if (request.length() > SAVE_HISTORY.length() + MAX_BYTES) throw new IOException();
                                saveHistory(history, request.substring(SAVE_HISTORY.length()));
                                callback.success("ok");
                            }
                        } catch (IOException | SecurityException | UnsupportedOperationException e) {
                            callback.failure(1, "Unable to access opening state");
                        }
                        return true;
                    }
                    if ("playerName".equals(request)) {
                        if (persistent || !isFeedbackForm(frame)) return false;
                        JsonObject result = new JsonObject();
                        result.addProperty("name", Minecraft.getInstance().getUser().getName());
                        callback.success(result.toString());
                        return true;
                    }
                    if (!frame.isMain() || !trusted(frame.getURL(), "click".equals(request))) return false;
                    if ("click".equals(request)) {
                        Minecraft client = Minecraft.getInstance();
                        client.execute(() -> client.getSoundManager().play(
                                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F)));
                        callback.success("{}");
                        return true;
                    }
                    if (!"read".equals(request)) return false;
                    lastRead = nowMs();
                    JsonObject result = new JsonObject();
                    JsonObject nodes = new JsonObject();
                    for (Node node : NODES) {
                        JsonObject sample = node.snapshot;
                        boolean fresh = sample.has("sampledAt") && System.currentTimeMillis() - sample.get("sampledAt").getAsLong()
                                <= (long) settings.probeIntervalMs() + settings.probeTimeoutMs();
                        nodes.add(node.id, fresh ? sample : new JsonObject());
                    }
                    result.add("nodes", nodes);
                    JsonObject timings = new JsonObject();
                    timings.addProperty("probeIntervalMs", settings.probeIntervalMs());
                    timings.addProperty("probeTimeoutMs", settings.probeTimeoutMs());
                    timings.addProperty("inactiveTimeoutMs", settings.inactiveTimeoutMs());
                    result.add("gameMenu", timings);
                    callback.success(result.toString());
                    return true;
                }
            }));
        }

        // Only return album names to the page, even if the local file has been replaced.
        private static boolean validHistory(String data) {
            String[] tracks = data.split("\n", MAX_TRACKS + 1);
            if (tracks.length > MAX_TRACKS) return false;
            var seen = new HashSet<String>();
            for (String track : tracks)
                if (!TRACK.matcher(track).matches() || !seen.add(track)) return false;
            return true;
        }

        private static String readHistory(Path file) throws IOException {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return "";
            try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                byte[] bytes = input.readNBytes(MAX_BYTES + 1);
                if (bytes.length > MAX_BYTES) return "";
                String data = new String(bytes, StandardCharsets.US_ASCII);
                return validHistory(data) ? data : "";
            }
        }

        private static void saveHistory(Path file, String data) throws IOException {
            if (!validHistory(data) || (!Files.notExists(file, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))) throw new IOException();
            // A quick quit can precede Chromium's storage flush. Acknowledge only after replacement.
            Path temp = Files.createTempFile(file.getParent(), ".niijima-opening-", ".tmp");
            try {
                Files.writeString(temp, data, StandardCharsets.US_ASCII, StandardOpenOption.WRITE,
                        StandardOpenOption.SYNC, LinkOption.NOFOLLOW_LINKS);
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        }

        // Only the feedback form may ask, directly in the local menu or inside its feedback event.
        private static boolean isFeedbackForm(CefFrame frame) {
            if (!isPage(frame, "/v3/feedback/")) return false;
            CefFrame host = frame.getParent();
            if (isPage(host, "/v3/events/feedback-v1.6/")) host = host.getParent();
            return isMenuShell(host);
        }

        private static boolean isMenuShell(CefFrame host) {
            if (host == null || !host.isValid() || !host.isMain()) return false;
            String address = host.getURL();
            if (address == null) return false;
            try {
                URI url = URI.create(address);
                return "file".equals(url.getScheme()) && url.getAuthority() == null
                        && Path.of(url).normalize().equals(FMLPaths.CONFIGDIR.get()
                                .resolve("fancymenu/assets/niijima/base.html").toAbsolutePath().normalize());
            } catch (IllegalArgumentException ignored) {
                return false;
            }
        }

        private static boolean isPage(CefFrame frame, String path) {
            if (frame == null || !frame.isValid() || frame.isMain()) return false;
            String address = frame.getURL();
            return address != null && ("https://mc1.ashbill.com:25572" + path).equals(address.split("[?#]", 2)[0]);
        }
    }

    private static boolean trusted(String address, boolean click) {
        try {
            URI uri = URI.create(address);
            if ("https".equals(uri.getScheme()) && "mc1.ashbill.com".equals(uri.getHost()) && uri.getPort() == 25572)
                return (click && uri.getPath().startsWith("/v3/")) || List.of("/v3/", "/v3/index.html", "/index-preview.html").contains(uri.getPath());
            return "file".equals(uri.getScheme()) && uri.getPath() != null
                    && uri.getPath().endsWith("/config/fancymenu/assets/niijima/base.html");
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static final class Node {
        private final String id;
        private final int port;
        private volatile JsonObject snapshot = new JsonObject();

        private Node(String id, int port) {
            this.id = id;
            this.port = port;
        }

        private void probe() {
            long started = nowMs();
            try {
                if (!active()) return;
                ServerStatusPinger pinger = new ServerStatusPinger();
                ServerData data = new ServerData(id, id + ".ashbill.com:" + port, false);
                data.ping = -1;
                try {
                    pinger.pingServer(data, () -> {});
                    while (active() && nowMs() - started < settings.probeTimeoutMs() && data.ping < 0) {
                        pinger.tick();
                        Thread.sleep(50);
                    }
                    JsonObject next = new JsonObject();
                    if (active() && data.ping >= 0 && nowMs() - started < settings.probeTimeoutMs()) {
                        next.addProperty("ms", data.ping);
                        if (data.players != null) {
                            next.addProperty("players", data.players.online());
                            JsonArray names = new JsonArray();
                            data.players.sample().stream().limit(3).forEach(player -> names.add(player.getName()));
                            next.add("names", names);
                        }
                    }
                    next.addProperty("sampledAt", System.currentTimeMillis());
                    snapshot = next;
                } finally {
                    pinger.removeAll();
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception failure) {
                snapshot = new JsonObject();
            } finally {
                if (!Thread.currentThread().isInterrupted())
                    schedule(this, Math.max(50, settings.probeIntervalMs() - (nowMs() - started)));
            }
        }
    }
}
