package com.ashbill.trainresync.schedule;

import com.railwayteam.railways.content.schedule.RedstoneLinkInstruction;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Movement entry data. Which groups fired belongs to the train, never to this shared schedule. */
public final class EnRoute {
    public static final int MAX_GROUPS = 16, MAX_ACTIONS = 8;
    public static final int MAX_SECONDS = 3600, MAX_DISTANCE = 100_000;
    private static final String KEY = "TrainResyncEnRoute";
    private static final String LINK = "railways:redstone_link";
    private static final Set<String> ACTIONS = Set.of("create:throttle", "create:rename", LINK, "trainresync:play_disc");

    private EnRoute() {}

    public interface Entry {
        List<Group> trainresync$groups();
    }

    public static final class Group {
        public boolean distance;
        public int value;
        public final List<ScheduleInstruction> actions = new ArrayList<>();

        public Group(boolean distance, int value) {
            this.distance = distance;
            this.value = value;
        }

        public boolean due(int ticks, double remaining) {
            return distance ? remaining <= value : ticks >= value * 20;
        }
    }

    public static List<Group> groups(ScheduleEntry entry) {
        return ((Entry) entry).trainresync$groups();
    }

    public static boolean supports(ScheduleInstruction instruction) {
        return instruction instanceof DestinationInstruction && (instruction.getClass() == DestinationInstruction.class
                || instruction.getId().toString().equals("railways:waypoint_destination"));
    }

    public static boolean eligible(ScheduleInstruction action) {
        return action != null && ACTIONS.contains(action.getId().toString());
    }

    public static void write(ScheduleEntry entry, CompoundTag tag) {
        List<Group> groups = groups(entry);
        if (groups.isEmpty() || !supports(entry.instruction)) return;
        ListTag encoded = new ListTag();
        for (Group group : groups) {
            CompoundTag item = new CompoundTag();
            item.putBoolean("Distance", group.distance);
            item.putInt("Value", group.value);
            ListTag actions = new ListTag();
            for (ScheduleInstruction action : group.actions)
                if (eligible(action)) actions.add(action.write());
            item.put("Actions", actions);
            encoded.add(item);
        }
        tag.put(KEY, encoded);
    }

    public static void read(ScheduleEntry entry, CompoundTag tag) {
        if (!tag.contains(KEY) || !supports(entry.instruction)) return;
        ListTag encoded = tag.getList(KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(encoded.size(), MAX_GROUPS); i++) {
            CompoundTag item = encoded.getCompound(i);
            boolean distance = item.getBoolean("Distance");
            int value = item.getInt("Value");
            if (value < 1 || value > (distance ? MAX_DISTANCE : MAX_SECONDS)) continue;
            Group group = new Group(distance, value);
            ListTag actions = item.getList("Actions", Tag.TAG_COMPOUND);
            for (int j = 0; j < Math.min(actions.size(), MAX_ACTIONS); j++) {
                CompoundTag action = actions.getCompound(j);
                String id = action.getString("Id");
                // Create parses legacy top-level fields before Data. Never let an unvalidated legacy
                // frequency pair reach Steam 'n' Rails' two-element deserializer.
                if (!ACTIONS.contains(id) || action.contains("Frequency") || !valid(id, action.getCompound("Data"))) continue;
                ScheduleInstruction decoded = ScheduleInstruction.fromTag(action);
                // Create falls back to a destination when an optional mod isn't installed.
                if (eligible(decoded)) group.actions.add(decoded);
            }
            groups(entry).add(group);
        }
    }

    private static boolean valid(String id, CompoundTag data) {
        return switch (id) {
            case "create:throttle" -> data.getInt("Value") >= 5 && data.getInt("Value") <= 100;
            case "create:rename" -> data.getString("Text").length() <= 256;
            case LINK -> data.getInt("Power") >= 1 && data.getInt("Power") <= 15
                    && data.getList("Frequency", Tag.TAG_COMPOUND).size() == 2;
            default -> true; // PlayDiscInstruction validates the song itself.
        };
    }

    public static void pulse(ScheduleInstruction action, ScheduleRuntime runtime) {
        if (LINK.equals(action.getId().toString())) Railways.pulse(action, runtime);
    }

    // Link Steam 'n' Rails only when one of its registered actions actually runs.
    private static final class Railways {
        static void pulse(ScheduleInstruction action, ScheduleRuntime runtime) {
            if (!(action instanceof RedstoneLinkInstruction link)) return;
            int entry = runtime.currentEntry;
            ScheduleRuntime.State state = runtime.state;
            try {
                link.execute(runtime);
            } finally {
                // execute() emits a pulse and then advances the main schedule. This is a nested action.
                runtime.currentEntry = entry;
                runtime.state = state;
            }
        }
    }
}
