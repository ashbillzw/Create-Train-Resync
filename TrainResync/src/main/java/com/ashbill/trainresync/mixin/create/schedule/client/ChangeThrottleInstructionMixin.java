package com.ashbill.trainresync.mixin.create.schedule.client;

import com.simibubi.create.content.trains.schedule.destination.ChangeThrottleInstruction;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import com.simibubi.create.foundation.gui.widget.Label;
import com.simibubi.create.foundation.gui.widget.ScrollInput;
import com.simibubi.create.infrastructure.config.AllConfigs;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ChangeThrottleInstruction.class, remap = false)
public abstract class ChangeThrottleInstructionMixin extends ScheduleInstruction {
    // A schedule can be edited without a train. Keep Create's percentage as the stored value.
    @Unique
    private static MutableComponent trainresync$speed(int percent) {
        if (Screen.hasShiftDown()) return Component.literal(percent + "%");
        double topSpeed = AllConfigs.server().trains.poweredTrainTopSpeed.getF();
        return Component.literal(Math.round(topSpeed * 3.6 * percent / 100) + " km/h");
    }

    @Inject(method = "formatted", at = @At("HEAD"), cancellable = true)
    private void trainresync$displaySpeed(CallbackInfoReturnable<MutableComponent> cir) {
        cir.setReturnValue(trainresync$speed(intData("Value")));
    }

    @ModifyArg(method = "initConfigurationWidgets", index = 2, at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/foundation/gui/ModularGuiLineBuilder;addScrollInput(IILjava/util/function/BiConsumer;Ljava/lang/String;)Lcom/simibubi/create/foundation/gui/ModularGuiLineBuilder;"))
    private BiConsumer<ScrollInput, Label> trainresync$editSpeed(BiConsumer<ScrollInput, Label> setup) {
        return setup.andThen((input, label) -> {
            input.setWidth(64);
            label.withSuffix("");
            input.format(percent -> trainresync$speed(percent));
        });
    }
}
