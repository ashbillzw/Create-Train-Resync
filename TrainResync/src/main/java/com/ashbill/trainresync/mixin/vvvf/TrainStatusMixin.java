package com.ashbill.trainresync.mixin.vvvf;

import com.ashbill.trainresync.compat.vvvf.TrainAudio;
import com.ashbill.trainresync.compat.vvvf.TrainSoundPoint;
import com.ashbill.trainresync.compat.vvvf.TrainVoice;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalDoubleRef;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.Train;
import createvvvfsim.EnvData;
import createvvvfsim.TrainData;
import createvvvfsim.TrainStatus;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TrainStatus.class, remap = false)
abstract class TrainStatusMixin {
    @Shadow private static volatile double near_distance;
    @Shadow private static volatile double far_distance;
    @Shadow private static List<TrainData> eval_trains;

    @Inject(method = "clearDataCache", at = @At("RETURN"))
    private static void clearSnapshot(CallbackInfo ci) {
        eval_trains.clear();
        TrainAudio.clearDataCache();
    }

    @Inject(method = "addTrain", at = @At("HEAD"), cancellable = true)
    private static void waitForSubscription(CallbackInfo ci) { ci.cancel(); }

    @Inject(method = "removeTrain", at = @At("HEAD"))
    private static void remove(UUID id, CallbackInfo ci) { TrainAudio.forget(id); }

    @Inject(method = "tick", at = @At("HEAD"))
    private static void subscribe(CallbackInfo ci) {
        if (!Minecraft.getInstance().isPaused()) TrainAudio.updateListeners();
    }

    // Feed one virtual source to the normal server-speed, start sound and TrainData.set paths.
    // 1.2.1 initializes the two gains and carriage count just before reading Train.carriages.
    @Redirect(method = "tick", at = @At(value = "FIELD",
            target = "Lcom/simibubi/create/content/trains/entity/Train;carriages:Ljava/util/List;"))
    private static List<Carriage> closestPoint(Train train, @Local TrainData data,
            @Local LocalRef<Vec3> position, @Local(ordinal = 0) LocalDoubleRef near,
            @Local(ordinal = 1) LocalDoubleRef far, @Local(ordinal = 0) LocalIntRef count) {
        TrainVoice voice = (TrainVoice) data;
        var point = TrainSoundPoint.get(train);
        voice.targetPan = point == null ? 0 : point.pan();
        if (point != null) {
            position.set(point.location());
            count.set(1);
            near.set(Math.max(0, 1 - point.distance() / near_distance) * voice.volumeGain);
            far.set(Math.max(0, 1 - point.distance() / far_distance) * voice.volumeGain);
        }
        return List.of();
    }

    @Redirect(method = "evalTrains", at = @At(value = "FIELD",
            target = "Lcom/simibubi/create/content/trains/entity/Train;carriages:Ljava/util/List;"))
    private static List<Carriage> skipCarriageAverage(Train train) { return List.of(); }

    @Redirect(method = "evalTrains", at = @At(value = "INVOKE",
            target = "Lcreatevvvfsim/EnvData;avg(Ljava/util/List;)Lcreatevvvfsim/EnvData;"))
    private static EnvData environment(List<EnvData> ignored, Level level, Player player, int step, int period,
            @Local TrainData voice) {
        var point = TrainSoundPoint.get(voice.train);
        return point == null ? voice.target_env : TrainData.mixer.getEnv(level, player, point.location());
    }
}
