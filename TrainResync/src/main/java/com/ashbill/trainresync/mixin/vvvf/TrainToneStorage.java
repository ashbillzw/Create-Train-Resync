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
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

@Mixin(value = Train.class, remap = false)
public class TrainToneStorage implements TrainTone {
    @Unique private int niijima$tone;

    @Unique private int niijima$volume = 100;

    public int niijima$getVolume() { return niijima$volume; }
    public void niijima$setVolume(int volume) { niijima$volume = Math.max(0, Math.min(200, volume)); }

    public int niijima$getTone() { return niijima$tone; }
    public void niijima$setTone(int tone) { niijima$tone = tone; }

    // Power Loader can return early from both methods before later RETURN injectors run.
    @WrapMethod(method = "write")
    private CompoundTag trainresync$saveTone(DimensionPalette dimensions, Operation<CompoundTag> original) {
        CompoundTag result = original.call(dimensions);
        if (niijima$volume != 100) result.putInt("NiijimaTractionVolume", niijima$volume);
        if (niijima$tone != 0)
            result.putString("NiijimaTractionTone", PRESETS.get(niijima$tone));
        return result;
    }

    @WrapMethod(method = "read")
    private static Train trainresync$loadTone(CompoundTag tag, Map<UUID, TrackGraph> networks,
                                               DimensionPalette dimensions, Operation<Train> original) {
        Train train = original.call(tag, networks, dimensions);
        TrainTone settings = (TrainTone) train;
        if (tag.contains("NiijimaTractionVolume", 99))
            settings.niijima$setVolume(tag.getInt("NiijimaTractionVolume"));
        int tone = PRESETS.indexOf(tag.getString("NiijimaTractionTone"));
        settings.niijima$setTone(Math.max(0, tone));
        return train;
    }
}
