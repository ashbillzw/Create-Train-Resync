package com.ashbill.trainresync.mixin.inbox;

import cat.jiu.email.ui.gui.GuiInbox;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GuiInbox.class, remap = false)
abstract class InboxMenuMixin {
    @Inject(method = "addFunctionButton", at = @At("HEAD"), cancellable = true)
    private void trainresync$hideAdminActions(String name, Runnable action, CallbackInfo ci) {
        var player = Minecraft.getInstance().player;
        if (player != null && player.hasPermissions(1)) return;
        if (name.equals(I18n.get("info.inbox.dispatch")) || name.equals(I18n.get("info.inbox.scheduled")))
            ci.cancel();
    }
}
