package com.ashbill.trainresync.server;

import com.ashbill.trainresync.config.TrainResyncConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@Mod.EventBusSubscriber(modid = "trainresync", value = Dist.DEDICATED_SERVER)
public final class TabPerformance {
    private static final long SECOND = TimeUnit.SECONDS.toNanos(1);
    private static boolean enabled;
    private static long lastUpdate;

    @SubscribeEvent
    public static void start(ServerStartedEvent event) {
        lastUpdate = System.nanoTime() - SECOND;
        try {
            var file = TrainResyncConfig.file(FMLPaths.CONFIGDIR.get(), "trainresync.json");
            enabled = TrainResyncConfig.load(file).tabPerformance();
        } catch (IOException e) {
            enabled = false;
            LogUtils.getLogger().error("Could not load Tab performance configuration", e);
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (!enabled || event.phase != TickEvent.Phase.END) return;
        long now = System.nanoTime();
        if (now - lastUpdate < SECOND) return;
        var server = event.getServer();
        if (server.getPlayerCount() == 0) return;
        lastUpdate = now;
        var line = format(server.getAverageTickTime());
        for (var player : server.getPlayerList().getPlayers()) {
            // Leave Forge's stored footer intact so repeated updates never append to our own line.
            var original = player.getTabListFooter();
            var footer = original.getString().isEmpty() ? line : Component.empty().append(original).append("\n").append(line);
            player.connection.send(new ClientboundTabListPacket(player.getTabListHeader(), footer));
        }
    }

    private static Component format(float mspt) {
        float tps = mspt > 0 ? Math.min(20f, 1000f / mspt) : 20f;
        ChatFormatting color = mspt < 40 ? ChatFormatting.GREEN : mspt <= 50 ? ChatFormatting.YELLOW : ChatFormatting.RED;
        return Component.literal("TPS ").withStyle(ChatFormatting.GRAY)
                .append(number(tps, color)).append("  |  MSPT ")
                .append(number(mspt, color)).append(" ms");
    }

    private static Component number(float value, ChatFormatting color) {
        return Component.literal(String.format(Locale.ROOT, "%.1f", value)).withStyle(color);
    }
}
