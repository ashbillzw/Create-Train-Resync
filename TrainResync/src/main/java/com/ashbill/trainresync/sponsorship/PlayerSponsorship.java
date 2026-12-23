package com.ashbill.trainresync.sponsorship;

import com.ashbill.trainresync.chat.PlayerNotice;
import com.ashbill.trainresync.mail.WelcomeMail;
import com.ashbill.trainresync.config.TrainResyncConfig;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

@Mod.EventBusSubscriber(modid = "trainresync")
public final class PlayerSponsorship {
    private static final String KEY = "trainresync:sponsorship";
    private static final Map<MinecraftServer, PlayerSponsorship> servers = new HashMap<>();

    private final boolean secondary;
    private final RankFile file;
    private final SponsorshipTime prepared;
    // Only online newcomers appear here. A null sponsor means they're waiting.
    private final Map<UUID, UUID> newcomers = new HashMap<>();
    private Map<UUID, PlayerRank> primary = Map.of();

    private PlayerSponsorship(TrainResyncConfig.Sponsorship cfg, MinecraftServer server) {
        secondary = cfg.secondary();
        prepared = cfg.ranksFile() == null ? null : SponsorshipTime.prepare(server);
        file = cfg.ranksFile() == null ? null : new RankFile(cfg.ranksFile());
    }

    @SubscribeEvent
    public static void start(ServerAboutToStartEvent event) {
        try {
            var cfg = TrainResyncConfig.load(TrainResyncConfig.file(FMLPaths.CONFIGDIR.get(), "trainresync.json")).sponsorship();
            if (cfg.enabled()) servers.put(event.getServer(), new PlayerSponsorship(cfg, event.getServer()));
        } catch (IOException error) {
            if (event.getServer().isDedicatedServer())
                throw new IllegalStateException("Cannot load player sponsorship configuration", error);
            LogUtils.getLogger().warn("Cannot load player sponsorship configuration", error);
        }
    }

    @SubscribeEvent
    public static void installClock(ServerStartingEvent event) {
        var state = servers.get(event.getServer());
        if (state != null && state.prepared != null) state.prepared.install(event.getServer());
    }

    @SubscribeEvent
    public static void ready(ServerStartedEvent event) {
        var state = servers.get(event.getServer());
        if (state != null) state.sync(event.getServer());
    }

    @SubscribeEvent
    public static void refresh(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        var state = servers.get(server);
        if (state == null || server.getTickCount() % (state.secondary ? 100 : 1200) != 0) return;
        state.sync(server);
        if (!state.secondary && state.file != null) {
            var clock = SponsorshipTime.get(server);
            for (var player : server.getPlayerList().getPlayers()) {
                var record = clock.find(player.getStringUUID());
                if (record != null) state.tryDeliverWelcomeMail(player, clock, record);
            }
        }
    }

    private void sync(MinecraftServer server) {
        if (file == null) return; // Legacy standalone config.
        if (!secondary) {
            file.publish(SponsorshipTime.get(server).primaryRanks(Instant.now()));
            return;
        }
        file.poll(next -> server.execute(() -> {
            if (servers.get(server) != this) return;
            primary = next;
            for (var player : server.getPlayerList().getPlayers()) {
                var record = SponsorshipTime.get(server).find(player.getStringUUID());
                if (record != null) reconcile(player, record);
            }
        }));
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        var state = servers.remove(event.getServer());
        if (state != null && state.file != null) state.file.close();
    }

    private static CompoundTag data(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(KEY);
    }

    public static boolean waiting(ServerPlayer player) {
        var state = servers.get(player.server);
        UUID id = player.getUUID();
        return state != null && state.newcomers.containsKey(id) && state.newcomers.get(id) == null;
    }

    private PlayerRank rank(ServerPlayer player, CompoundTag record) {
        var local = PlayerRank.local(record, secondary, Instant.now());
        return local.higher(primary.getOrDefault(player.getUUID(), PlayerRank.NEWCOMER));
    }

    @SubscribeEvent
    public static void join(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag flags = persisted.getCompound(KEY);
        persisted.put(KEY, flags);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        var state = servers.get(player.server);
        var clock = SponsorshipTime.get(player.server);
        var record = clock.onLogin(player.getStringUUID());
        if (state == null) {
            if (flags.contains("previousMode")) {
                if (player.isSpectator() || player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE)
                    player.setGameMode(GameType.byId(flags.getInt("previousMode")));
                flags.remove("previousMode");
            }
            return;
        }
        state.reconcile(player, record);
        state.tryDeliverWelcomeMail(player, clock, record);
    }

    private void tryDeliverWelcomeMail(ServerPlayer player, SponsorshipTime clock, CompoundTag record) {
        if (secondary || file == null) return;
        clock.tryWelcome(record, returning -> net.minecraftforge.fml.ModList.get().isLoaded("email")
                && WelcomeMail.deliver(player, returning));
    }

    private void reconcile(ServerPlayer player, CompoundTag record) {
        if (rank(player, record) == PlayerRank.NEWCOMER) {
            waitForSponsor(player);
            return;
        }
        var flags = data(player);
        newcomers.remove(player.getUUID());
        if (secondary && (!flags.getBoolean("creativeGranted") || flags.contains("previousMode"))) {
            if (!player.isCreative() && !player.setGameMode(GameType.CREATIVE)) return;
            flags.putBoolean("creativeGranted", true);
        } else if (!secondary && flags.contains("previousMode") && player.isSpectator()) {
            if (!player.setGameMode(GameType.SURVIVAL)) return;
        }
        flags.remove("previousMode");
    }

