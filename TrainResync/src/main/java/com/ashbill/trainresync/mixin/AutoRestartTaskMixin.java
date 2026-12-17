package com.ashbill.trainresync.mixin;

import java.time.Duration;

import com.ashbill.trainresync.chat.PlayerNotice;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.logging.LogUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "de.geheimagentnr1.auto_restart.task.AutoRestartTask", remap = false)
abstract class AutoRestartTaskMixin {
    @Shadow private MinecraftServer server;
    @Shadow private boolean isRestartRunning;
    @Shadow private void restart() { throw new AssertionError(); }
    @Unique private int trainresync$remaining;

    @WrapOperation(method = "run", require = 1, allow = 1, at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;m_240416_(Lnet/minecraft/network/chat/Component;Z)V"),
            @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V")})
    private void trainresync$scheduled(PlayerList players, Component message, boolean overlay,
            Operation<Void> original, @Local Duration remaining) {
        long seconds = remaining.getSeconds();
        String time = seconds % 60 == 0 ? seconds / 60 + " 分钟" : seconds + " 秒";
        trainresync$warn(time + "后重启", "服务器例行维护");
    }

    // AutoRestart 2.0.2 calls restart() for empty, low TPS and scheduled restarts, in that order.
    @Inject(method = "run", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lde/geheimagentnr1/auto_restart/task/AutoRestartTask;restart()V"), cancellable = true, require = 1)
    private void trainresync$lowTps(CallbackInfo ci) {
        trainresync$remaining = 10;
        trainresync$warn("10 秒后重启", "服务器 TPS 低于阈值");
        ci.cancel();
    }

    // Count the same one-second TimerTask samples as AutoRestart's low TPS check.
    @Inject(method = "run", at = @At("HEAD"), cancellable = true)
    private void trainresync$countdown(CallbackInfo ci) {
        if (server == null || isRestartRunning || !server.isRunning()) {
            ci.cancel();
        } else if (trainresync$remaining > 0) {
            if (--trainresync$remaining == 0) restart();
            ci.cancel();
        }
    }

    @Unique
    private void trainresync$warn(String title, String subtitle) {
        LogUtils.getLogger().info("AutoRestart title: {} ({})", title, subtitle);
        MinecraftServer current = server;
        current.execute(() -> {
            var notice = new PlayerNotice("服务器", title, subtitle);
            for (var player : current.getPlayerList().getPlayers())
                notice.send(current, player.getUUID(), PlayerNotice.Mode.TITLE);
        });
    }
}
