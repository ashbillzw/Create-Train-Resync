package com.ashbill.trainresync.mixin.kubejs;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

import java.io.InputStream;

@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.script.data.GeneratedData", remap = false)
abstract class GeneratedDataMixin {
    @WrapMethod(method = "get()Ljava/io/InputStream;")
    private InputStream trainresync$openResource(Operation<InputStream> original) {
        // Keep Lazy.get() and forget() together for readers of this resource only.
        synchronized (this) {
            return original.call();
        }
    }
}
