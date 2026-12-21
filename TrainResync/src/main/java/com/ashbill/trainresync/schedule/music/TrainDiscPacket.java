package com.ashbill.trainresync.schedule.music;

import com.github.tartaricacid.netmusic.api.resolver.MusicPlayResolverManager;
import com.github.tartaricacid.netmusic.item.ItemMusicCD.SongInfo;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import java.net.URI;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraftforge.server.ServerLifecycleHooks;

public record TrainDiscPacket(UUID trainId, String url, String name, int seconds) {
    static final int RANGE = 64; // NetMusicSound's volume of 4 with a 16-block attenuation radius.
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("trainresync", "train_disc"), () -> "1",
            NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));
    private record Cue(int tick, String url) {}
    private static final Map<Train, Cue> latest = new WeakHashMap<>();

    public static void register() {
        CHANNEL.messageBuilder(TrainDiscPacket.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TrainDiscPacket::write)
                .decoder(b -> new TrainDiscPacket(b.readUUID(), b.readUtf(), b.readUtf(), b.readVarInt()))
                .consumerMainThread((packet, ctx) -> {
                    if (networkTrack(packet.url)) TrainDiscSound.play(packet);
                }).add();
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeUUID(trainId).writeUtf(url).writeUtf(name).writeVarInt(seconds);
    }

    // The block player's local-file support must not let a shared timetable open a rider's files.
    private static boolean networkTrack(String url) {
        if (url == null || url.length() > 32767) return false;
        try {
            URI uri = URI.create(url);
            return uri.getHost() != null && ("http".equalsIgnoreCase(uri.getScheme())
                    || "https".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException malformed) {
            return false;
        }
    }

    public static void request(Train train, SongInfo song) {
        if (!networkTrack(song.songUrl)) return;
        var server = ServerLifecycleHooks.getCurrentServer();
        var schedule = train.runtime.getSchedule();
        Cue cue = new Cue(server.getTickCount(), song.songUrl);
        if (cue.equals(latest.get(train))) return;
        latest.put(train, cue);
        // Use the same resolver chain as the block player. A later cue supersedes a slow resolver.
        MusicPlayResolverManager.resolve(song).thenAcceptAsync(resolved -> {
            if (latest.get(train) != cue || resolved == null || !networkTrack(resolved.songUrl)
                    || resolved.songName == null || resolved.songName.length() > 32767 || train.invalid
                    || Create.RAILWAYS.trains.get(train.id) != train || train.runtime.getSchedule() != schedule) return;
            new TrainDiscPacket(train.id, resolved.songUrl, resolved.songName, resolved.songTime).send(train);
        }, server);
    }

    private void send(Train train) {
        var sent = new HashSet<ServerPlayer>();
        for (var carriage : train.carriages) {
            carriage.forEachPresentEntity(entity -> {
                if (!(entity.level() instanceof ServerLevel level)) return;
                var bounds = entity.getBoundingBox().inflate(RANGE);
                for (var player : level.players()) {
                    if (!bounds.contains(player.position()) || sent.contains(player)) continue;
                    var connection = player.connection.connection;
                    if (connection.isMemoryConnection() || CHANNEL.isRemotePresent(connection)) {
                        if (sent.isEmpty()) com.ashbill.trainresync.disc.DiscBurner.played(url);
                        sent.add(player);
                        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), this);
                    }
                }
            });
        }
    }
}
