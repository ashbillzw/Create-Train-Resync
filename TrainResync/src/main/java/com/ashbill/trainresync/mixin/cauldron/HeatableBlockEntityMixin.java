package com.ashbill.trainresync.mixin.cauldron;

import org.spongepowered.asm.mixin.Mixin;
import vectorwing.farmersdelight.common.block.entity.HeatableBlockEntity;

// Mixin 0.8.5 rejects injectors on interfaces. TrainResyncMixinPlugin redirects the reads.
@Mixin(value = HeatableBlockEntity.class, remap = false)
public interface HeatableBlockEntityMixin {}
