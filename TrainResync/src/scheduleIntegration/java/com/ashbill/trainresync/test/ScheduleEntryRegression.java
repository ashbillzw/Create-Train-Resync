package com.ashbill.trainresync.test;

import com.ashbill.trainresync.schedule.EnRoute;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.destination.ChangeThrottleInstruction;
import com.simibubi.create.content.trains.schedule.destination.ChangeTitleInstruction;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.condition.ScheduledDelay;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

final class ScheduleEntryRegression {
    static void run() throws java.io.IOException {
        var raw = net.minecraft.nbt.NbtIo.read(new java.io.File("plain-item.nbt"));
        if (!Schedule.fromTag(raw).write().equals(raw)) throw new AssertionError("Plain Create item changed");
        var old = new Train(UUID.randomUUID(), null, null, List.of(), List.of(), false);
        for (String phase : List.of("moving", "stopped")) {
            var saved = net.minecraft.nbt.NbtIo.read(new java.io.File("plain-" + phase + ".nbt"));
            old.runtime.read(saved);
            if (old.runtime.currentEntry != 1 || !old.runtime.write().equals(saved))
                throw new AssertionError("Plain Create runtime changed: " + phase);
            if (phase.equals("moving")) {
                old.navigation.destination = new GlobalStation();
                old.speed = .3;
                old.runtime.tick(null);
                if (old.runtime.state != ScheduleRuntime.State.IN_TRANSIT || old.runtime.currentEntry != 1)
                    throw new AssertionError("Train interrupted");
                old.navigation.destination = null;
            } else {
                for (int i = 0; i < 65; i++) old.runtime.tick(null);
                if (old.runtime.state != ScheduleRuntime.State.PRE_TRANSIT || old.runtime.currentEntry != 2)
                    throw new AssertionError("Old wait restarted or stalled");
            }
        }
        System.out.println("Plain Create upgrade passed: item, moving train, 37-tick partial wait");
        DoorRegression.run();
        enRoute();
        var train = new Train(new UUID(0, 1), null, null, List.of(), List.of(), false);
        var runtime = train.runtime;
        var schedule = new Schedule();
        var stop = new ScheduleEntry();
        stop.instruction = new DestinationInstruction();
        stop.conditions.add(List.of(new ScheduledDelay(), new ScheduledDelay()));
        stop.conditions.add(List.of(new ScheduledDelay()));
        schedule.entries.add(stop);
        runtime.setSchedule(schedule, false);
        runtime.state = ScheduleRuntime.State.IN_TRANSIT;
        runtime.destinationReached();

        var legacy = runtime.write();
        var contexts = legacy.getList("ConditionContext", Tag.TAG_COMPOUND);
        if (contexts.size() != 2) throw new AssertionError("First arrival did not initialize two groups");
        contexts.getCompound(0).putInt("Time", 147);
        contexts.getCompound(1).putInt("StatusVersion", 5);
        legacy.putIntArray("ConditionProgress", new int[]{1, 0});
        var expected = legacy.copy();
        contexts.add(new CompoundTag());
        runtime.read(legacy);
        if (!runtime.write().equals(expected))
            throw new AssertionError("Legacy read failed to trim the unused context or preserve active waits");

        runtime.destinationReached();
        if (!runtime.write().equals(expected))
            throw new AssertionError("Duplicate arrival cleared or changed an active wait");
        runtime.read(runtime.write());
        if (!runtime.write().equals(expected))
            throw new AssertionError("Saving and reloading changed the current stop");

        for (int i = 0; i < 2; i++) {
            runtime.state = ScheduleRuntime.State.IN_TRANSIT;
            runtime.destinationReached();
            var arrived = runtime.write();
            var groups = arrived.getList("ConditionContext", Tag.TAG_COMPOUND);
            if (!Arrays.equals(arrived.getIntArray("ConditionProgress"), new int[]{0, 0})
                    || groups.size() != 2 || !groups.getCompound(0).isEmpty() || !groups.getCompound(1).isEmpty())
                throw new AssertionError("A new stop inherited old waits or accumulated extra slots");
        }
    }

    private static void enRoute() {
        Train train = new Train(new UUID(0, 2), null, null, List.of(), List.of(), false);
        ScheduleRuntime runtime = train.runtime;
        var schedule = new Schedule();
        var stop = new ScheduleEntry();
        stop.instruction = new DestinationInstruction();
        schedule.entries.add(stop);
        var departure = new EnRoute.Group(EnRoute.Trigger.DEPART_TIME, 1);
        var speed = new ChangeThrottleInstruction();
        speed.getData().putInt("Value", 60);
        departure.actions.add(speed);
        var approach = new EnRoute.Group(EnRoute.Trigger.APPROACH_DISTANCE, 800);
        var title = new ChangeTitleInstruction();
        title.getData().putString("Text", "Express");
        approach.actions.add(title);
        var slow = new ChangeThrottleInstruction();
        slow.getData().putInt("Value", 35);
        approach.actions.add(slow);
        EnRoute.groups(stop).addAll(List.of(departure, approach));

        runtime.setSchedule(schedule, false);
        runtime.state = ScheduleRuntime.State.IN_TRANSIT;
        train.navigation.destination = new GlobalStation();
        train.navigation.distanceToDestination = 850;
        train.throttle = 1;
        for (int i = 0; i < 25; i++) runtime.tick(null);
        train.speed = .1;
        for (int i = 0; i < 19; i++) runtime.tick(null);
        runtime.paused = true;
        runtime.tick(null);
        if (train.throttle != 1) throw new AssertionError("Premature departure action");
        runtime.paused = false;
        runtime.read(runtime.write());
        runtime.tick(null);
        if (Math.abs(train.throttle - .6) > 1e-5) throw new AssertionError("Missed departure after reload");

        train.navigation.distanceToDestination = 800;
        runtime.tick(null);
        var saved = runtime.write();
        if (Math.abs(train.throttle - .35) > 1e-5 || !"Express".equals(saved.getString("TrainResyncRouteTitle"))
                || runtime.currentEntry != 0 || runtime.state != ScheduleRuntime.State.IN_TRANSIT)
            throw new AssertionError("Distance actions or schedule cursor incorrect");
        runtime.read(saved);
        train.throttle = .8;
        train.navigation.distanceToDestination = 950;
        runtime.tick(null);
        train.navigation.distanceToDestination = 790;
        runtime.tick(null);
        runtime.destinationReached();
        if (train.throttle != .8 || runtime.write().contains("TrainResyncJourney"))
            throw new AssertionError("Re-fired a completed action or leaked progress into the next leg");

        // The next loop can pass the last distance threshold and clear its target in the same tick.
        runtime.state = ScheduleRuntime.State.IN_TRANSIT;
        train.navigation.distanceToDestination = 801;
        runtime.tick(null);
        if (train.throttle != .8) throw new AssertionError("Distance action fired too soon");
        train.navigation.destination = null;
        runtime.destinationReached();
        if (Math.abs(train.throttle - .35) > 1e-5) throw new AssertionError("Missed final approach");
    }
}
