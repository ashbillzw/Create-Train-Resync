package com.ashbill.trainresync.mixin.vvvf;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.CarriageSounds;
import com.ashbill.trainresync.compat.vvvf.TrainSoundPoint;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = CarriageSounds.class, remap = false)
public class CarriageSoundPosition {
    @Shadow CarriageContraptionEntity entity;

    // Create 0.5.1.j tick locals after it selects the bogey sound style: toCarriage and distance.
    @ModifyVariable(method = "tick", at = @At("STORE"), index = 18, require = 1, allow = 1)
    private Vec3 niijima$direction(Vec3 original) {
        var point = TrainSoundPoint.get(entity.getCarriage().train);
        return point == null ? original : point.offset();
    }

    @ModifyVariable(method = "tick", at = @At("STORE"), index = 19, require = 1, allow = 1)
    private double niijima$distance(double original) {
        var point = TrainSoundPoint.get(entity.getCarriage().train);
        return point == null ? original : point.distance();
    }
}
