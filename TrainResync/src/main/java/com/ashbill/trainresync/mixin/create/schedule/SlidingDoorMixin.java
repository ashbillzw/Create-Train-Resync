package com.ashbill.trainresync.mixin.create.schedule;

import com.ashbill.trainresync.schedule.TrainDoors;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.decoration.slidingDoor.SlidingDoorMovementBehaviour;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SlidingDoorMovementBehaviour.class, remap = false)
abstract class SlidingDoorMixin {
    // Use Create's whole result, including when moving. Manual doors still gate shouldUpdate.
    @Inject(method = "shouldOpen", at = @At("RETURN"), cancellable = true)
    private void trainresync$atPlatform(MovementContext context,
                                        CallbackInfoReturnable<Boolean> result) {
        if (context.disabled || !(context.contraption instanceof CarriageContraption car)
                || !(car.entity instanceof CarriageContraptionEntity entity)) return;
        var carriage = entity.getCarriage();
        if (carriage == null || carriage.train == null) return;
        var train = carriage.train;
        var doors = ((TrainDoors.Access) train.runtime).trainresync$doors();
        if (doors.mode == 0) return;
        // Same outside-face test as Create.getDoorFacing, in carriage-local coordinates.
        Direction facing = context.state.getValue(DoorBlock.FACING);
        Vec3 normal = Vec3.atLowerCornerOf(facing.getNormal());
        double offset = Vec3.atCenterOf(context.localPos).subtract(car.bounds.getCenter()).dot(normal) - .45f;
        Direction outside = offset < 0 ? facing.getOpposite() : facing;
        result.setReturnValue(doors.opens(result.getReturnValue(),
                train.carriages.indexOf(carriage), car.getAssemblyDirection(), outside));
    }
}
