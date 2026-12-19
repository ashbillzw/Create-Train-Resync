package com.ashbill.trainresync.mixin.create;

import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity;
import net.mehvahdjukaar.supplementaries.reg.ModParticles;
import net.mehvahdjukaar.supplementaries.reg.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AirCurrent.class, remap = false)
abstract class SoapFanMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void trainresync$blowBubbles(CallbackInfo ci) {
        AirCurrent air = (AirCurrent) (Object) this;
        if (!air.pushing || !(air.source instanceof EncasedFanBlockEntity fan)) return;
        Level level = fan.getAirCurrentWorld();
        if (!level.isClientSide || level.getGameTime() % 3 != 0) return;

        // Create counts the clear blocks before a full obstruction (zero for adjacent soap).
        int clear = (int) air.maxDistance;
        if (clear != air.maxDistance || clear >= fan.getMaxDistance()) return;
        Direction wind = air.direction;
        BlockPos soap = fan.getAirCurrentPos().relative(wind, clear + 1);
        if (!level.isLoaded(soap) || !level.getBlockState(soap).is(ModRegistry.SOAP_BLOCK.get())) return;
        BlockPos exit = soap.relative(wind);
        if (!level.isLoaded(exit) || !level.isEmptyBlock(exit)) return;

        Vec3 pos = Vec3.atCenterOf(soap).relative(wind, 0.6);
        Vec3 velocity = Vec3.atLowerCornerOf(wind.getNormal()).scale(0.12).offsetRandom(level.random, 0.1f);
        level.addParticle(ModParticles.SUDS_PARTICLE.get(), pos.x, pos.y, pos.z, velocity.x, velocity.y, velocity.z);
    }
}
