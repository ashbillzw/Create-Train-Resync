package com.ashbill.trainresync.shop;

import com.ashbill.trainresync.ItemPayout;
import com.ashbill.trainresync.currency.Payment;
import com.ashbill.trainresync.shop.GiftBox.Kind;
import com.ashbill.trainresync.sponsorship.PlayerSponsorship;
import com.ashbill.trainresync.sponsorship.ServerGuide;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class ServerShop {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "trainresync");
    private static final EnumMap<Kind, RegistryObject<Item>> BOXES = new EnumMap<>(Kind.class);
    private static final List<RegistryObject<Item>> ENVELOPES = List.of("r", "sr", "ssr", "ur").stream()
            .map(key -> ITEMS.<Item>register("envelope_" + key, Envelope::new)).toList();

    public static void init() {
        for (Kind kind : Kind.values())
            BOXES.put(kind, ITEMS.register("gift_box_" + kind.key, () -> new GiftBox(kind)));
        ITEMS.register(FMLJavaModLoadingContext.get().getModEventBus());
        MinecraftForge.EVENT_BUS.addListener(ServerShop::commands);
        GiftBurst.init();
    }

    static ItemStack box(Kind kind) {
        return new ItemStack(BOXES.get(kind).get());
    }

    static ItemStack envelope(int tier) {
        return new ItemStack(ENVELOPES.get(tier).get());
    }

    private static void commands(RegisterCommandsEvent event) {
        var shop = Commands.literal("商店").executes(ctx -> {
            var player = ctx.getSource().getPlayerOrException();
            if (ModList.get().isLoaded("patchouli") && ServerGuide.openShop(player)) return 1;
            BOXES.forEach((kind, box) -> player.sendSystemMessage(box.get().getDescription().copy()
                    .append(Component.literal("   " + kind.price).withStyle(ChatFormatting.GOLD))
                    .withStyle(style -> style.withUnderlined(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/商店 " + kind.key)))));
            return 1;
        });
        for (Kind kind : Kind.values())
            shop.then(Commands.literal(kind.key).executes(ctx -> buy(ctx.getSource().getPlayerOrException(), kind)));
        var root = event.getDispatcher().register(shop);
        for (String alias : List.of("shangdian", "servershop"))
            event.getDispatcher().register(Commands.literal(alias).executes(root.getCommand()).redirect(root));
    }

    private static int buy(ServerPlayer player, Kind kind) {
        if (player.isSpectator() || PlayerSponsorship.waiting(player)) return 0;
        var payment = new Payment(player, kind.price);
        var box = box(kind);
        int delivered = payment.transact(List.of(box), stack -> ItemPayout.drop(player, stack));
        if (delivered < 0) {
            player.displayClientMessage(Component.translatable("trainresync.payment.insufficient"), true);
        }
        if (delivered <= 0) return 0;
        player.displayClientMessage(payment.source.receipt(kind.price), true);
        player.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5f, 1);
        return 1;
    }

    private static final class Envelope extends Item {
        Envelope() { super(new Properties()); }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (!level.isClientSide)
                player.displayClientMessage(Component.translatable("trainresync.shop.rewards_pending"), true);
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    }
}
