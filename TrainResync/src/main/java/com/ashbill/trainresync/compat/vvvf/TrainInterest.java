package com.ashbill.trainresync.compat.vvvf;

import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

public record TrainInterest(UUID id, Mode mode) {
    public enum Mode { NONE, VISIBLE, AUDIBLE }

    static Mode mode(double distance, double range, Mode previous) {
        // Start a little early for approaching trains, with hysteresis at the edge.
        return distance < range + (previous == Mode.AUDIBLE ? 16 : 8) ? Mode.AUDIBLE : Mode.VISIBLE;
    }

    static void encode(TrainInterest request, FriendlyByteBuf buf) {
        buf.writeUUID(request.id);
        buf.writeEnum(request.mode);
    }

    static TrainInterest decode(FriendlyByteBuf buf) {
        return new TrainInterest(buf.readUUID(), buf.readEnum(Mode.class));
    }

    void handle(Supplier<NetworkEvent.Context> context) {
        TrainListeners.listen(context.get().getSender(), this);
    }
}
