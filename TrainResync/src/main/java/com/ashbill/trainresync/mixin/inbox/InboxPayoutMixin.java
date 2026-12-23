package com.ashbill.trainresync.mixin.inbox;

import cat.jiu.email.element.Email;
import cat.jiu.email.event.EmailDeleteEvent;
import cat.jiu.email.event.EmailReceiveEvent;
import cat.jiu.email.net.msg.MsgDeleteEmail;
import cat.jiu.email.net.msg.MsgReceiveEmail;
import com.ashbill.trainresync.mail.InboxPayout;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.network.NetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = {MsgReceiveEmail.Receive.class, MsgDeleteEmail.Delete.class}, remap = false)
abstract class InboxPayoutMixin {
    @Shadow(remap = false) protected long msgID;

    @WrapOperation(method = "lambda$handler$0", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z"))
    private boolean trainresync$deliver(IEventBus bus, Event event, Operation<Boolean> post,
            @Local ServerPlayer player) {
        if (post.call(bus, event)) return true;
        var mail = event instanceof EmailReceiveEvent.Pre claim ? claim.getEmail()
                : ((EmailDeleteEvent.Pre) event).email.getEmail(msgID);
        return !InboxPayout.deliver(player, mail, msgID);
    }

    @Redirect(method = "lambda$handler$0", at = @At(value = "INVOKE",
            target = "Lcat/jiu/email/element/Email;receive(Lnet/minecraft/world/entity/player/Player;)V"))
    private void trainresync$finish(Email mail, Player player) {
        InboxPayout.finish(mail, player);
    }

    @Inject(method = "lambda$handler$0", at = @At("RETURN"))
    private void trainresync$sync(Supplier<NetworkEvent.Context> context, CallbackInfo ci) {
        InboxPayout.sync(context.get().getSender(), List.of(msgID));
    }
}
