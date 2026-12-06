package com.ashbill.trainresync.mixin.vvvf;

import com.simibubi.create.content.trains.entity.Carriage.DimensionalCarriageEntity;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.CarriageParticles;
import com.simibubi.create.content.trains.entity.CarriageSounds;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.ashbill.trainresync.compat.vvvf.RailJointSound;
import com.ashbill.trainresync.compat.vvvf.TrainTone;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.ashbill.trainresync.compat.vvvf.TrainAudio;
/**client class*/
@Mixin(value=CarriageContraptionEntity.class,remap=false,priority=900)
abstract class CarriageEffectsMixin{

    @WrapOperation(method="tickContraption()V",at=@At(value="INVOKE",
            target="Lcom/simibubi/create/content/trains/entity/CarriageSounds;tick(Lcom/simibubi/create/content/trains/entity/Carriage$DimensionalCarriageEntity;)V"))
    private void trainresync$sound(CarriageSounds sounds,DimensionalCarriageEntity dce, Operation<Void> suppressed){
        var entity = (CarriageContraptionEntity)(Object)this;
        var train = entity.getCarriage().train;
        TrainAudio.observe(train);
        if (trainresync$nativeEffects()) sounds.tick(dce);
        else if (((TrainTone) train).niijima$getVolume() > 0)
            RailJointSound.tick(entity, dce.pivot != null);
    }
    @WrapOperation(method="tickContraption()V",at=@At(value="INVOKE",
            target="Lcom/simibubi/create/content/trains/entity/CarriageParticles;tick(Lcom/simibubi/create/content/trains/entity/Carriage$DimensionalCarriageEntity;)V"))
    private void trainresync$particles(CarriageParticles particles,DimensionalCarriageEntity dce, Operation<Void> suppressed){
        if (trainresync$nativeEffects()) particles.tick(dce);
    }

    @Unique
    private boolean trainresync$nativeEffects(){
        CarriageContraptionEntity entity = (CarriageContraptionEntity) (Object) this;
        return ((TrainTone) entity.getCarriage().train).niijima$getTone() == 0;
    }
}
