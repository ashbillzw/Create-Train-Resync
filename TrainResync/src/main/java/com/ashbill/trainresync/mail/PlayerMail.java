package com.ashbill.trainresync.mail;

import com.ashbill.trainresync.currency.Payment;
import static com.ashbill.trainresync.currency.CoinPlan.Source;
import cat.jiu.core.util.element.Text;
import cat.jiu.email.EmailMain;
import cat.jiu.email.element.Email;
import cat.jiu.email.element.EmailSenderGroup;
import cat.jiu.email.element.Inbox;
import cat.jiu.email.event.EmailSendEvent;
import cat.jiu.email.net.msg.MsgInboxToClient;
import cat.jiu.email.util.EmailUtils;
import com.mojang.logging.LogUtils;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent.Phase;
import org.slf4j.Logger;

import static com.ashbill.trainresync.mail.MailChannel.*;
import static com.ashbill.trainresync.mail.Postage.*;

final class PlayerMail {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final Map<ServerPlayer, Pending> pending = new WeakHashMap<>();
    private record Pending(UUID ticket, UUID request, Offer offer) {}

    // Inbox initializes its name cache at server start. Refresh once after new logins,
    // not for every recipient or every repeated quote.
    private static boolean directoryChanged = true;

    static void joined(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event) {
        directoryChanged = true;
    }

    static void quote(ServerPlayer player, Request request) {
        pending.remove(player);
        process(player, request, null);
    }

    static void confirm(ServerPlayer player, UUID ticket) {
        Pending previous = pending.get(player);
        if (previous == null || !previous.ticket.equals(ticket)) return;
        pending.remove(player);
        process(player, new Request(previous.request, previous.offer.letter()), previous.offer);
    }

    private static void process(ServerPlayer player, Request request, Offer confirmed) {
        try {
            evaluate(player, request, confirmed).send(player);
        } catch (RuntimeException e) {
            LOG.error("Mail request failed for {}", player.getUUID(), e);
            error(request, Result.FAILED).send(player);
        }
    }

    private static Reply error(Request request, Result result) {
        return new Reply(request.id(), result, request.id(), Source.INSUFFICIENT, 0, 0, 0);
    }

    private static Reply evaluate(ServerPlayer player, Request request, Offer confirmed) {
        Letter letter = request.letter();
        if (!letter.valid()) return error(request, Result.FAILED);
        var data = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag tag = data.getCompound("TrainResyncPostage");
        Usage usage = new Usage(tag.getLong("day"), tag.getInt("count"), tag.getLong("week"));
        LocalDate today = LocalDate.now(ZONE);
        Result limit = usage.check(letter, today);
        if (limit != Result.QUOTE) return error(request, limit);

        var payment = new Payment(player, letter.fee());
        if (payment.source == Source.INSUFFICIENT) return error(request, Result.FUNDS);
        var offer = new Offer(letter, recipients(player, letter.to()), payment.source);
        int total = offer.targets().size();
        if (total == 0) return error(request, Result.EMPTY);
        if (!offer.equals(confirmed)) {
            UUID ticket = UUID.randomUUID();
            pending.put(player, new Pending(ticket, request.id(), offer));
            return new Reply(request.id(), Result.QUOTE, ticket, payment.source, total, 0, 0);
        }

        int sent = payment.transact(offer.targets(), target -> deliver(player, target, letter));
        if (sent < 0) return error(request, Result.FUNDS);
        if (sent > 0) {
            Usage next = usage.used(letter, today);
            tag.putLong("day", next.day());
            tag.putInt("count", next.count());
            tag.putLong("week", next.week());
            data.put("TrainResyncPostage", tag);
            player.getPersistentData().put(Player.PERSISTED_NBT_TAG, data);
        }
        Result result = sent == 0 ? Result.FAILED : sent == total ? Result.SENT : Result.PARTIAL;
        return new Reply(request.id(), result, request.id(), payment.source, total, sent, sent > 0 ? letter.fee() : 0);
    }

    private static Set<UUID> recipients(ServerPlayer player, String to) {
        var server = player.serverLevel().getServer();
        var online = server.getPlayerList();
        if (directoryChanged && !to.equals("@p")) {
            EmailUtils.initNameAndUUID(server);
            directoryChanged = false;
        }
        Set<UUID> ids = new HashSet<>();
        if (to.equals("@p") || to.equals("@a")) {
            if (to.equals("@a")) ids.addAll(EmailUtils.getAllUUID());
            for (var other : online.getPlayers()) ids.add(other.getUUID());
        } else {
            var other = online.getPlayerByName(to);
            UUID id = other != null ? other.getUUID() : EmailUtils.getUUID(to);
            if (id != null) ids.add(id);
        }
        ids.remove(player.getUUID());
        return ids;
    }

    private static boolean deliver(ServerPlayer player, UUID target, Letter letter) {
        String sender = player.getGameProfile().getName();
        Email mail = new Email(new Text(letter.title()), new Text(sender)).setCreateTimeToNow();
        for (String line : letter.body().split("\n")) mail.addMessage(line);
        return save(player, target, mail, EmailSenderGroup.PLAYER);
    }

    // EmailAPI.sendEmail discards the save result needed for postage and welcome receipts.
    static boolean save(ServerPlayer player, UUID target, Email mail, EmailSenderGroup group) {
        String sender = mail.getSender().getText();
        String address = target.toString();
        boolean saved = false;
        try {
            Inbox inbox = Inbox.get(target);
            boolean personal = group == EmailSenderGroup.PLAYER;
            if (personal && inbox.isInSenderBlacklist(sender)) return false;
            if (!personal && WelcomeMail.alreadyDelivered(inbox, mail)) return true;
            if (MinecraftForge.EVENT_BUS.post(new EmailSendEvent(Phase.START, group, address, mail))) return false;
            if (personal && mail.hasAttachments()) return false;
            if (!personal && mail.getItems().isEmpty()) return false;
            long id = inbox.getEmailHistoryCount() + 1;
            if (inbox.hasEmail(id)) return false;
            try {
                saved = inbox.addEmail(mail, true);
            } finally {
                if (!saved && inbox.getEmail(id) == mail) inbox.deleteEmail(id);
            }
            if (!saved) {
                LOG.error("Inbox save failed for {}", target);
                return false;
            }
            MinecraftForge.EVENT_BUS.post(new EmailSendEvent(Phase.END, group, address, mail));
            var receiver = player.serverLevel().getServer().getPlayerList().getPlayer(target);
            if (receiver != null) {
                receiver.sendSystemMessage(Component.translatable("info.inbox.from", Component.literal(sender)));
                EmailMain.NETWORK.sendMessageToPlayer(new MsgInboxToClient.SendEmail(id, mail), receiver);
            }
        } catch (RuntimeException e) {
            LOG.error("Mail delivery to {} failed (saved={})", target, saved, e);
        }
        return saved;
    }
}