    private void waitForSponsor(ServerPlayer player) {
        newcomers.put(player.getUUID(), null);
        var flags = data(player);
        var current = player.gameMode.getGameModeForPlayer();
        if (!flags.contains("previousMode")) flags.putInt("previousMode", current.getId());
        var waitingMode = secondary ? GameType.ADVENTURE : GameType.SPECTATOR;
        if (current != waitingMode) player.setGameMode(waitingMode);
    }

    @SubscribeEvent
    public static void leave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var state = servers.get(player.server);
        if (state == null) return;
        UUID id = player.getUUID();
        state.newcomers.remove(id);
        for (var entry : state.newcomers.entrySet()) {
            if (!id.equals(entry.getValue())) continue;
            ServerPlayer newcomer = player.server.getPlayerList().getPlayer(entry.getKey());
            entry.setValue(null);
            if (newcomer != null) state.waitForSponsor(newcomer);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        var state = servers.get(player.server);
        UUID id = player.getUUID();
        if (state != null && state.newcomers.containsKey(id) && (state.newcomers.get(id) == null || player.isSpectator())) return;
        SponsorshipTime clock = SponsorshipTime.get(player.server);
        CompoundTag record = clock.find(player.getStringUUID());
        if (record == null) return;
        long ticks = record.getLong("playedTicks") + 1;
        record.putLong("playedTicks", ticks);
        clock.setDirty();
        if (state != null && !state.secondary) {
            if (ticks == PlayerRank.INDEPENDENT) {
                state.newcomers.remove(id);
                state.tryDeliverWelcomeMail(player, clock, record);
            }
            if (ticks == PlayerRank.INDEPENDENT || ticks == PlayerRank.HOUR + 1) state.sync(player.server);
        }
    }

    /** Vanilla's permission-checked /gamemode command, including the server console. */
    public static boolean adminGameMode(ServerPlayer player, GameType mode, CommandSourceStack source, BooleanSupplier change) {
        var state = servers.get(player.server);
        UUID id = player.getUUID();
        if (state == null || !state.newcomers.containsKey(id) ||
                (mode != GameType.SURVIVAL && mode != GameType.CREATIVE)) return change.getAsBoolean();
        UUID sponsor = state.newcomers.remove(id);
        boolean released = false;
        try {
            boolean changed = change.getAsBoolean();
            var actual = player.gameMode.getGameModeForPlayer();
            if (changed && (actual == GameType.SURVIVAL || actual == GameType.CREATIVE)) {
                released = true;
                var clock = SponsorshipTime.get(player.server);
                var record = clock.find(player.getStringUUID());
                record.putBoolean("adminReleased", true);
                record.putLong("adminReleasedAt", System.currentTimeMillis());
                record.putString("adminReleasedBy", source.getEntity() == null ? source.getTextName() : source.getEntity().getStringUUID());
                clock.setDirty();
                data(player).remove("previousMode");
                if (state.secondary) data(player).putBoolean("creativeGranted", true);
                else {
                    state.tryDeliverWelcomeMail(player, clock, record);
                    state.sync(player.server);
                }
            }
            return changed;
        } finally {
            if (!released) state.newcomers.put(id, sponsor);
        }
    }

    @SubscribeEvent
    public static void changeMode(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !waiting(player)) return;
        var allowed = servers.get(player.server).secondary ? GameType.ADVENTURE : GameType.SPECTATOR;
        if (event.getNewGameMode() != allowed) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        for (String name : new String[]{"老带新", "担保", "danbao", "niijima-sponsor"}) {
            event.getDispatcher().register(Commands.literal(name)
                    .requires(source -> servers.containsKey(source.getServer()))
                    .then(Commands.argument("player", EntityArgument.player()).executes(context ->
                            servers.get(context.getSource().getServer()).sponsor(context.getSource(),
                                    context.getSource().getPlayerOrException(), EntityArgument.getPlayer(context, "player")))));
        }
    }

    private int sponsor(CommandSourceStack source, ServerPlayer veteran, ServerPlayer target) {
        var clock = SponsorshipTime.get(veteran.server);
        if (rank(veteran, clock.find(veteran.getStringUUID())) != PlayerRank.VETERAN) {
            PlayerNotice.failure(source, "需要由老玩家担保");
            return 0;
        }
        if (!newcomers.containsKey(target.getUUID())) {
            PlayerNotice.failure(source, "该玩家无需担保");
            return 0;
        }
        target.teleportTo(veteran.serverLevel(), veteran.getX(), veteran.getY(), veteran.getZ(), veteran.getYRot(), veteran.getXRot());
        if (target.level() != veteran.level() || target.distanceToSqr(veteran) > 0.0001) return 0;
        UUID previous = newcomers.put(target.getUUID(), veteran.getUUID());
        GameType mode = secondary ? GameType.CREATIVE : GameType.SURVIVAL;
        if (target.gameMode.getGameModeForPlayer() != mode) target.setGameMode(mode);
        if (target.gameMode.getGameModeForPlayer() != mode) {
            newcomers.put(target.getUUID(), previous);
            return 0;
        }
        // Preserve eligibility for failed deliveries even if the sponsor has since left.
        var record = clock.find(target.getStringUUID());
        record.putBoolean("sponsoredOnce", true);
        clock.setDirty();
        if (secondary) {
            newcomers.remove(target.getUUID());
            data(target).putBoolean("creativeGranted", true);
        } else {
            tryDeliverWelcomeMail(target, clock, record);
        }
        data(target).remove("previousMode");
        PlayerNotice.reply(source, () -> Component.literal("已担保 ").append(target.getName()), false);
        return 1;
    }
}
