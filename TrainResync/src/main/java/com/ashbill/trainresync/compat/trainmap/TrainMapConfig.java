package com.ashbill.trainresync.compat.trainmap;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;

public final class TrainMapConfig {
    public enum TrainMapTheme { RED, GREY, WHITE }

    private static final ForgeConfigSpec.Builder CONFIG = new ForgeConfigSpec.Builder();
    public static final ForgeConfigSpec.BooleanValue showTrainMapOverlay =
            CONFIG.define("showTrainMapOverlay", true);
    public static final ForgeConfigSpec.EnumValue<TrainMapTheme> trainMapColorTheme =
            CONFIG.defineEnum("trainMapColorTheme", TrainMapTheme.RED);

    public static void register() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, CONFIG.build(), "trainresync-map-client.toml");
    }
}
