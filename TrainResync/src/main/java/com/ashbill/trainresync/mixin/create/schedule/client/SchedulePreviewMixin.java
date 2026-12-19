package com.ashbill.trainresync.mixin.create.schedule.client;

import com.corosus.watut.client.screen.RenderHelper;
import com.corosus.watut.client.screen.ScreenParticleRenderer;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.simibubi.create.content.trains.schedule.ScheduleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = ScheduleScreen.class, remap = false)
abstract class SchedulePreviewMixin {
    // Create copies from and back to this target. Keep both blits inside WATUT's preview.
    @ModifyExpressionValue(method = "renderSchedule", require = 2, allow = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Minecraft;getMainRenderTarget()Lcom/mojang/blaze3d/pipeline/RenderTarget;", remap = true))
    private RenderTarget trainresync$scheduleTarget(RenderTarget original) {
        return RenderHelper.performingOwnRender ? ScreenParticleRenderer.getInstance().getMainRenderTarget() : original;
    }
}
