package com.ashbill.trainresync.mixin.vanilla;

import com.ashbill.trainresync.sponsorship.PlayerSponsorship;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.GameModeCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameModeCommand.class)
abstract class GameModeCommandMixin {
    @WrapOperation(method = "setMode", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;setGameMode(Lnet/minecraft/world/level/GameType;)Z"))
    private static boolean trainresync$adminGameMode(ServerPlayer player, GameType mode, Operation<Boolean> original,
            @Local(argsOnly = true) CommandContext<CommandSourceStack> context) {
        return PlayerSponsorship.adminGameMode(player, mode, context.getSource(), () -> original.call(player, mode));
    }
}
