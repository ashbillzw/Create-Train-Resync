package com.ashbill.trainresync.mixin.ria;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import snownee.jade.JadeClient;
import snownee.jade.compat.JEICompat;

@Mixin(value = JEICompat.class, remap = false)
abstract class JadeSeatKeyMixin {
    // Consume the recipe click normally, then filter only its result. Leave showUses untouched.
    @ModifyExpressionValue(method = "onKeyPressed", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/KeyMapping;consumeClick()Z", remap = true))
    private static boolean trainresync$preferSeat(boolean clicked) {
        if (!clicked) return false;
        var mc = Minecraft.getInstance();
        var vehicle = mc.player == null ? null : mc.player.getVehicle();
        if (vehicle == null || !EntityType.getKey(vehicle.getType()).toString().equals("riautomobility:riautomobile"))
            return true;
        for (var key : mc.options.keyMappings) {
            if (key.getName().equals("key.riautomobility.boarding_as_passenger"))
                return !key.getKey().equals(JadeClient.showRecipes.getKey())
                        || key.getKeyModifier() != JadeClient.showRecipes.getKeyModifier();
        }
        return true;
    }
}
