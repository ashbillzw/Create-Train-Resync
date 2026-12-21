package com.ashbill.trainresync.disc;

import com.ashbill.trainresync.disc.DiscNetwork.Reply;
import com.ashbill.trainresync.disc.DiscNetwork.Request;
import com.ashbill.trainresync.sponsorship.PlayerSponsorship;
import com.github.tartaricacid.netmusic.init.InitItems;
import com.github.tartaricacid.netmusic.inventory.ComputerMenu;
import com.github.tartaricacid.netmusic.item.ItemMusicCD;
import com.github.tartaricacid.netmusic.item.ItemMusicCD.SongInfo;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerListener;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.loading.FMLPaths;

public final class DiscBurner implements ContainerListener {
    private static DiscLibrary library;
    private static final Map<UUID, DiscBurner> sessions = new HashMap<>();
    private static final Map<UUID, Long> nextSpeech = new HashMap<>();

    private final ServerPlayer player;
    private final ComputerMenu menu;
    private SongInfo source;
    private VoiceCatalog choices = VoiceCatalog.EMPTY;
    private DiscLibrary.Track previous;
    private CompletableFuture<DiscLibrary.Track> pending;
    private Request active;
    private ItemStack input, snapshot;

    @SubscribeEvent
    public static void start(ServerStartingEvent event) {
        try {
            library = DiscLibrary.open(FMLPaths.CONFIGDIR.get().resolve("trainresync/disc-burner.json"));
        } catch (IOException | RuntimeException e) {
            LogUtils.getLogger().error("Disc burner unavailable", e);
        }
    }

    @SubscribeEvent
    public static void stop(ServerStoppingEvent event) {
        sessions.values().forEach(DiscBurner::cancel);
        sessions.clear();
        nextSpeech.clear();
        if (library != null) library.close();
        library = null;
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (library != null && event.getEntity() instanceof ServerPlayer player && DiscNetwork.supported(player))
            new Reply(-1, 0, "ready", "", "", 0).send(player);
    }

    @SubscribeEvent
    public static void open(PlayerContainerEvent.Open event) {
        if (library == null || !(event.getEntity() instanceof ServerPlayer player)
                || !(event.getContainer() instanceof ComputerMenu menu)
                || !DiscNetwork.supportsVoices(player.connection.connection)) return;
        release(player);
        var session = new DiscBurner(player, menu);
        sessions.put(player.getUUID(), session);
        library.voices().thenAcceptAsync(catalog -> {
            if (sessions.get(player.getUUID()) != session || player.containerMenu != menu) return;
            session.choices = catalog;
            new DiscNetwork.Choices(menu.containerId, catalog).send(player);
        }, player.server);
    }

