package com.ashbill.trainresync.mixin.inbox;

import java.util.function.Supplier;

import cat.jiu.email.net.msg.MsgGenerateEmail;
import cat.jiu.email.net.msg.MsgScheduledEmail;
import cat.jiu.email.net.msg.MsgSend;
import cat.jiu.email.net.msg.refresh.MsgRefreshScheduledEmail;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Match Inbox's admin commands. Never trust the sender group supplied by a client.
@Mixin(value = {MsgSend.class, MsgGenerateEmail.class, MsgScheduledEmail.Add.class,
        MsgScheduledEmail.Remove.class, MsgRefreshScheduledEmail.Refresh.class,
        MsgRefreshScheduledEmail.RefreshMap.class}, remap = false)
abstract class InboxAdminMixin {
    @Inject(method = "handler", at = @At("HEAD"), cancellable = true)
    private void trainresync$requireAdmin(Supplier<NetworkEvent.Context> context, CallbackInfoReturnable<Boolean> cir) {
        var sender = context.get().getSender();
        if (sender == null || !sender.hasPermissions(1)) cir.setReturnValue(true);
    }
}
