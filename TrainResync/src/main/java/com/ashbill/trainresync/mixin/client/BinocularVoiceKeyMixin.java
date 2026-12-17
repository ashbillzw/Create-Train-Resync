package com.ashbill.trainresync.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "de.maxhenkel.voicechat.voice.client.KeyEvents", remap = false)
abstract class BinocularVoiceKeyMixin {
    // Onboarding polls all voice keys. Consume the menu click in both paths so it can't reopen later.
    @WrapOperation(method = "handleKeybinds", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z", remap = true))
    private boolean trainresync$preferBinoculars(KeyMapping key, Operation<Boolean> original) {
        if (!original.call(key)) return false;
        if (!key.getName().equals("key.voice_chat") || key.isUnbound()) return true;

        var mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isUsingItem()
                || !BuiltInRegistries.ITEM.getKey(mc.player.getUseItem().getItem()).toString().equals("create_radar:binoculars"))
            return true;

        for (var action : mc.options.keyMappings) {
            if (action.getName().equals("create_radar.key.binocular.use"))
                return !key.getKey().equals(action.getKey()) || key.getKeyModifier() != action.getKeyModifier();
        }
        return true;
    }
}
