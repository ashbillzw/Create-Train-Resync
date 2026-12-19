package com.ashbill.trainresync.mixin.create.schedule;

import com.ashbill.trainresync.schedule.TrainDoors;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Train.class, remap = false)
abstract class TrainJourneyMixin {
    @Shadow public ScheduleRuntime runtime;

    @Inject(method = "updateNavigationTarget", at = @At("HEAD"))
    private void trainresync$travelled(double distance, CallbackInfo ci) {
        ((TrainDoors.Access) runtime).trainresync$travel(Math.abs(distance));
    }

}
