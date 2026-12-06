package com.ashbill.trainresync.compat.vvvf;

import createvvvfsim.CommonEvents;
import createvvvfsim.Configs;
import createvvvfsim.ServerEvents;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.List;
import java.util.Objects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.event.TickEvent.ServerTickEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.network.PacketDistributor;

public class TrainListeners {
    private static final Map<UUID, Map<UUID, Listener>> listeners = new HashMap<>();

    private static class Listener {
        final TrainInterest.Mode mode;
        TrainSyncModel.Update last;
        int elapsed;

        Listener(TrainInterest.Mode mode) {
            this.mode = mode;
        }

        void collect(Train train, int period, ArrayList<TrainSyncModel.Update> batch) {
            TrainTone settings = (TrainTone) train;
            int tone = settings.niijima$getTone(), volume = settings.niijima$getVolume();
            boolean audible = mode == TrainInterest.Mode.AUDIBLE && tone != 0 && volume > 0;
            double speed = audible ? Math.abs(train.speed) * 20 : -1;
            boolean powered = audible && train.fuelTicks > 0;
            if (last != null && tone == last.tone() && volume == last.volume() && powered == last.powered()) {
                if (!audible) return;
                // Start and stop bypass the period. Refresh steady speeds before the 20-tick rail fallback.
                int interval = speed == last.speed() ? 10 : period;
                if (++elapsed < interval && (speed > 0.01) == (last.speed() > 0.01)
                        && (speed == 0) == (last.speed() == 0)) return;
            }
            elapsed = 0;
            last = new TrainSyncModel.Update(train.id, speed, tone, powered, volume);
            batch.add(last);
        }
    }

    static void listen(ServerPlayer player, TrainInterest request) {
        var watched = listeners.get(player.getUUID());
        if (watched == null) return;
        if (request.mode() == TrainInterest.Mode.NONE) {
            watched.remove(request.id());
        } else if (Create.RAILWAYS.trains.containsKey(request.id())) {
            watched.put(request.id(), new Listener(request.mode()));
        }
    }

    @SubscribeEvent
    public static void onInit(ServerStartingEvent event){
        listeners.clear();
    }
    public static boolean join(ServerPlayer player) {
        return listeners.put(player.getUUID(), new HashMap<>()) == null;
    }

    public static boolean leave(ServerPlayer player) {
        return listeners.remove(player.getUUID()) != null;
    }

    public static List<ServerPlayer> recipients() {
        var online = ServerEvents.server.getPlayerList();
        return listeners.keySet().stream().map(online::getPlayer).filter(Objects::nonNull).toList();
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent event){
        if(event.phase!=Phase.END) return;
        int period = Configs.sync_period.get();
        listeners.forEach((id, watched) -> {
            if (watched.isEmpty()) return;
            ServerPlayer player = ServerEvents.server.getPlayerList().getPlayer(id);
            if (player == null) return;
            var batch = new ArrayList<TrainSyncModel.Update>();
            watched.entrySet().removeIf(entry -> {
                Train train = Create.RAILWAYS.trains.get(entry.getKey());
                if (train == null) return true;
                entry.getValue().collect(train, period, batch);
                return false;
            });
            if (!batch.isEmpty())
                CommonEvents.channel.send(PacketDistributor.PLAYER.with(() -> player), new TrainSyncModel(batch));
        });
    }
}
