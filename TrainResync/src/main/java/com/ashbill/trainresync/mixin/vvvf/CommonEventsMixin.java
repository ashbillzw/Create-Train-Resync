package com.ashbill.trainresync.mixin.vvvf;

import com.ashbill.trainresync.compat.vvvf.AudioNetwork;
import createvvvfsim.CommonEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CommonEvents.class, remap = false)
abstract class CommonEventsMixin {
    @ModifyConstant(method = {"check", "lambda$static$0"}, constant = @Constant(stringValue = "1.2.1"), require = 2)
    private static String protocol(String original) {
        return AudioNetwork.PROTOCOL;
    }

    @Inject(method = "registerModel", at = @At("HEAD"), cancellable = true)
    private static void register(CallbackInfo ci) {
        AudioNetwork.register();
        ci.cancel();
    }
}
