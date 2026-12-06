package com.ashbill.trainresync.mixin.vvvf;

import com.ashbill.trainresync.compat.vvvf.TrainVoice;
import createvvvfsim.FSmoother;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;

/** Each upstream filter owns its samples. Only the two shared limits need per-train values. */
@Mixin(value = FSmoother.class, remap = false)
abstract class FSmootherMixin implements TrainVoice.Drive {
    @Unique private double trainresync$limit;
    @Unique private double trainresync$delta;
    @Unique private double trainresync$gain;
    @Unique private double trainresync$filtered;

    @Override
    public void trainresync$limits(double limit, double delta, double gain) {
        trainresync$limit = limit;
        trainresync$delta = delta;
        trainresync$gain = gain;
    }

    @ModifyExpressionValue(method = {"smoothF", "reloadF"}, at = @At(value = "FIELD", target = "Lcreatevvvfsim/FSmoother;max_speed:D"), require = 3)
    private double trainresync$topSpeed(double original) { return trainresync$limit > 0 ? trainresync$limit : original; }

    @ModifyExpressionValue(method = "smoothF", at = @At(value = "FIELD", target = "Lcreatevvvfsim/FSmoother;max_acc:D"), require = 2)
    private double trainresync$maxChange(double original) { return trainresync$limit > 0 ? trainresync$delta : original; }

    @ModifyVariable(method = "reloadF", at = @At("HEAD"), argsOnly = true)
    private double trainresync$reset(double speed) {
        if (trainresync$limit == 0) return speed;
        double initial = Math.min(speed, trainresync$limit);
        trainresync$traction(initial / trainresync$limit, false);
        return initial;
    }

    @Override
    public double trainresync$traction(double fraction, boolean remote) {
        double target = Math.min(1, fraction * trainresync$gain);
        trainresync$filtered = remote ? trainresync$filtered + 0.1 * (target - trainresync$filtered) : target;
        if (Math.abs(trainresync$filtered - target) < 0.0001) trainresync$filtered = target;
        return trainresync$filtered;
    }
}
