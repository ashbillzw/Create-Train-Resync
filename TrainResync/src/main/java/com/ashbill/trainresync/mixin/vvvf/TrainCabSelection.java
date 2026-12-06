package com.ashbill.trainresync.mixin.vvvf;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.ashbill.trainresync.compat.vvvf.TrainToneCommand;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AbstractContraptionEntity.class, remap = false)
public class TrainCabSelection {
    @Inject(method = "setControllingPlayer", at = @At("RETURN"))
    private void rememberCab(UUID id, CallbackInfo ci) {
        if (id != null && (Object) this instanceof CarriageContraptionEntity cab && !cab.level().isClientSide
                && cab.level().getPlayerByUUID(id) instanceof ServerPlayer player)
            TrainToneCommand.tookControls(player, cab);
    }
}
