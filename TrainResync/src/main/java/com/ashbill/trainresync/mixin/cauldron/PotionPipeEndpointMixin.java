package com.ashbill.trainresync.mixin.cauldron;

import com.simibubi.create.content.fluids.FluidPropagator;
import net.mehvahdjukaar.amendments.common.tile.LiquidCauldronBlockTile;
import net.mehvahdjukaar.moonlight.api.fluids.BuiltInSoftFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = FluidPropagator.class, remap = false)
public abstract class PotionPipeEndpointMixin {
    @Inject(method = "isOpenEnd", at = @At("HEAD"), cancellable = true)
    private static void trainresync$bufferPotionMix(BlockGetter world, BlockPos pipe, Direction facing,
            CallbackInfoReturnable<Boolean> cir) {
        if (world.getBlockEntity(pipe.relative(facing)) instanceof LiquidCauldronBlockTile tile
                && tile.getSoftFluidTank().getFluid().is(BuiltInSoftFluids.POTION))
            cir.setReturnValue(true);
    }
}
