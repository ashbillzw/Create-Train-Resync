package com.ashbill.trainresync.mixin.create.schedule;

import com.ashbill.trainresync.schedule.EnRoute;
import com.ashbill.trainresync.schedule.TrainDoors;
import com.ashbill.trainresync.schedule.DoorInstruction;
import com.ashbill.trainresync.schedule.PlayDiscInstruction;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.DiscoveredPath;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime.State;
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
public abstract class EnRouteRuntimeMixin implements TrainDoors.Access {
    @Shadow Train train;
    @Shadow Schedule schedule;
    @Shadow String currentTitle;
    @Shadow public State state;
    @Shadow public int currentEntry;
    @Shadow public boolean paused;
    @Shadow public boolean displayLinkUpdateRequested;

    @Unique private TrainDoors trainresync$doors;
    @Unique private int trainresync$leg = -1;
    @Unique private int trainresync$atStop = -1;
    @Unique private double trainresync$metres;
    @Unique private double trainresync$remaining;
    @Unique private int trainresync$elapsed;
    @Unique private int trainresync$fired;
    @Unique private String trainresync$routeTitle;

    @Override public TrainDoors trainresync$doors() { return trainresync$doors; }

    @Override
    public void trainresync$setTitle(String title) {
        currentTitle = trainresync$routeTitle = title;
        displayLinkUpdateRequested = true;
    }

    @Override
    public void trainresync$travel(double distance) {
        if (state != State.IN_TRANSIT || paused || distance == 0 || train.navigation.destination == null
                || train.currentStation != null || currentEntry >= schedule.entries.size()
                || EnRoute.groups(schedule.entries.get(currentEntry)).isEmpty()) return;
        if (trainresync$leg != currentEntry) {
            trainresync$beginLeg();
            trainresync$trigger(0, train.navigation.distanceToDestination, false);
        }
        trainresync$metres += distance;
    }

    @Unique
    private void trainresync$beginLeg() {
        trainresync$leg = currentEntry;
        trainresync$elapsed = trainresync$fired = 0;
        trainresync$metres = trainresync$remaining = 0;
    }

    @Inject(method = "startCurrentInstruction", at = @At("HEAD"), cancellable = true)
    private void trainresync$standalone(CallbackInfoReturnable<DiscoveredPath> cir) {
        if (state != State.PRE_TRANSIT || currentEntry >= schedule.entries.size()) return;
        var action = schedule.entries.get(currentEntry).instruction;
        if (action instanceof PlayDiscInstruction disc) disc.play(train);
        else if (action instanceof DoorInstruction door) door.execute(train, trainresync$doors);
        else return;
        currentEntry++;
        cir.setReturnValue(null);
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
            trainresync$beginLeg();
        }
        trainresync$elapsed++;
        trainresync$remaining = Math.max(0, train.navigation.distanceToDestination);
        trainresync$trigger(trainresync$elapsed, trainresync$remaining, false);
    }

    @Unique
    private void trainresync$trigger(int ticks, double remaining, boolean atStop) {
        var groups = EnRoute.groups(schedule.entries.get(currentEntry));
        for (int i = 0; i < groups.size(); i++) {
            int bit = 1 << i;
            EnRoute.Group group = groups.get(i);
            if ((trainresync$fired & bit) != 0 || !group.due(ticks, trainresync$metres, remaining, atStop)) continue;
            trainresync$fired |= bit;
            for (ScheduleInstruction action : group.actions)
                EnRoute.execute(action, train);
        }
    }

    @Inject(method = "destinationReached", at = @At("HEAD"))
    private void trainresync$finishLeg(CallbackInfo ci) {
        if (state != State.IN_TRANSIT) return;
        trainresync$atStop = -1;
        if (!paused && schedule != null && currentEntry >= 0 && currentEntry < schedule.entries.size()) {
            var entry = schedule.entries.get(currentEntry);
            var groups = EnRoute.groups(entry);
            if (trainresync$leg == currentEntry) {
                // The arrival callback precedes Train.updateNavigationTarget on the final tick.
                trainresync$metres += trainresync$remaining;
                trainresync$trigger(trainresync$elapsed, 0, false);
            } else if (train.navigation.destination != null && train.navigation.distanceToDestination == 0) {
                trainresync$fired = 0;
                trainresync$metres = train.navigation.distanceStartedAt;
                trainresync$trigger(0, 0, false);
            }
            if (entry.instruction.supportsConditions() && train.currentStation != null) {
                for (var group : groups) {
                    if (group.trigger != EnRoute.Trigger.ARRIVE) continue;
                    trainresync$fired = 0;
                    trainresync$atStop = 0;
                    trainresync$trigger(0, 0, true);
                    break;
                }
            }
        }
        trainresync$leg = -1;
    }

    @Inject(method = "tickConditions", at = @At("HEAD"))
    private void trainresync$duringStop(CallbackInfo ci) {
        if (trainresync$atStop < 0) return;
        if (train.currentStation == null) trainresync$atStop = -1;
        else trainresync$trigger(++trainresync$atStop, 0, true);
    }

    // Navigation can be interrupted and replanned without starting a new leg. Only clear on arrival
    // or schedule replacement. Keep the same fired bits across a world save during replanning.
    @Inject(method = "reset", at = @At("RETURN"))
    private void trainresync$resetJourney(CallbackInfo ci) {
        trainresync$leg = -1;
        trainresync$remaining = 0;
        trainresync$routeTitle = null;
        trainresync$atStop = -1;
        trainresync$doors = new TrainDoors();
    }

    @Inject(method = "write", at = @At("RETURN"))
    private void trainresync$saveProgress(CallbackInfoReturnable<CompoundTag> cir) {
        CompoundTag tag = cir.getReturnValue();
        trainresync$doors.write(tag);
        if (state == State.POST_TRANSIT && trainresync$atStop >= 0) {
            tag.putInt("TrainResyncStopTicks", trainresync$atStop);
            tag.putInt("TrainResyncStopFired", trainresync$fired);
        }
        if (trainresync$leg == currentEntry) {
            CompoundTag leg = new CompoundTag();
            leg.putInt("Entry", currentEntry);
            leg.putInt("Ticks", trainresync$elapsed);
            if (trainresync$metres > 0) leg.putDouble("Metres", trainresync$metres);
            leg.putInt("Fired", trainresync$fired);
            tag.put("TrainResyncJourney", leg);
        }
        if (trainresync$routeTitle != null && trainresync$routeTitle.equals(currentTitle))
            tag.putString("TrainResyncRouteTitle", currentTitle);
    }

    @Inject(method = "read", at = @At("RETURN"))
    private void trainresync$loadProgress(CompoundTag tag, CallbackInfo ci) {
        if (schedule == null) return;
        trainresync$doors.read(tag);
        if (state == State.POST_TRANSIT && tag.contains("TrainResyncStopTicks")) {
            trainresync$atStop = tag.getInt("TrainResyncStopTicks");
            trainresync$fired = tag.getInt("TrainResyncStopFired");
        }
        if (tag.contains("TrainResyncRouteTitle"))
            currentTitle = trainresync$routeTitle = tag.getString("TrainResyncRouteTitle");
        if (!tag.contains("TrainResyncJourney") || currentEntry < 0 || currentEntry >= schedule.entries.size()) return;
        CompoundTag leg = tag.getCompound("TrainResyncJourney");
        if (leg.getInt("Entry") != currentEntry) return;
        trainresync$leg = currentEntry;
        trainresync$elapsed = leg.getInt("Ticks");
        trainresync$metres = leg.getDouble("Metres");
        trainresync$fired = leg.getInt("Fired");
    }
}
