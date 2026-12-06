package com.ashbill.trainresync.compat.vvvf;

import com.simibubi.create.content.trains.entity.Train;
import createvvvfsim.TrainData;
import com.simibubi.create.infrastructure.config.AllConfigs;
import createvvvfsim.Configs;
import vvvfsimulator.data.vvvf.Struct;

public final class TrainVoice extends TrainData {
    public interface Preset { void trainresync$setPreset(Struct preset); }

    public interface Drive {
        void trainresync$limits(double topSpeed, double maxDelta, double gain);
        double trainresync$traction(double fraction, boolean remote);
    }
    public volatile double targetPan;
    double currentPan;
    public double volumeGain = 1.0;
    public final double motorTrim;
    final java.util.List<TrainData> solo = java.util.List.of(this);

    TrainVoice(Train train, Struct preset, int tone) {
        super(train);
        ((Preset) vvvf_gen).trainresync$setPreset(preset);
        // Motor-only trims for the -23 LUFS-I short run, on top of the existing train gain.
        motorTrim = switch (TrainTone.PRESETS.get(tone)) {
            case "siemens" -> 1.184404;
            case "alstom" -> 1.279381;
            case "tn27" -> 1.185769;
            case "toyodenki" -> 1.119438;
            default -> 1.0;
        };
    }

    void setDrive(boolean powered) {
        var trains = AllConfigs.server().trains;
        double limit = (powered ? trains.poweredTrainTopSpeed : trains.trainTopSpeed).getF();
        double accel = (powered ? trains.poweredTrainAcceleration : trains.trainAcceleration).getF();
        // Keep the same rise time as Create's default acceleration (3 blocks/s²).
        ((Drive) f_smoother).trainresync$limits(Math.max(0.001, limit),
                accel * Configs.max_acc_ratio.get() / 20, accel > 0 ? 3 / accel : 1);
    }
}
