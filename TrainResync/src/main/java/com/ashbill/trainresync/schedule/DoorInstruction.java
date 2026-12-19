package com.ashbill.trainresync.schedule;

import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;
import com.simibubi.create.foundation.utility.Pair;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public final class DoorInstruction extends ScheduleInstruction {
    public static final ResourceLocation MODE = id("door_mode"), OPEN = id("open_doors"), CLOSE = id("close_doors");
    private final ResourceLocation id;

    private static ResourceLocation id(String path) {
        return new ResourceLocation("trainresync", path);
    }

    public DoorInstruction(ResourceLocation id) {
        this.id = id;
        data.putInt("Side", 2);
    }

    public static void register() {
        for (var type : List.of(MODE, OPEN, CLOSE))
            Schedule.INSTRUCTION_TYPES.add(Pair.of(type, () -> new DoorInstruction(type)));
    }

    @Override public ResourceLocation getId() { return id; }
    @Override public boolean supportsConditions() { return false; }

    private static net.minecraft.network.chat.MutableComponent text(String key, Object... args) {
        return Component.translatable("trainresync.doors." + key, args);
    }

    private int first() {
        int a = intData("First"), b = intData("Last");
        return a == 0 || b == 0 ? Math.max(a, b) : Math.min(a, b);
    }

    private int last() {
        return Math.max(intData("First"), intData("Last"));
    }

    @Override
    public Pair<ItemStack, Component> getSummary() {
        if (id.equals(MODE)) return Pair.of(new ItemStack(Items.LEVER), text("mode" + intData("Mode")));
        Component range = last() == 0 ? text("all") : text("range", first() == last() ? "" + first() : first() + "–" + last());
        return Pair.of(new ItemStack(Items.IRON_DOOR), text("summary",
                Component.translatable("trainresync.schedule.instruction." + id.getPath()), text("side" + intData("Side")), range));
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    public void initConfigurationWidgets(ModularGuiLineBuilder builder) {
        if (id.equals(MODE)) {
            builder.addSelectionScrollInput(0, 138, (i, l) -> i.forOptions(List.of(text("mode0"), text("mode1"),
                    text("mode2"), text("mode3"))).titled(text("mode")), "Mode");
            return;
        }
        builder.addSelectionScrollInput(0, 52, (i, l) -> i.forOptions(List.of(text("side0"), text("side1"),
                text("side2"))).titled(text("side")), "Side");
        for (String key : List.of("First", "Last"))
            builder.addScrollInput(key.equals("First") ? 54 : 98, 42, (i, l) -> i.withRange(0, 257)
                    .titled(text(key)).format(n -> n == 0 ? text("all") : Component.literal("" + n)), key);
    }

    public void execute(Train train, TrainDoors doors) {
        if (id.equals(MODE)) {
            doors.mode = intData("Mode");
        } else {
            doors.request(train.carriages.size(), first(), last(), intData("Side") + 1, id.equals(OPEN), train.currentlyBackwards);
        }
    }
}
