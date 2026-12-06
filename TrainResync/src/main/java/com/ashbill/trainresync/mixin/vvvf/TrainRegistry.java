package com.ashbill.trainresync.mixin.vvvf;

import createvvvfsim.TrainData;
import createvvvfsim.TrainStatus;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = TrainStatus.class, remap = false)
public interface TrainRegistry {
    @Accessor("all_trains")
    static List<TrainData> trainresync$voices() { throw new AssertionError(); }
}
