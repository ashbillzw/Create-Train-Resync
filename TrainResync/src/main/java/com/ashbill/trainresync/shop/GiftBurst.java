package com.ashbill.trainresync.shop;

import java.util.ArrayList;
import java.util.Arrays;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

// The server reports the successful drops once, in opening order, only to the opener.
record GiftBurst(ItemStack box, byte[] tiers) {
    private static final int MAX_BOXES = 64;
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation("trainresync", "gift_burst"), () -> "1",
            NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));

    static void init() {
        CHANNEL.messageBuilder(GiftBurst.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder((msg, buf) -> buf.writeItem(msg.box).writeByteArray(msg.tiers))
                .decoder(buf -> new GiftBurst(buf.readItem(), buf.readByteArray(MAX_BOXES)))
                .consumerMainThread((msg, ctx) -> {
                    if (!(msg.box.getItem() instanceof GiftBox) || msg.tiers.length == 0) return;
                    var items = new ArrayList<ItemStack>(msg.tiers.length);
                    for (byte tier : msg.tiers) {
                        if (tier < 0 || tier > 3) return;
                        items.add(ServerShop.envelope(tier));
                    }
                    GiftHud.play(msg.box, items);
                }).add();
    }

    static void send(ServerPlayer player, GiftBox box, byte[] tiers, int delivered) {
        if (delivered == 0 || delivered > MAX_BOXES || !CHANNEL.isRemotePresent(player.connection.connection)) return;
        byte[] results = delivered == tiers.length ? tiers : Arrays.copyOf(tiers, delivered);
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new GiftBurst(new ItemStack(box), results));
    }
}
