package com.ashbill.trainresync.mixin.oei;

import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Pseudo
@Mixin(targets = "com.mafuyu404.oneenoughitem.init.MixinUtils$IdReplacer", remap = false)
abstract class IdReplacerMixin {
    @ModifyArg(method = "replaceIdCommon", index = 0, at = @At(value = "INVOKE",
            target = "Lcom/mafuyu404/oneenoughitem/init/MixinUtils$TargetResolver;isSourceIdWithCurrent(Ljava/lang/String;Lcom/mafuyu404/oneenoughitem/init/MixinUtils$ReplaceContext;)Z"))
    private static String trainresync$checkResolvedId(String source, @Local(index = 4) String target) {
        // OEI 1.0.5.1 puts resolveTarget's result in slot 4. Strict mode must check the ID actually written.
        return target;
    }
}
