package com.ashbill.trainresync.sponsorship;

import com.ashbill.trainresync.ItemPayout;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;
import vazkii.patchouli.api.PatchouliAPI;

public final class ServerGuide {
    public static final ResourceLocation BOOK = new ResourceLocation("trainresync", "server_guide");
    private static final ResourceLocation JOIN = new ResourceLocation("trainresync", "joining");
    private static final ResourceLocation SHOP = new ResourceLocation("trainresync", "shop");
    private static final String SEEN = "trainresync:guide_seen";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(BOOK, () -> "1",
            NetworkRegistry.acceptMissingOr("1"), NetworkRegistry.acceptMissingOr("1"));

    private record Ready() {}

    public static void init() {
        MinecraftForge.EVENT_BUS.addListener(ServerGuide::commands);
        CHANNEL.messageBuilder(Ready.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder((message, buf) -> {})
                .decoder(buf -> new Ready())
                .consumerMainThread((message, ctx) -> welcome(ctx.get().getSender()))
                .add();
    }

    public static boolean openShop(ServerPlayer player) {
        var connection = player.connection.connection;
        if (!connection.isMemoryConnection() && !CHANNEL.isRemotePresent(connection)) return false;
        PatchouliAPI.get().openBookEntry(player, BOOK, SHOP, 0);
        return true;
    }

    private static void commands(RegisterCommandsEvent event) {
        for (String alias : new String[]{"教程", "jiaocheng", "tutorial"}) {
            event.getDispatcher().register(Commands.literal(alias).executes(ctx -> {
                var player = ctx.getSource().getPlayerOrException();
                var api = PatchouliAPI.get();
                if (!PlayerSponsorship.waiting(player)) {
                    var guide = api.getBookStack(BOOK);
                    if (!player.getInventory().contains(guide) && ItemPayout.drop(player, guide)) return 1;
                }
                api.openBookGUI(player, BOOK);
                return 1;
            }));
        }
    }

    private static void welcome(ServerPlayer player) {
        if (player == null || !player.isSpectator() || !PlayerSponsorship.waiting(player)) return;
        var data = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (data.getBoolean(SEEN)) return;
        PatchouliAPI.get().openBookEntry(player, BOOK, JOIN, 0);
        data.putBoolean(SEEN, true);
    }

    @Mod.EventBusSubscriber(modid = "trainresync", value = Dist.CLIENT)
    public static final class Client {
        private static boolean pending;

        @SubscribeEvent
        public static void login(ClientPlayerNetworkEvent.LoggingIn event) {
            pending = net.minecraftforge.fml.ModList.get().isLoaded("patchouli");
        }

        @SubscribeEvent
        public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
            pending = false;
        }

        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (!pending || event.phase != TickEvent.Phase.END) return;
            var mc = Minecraft.getInstance();
            if (mc.player == null || mc.screen != null || mc.getOverlay() != null) return;
            pending = false;
            var connection = mc.player.connection.getConnection();
            if (CHANNEL.isRemotePresent(connection)) CHANNEL.sendToServer(new Ready());
        }
    }
}
