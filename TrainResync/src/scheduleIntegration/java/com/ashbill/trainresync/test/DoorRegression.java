package com.ashbill.trainresync.test;

import com.ashbill.trainresync.schedule.DoorInstruction;
import com.ashbill.trainresync.schedule.EnRoute;
import com.ashbill.trainresync.schedule.EnRoute.Group;
import com.ashbill.trainresync.schedule.EnRoute.Trigger;
import com.ashbill.trainresync.schedule.TrainDoors;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime.State;
import com.simibubi.create.content.trains.schedule.condition.ScheduledDelay;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.station.GlobalStation;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

final class DoorRegression {
    static void run() {
        DoorInstruction.register();
        var doors = new TrainDoors();
        for (int mode = 0; mode < 4; mode++) {
            doors.mode = mode;
            for (boolean a : List.of(true, false)) {
                doors.request(4, 1, 3, TrainDoors.LEFT, a, false);
                for (boolean b : List.of(true, false)) {
                    boolean expected = switch (mode) {
                        case 1 -> a && b;
                        case 2 -> a;
                        case 3 -> a || b;
                        default -> b;
                    };
                    if (doors.opens(b, 0, Direction.EAST, Direction.SOUTH) != expected)
                        throw new AssertionError("Incorrect door mode " + mode);
                }
            }
        }
        doors.mode = 2;
        doors.request(4, 1, 1, TrainDoors.LEFT, true, false);
        var tag = new CompoundTag();
        doors.write(tag);
        doors.request(4, 0, 0, 3, false, false);
        doors.read(tag);
        doors.request(4, 1, 1, TrainDoors.LEFT, true, true);
        if (!doors.opens(false, 0, Direction.EAST, Direction.SOUTH)
                || !doors.opens(false, 3, Direction.EAST, Direction.NORTH)
                || doors.opens(false, 1, Direction.EAST, Direction.NORTH))
            throw new AssertionError("Lost physical side across reversal");
        doors.request(4, 4, 4, TrainDoors.RIGHT, false, true);
        if (doors.opens(false, 0, Direction.EAST, Direction.SOUTH)) throw new AssertionError("Reverse close");

        for (Trigger t : Trigger.values()) {
            int v = switch (t) {
                case ARRIVE, DEPART_TIME -> 1;
                case DEPART_PERCENT, APPROACH_PERCENT -> 50;
                default -> 300;
            };
            var g = new Group(t, v);
            boolean stop = t == Trigger.ARRIVE;
            if (g.due(19, 299, 301, stop) || !g.due(20, 300, 300, stop) || g.due(21, 300, 300, !stop))
                throw new AssertionError("Boundary " + t);
        }
        if (new Group(Trigger.DEPART_DISTANCE, 800).due(600, 600, 0, false)
                || !new Group(Trigger.APPROACH_DISTANCE, 800).due(0, 0, 600, false))
            throw new AssertionError("Short leg");

        var train = new Train(UUID.randomUUID(), null, null, List.of(), List.of(), false);
        var runtime = train.runtime;
        var access = (TrainDoors.Access) runtime;
        var schedule = new Schedule();
        var first = new ScheduleEntry();
        first.instruction = mode(2);
        schedule.entries.add(first);
        var stop = new ScheduleEntry();
        stop.instruction = new DestinationInstruction();
        var delay = new ScheduledDelay();
        delay.getData().putInt("Value", 2);
        delay.getData().putInt("TimeUnit", 1);
        stop.conditions.add(List.of(delay));
        schedule.entries.add(stop);
        var plain = schedule.write();
        var groups = EnRoute.groups(stop);
        var depart = new Group(Trigger.DEPART_DISTANCE, 100);
        depart.actions.add(mode(1));
        var arrive = new Group(Trigger.ARRIVE, 0);
        arrive.actions.add(mode(3));
        var later = new Group(Trigger.ARRIVE, 1);
        later.actions.add(mode(2));
        var late = new Group(Trigger.ARRIVE, 30);
        late.actions.add(mode(0));
        groups.addAll(List.of(depart, arrive, later, late));
        var saved = schedule.write();
        if (!Schedule.fromTag(saved).write().equals(saved)) throw new AssertionError("New schedule round trip");
        runtime.setSchedule(Schedule.fromTag(saved), false);
        runtime.tick(null);
        if (runtime.currentEntry != 1 || access.trainresync$doors().mode != 2) throw new AssertionError("Standalone mode");
        runtime.state = State.IN_TRANSIT;
        train.navigation.destination = new GlobalStation();
        train.navigation.distanceToDestination = 500;
        access.trainresync$travel(60);
        runtime.tick(null);
        runtime.read(runtime.write());
        train.navigation.distanceToDestination = 900;
        access.trainresync$travel(40);
        runtime.tick(null);
        if (access.trainresync$doors().mode != 1) throw new AssertionError("Travel lost on reroute/reload");
        train.currentStation = UUID.randomUUID();
        train.navigation.destination = null;
        runtime.destinationReached();
        if (access.trainresync$doors().mode != 3) throw new AssertionError("Arrival");
        for (int i = 0; i < 19; i++) runtime.tick(null);
        runtime.read(runtime.write());
        if (access.trainresync$doors().mode != 3) throw new AssertionError("Early stop action");
        runtime.tick(null);
        if (access.trainresync$doors().mode != 2) throw new AssertionError("Missed stop action");
        for (int i = 0; i < 30 && runtime.state == State.POST_TRANSIT; i++) runtime.tick(null);
        if (runtime.currentEntry != 2 || runtime.write().contains("TrainResyncStopTicks")
                || access.trainresync$doors().mode != 2) throw new AssertionError("Stop timer leaked");
        runtime.setSchedule(Schedule.fromTag(plain), false);
        if (access.trainresync$doors().mode != 0) throw new AssertionError("New schedule inherited mode");
    }

    private static DoorInstruction mode(int value) {
        var step = new DoorInstruction(DoorInstruction.MODE);
        step.getData().putInt("Mode", value);
        return step;
    }
}
