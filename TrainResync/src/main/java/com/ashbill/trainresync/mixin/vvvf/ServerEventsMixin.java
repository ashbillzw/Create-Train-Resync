package com.ashbill.trainresync.mixin.vvvf;

import com.ashbill.trainresync.compat.vvvf.TrainListeners;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import createvvvfsim.ServerEvents;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ServerEvents.class, remap = false)
abstract class ServerEventsMixin {
    // Keep upstream login checks and locking. Index subscribers by UUID across respawns.
    @Redirect(method = "onJoin", at = @At(value = "INVOKE", target = "Ljava/util/List;add(Ljava/lang/Object;)Z"))
    private static boolean join(List<ServerPlayer> ignored, Object player) {
        return TrainListeners.join((ServerPlayer) player);
    }

    @Redirect(method = "onExit", at = @At(value = "INVOKE", target = "Ljava/util/List;remove(Ljava/lang/Object;)Z"))
    private static boolean leave(List<ServerPlayer> ignored, Object player) {
        return TrainListeners.leave((ServerPlayer) player);
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private static void skipGlobalBroadcast(CallbackInfo ci) {
        ci.cancel();
    }

    @Redirect(method = "onTrainEvent", at = @At(value = "FIELD",
            target = "Lcreatevvvfsim/ServerEvents;all_players:Ljava/util/List;"))
    private static List<ServerPlayer> recipients() {
        return TrainListeners.recipients();
    }
}
