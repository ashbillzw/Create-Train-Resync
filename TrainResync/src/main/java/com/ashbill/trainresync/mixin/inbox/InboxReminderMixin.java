package com.ashbill.trainresync.mixin.inbox;

import cat.jiu.email.EmailMain;
import cat.jiu.email.element.Inbox;
import cat.jiu.email.util.SendDevEmail;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// On login the server sends counts. The local mailbox is only refreshed when opened.
@Mixin(value = SendDevEmail.class, remap = false)
abstract class InboxReminderMixin {
    @Redirect(method = "onClientTick", at = @At(value = "INVOKE", target = "Lcat/jiu/email/element/Inbox;getUnRead()I"))
    private static int trainresync$unread(Inbox cached) {
        return EmailMain.getUnread();
    }

    @Redirect(method = "onClientTick", at = @At(value = "INVOKE", target = "Lcat/jiu/email/element/Inbox;getUnReceived()I"))
    private static int trainresync$unclaimed(Inbox cached) {
        return EmailMain.getUnaccepted();
    }
}
