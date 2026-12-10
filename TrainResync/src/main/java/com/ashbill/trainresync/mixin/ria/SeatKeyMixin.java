package com.ashbill.trainresync.mixin.ria;

import net.minecraftforge.event.TickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.sshakusora.riautomobility.events.ClientKeyHandler", remap = false)
abstract class SeatKeyMixin {
    // The in-car branch has already sent its switch packet and returned before this raycast.
    @Inject(method = "onClientTick", cancellable = true, at = @At(value = "INVOKE",
            target = "Lcom/sshakusora/riautomobility/events/ClientKeyHandler;getLookAtEntity(Lnet/minecraft/world/entity/player/Player;D)Lnet/minecraft/world/entity/Entity;"))
    private static void trainresync$skipBoarding(TickEvent.ClientTickEvent event, CallbackInfo ci) {
        ci.cancel();
    }
}
