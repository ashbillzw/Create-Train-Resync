package com.ashbill.trainresync.mixin.vvvf;

import com.ashbill.trainresync.compat.vvvf.TrainVoice;
import genengine.VVVFSoundGen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import vvvfsimulator.data.vvvf.Struct;

@Mixin(value = VVVFSoundGen.class, remap = false)
abstract class MotorPresetMixin implements TrainVoice.Preset {
    @Unique private Struct trainresync$preset;

    @Override public void trainresync$setPreset(Struct preset) { trainresync$preset = preset; }

    @Redirect(method = "mixTo", at = @At(value = "FIELD",
            target = "Lgenengine/VVVFSoundGen;vvvf_config:Lvvvfsimulator/data/vvvf/Struct;"))
    private Struct perTrainPreset() { return trainresync$preset; }
}
