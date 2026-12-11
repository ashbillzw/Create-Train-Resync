package com.ashbill.trainresync.mixin.inbox;

import cat.jiu.email.EmailAPI;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = EmailAPI.class, remap = false)
abstract class InboxCacheMixin {
    // Inbox retains this multiplayer key until logout and uses it for both reads and writes.
    @ModifyExpressionValue(method = "onPlayerLoggingIn", at = @At(value = "INVOKE",
            target = "Ljava/lang/String;replace(CC)Ljava/lang/String;"), require = 1)
    private static String trainresync$playerCache(String server, ClientPlayerNetworkEvent.LoggingIn event) {
        return event.getPlayer().getUUID() + "/" + server;
    }
}
