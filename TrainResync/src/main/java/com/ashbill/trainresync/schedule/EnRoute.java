package com.ashbill.trainresync.schedule;

import com.railwayteam.railways.content.schedule.RedstoneLinkInstruction;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.ScheduleRuntime;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.function.BiConsumer;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.destination.ChangeThrottleInstruction;
import com.simibubi.create.content.trains.schedule.destination.ChangeTitleInstruction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Movement entry data. Which groups fired belongs to the train, never to this shared schedule. */
public final class EnRoute {
    public static final int MAX_GROUPS = 16, MAX_ACTIONS = 8;
    public static final int MAX_SECONDS = 3600, MAX_DISTANCE = 100_000;
    private static final String KEY = "TrainResyncEnRoute";
    private static final String LINK = "railways:redstone_link";
    private static final Map<String, BiConsumer<ScheduleInstruction, Train>> ACTIONS = new HashMap<>();

    static {
        ACTIONS.put("create:throttle", (step, train) -> train.throttle = ((ChangeThrottleInstruction) step).getThrottle());
        ACTIONS.put("create:rename", (step, train) -> ((TrainDoors.Access) train.runtime)
                .trainresync$setTitle(((ChangeTitleInstruction) step).getScheduleTitle()));
        ACTIONS.put(LINK, (step, train) -> {
            if (!train.carriages.isEmpty()) Railways.pulse(step, train.runtime);
        });
        ACTIONS.put("trainresync:play_disc", (step, train) -> ((PlayDiscInstruction) step).play(train));
        for (var id : List.of(DoorInstruction.MODE, DoorInstruction.OPEN, DoorInstruction.CLOSE))
            register(id, (step, train) -> ((DoorInstruction) step).execute(train, ((TrainDoors.Access) train.runtime).trainresync$doors()));
    }

    /** Register on the setup thread after registering the Create instruction. Do not advance the schedule cursor. */
    public static void register(ResourceLocation id, BiConsumer<ScheduleInstruction, Train> action) {
        if (ACTIONS.putIfAbsent(id.toString(), action) != null)
            throw new IllegalArgumentException("Duplicate parallel action: " + id);
    }

    public static void execute(ScheduleInstruction step, Train train) {
        var action = ACTIONS.get(step.getId().toString());
        if (action != null) action.accept(step, train);
    }

    private EnRoute() {}

    public interface Entry {
        List<Group> trainresync$groups();
    }

    public enum Trigger {
        DEPART_TIME("departure", "seconds", 10, MAX_SECONDS),
        DEPART_DISTANCE("departure", "meters", 100, MAX_DISTANCE),
        DEPART_PERCENT("departure", "percent", 10, 100),
        APPROACH_DISTANCE("distance", "meters", 800, MAX_DISTANCE),
        APPROACH_PERCENT("distance", "percent", 20, 100),
        ARRIVE("arrival", "seconds", 0, MAX_SECONDS);

        public final String label, unit;
        public final int initial, max;

        Trigger(String label, String unit, int initial, int max) {
            this.label = label;
            this.unit = unit;
            this.initial = initial;
            this.max = max;
        }

        static Trigger read(CompoundTag item) {
            if (!item.contains("Trigger"))
                return item.getBoolean("Distance") ? APPROACH_DISTANCE : DEPART_TIME;
            for (Trigger t : values())
                if (t.name().equals(item.getString("Trigger"))) return t;
            return null;
        }
    }

    public static final class Group {
        public Trigger trigger;
        public int value;
        public final List<ScheduleInstruction> actions = new ArrayList<>();

        public Group(Trigger trigger, int value) {
            this.trigger = trigger;
            this.value = value;
        }

        public boolean due(int ticks, double travelled, double remaining, boolean atStop) {
            if (atStop != (trigger == Trigger.ARRIVE)) return false;
            return switch (trigger) {
                case DEPART_TIME, ARRIVE -> ticks >= value * 20;
                case DEPART_DISTANCE -> travelled >= value;
                case DEPART_PERCENT -> travelled * 100 >= value * (travelled + remaining);
                case APPROACH_DISTANCE -> remaining <= value;
                case APPROACH_PERCENT -> remaining * 100 <= value * (travelled + remaining);
            };
        }
    }

    public static List<Group> groups(ScheduleEntry entry) {
        return ((Entry) entry).trainresync$groups();
    }

    public static boolean supports(ScheduleInstruction instruction) {
        return instruction instanceof DestinationInstruction && (instruction.getClass() == DestinationInstruction.class
                || instruction.getId().toString().equals("railways:waypoint_destination"));
    }

    public static boolean eligibleId(String id) {
        return ACTIONS.containsKey(id);
    }

    private static boolean eligible(ScheduleInstruction action) {
        return action != null && eligibleId(action.getId().toString());
    }

    public static void write(ScheduleEntry entry, CompoundTag tag) {
        List<Group> groups = groups(entry);
        if (groups.isEmpty() || !supports(entry.instruction)) return;
        ListTag encoded = new ListTag();
        for (Group group : groups) {
            if (group.trigger == Trigger.ARRIVE && !entry.instruction.supportsConditions()) continue;
            CompoundTag item = new CompoundTag();
            // Preserve the original wire format for the two existing triggers. Older builds
            // skip unknown triggers (Value=0) instead of playing them as departure timers.
            if (group.trigger == Trigger.DEPART_TIME || group.trigger == Trigger.APPROACH_DISTANCE)
                item.putBoolean("Distance", group.trigger == Trigger.APPROACH_DISTANCE);
            else
                item.putString("Trigger", group.trigger.name());
            item.putInt(item.contains("Trigger") ? "Threshold" : "Value", group.value);
            ListTag actions = new ListTag();
            for (ScheduleInstruction action : group.actions)
                if (eligible(action)) actions.add(action.write());
            item.put("Actions", actions);
            encoded.add(item);
        }
        if (!encoded.isEmpty()) tag.put(KEY, encoded);
    }

    public static void read(ScheduleEntry entry, CompoundTag tag) {
        if (!tag.contains(KEY) || !supports(entry.instruction)) return;
        ListTag encoded = tag.getList(KEY, Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(encoded.size(), MAX_GROUPS); i++) {
            CompoundTag item = encoded.getCompound(i);
            Trigger trigger = Trigger.read(item);
            String key = item.contains("Trigger") ? "Threshold" : "Value";
            int value = item.getInt(key);
            if (trigger == null || (trigger == Trigger.ARRIVE && !entry.instruction.supportsConditions())
                    || !item.contains(key, Tag.TAG_INT) || value < 0 || value > trigger.max) continue;
            Group group = new Group(trigger, value);
            ListTag actions = item.getList("Actions", Tag.TAG_COMPOUND);
            for (int j = 0; j < Math.min(actions.size(), MAX_ACTIONS); j++) {
                CompoundTag action = actions.getCompound(j);
                String id = action.getString("Id");
                // Create parses legacy top-level fields before Data. Never let an unvalidated legacy
                // frequency pair reach Steam 'n' Rails' two-element deserializer.
                if (!eligibleId(id) || action.contains("Frequency") || !valid(id, action.getCompound("Data"))) continue;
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
            case "trainresync:door_mode" -> data.getInt("Mode") >= 0 && data.getInt("Mode") < 4;
            case "trainresync:open_doors", "trainresync:close_doors" ->
                    data.getInt("Side") >= 0 && data.getInt("Side") < 3 && data.getInt("First") >= 0
                    && data.getInt("First") <= 256 && data.getInt("Last") >= 0 && data.getInt("Last") <= 256;
            default -> true;
        };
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
