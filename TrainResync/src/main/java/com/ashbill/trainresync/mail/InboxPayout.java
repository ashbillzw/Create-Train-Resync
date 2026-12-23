package com.ashbill.trainresync.mail;

import cat.jiu.email.EmailMain;
import cat.jiu.email.element.Email;
import cat.jiu.email.element.Inbox;
import cat.jiu.email.element.attachment.AttachmentItem;
import cat.jiu.email.net.msg.MsgInboxToClient;
import cat.jiu.email.net.msg.MsgUnaccepted;
import cat.jiu.email.util.EmailUtils;
import cat.jiu.email.util.SizeReport;
import com.ashbill.trainresync.ItemPayout;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public final class InboxPayout {
    private InboxPayout() {}

    // Called after all Pre listeners (including replacements and cancellations), before
    // Inbox marks the letter received or deletes it. Delete also auto-claims attachments.
    public static boolean deliver(ServerPlayer player, Email mail, long id) {
        if (mail == null) return false;
        if (mail.isReceived() || !mail.hasItems()) return true;

        var items = mail.getItems();
        for (int i = 0; i < items.size(); i++) {
            var stack = items.get(i);
            if (stack.isEmpty() || ItemPayout.drop(player, stack.copy())) continue;
            if (i > 0) {
                // Retrying a partially rejected payout must not duplicate earlier stacks.
                items.subList(0, i).clear();
                var inbox = Inbox.get(player);
                inbox.setEmail(id, mail);
                EmailUtils.saveInboxToDisk(inbox);
            }
            return false;
        }
        return true;
    }

    // The native item consumer would spawn a second copy at eye height.
    public static void finish(Email mail, Player player) {
        if (mail.isReceived()) return;
        if (!mail.hasItems()) {
            mail.receive(player);
            return;
        }
        mail.setReceive(true);
        for (var attachment : mail.getAttachments()) {
            if (attachment instanceof AttachmentItem) continue;
            try {
                attachment.accept(player);
            } catch (Exception e) {
                Email.sendReceiveErrorMessage(player, attachment, e);
            }
        }
    }

    public static void sync(ServerPlayer player, Iterable<Long> ids) {
        var inbox = Inbox.get(player);
        for (long id : ids) {
            if (!inbox.hasEmail(id)) continue;
            var mail = inbox.getEmail(id);
            if (SizeReport.SUCCESS.equals(EmailUtils.checkEmailSize(mail)))
                EmailMain.NETWORK.sendMessageToPlayer(new MsgInboxToClient.SendEmail(id, mail), player);
        }
        EmailMain.NETWORK.sendMessageToPlayer(new MsgUnaccepted(inbox.getUnRead(), inbox.getUnReceived()), player);
    }
}
