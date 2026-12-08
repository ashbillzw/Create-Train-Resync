package com.ashbill.trainresync.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(Minecraft.class)
public abstract class BackgroundLaunchMixin {
    // Ignore the saved preference only while starting. Leave the option and F11 alone.
    @ModifyExpressionValue(method = "<init>", slice = @Slice(
            from = @At(value = "INVOKE", target = "Lnet/minecraft/client/Options;fullscreen()Lnet/minecraft/client/OptionInstance;", ordinal = 0),
            to = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;toggleFullScreen()V")),
            at = @At(value = "INVOKE", target = "Ljava/lang/Boolean;booleanValue()Z", remap = false), require = 1, allow = 1)
    private boolean trainresync$startupFullscreen(boolean fullscreen) {
        LogUtils.getLogger().info("Background launch: skipping startup fullscreen and focus (saved fullscreen={})", fullscreen);
        return false;
    }
}
