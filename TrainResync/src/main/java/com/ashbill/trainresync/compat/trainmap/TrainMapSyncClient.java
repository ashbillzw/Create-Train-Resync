// Adapted from Create 588124239 (MIT), compat/trainmap/TrainMapSyncClient.java
package com.ashbill.trainresync.compat.trainmap;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.ashbill.trainresync.compat.trainmap.TrainMapSync.TrainMapSyncEntry;

import com.simibubi.create.foundation.utility.AnimationTickHolder;
import com.simibubi.create.foundation.utility.Pair;

import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "trainresync", value = Dist.CLIENT)
public class TrainMapSyncClient {

	public static Map<UUID, TrainMapSyncEntry> currentData = new HashMap<>();

	public static double lastPacket;

	private static int ticks;

	public static void requestData() {
		ticks++;
		if (ticks % 5 != 0)
			return;
		var listener = Minecraft.getInstance().getConnection();
		if (listener != null && TrainMapSync.supported(listener.getConnection()))
			TrainMapSync.CHANNEL.sendToServer(new TrainMapSyncRequestPacket());
	}

	@SubscribeEvent
	public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
		stopRequesting();
		TrainMapRenderer.INSTANCE.resetData();
	}

	public static void stopRequesting() {
		ticks = 0;
		currentData.clear();
	}

	public static void receive(TrainMapSyncPacket packet) {
		if (ticks == 0)
			return;

		lastPacket = AnimationTickHolder.getTicks();
		lastPacket += AnimationTickHolder.getPartialTicks();

		Set<UUID> staleEntries = new HashSet<>();
		staleEntries.addAll(currentData.keySet());

		for (Pair<UUID, TrainMapSyncEntry> pair : packet.entries) {
			UUID id = pair.getFirst();
			TrainMapSyncEntry entry = pair.getSecond();
			staleEntries.remove(id);
			currentData.computeIfAbsent(id, $ -> entry)
				.updateFrom(entry, packet.light);
		}

		for (UUID uuid : staleEntries)
			currentData.remove(uuid);
	}

}
