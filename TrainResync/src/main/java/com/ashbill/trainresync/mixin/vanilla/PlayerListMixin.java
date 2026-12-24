package com.ashbill.trainresync.mixin.vanilla;

import com.ashbill.trainresync.config.TrainResyncConfig;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.players.PlayerList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerList.class)
abstract class PlayerListMixin {
    @Unique private final String trainresync$reason = trainresync$loadReason();

    @Unique
    private static String trainresync$loadReason() {
        try {
            return TrainResyncConfig.load(TrainResyncConfig.file(FMLPaths.CONFIGDIR.get(), "trainresync.json")).maintenanceReason();
        } catch (IOException e) {
            LogUtils.getLogger().warn("Cannot read maintenanceReason, using vanilla whitelist message", e);
            return "";
        }
    }

    @ModifyReturnValue(method = "canPlayerLogin", at = @At("RETURN"))
    private Component trainresync$whitelistMessage(Component result) {
        return trainresync$withReason(result, trainresync$reason);
    }

    @Unique
    static Component trainresync$withReason(Component result, String reason) {
        if (result == null || reason.isBlank() || !(result.getContents() instanceof TranslatableContents text)
                || !"multiplayer.disconnect.not_whitelisted".equals(text.getKey())) return result;
        return Component.translatableWithFallback("trainresync.maintenance", "【维护中】%s", reason);
    }
}
