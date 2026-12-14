package com.ashbill.trainresync.mixin.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraftforge.client.event.InputEvent.MouseScrollingEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "studio.fantasyit.maid_storage_manager.event.InputEvent", remap = false)
abstract class MaidStorageScrollMixin {
    // The sneak branch already checks the held item before consuming the scroll.
    @WrapWithCondition(method = "onScroll", slice = @Slice(from = @At(value = "FIELD",
            target = "Lstudio/fantasyit/maid_storage_manager/event/InputEvent;pressingSpecialKey:Z")),
            at = @At(value = "INVOKE", target = "Lnet/minecraftforge/client/event/InputEvent$MouseScrollingEvent;setCanceled(Z)V"),
            allow = 1)
    private static boolean trainresync$deferSpecialScroll(MouseScrollingEvent event, boolean canceled) {
        return false;
    }

    // Only the mod's own accepted items reach the ALT_SCROLL packet.
    @Inject(method = "onScroll", at = @At(value = "FIELD",
            target = "Lstudio/fantasyit/maid_storage_manager/network/ClientInputPacket$Type;ALT_SCROLL:"
                    + "Lstudio/fantasyit/maid_storage_manager/network/ClientInputPacket$Type;"), allow = 1)
    private static void trainresync$consumeSpecialScroll(MouseScrollingEvent event, CallbackInfo ci) {
        event.setCanceled(true);
    }
}
