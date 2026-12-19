package com.ashbill.trainresync.test;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime.State;
import com.simibubi.create.content.trains.schedule.condition.ScheduledDelay;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.NbtIo;

/** No Mixin bootstrap here. Produce a saved item, a running leg and a partially completed wait. */
public final class PlainCreateSchedule {
    public static void main(String[] args) throws IOException {
        var train = new Train(UUID.randomUUID(), null, null, List.of(), List.of(), false);
        var schedule = new Schedule();
        for (String name : List.of("South", "North")) {
            var entry = new ScheduleEntry();
            entry.instruction = new DestinationInstruction();
            entry.instruction.getData().putString("Text", name);
            entry.conditions.add(List.of(new ScheduledDelay()));
            schedule.entries.add(entry);
        }
        schedule.savedProgress = 1;
        schedule.cyclic = true;
        NbtIo.write(schedule.write(), new File("plain-item.nbt"));
        var runtime = train.runtime;
        runtime.setSchedule(schedule, false);
        runtime.state = State.IN_TRANSIT;
        NbtIo.write(runtime.write(), new File("plain-moving.nbt"));
        runtime.destinationReached();
        for (int tick = 0; tick < 37; tick++) runtime.tick(null);
        NbtIo.write(runtime.write(), new File("plain-stopped.nbt"));
    }
}
