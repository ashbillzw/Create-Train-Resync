package com.ashbill.trainresync.mixin.inbox;

import cat.jiu.email.ui.gui.GuiInbox;
import com.ashbill.trainresync.mail.LetterScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = GuiInbox.class, remap = false)
abstract class InboxMenuMixin {
    @Redirect(method = "initFunctionMenu", at = @At(value = "INVOKE",
            target = "Lcat/jiu/email/ui/gui/GuiInbox;addFunctionButton(Ljava/lang/String;Ljava/lang/Runnable;)V"))
    private void trainresync$playerActions(GuiInbox inbox, String name, Runnable action) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.hasPermissions(1)) {
            if (name.equals(I18n.get("info.inbox.scheduled"))) return;
            if (name.equals(I18n.get("info.inbox.dispatch"))) {
                if (!LetterScreen.available()) return;
                action = () -> mc.setScreen(new LetterScreen(inbox));
            }
        }
        inbox.addFunctionButton(name, action);
    }
}
