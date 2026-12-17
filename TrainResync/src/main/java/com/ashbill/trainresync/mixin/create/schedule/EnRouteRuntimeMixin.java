package com.ashbill.trainresync.mixin.create.schedule;

import com.ashbill.trainresync.schedule.EnRoute;
import com.ashbill.trainresync.schedule.PlayDiscInstruction;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.DiscoveredPath;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime.State;
import com.simibubi.create.content.trains.schedule.destination.ChangeThrottleInstruction;
import com.simibubi.create.content.trains.schedule.destination.ChangeTitleInstruction;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import net.minecraft.nbt.CompoundTag;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ScheduleRuntime.class, remap = false)
public abstract class EnRouteRuntimeMixin {
    @Shadow Train train;
    @Shadow Schedule schedule;
    @Shadow String currentTitle;
    @Shadow public State state;
    @Shadow public int currentEntry;
    @Shadow public boolean paused;
    @Shadow public boolean displayLinkUpdateRequested;

    @Unique private int trainresync$leg = -1;
    @Unique private int trainresync$elapsed;
    @Unique private int trainresync$fired;
    @Unique private String trainresync$routeTitle;

    @Inject(method = "startCurrentInstruction", at = @At("HEAD"), cancellable = true)
    private void trainresync$playStandalone(CallbackInfoReturnable<DiscoveredPath> cir) {
        if (state != State.PRE_TRANSIT || currentEntry >= schedule.entries.size()) return;
        if (schedule.entries.get(currentEntry).instruction instanceof PlayDiscInstruction disc) {
            disc.play(train);
            currentEntry++;
            cir.setReturnValue(null);
        }
    }

    // Create only increments this counter for an active navigation, after its pause and derail checks.
    @Inject(method = "tick", at = @At(value = "FIELD", opcode = Opcodes.GETFIELD,
            target = "Lcom/simibubi/create/content/trains/schedule/ScheduleRuntime;ticksInTransit:I"))
    private void trainresync$onJourney(CallbackInfo ci) {
        if (state != State.IN_TRANSIT || currentEntry >= schedule.entries.size()) return;
        var entry = schedule.entries.get(currentEntry);
        if (EnRoute.groups(entry).isEmpty() || !EnRoute.supports(entry.instruction)) return;
        if (trainresync$leg != currentEntry) {
            // A signal can hold the train at the origin after navigation has already started.
            if (train.getCurrentStation() != null || train.speed == 0) return;
            trainresync$leg = currentEntry;
            trainresync$elapsed = trainresync$fired = 0;
        }
        trainresync$elapsed++;
        trainresync$trigger(trainresync$elapsed, train.navigation.distanceToDestination);
    }

    @Unique
    private void trainresync$trigger(int ticks, double remaining) {
        var groups = EnRoute.groups(schedule.entries.get(currentEntry));
        for (int i = 0; i < groups.size(); i++) {
            int bit = 1 << i;
            EnRoute.Group group = groups.get(i);
            if ((trainresync$fired & bit) != 0 || !group.due(ticks, remaining)) continue;
            trainresync$fired |= bit;
            for (ScheduleInstruction action : group.actions) {
                if (action instanceof ChangeThrottleInstruction throttle) {
                    train.throttle = throttle.getThrottle();
                } else if (action instanceof ChangeTitleInstruction title) {
                    currentTitle = trainresync$routeTitle = title.getScheduleTitle();
                    displayLinkUpdateRequested = true;
                } else if (action instanceof PlayDiscInstruction disc) {
                    disc.play(train);
                } else if (!train.carriages.isEmpty()) {
                    EnRoute.pulse(action, (ScheduleRuntime) (Object) this);
                }
            }
        }
    }

    @Inject(method = "destinationReached", at = @At("HEAD"))
    private void trainresync$finishLeg(CallbackInfo ci) {
        if (state != State.IN_TRANSIT) return;
        // A fast train can cross the last distance threshold and a waypoint in the same tick.
        if (!paused && schedule != null && currentEntry >= 0 && currentEntry < schedule.entries.size()) {
            if (trainresync$leg == currentEntry) {
                trainresync$trigger(trainresync$elapsed, 0);
            } else if (train.navigation.destination != null && train.navigation.distanceToDestination == 0) {
                // A whole leg can last less than one tick. An immediate same-station stop has no target.
                trainresync$fired = 0;
                trainresync$trigger(0, 0);
            }
        }
        trainresync$leg = -1;
    }

    // Navigation can be interrupted and replanned without starting a new leg. Only clear on arrival
    // or schedule replacement. Keep the same fired bits across a world save during replanning.
    @Inject(method = "reset", at = @At("RETURN"))
    private void trainresync$resetJourney(CallbackInfo ci) {
        trainresync$leg = -1;
        trainresync$routeTitle = null;
    }

    @Inject(method = "write", at = @At("RETURN"))
    private void trainresync$saveProgress(CallbackInfoReturnable<CompoundTag> cir) {
        CompoundTag tag = cir.getReturnValue();
        if (trainresync$leg == currentEntry) {
            CompoundTag leg = new CompoundTag();
            leg.putInt("Entry", currentEntry);
            leg.putInt("Ticks", trainresync$elapsed);
            leg.putInt("Fired", trainresync$fired);
            tag.put("TrainResyncJourney", leg);
        }
        if (trainresync$routeTitle != null && trainresync$routeTitle.equals(currentTitle))
            tag.putString("TrainResyncRouteTitle", currentTitle);
    }

    @Inject(method = "read", at = @At("RETURN"))
    private void trainresync$loadProgress(CompoundTag tag, CallbackInfo ci) {
        if (schedule == null) return;
        if (tag.contains("TrainResyncRouteTitle"))
            currentTitle = trainresync$routeTitle = tag.getString("TrainResyncRouteTitle");
        if (!tag.contains("TrainResyncJourney") || currentEntry < 0 || currentEntry >= schedule.entries.size()) return;
        CompoundTag leg = tag.getCompound("TrainResyncJourney");
        if (leg.getInt("Entry") != currentEntry) return;
        trainresync$leg = currentEntry;
        trainresync$elapsed = leg.getInt("Ticks");
        trainresync$fired = leg.getInt("Fired");
    }
}
