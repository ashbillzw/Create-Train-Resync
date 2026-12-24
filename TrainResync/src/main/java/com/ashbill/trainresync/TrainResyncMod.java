package com.ashbill.trainresync;

import com.ashbill.trainresync.compat.cauldron.CauldronCompatibility;
import com.ashbill.trainresync.compat.cauldron.HeatSources;
import com.ashbill.trainresync.compat.cauldron.LegacyCauldrons;
import com.ashbill.trainresync.compat.cauldron.MilkIntegration;
import com.ashbill.trainresync.compat.trainmap.TrainMapSync;
import com.ashbill.trainresync.currency.CurrencyBalance;
import com.ashbill.trainresync.currency.CurrencyHud;
import com.ashbill.trainresync.disc.DiscNetwork;
import com.ashbill.trainresync.mail.MailChannel;
import com.ashbill.trainresync.meituan.DeliveryMarkers;
import com.ashbill.trainresync.schedule.DoorInstruction;
import com.ashbill.trainresync.schedule.PlayDiscInstruction;
import com.ashbill.trainresync.shop.ServerShop;
import com.ashbill.trainresync.sponsorship.ServerGuide;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

@Mod("trainresync")
public class TrainResyncMod {
    private static void addCauldronData(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) return;
        var file = ModList.get().getModFileById("trainresync");
        var root = file.getFile().findResource("niijima_cauldron");
        event.addRepositorySource(sink -> {
            var pack = Pack.readMetaAndCreate("trainresync:cauldron",
                    Component.literal(file.getMods().get(0).getDisplayName()), true,
                    id -> new PathPackResources(id, root, true), event.getPackType(),
                    Pack.Position.BOTTOM, PackSource.BUILT_IN);
            if (pack != null) sink.accept(pack);
        });
    }

    public TrainResyncMod() {
        var mods = ModList.get();
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        if (mods.isLoaded("patchouli"))
            ServerGuide.init();
        DeliveryMarkers.init();
        TrainMapSync.init();
        boolean music = mods.isLoaded("netmusic");
        if (music) DiscNetwork.init();
        bus.addListener((FMLCommonSetupEvent event) -> {
            event.enqueueWork(DoorInstruction::register);
            if (music) event.enqueueWork(PlayDiscInstruction::register);
        });
        if (mods.isLoaded("numismatics")) {
            CurrencyBalance.init();
            ServerShop.init();
            if (mods.isLoaded("email"))
                MailChannel.init();
            DistExecutor.safeRunWhenOn(Dist.CLIENT, () -> CurrencyHud::init);
        }
        if (CauldronCompatibility.available()) {
            bus.addListener(TrainResyncMod::addCauldronData);
            bus.addListener(HeatSources::setupBoilerHeaters);
            MinecraftForge.EVENT_BUS.register(MilkIntegration.class);
            MinecraftForge.EVENT_BUS.register(HeatSources.class);
            MinecraftForge.EVENT_BUS.register(LegacyCauldrons.class);
        }
        DistExecutor.safeRunWhenOn(Dist.CLIENT, () -> ClientInit::init);
    }
}
