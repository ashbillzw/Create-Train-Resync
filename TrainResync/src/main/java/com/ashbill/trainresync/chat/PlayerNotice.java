package com.ashbill.trainresync.chat;

import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.entity.player.Player;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

/** UUID delivery runs on the server thread. Live UI and command replies never create mail. */
public record PlayerNotice(String sender, String title, String body) {
    private static final Logger LOGGER = LogUtils.getLogger();

    public void send(MinecraftServer server, UUID target, boolean mailIfOffline) {
        var player = server.getPlayerList().getPlayer(target);
        if (player != null) {
            chat(player, Component.literal("【" + sender + "】" + body));
        } else if (mailIfOffline) {
            mail(target);
        }
    }

    public static void chat(Player player, Component message) {
        player.sendSystemMessage(message);
    }

    public static void actionBar(Player player, Component message) {
        player.displayClientMessage(message, true);
    }

    // Keep vanilla source routing (including console), lazy evaluation and operator feedback.
    public static void reply(CommandSourceStack source, Supplier<Component> message, boolean broadcast) {
        source.sendSuccess(message, broadcast);
    }

    public static void failure(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message));
    }

    public void mail(UUID target) {
        try {
            if (!ModList.get().isLoaded("email") || !InboxDelivery.send(target, this))
                LOGGER.warn("System mail unavailable or rejected for {} ({})", target, title);
        } catch (RuntimeException | LinkageError error) {
            // Delivery must not interrupt order settlement or the next player's notification.
            LOGGER.error("System mail failed for {} ({})", target, title, error);
        }
    }
}