    @SubscribeEvent
    public static void close(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player) release(player);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) release(player);
    }

    private static void release(ServerPlayer player) {
        var old = sessions.remove(player.getUUID());
        if (old != null) {
            old.menu.removeSlotListener(old);
            old.cancel();
        }
    }

    private DiscBurner(ServerPlayer player, ComputerMenu menu) {
        this.player = player;
        this.menu = menu;
        menu.addSlotListener(this);
    }

    static void request(ServerPlayer player, Request request) {
        if (library == null || player == null || !(player.containerMenu instanceof ComputerMenu menu)
                || request.menu() != menu.containerId || !menu.stillValid(player) || player.isSpectator()) return;
        var session = sessions.get(player.getUUID());
        if (session != null && session.menu != menu) release(player);
        sessions.computeIfAbsent(player.getUUID(), id -> new DiscBurner(player, menu)).handle(request);
    }

    public static void played(String url) {
        if (library != null) library.played(url);
    }

    private void handle(Request req) {
        if (req.action() == DiscNetwork.Action.CANCEL) {
            cancel();
            previous = null;
            source = null;
            return;
        }
        if (pending != null || PlayerSponsorship.waiting(player)) {
            reply(req, "failed");
            return;
        }
        if (req.action() == DiscNetwork.Action.SELECT) {
            ItemStack carried = menu.getCarried();
            source = carried.is(InitItems.MUSIC_CD.get()) ? ItemMusicCD.getSongInfo(carried) : null;
            if (source == null || source.songUrl.isBlank()) {
                source = null;
                reply(req, "failed");
            } else reply(req, "selected");
            return;
        }
        if (!writable() || req.title().length() > 256 || (req.action() != DiscNetwork.Action.DUPLICATE && req.title().isBlank())) {
            reply(req, "failed");
            return;
        }
        switch (req.action()) {
            case DUPLICATE -> {
                if (source == null || ItemMusicCD.getSongInfo(menu.getSlot(0).getItem()) != null) reply(req, "failed");
                else write(req, source.clone());
            }
            case REPEAT -> {
                if (previous == null) reply(req, "failed");
                else burn(req, previous);
            }
            case SPEECH -> {
                String text = req.text().strip();
                boolean picker = DiscNetwork.supportsVoices(player.connection.connection);
                if ((picker ? !choices.contains(req.voice()) : !req.voice().isEmpty())
                        || text.isEmpty() || text.codePointCount(0, text.length()) > 400) {
                    reply(req, "speech_failed");
                    return;
                }
                long now = System.nanoTime();
                int cooldown = library.cooldownSeconds();
                UUID id = player.getUUID();
                if (cooldown > 0) {
                    long left = nextSpeech.getOrDefault(id, now) - now;
                    if (left > 0) {
                        new Reply(req.menu(), req.id(), "cooldown", "", "",
                                (int) (TimeUnit.NANOSECONDS.toSeconds(left - 1) + 1)).send(player);
                        return;
                    }
                    nextSpeech.put(id, now + TimeUnit.SECONDS.toNanos(cooldown));
                }
                follow(req, library.synthesize(id, req.voice(), text));
            }
            case FILE -> {
                var upload = library.upload(player.getUUID());
                new Reply(req.menu(), req.id(), "upload", upload.path(), upload.token(), 0).send(player);
                follow(req, upload.result());
            }
        }
    }

    private void follow(Request req, CompletableFuture<DiscLibrary.Track> job) {
        var server = player.server;
        previous = null;
        input = menu.getSlot(0).getItem();
        snapshot = input.copy();
        active = req;
        pending = job;
        job.whenComplete((track, error) -> server.execute(() -> {
            if (pending != job) return;
            pending = null;
            if (player.containerMenu != menu || player.hasDisconnected() || !menu.stillValid(player)) return;
            if (player.isSpectator() || PlayerSponsorship.waiting(player) || !unchanged()) reply(req, "failed");
            else if (error != null) reply(req, req.action() == DiscNetwork.Action.SPEECH ? "speech_failed" : "upload_failed");
            else {
                previous = track;
                burn(req, track);
            }
        }));
    }

    private boolean writable() {
        var stack = menu.getSlot(0).getItem();
        if (!stack.is(InitItems.MUSIC_CD.get()) || menu.getSlot(1).hasItem()) return false;
        SongInfo old = ItemMusicCD.getSongInfo(stack);
        return old == null || !old.readOnly;
    }

    private boolean unchanged() {
        return menu.getSlot(0).getItem() == input && ItemStack.matches(input, snapshot) && writable();
    }

    @Override public void slotChanged(AbstractContainerMenu owner, int slot, ItemStack stack) {
        if (pending != null && (slot == 0 || slot == 1) && !unchanged()) {
            cancel();
            reply(active, "failed");
        }
    }

    @Override public void dataChanged(AbstractContainerMenu owner, int key, int value) {}

    @SubscribeEvent
    public static void checkAccess(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || sessions.isEmpty() || !(event.player instanceof ServerPlayer player)) return;
        var session = sessions.get(player.getUUID());
        if (session != null && session.pending != null && (player.isSpectator() || PlayerSponsorship.waiting(player))) {
            session.cancel();
            session.reply(session.active, "failed");
        }
    }

    private void cancel() {
        var job = pending;
        pending = null;
        if (job != null) job.cancel(false);
    }

    private void burn(Request req, DiscLibrary.Track track) {
        SongInfo song = new SongInfo();
        song.songUrl = track.url();
        song.songTime = track.seconds();
        song.songName = req.title().strip();
        song.readOnly = req.readOnly();
        write(req, song);
    }

    private void write(Request req, SongInfo song) {
        menu.setSongInfo(song);
        menu.broadcastChanges();
        reply(req, menu.getSlot(1).hasItem() ? "done" : "failed");
    }

    private void reply(Request req, String state) {
        new Reply(req.menu(), req.id(), state, "", "", 0).send(player);
    }
}
