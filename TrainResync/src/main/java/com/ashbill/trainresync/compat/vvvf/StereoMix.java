package com.ashbill.trainresync.compat.vvvf;

import createvvvfsim.Configs;
import createvvvfsim.TrainData;
import java.util.Arrays;
import java.util.List;
import mixer.Mixer;

/** Only touched by the upstream audio thread. Reverb stays centered. */
public final class StereoMix {
    private static final int SIZE = Configs.buffer_size.get();
    private static final double[] dry = new double[SIZE];
    private static final double[] left = new double[SIZE], right = new double[SIZE];
    private static final double[] railL = new double[SIZE], railR = new double[SIZE];
    private static double step, target;

    public static void render(Mixer mixer, double[] mono, List<TrainData> voices) {
        Arrays.fill(left, 0);
        Arrays.fill(right, 0);
        if (mixer.getClass() == Mixer.class) {
            for (TrainData voice : voices) {
                Arrays.fill(dry, 0);
                mixer.handle(dry, ((TrainVoice) voice).solo);
                for (int i = 0; i < SIZE; i++) pan(voice, i, dry[i]);
            }
        } else {
            mixer.handle(mono, voices);
            for (int i = 0; i < SIZE; i++) {
                left[i] += mono[i];
                right[i] += mono[i];
            }
        }
        Arrays.fill(railL, 0);
        Arrays.fill(railR, 0);
        RailJointSound.mix(railL, railR);
    }

    public static void pan(TrainData data, int i, double sample) {
        TrainVoice voice = (TrainVoice) data;
        if (i == 0) {
            target = voice.targetPan;
            step = (target - voice.currentPan) / SIZE;
        }
        double pan = voice.currentPan += step;
        left[i] += sample * (1 - Math.max(0, pan));
        right[i] += sample * (1 + Math.min(0, pan));
        if (i == SIZE - 1) voice.currentPan = target;
    }

    public static short sample(int index, boolean rightChannel, double gain) {
        double motor = rightChannel ? right[index] : left[index];
        double rail = rightChannel ? railR[index] : railL[index];
        double value = (Math.max(-1, Math.min(1, motor)) + rail) * gain;
        return (short) (Math.max(-1, Math.min(1, value)) * Short.MAX_VALUE);
    }
}
