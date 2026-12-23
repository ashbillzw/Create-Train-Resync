package com.ashbill.trainresync.mixin.inbox;

import cat.jiu.email.EmailAPI;
import cat.jiu.email.ui.gui.GuiInbox;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = EmailAPI.class, remap = false)
abstract class InboxCacheMixin {
    // Inbox retains this multiplayer key until logout and uses it for both reads and writes.
    @ModifyExpressionValue(method = "onPlayerLoggingIn", at = @At(value = "INVOKE",
            target = "Ljava/lang/String;replace(CC)Ljava/lang/String;"), require = 1)
    private static String trainresync$playerCache(String server, ClientPlayerNetworkEvent.LoggingIn event) {
        return event.getPlayer().getUUID() + "/" + server;
    }

    // A replacement world at the same address can reuse every message ID. Discard
    // only cached messages so the first open asks for them all, then resumes deltas.
    @Inject(method = "onPlayerLoggingIn", at = @At("RETURN"))
    private static void trainresync$forgetRemoteIds(ClientPlayerNetworkEvent.LoggingIn event, CallbackInfo ci) {
        if (!Minecraft.getInstance().isLocalServer()) GuiInbox.INBOX.deleteAllEmail();
    }
}
