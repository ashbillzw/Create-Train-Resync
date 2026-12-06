package com.ashbill.trainresync.mixin.vvvf;

import com.ashbill.trainresync.compat.vvvf.TrainTone;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TrainStatus;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TrainStatus.class, priority = 1100, remap = false)
abstract class TrainEventsMixin {
    @Shadow Train train;

    @Dynamic("sendEvent is merged by VVVF's TrainEvents mixin")
    @Inject(method = "sendEvent", at = @At("HEAD"), cancellable = true)
    private void onlyTractionEvents(CallbackInfo ci) {
        if (((TrainTone) train).niijima$getTone() == 0) ci.cancel();
    }

    @Dynamic("VVVF must never change the simulation when reporting a sound event")
    @Redirect(method = "sendEvent", at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD,
            target = "Lcom/simibubi/create/content/trains/entity/Train;speed:D"))
    private void preserveSpeed(Train ignored, double speed) {}
}
