package com.ashbill.trainresync.chat;

import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.entity.player.Player;

import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

/** UUID delivery runs on the server thread. Live UI and command replies never create mail. */
public record PlayerNotice(String sender, String title, String body) {
    private static final Logger LOGGER = LogUtils.getLogger();
    public enum Mode { CHAT, CHAT_OR_MAIL, TITLE }

    public void send(MinecraftServer server, UUID target, boolean mailIfOffline) {
        send(server, target, mailIfOffline ? Mode.CHAT_OR_MAIL : Mode.CHAT);
    }

    public void send(MinecraftServer server, UUID target, Mode mode) {
        var player = server.getPlayerList().getPlayer(target);
        if (player == null) {
            if (mode == Mode.CHAT_OR_MAIL) mail(target);
        } else if (mode == Mode.TITLE) {
            sendTitle(player);
        } else {
            chat(player, Component.literal("【" + sender + "】" + body));
        }
    }

    public void sendTitle(ServerPlayer player) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 50, 10));
        player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(body)));
        player.connection.send(new ClientboundSetTitleTextPacket(Component.literal(title)));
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
