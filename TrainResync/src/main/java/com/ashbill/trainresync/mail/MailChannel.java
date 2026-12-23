package com.ashbill.trainresync.mail;

import static com.ashbill.trainresync.currency.CoinPlan.Source;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import static com.ashbill.trainresync.mail.Postage.*;

public final class MailChannel {
    static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("trainresync", "postage"), () -> "1",
            NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));

    record Request(UUID id, Letter letter) {
        void write(FriendlyByteBuf buf) {
            buf.writeUUID(id).writeUtf(letter.to(), 32).writeUtf(letter.title(), 64).writeUtf(letter.body(), 500);
        }

        static Request read(FriendlyByteBuf buf) {
            return new Request(buf.readUUID(), new Letter(buf.readUtf(32).strip(), buf.readUtf(64).strip(), buf.readUtf(500).strip()));
        }
    }

    record Reply(UUID request, Result result, UUID ticket, Source source, int total, int sent, int paid) {
        void write(FriendlyByteBuf buf) {
            buf.writeUUID(request).writeEnum(result).writeUUID(ticket).writeEnum(source).writeVarInt(total).writeVarInt(sent);
            if (paid > 0) buf.writeVarInt(paid);
        }

        static Reply read(FriendlyByteBuf buf) {
            return new Reply(buf.readUUID(), buf.readEnum(Result.class), buf.readUUID(), buf.readEnum(Source.class),
                    buf.readVarInt(), buf.readVarInt(), buf.isReadable() ? buf.readVarInt() : 0);
        }

        void send(ServerPlayer player) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), this);
        }
    }

    public static void init() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(PlayerMail::joined);
        CHANNEL.messageBuilder(Request.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Request::write).decoder(Request::read)
                .consumerMainThread((request, ctx) -> PlayerMail.quote(ctx.get().getSender(), request)).add();
        CHANNEL.messageBuilder(UUID.class, 1, NetworkDirection.PLAY_TO_SERVER)
                .encoder((ticket, buf) -> buf.writeUUID(ticket)).decoder(FriendlyByteBuf::readUUID)
                .consumerMainThread((ticket, ctx) -> PlayerMail.confirm(ctx.get().getSender(), ticket)).add();
        CHANNEL.messageBuilder(Reply.class, 2, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Reply::write).decoder(Reply::read)
                .consumerMainThread((reply, ctx) -> LetterScreen.receive(reply)).add();
    }
}
