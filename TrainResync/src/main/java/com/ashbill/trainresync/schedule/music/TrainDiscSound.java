package com.ashbill.trainresync.schedule.music;

import com.ashbill.trainresync.compat.vvvf.TrainSoundPoint;
import com.github.tartaricacid.netmusic.client.audio.MusicPlayManager;
import com.github.tartaricacid.netmusic.client.audio.NetMusicSound;
import com.simibubi.create.CreateClient;
import com.simibubi.create.content.trains.entity.Train;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import org.apache.commons.io.IOUtils;

final class TrainDiscSound extends NetMusicSound {
    // The sound engine owns the streams. Retain neither old worlds nor finished sounds here.
    private static final Map<UUID, WeakReference<TrainDiscSound>> playing = new WeakHashMap<>();
    private final Train train;
    private final ClientLevel level;
    private int ticksLeft;

    static void play(TrainDiscPacket packet) {
        var mc = Minecraft.getInstance();
        var old = playing.remove(packet.trainId());
        var previous = old == null ? null : old.get();
        if (previous != null) {
            previous.stop();
            mc.getSoundManager().stop(previous);
        }
        Train train = CreateClient.RAILWAYS.trains.get(packet.trainId());
        if (train == null || train.invalid || mc.level == null
                || mc.options.getSoundSourceVolume(SoundSource.MASTER) == 0
                || mc.options.getSoundSourceVolume(SoundSource.RECORDS) == 0) return;
        var source = TrainSoundPoint.get(train);
        if (source == null || source.distance() > TrainDiscPacket.RANGE) return;
        MusicPlayManager.play(packet.url(), packet.name(), url ->
                new TrainDiscSound(train, source, url, packet.seconds()));
    }

    private TrainDiscSound(Train train, TrainSoundPoint source, URL url, int seconds) {
        super(BlockPos.containing(source.location()), url, seconds, null);
        this.train = train;
        level = Minecraft.getInstance().level;
        ticksLeft = seconds * 20 + 50;
        moveTo(source);
        playing.put(train.id, new WeakReference<>(this));
    }

    @Override
    public CompletableFuture<AudioStream> getStream(SoundBufferLibrary buffers, Sound sound, boolean loop) {
        var mc = Minecraft.getInstance();
        // A late network response must not attach to a channel after a replacement or world change.
        return super.getStream(buffers, sound, loop).thenApplyAsync(stream -> {
            if (isStopped() || mc.level != level || !mc.getSoundManager().isActive(this)) {
                IOUtils.closeQuietly(stream);
                throw new CancellationException();
            }
            return stream;
        }, mc);
    }

    // The block player's tick would stop if no music player block exists at the initial position.
    // Leave loading, decoding, streaming, sound category and distance attenuation to Net Music.
    @Override
    public void tick() {
        if (--ticksLeft <= 0 || level != Minecraft.getInstance().level || train.invalid
                || CreateClient.RAILWAYS.trains.get(train.id) != train) {
            stop();
            return;
        }
        var source = TrainSoundPoint.get(train);
        if (source == null || source.distance() > TrainDiscPacket.RANGE) stop();
        else moveTo(source);
    }

    private void moveTo(TrainSoundPoint source) {
        x = source.location().x;
        y = source.location().y;
        z = source.location().z;
    }
}
