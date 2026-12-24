package com.ashbill.trainresync.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "de.maxhenkel.voicechat.gui.onboarding.OnboardingManager", remap = false)
abstract class VoiceChatSetupHintMixin {
    @WrapWithCondition(method = "onConnecting", at = @At(value = "INVOKE",
            target = "Lde/maxhenkel/voicechat/voice/client/ChatUtils;sendModMessage(Lnet/minecraft/network/chat/Component;)V"))
    private static boolean trainresync$showMessage(Component message) {
        return !(message.getContents() instanceof TranslatableContents text && text.getKey().equals("message.voicechat.set_up"));
    }
}
