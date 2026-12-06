package com.ashbill.trainresync.compat.vvvf;

import createvvvfsim.CommonEvents;
import createvvvfsim.TrainEventModel;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.network.NetworkDirection;

public final class AudioNetwork {
    public static final String PROTOCOL = "1.2.1-niijima.2";

    public static void register() {
        var channel = CommonEvents.channel;
        channel.messageBuilder(TrainSyncModel.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TrainSyncModel::encode).decoder(TrainSyncModel::decode)
                .consumerMainThread(TrainSyncModel::handle).add();
        channel.messageBuilder(TrainEventModel.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(TrainEventModel::encode).decoder(TrainEventModel::decode)
                .consumerMainThread((event, ctx) -> TrainAudio.stop(event.train_id())).add();
        channel.messageBuilder(TrainInterest.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder(TrainInterest::encode).decoder(TrainInterest::decode)
                .consumerMainThread(TrainInterest::handle).add();
        MinecraftForge.EVENT_BUS.register(TrainToneCommand.class);
        MinecraftForge.EVENT_BUS.register(TrainListeners.class);
    }
}
