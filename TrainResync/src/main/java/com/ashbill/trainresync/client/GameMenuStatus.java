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

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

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
                    if ("firstOpening".equals(request) || "openingPlayed".equals(request)) {
                        if (persistent || !isPage(frame, "/v3/opening.html")) return false;
                        CefFrame home = frame.getParent();
                        if (!isPage(home, "/v3/") || !isMenuShell(home.getParent())) return false;
                        Path played = FMLPaths.GAMEDIR.get().resolve(".niijima-opening-1.6");
                        if ("firstOpening".equals(request)) {
                            callback.success(Boolean.toString(Files.notExists(played)));
                        } else {
                            try {
                                if (Files.notExists(played)) Files.createFile(played);
                                callback.success("");
                            } catch (java.io.IOException e) {
                                callback.failure(1, "Unable to save opening state");
                            }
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
