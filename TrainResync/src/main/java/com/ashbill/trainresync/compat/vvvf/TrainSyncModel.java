package com.ashbill.trainresync.compat.vvvf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent.Context;

public record TrainSyncModel(List<Update> updates) {
    public record Update(UUID id, double speed, int tone, boolean powered, int volume) {}

    private static final int POWERED = 128, VOLUME = 64, SPEED = 32;

    public static void encode(TrainSyncModel model, FriendlyByteBuf buf) {
        for (Update update : model.updates) {
            buf.writeUUID(update.id);
            buf.writeByte(update.tone | (update.powered ? POWERED : 0)
                    | (update.volume != 100 ? VOLUME : 0) | (update.speed >= 0 ? SPEED : 0));
            if (update.volume != 100) buf.writeByte(update.volume);
            if (update.speed >= 0) buf.writeDouble(update.speed);
        }
    }

    public static TrainSyncModel decode(FriendlyByteBuf buf) {
        var updates = new ArrayList<Update>();
        while (buf.isReadable()) {
            UUID id = buf.readUUID();
            int flags = buf.readUnsignedByte();
            int tone = flags & 31;
            int volume = (flags & VOLUME) != 0 ? Math.min(200, buf.readUnsignedByte()) : 100;
            double speed = (flags & SPEED) != 0 ? buf.readDouble() : -1;
            updates.add(new Update(id, speed, tone < TrainTone.PRESETS.size() ? tone : 0, (flags & POWERED) != 0, volume));
        }
        return new TrainSyncModel(updates);
    }

    public void handle(Supplier<Context> context) {
        for (Update update : updates)
            TrainAudio.updateTrain(update.id, update.speed, update.tone, update.powered, update.volume);
    }
}
