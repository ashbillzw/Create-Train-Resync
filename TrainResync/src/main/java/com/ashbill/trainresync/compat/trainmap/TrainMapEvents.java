package com.ashbill.trainresync.compat.trainmap;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraftforge.fml.ModList;

import net.minecraft.client.Minecraft;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent.ClientTickEvent;
import net.minecraftforge.event.TickEvent.Phase;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

@EventBusSubscriber(modid = "trainresync", value = Dist.CLIENT)
public class TrainMapEvents {

	@SubscribeEvent
	public static void tick(ClientTickEvent event) {
		if (event.phase == Phase.START)
			return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null)
			return;

		if (ModList.get().isLoaded("ftbchunks"))
			FTBChunksTrainMap.tick();
		if (ModList.get().isLoaded("xaeroworldmap"))
			XaeroTrainMap.tick();
	}

	@SubscribeEvent
	public static void mouseClick(InputEvent.MouseButton.Pre event) {
		if (event.getAction() != InputConstants.PRESS)
			return;

		if (ModList.get().isLoaded("ftbchunks"))
			FTBChunksTrainMap.mouseClick(event);
		if (ModList.get().isLoaded("xaeroworldmap"))
			XaeroTrainMap.mouseClick(event);
	}

	@SubscribeEvent
	public static void cancelTooltips(RenderTooltipEvent.Pre event) {
		if (ModList.get().isLoaded("ftbchunks"))
			FTBChunksTrainMap.cancelTooltips(event);
	}

	@SubscribeEvent
	public static void renderGui(ScreenEvent.Render.Post event) {
		if (ModList.get().isLoaded("ftbchunks"))
			FTBChunksTrainMap.renderGui(event);
	}
}
