package com.ashbill.trainresync.mixin.inbox;

import cat.jiu.email.element.Email;
import cat.jiu.email.element.Inbox;
import cat.jiu.email.event.EmailReceiveEvent;
import cat.jiu.email.net.msg.MsgDeleteEmail;
import cat.jiu.email.net.msg.MsgReceiveEmail;
import com.ashbill.trainresync.mail.InboxPayout;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = {MsgReceiveEmail.All.class, MsgDeleteEmail.AllReceive.class}, remap = false)
abstract class InboxBatchPayoutMixin {
    @WrapOperation(method = "lambda$handler$0", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private static boolean trainresync$deliver(IEventBus bus, Event event, Operation<Boolean> post,
            @Local ServerPlayer player, @Local long id, @Local Email mail) {
        if (post.call(bus, event)) return true;
        // AllReceive keeps the original local, while All honors the listener's replacement.
        var current = event instanceof EmailReceiveEvent.Pre claim ? claim.getEmail() : mail;
        return !InboxPayout.deliver(player, current, id);
    }

    @Redirect(method = "lambda$handler$0", at = @At(value = "INVOKE",
            target = "Lcat/jiu/email/element/Email;receive(Lnet/minecraft/world/entity/player/Player;)V"))
    private static void trainresync$finish(Email mail, Player player) {
        InboxPayout.finish(mail, player);
    }

    @WrapMethod(method = "lambda$handler$0")
    private static void trainresync$sync(Supplier<NetworkEvent.Context> context, Operation<Void> original) {
        var player = context.get().getSender();
        var inbox = Inbox.get(player);
        var pending = inbox.getEmailIDs().stream().filter(id -> {
            var mail = inbox.getEmail(id);
            return mail.hasAttachments() && !mail.isReceived();
        }).toList();
        original.call(context);
        InboxPayout.sync(player, pending);
    }
}
