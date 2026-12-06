package com.ashbill.trainresync.compat.vvvf;

import createvvvfsim.CommonEvents;
import createvvvfsim.Configs;
import createvvvfsim.TrainStatus;
import com.ashbill.trainresync.mixin.vvvf.TrainRegistry;
import com.simibubi.create.CreateClient;
import vvvfsimulator.data.vvvf.Manager;
import vvvfsimulator.data.vvvf.Struct;
import vvvfsimulator.loader.LoadException;
import java.io.InputStream;
import java.io.IOException;
import com.mojang.logging.LogUtils;
import com.simibubi.create.content.trains.entity.Train;
import java.util.*;

public final class TrainAudio {
    private static final Map<Integer, Struct> presets = new HashMap<>();
    // Index the same voices held by TrainStatus for O(1) packet updates on the client thread.
    private static final Map<UUID, TrainVoice> voices = new HashMap<>();
    public static boolean connected;
    private static final Set<Train> visible = new HashSet<>();
    private static final Map<UUID, TrainInterest.Mode> listening = new HashMap<>();

    public static void observe(Train train) {
        if (connected) visible.add(train);
    }

    public static void updateListeners() {
        if (!connected) return;
        double range = Math.max(32, Math.max(Configs.near_distance.get(), Configs.far_distance.get()));
        for (Train train : visible) {
            if (train.invalid || CreateClient.RAILWAYS.trains.get(train.id) != train) continue;
            var point = TrainSoundPoint.get(train);
            var previous = listening.get(train.id);
            var mode = TrainInterest.mode(point == null ? Double.POSITIVE_INFINITY : point.distance(), range, previous);
            if (previous == mode) continue;
            listening.put(train.id, mode);
            CommonEvents.channel.sendToServer(new TrainInterest(train.id, mode));
            if (mode == TrainInterest.Mode.VISIBLE) silence(train);
        }
        listening.keySet().removeIf(id -> {
            var train = CreateClient.RAILWAYS.trains.get(id);
            if (train != null && !train.invalid && visible.contains(train)) return false;
            CommonEvents.channel.sendToServer(new TrainInterest(id, TrainInterest.Mode.NONE));
            if (train != null) silence(train);
            else TrainStatus.removeTrain(id);
            return true;
        });
        visible.clear();
    }

    private static void silence(Train train) {
        TrainStatus.removeTrain(train.id);
        RailJointSound.sync(train, 0, 0, 100);
    }

    private static Struct preset(int tone) {
        if (!presets.containsKey(tone)) {
            String file = TrainTone.PRESETS.get(tone) + ".yaml";
            Struct preset = null;
            try (InputStream stream = Configs.class.getResourceAsStream("/assets/createvvvfsim/strategy/" + file)) {
                if (stream != null && Manager.load(file, stream).exception == LoadException.normal)
                    preset = Manager.deepClone(Manager.loadData);
            } catch (IOException e) {
                LogUtils.getLogger().warn("Failed to read traction preset {}", file, e);
            }
            if (preset == null) LogUtils.getLogger().warn("Unavailable traction preset {}", file);
            presets.put(tone, preset);
        }
        return presets.get(tone);
    }

    public static void updateTrain(UUID id, double speed, int tone, boolean powered, int volume) {
        Train train = CreateClient.RAILWAYS.trains.get(id);
        if (train == null || !listening.containsKey(id)) return;
        TrainTone selected = (TrainTone) train;
        selected.niijima$setVolume(volume);
        if (tone != 0 && selected.niijima$getTone() == 0) {
            for (var carriage : train.carriages)
                carriage.forEachPresentEntity(entity -> {
                    if (entity.sounds != null) {
                        entity.sounds.stop();
                        entity.sounds = null;
                    }
                });
        }
        if (speed < 0 || listening.get(id) != TrainInterest.Mode.AUDIBLE) {
            silence(train);
            selected.niijima$setTone(tone);
            return;
        }
        Struct config = tone == 0 ? null : preset(tone);
        if (config == null) {
            selected.niijima$setTone(0);
            silence(train);
            return;
        }
        RailJointSound.sync(train, speed, tone, volume);
        TrainVoice voice = voices.get(id);
        if (voice == null || voice.train != train || selected.niijima$getTone() != tone) {
            if (voice != null) TrainStatus.removeTrain(id);
            selected.niijima$setTone(tone);
            voice = new TrainVoice(train, config, tone);
            voice.is_last_move = speed > 0.01;
            voices.put(id, voice);
            synchronized (TrainStatus.train_lock) {
                TrainRegistry.trainresync$voices().add(voice);
            }
        }
        voice.setDrive(powered);
        voice.volumeGain = TrainTone.playbackGain(tone, volume);
        TrainStatus.getServerSpeed(id, speed);
    }

    // Ignore global events for inaudible trains. A later speed packet in this tick must win.
    public static void stop(UUID id) {
        var voice = voices.get(id);
        if (voice == null) return;
        TrainStatus.getServerSpeed(id, 0);
        voice.f_smoother.reloadF(0);
    }

    public static void forget(UUID id) {
        voices.remove(id);
    }

    public static void clearDataCache() {
        visible.clear();
        listening.clear();
        voices.clear();
    }
}
