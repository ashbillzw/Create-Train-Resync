package com.ashbill.trainresync.mixin.create;

import com.ashbill.trainresync.compat.trainmap.TrainMapManager;
import com.simibubi.create.content.trains.graph.TrackGraphSyncPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TrackGraphSyncPacket.class, remap = false)
public abstract class TrainMapGraphMixin {
    @Inject(method = "handle(Lcom/simibubi/create/content/trains/GlobalRailwayManager;Lcom/simibubi/create/content/trains/graph/TrackGraph;)V", at = @At("HEAD"))
    private void trainresync$invalidateMap(CallbackInfo ci) {
        TrainMapManager.graphVersion++;
    }
}
