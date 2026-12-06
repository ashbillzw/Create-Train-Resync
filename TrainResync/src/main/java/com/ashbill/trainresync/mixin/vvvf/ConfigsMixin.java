package com.ashbill.trainresync.mixin.vvvf;

import com.ashbill.trainresync.compat.vvvf.RailConfig;
import createvvvfsim.Configs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import utils.Builder;
import utils.ConfigSpec;

@Mixin(value = Configs.class, remap = false)
abstract class ConfigsMixin {
    @ModifyArg(method = "<clinit>", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lutils/Builder;defineInRange(Ljava/lang/String;III)Lutils/IntValue;"), index = 1)
    private static int defaultSyncPeriod(int oldDefault) { return 1; }

    @Redirect(method = "<clinit>", at = @At(value = "INVOKE", ordinal = 1, target = "Lutils/Builder;build()Lutils/ConfigSpec;"))
    private static ConfigSpec addJointSettings(Builder client) {
        RailConfig.register(client);
        return client.build();
    }
}
