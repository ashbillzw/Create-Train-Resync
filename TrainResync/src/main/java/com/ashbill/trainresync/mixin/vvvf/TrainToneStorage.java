package com.ashbill.trainresync.mixin.vvvf;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.DimensionPalette;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.ashbill.trainresync.compat.vvvf.TrainTone;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Train.class, remap = false)
public class TrainToneStorage implements TrainTone {
    @Unique private int niijima$tone;

    @Unique private int niijima$volume = 100;

    public int niijima$getVolume() { return niijima$volume; }
    public void niijima$setVolume(int volume) { niijima$volume = Math.max(0, Math.min(200, volume)); }

    public int niijima$getTone() { return niijima$tone; }
    public void niijima$setTone(int tone) { niijima$tone = tone; }

    @Inject(method = "write", at = @At("RETURN"))
    private void saveTone(DimensionPalette dimensions, CallbackInfoReturnable<CompoundTag> result) {
        if (niijima$volume != 100) result.getReturnValue().putInt("NiijimaTractionVolume", niijima$volume);
        if (niijima$tone != 0)
            result.getReturnValue().putString("NiijimaTractionTone", PRESETS.get(niijima$tone));
    }

    @Inject(method = "read", at = @At("RETURN"))
    private static void loadTone(CompoundTag tag, Map<UUID, TrackGraph> networks, DimensionPalette dimensions,
                                 CallbackInfoReturnable<Train> result) {
        if (tag.contains("NiijimaTractionVolume", 99))
            ((TrainTone) result.getReturnValue()).niijima$setVolume(tag.getInt("NiijimaTractionVolume"));
        int tone = PRESETS.indexOf(tag.getString("NiijimaTractionTone"));
        ((TrainTone) result.getReturnValue()).niijima$setTone(Math.max(0, tone));
    }
}
