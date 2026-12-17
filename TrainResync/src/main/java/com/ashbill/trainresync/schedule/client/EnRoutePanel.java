package com.ashbill.trainresync.schedule.client;

import com.ashbill.trainresync.schedule.EnRoute;
import com.ashbill.trainresync.schedule.EnRoute.Group;
import com.ashbill.trainresync.schedule.PlayDiscInstruction;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** Edits the current entry in-place, using the open schedule's inventory and save packet. */
public final class EnRoutePanel {
    private static final int ROWS = 4, ROW_HEIGHT = 20, WIDTH = 202;
    private static final int TEXT = 0xfff2f2ee, CYAN = 0xff9fe6d8, GOLD = 0xffffd586;
    private static final Component REMOVE = Component.translatable("create.gui.schedule.rmb_remove");

    private record Row(Group group, ScheduleInstruction action) {}
    private record Hit(int x, int y, int width, Component hint, Runnable left, Runnable right, ScheduleInstruction slot) {
        Hit(int x, int y, int width, Component hint, Runnable left, Runnable right) {
            this(x, y, width, hint, left, right, null);
        }

        boolean contains(int mx, int my) {
            return mx >= x && mx < x + width && my >= y && my < y + 18;
        }
    }

    private final List<Group> groups;
    private final List<Hit> hits = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private int numberX, firstY;
    private final BiConsumer<ScheduleInstruction, Consumer<Boolean>> edit;
    private final Runnable close;
    private final List<ScheduleInstruction> options = new ArrayList<>();
    private Group addingTo;
    private boolean addingCondition;
    private int first;

    public EnRoutePanel(ScheduleEntry entry, BiConsumer<ScheduleInstruction, Consumer<Boolean>> edit, Runnable close) {
        this.groups = EnRoute.groups(entry);
        this.edit = edit;
        this.close = close;
    }

    private static Component text(String key) {
        return Component.translatable("trainresync.route." + key);
    }

    private static Component name(ScheduleInstruction action) {
        var id = action.getId();
        return Component.translatable(id.getNamespace() + ".schedule.instruction." + id.getPath());
    }

    private int size() {
        int count = groups.size();
        for (Group group : groups) count += group.actions.size();
        return count;
    }

    private void scrollTo(int index) {
        first = Mth.clamp(index, 0, Math.max(0, size() - ROWS));
    }

    public void back() {
        if (!addingCondition && addingTo == null) close.run();
        addingCondition = false;
        addingTo = null;
        hits.clear();
    }

    private void chooseAction(Group group) {
        addingTo = group;
        options.clear();
        for (var type : Schedule.INSTRUCTION_TYPES) {
            var action = type.getSecond().get();
            if (EnRoute.eligible(action)) options.add(action);
        }
    }

    private void add(Group group, ScheduleInstruction action) {
        back();
        Runnable insert = () -> {
            group.actions.add(action);
            int end = 0;
            for (Group item : groups) {
                end += item.actions.size() + 1;
                if (item == group) break;
            }
            scrollTo(Math.max(first, end - ROWS));
        };
        if (action instanceof PlayDiscInstruction) insert.run();
        else edit.accept(action, confirmed -> {
            if (confirmed) insert.run();
        });
    }

    public boolean showsInventory() {
        if (addingCondition || addingTo != null) return false;
        for (Group group : groups)
            for (ScheduleInstruction step : group.actions)
                if (step instanceof PlayDiscInstruction) return true;
        return false;
    }

    // Reuse the editor's two caps and tile its blank body strip, skipping baked-in filter fields.
    private static void frame(GuiGraphics g, int x, int y) {
        var editor = AllGuiTextures.SCHEDULE_EDITOR;
        g.blit(editor.location, x, y, 0, 0, editor.width, 16);
        for (int offset = 16; offset < 97; offset += 8)
            g.blit(editor.location, x, y + offset, 0, 16, editor.width, Math.min(8, 97 - offset));
        g.blit(editor.location, x, y + 97, 0, 73, editor.width, 16);
    }

    public void render(GuiGraphics g, Font font, int left, int top, int mx, int my) {
        hits.clear();
        frame(g, left - 2, top + 16);
        int x = left + 22, y = top + 34;
        Component heading = text(addingCondition ? "add_condition" : addingTo != null ? "eligible" : "section");
        g.drawString(font, heading, left + 126 - font.width(heading) / 2, top + 20, 0x505050, false);
        if (!addingCondition && addingTo == null && groups.size() < EnRoute.MAX_GROUPS) {
            Component add = Component.literal("+ ").append(text("add_condition"));
            int ax = left + 238 - font.width(add);
            g.drawString(font, add, ax, top + 20, 0x505050, false);
            hits.add(new Hit(ax - 4, top + 15, font.width(add) + 8, add, () -> addingCondition = true, null));
        }
        button(g, left + 225, y, addingCondition || addingTo != null ? AllIcons.I_CONFIG_BACK : AllIcons.I_CONFIRM,
                null, this::back);
        if (addingCondition) {
            for (int i = 0; i < 2; i++) {
                boolean distance = i == 1;
                option(g, font, x, y + i * ROW_HEIGHT, text(distance ? "distance" : "departure"), () -> {
                    groups.add(new Group(distance, distance ? 800 : 10));
                    scrollTo(size() - ROWS);
                    back();
                });
            }
        } else if (addingTo != null) {
            for (int i = 0; i < options.size(); i++) {
                ScheduleInstruction step = options.get(i);
                option(g, font, x, y + i * ROW_HEIGHT, name(step), () -> add(addingTo, step));
            }
        } else {
            rows.clear();
            numberX = x + 68;
            firstY = y;
            for (Group group : groups) {
                rows.add(new Row(group, null));
                for (ScheduleInstruction step : group.actions) rows.add(new Row(group, step));
            }
            scrollTo(first);
            for (int i = 0; i < ROWS && first + i < rows.size(); i++) {
                Row row = rows.get(first + i);
                int ry = y + i * ROW_HEIGHT;
                if (row.action == null) condition(g, font, x, ry, row.group);
                else actionRow(g, font, x, ry, row.group, row.action);
            }
            if (rows.size() > ROWS) {
                int bar = ROWS * ROW_HEIGHT - 2;
                int thumb = Math.max(6, bar * ROWS / rows.size());
                int offset = (bar - thumb) * first / (rows.size() - ROWS);
                g.fill(x + WIDTH + 22, y + offset, x + WIDTH + 25, y + offset + thumb, CYAN);
            }
        }
        for (Hit hit : hits)
            if (hit.contains(mx, my)) g.fill(hit.x, hit.y, hit.x + hit.width, hit.y + 18, 0x36ffffff);
    }

    private void button(GuiGraphics g, int x, int y, AllIcons icon, Component hint, Runnable click) {
        AllGuiTextures.BUTTON.render(g, x, y);
        icon.render(g, x + 1, y + 1);
        hits.add(new Hit(x, y, 18, hint, click, null));
    }

    private void option(GuiGraphics g, Font font, int x, int y, Component label, Runnable click) {
        g.fill(x, y, x + WIDTH, y + 18, 0xff424548);
        g.drawString(font, label, x + 7, y + 5, TEXT);
        AllIcons.I_CONFIG_NEXT.render(g, x + WIDTH - 18, y + 1);
        hits.add(new Hit(x, y, WIDTH, null, click, null));
    }

    private void condition(GuiGraphics g, Font font, int x, int y, Group group) {
        g.fill(x, y, x + WIDTH, y + 18, 0xff46494c);
        g.fill(x, y, x + 3, y + 18, CYAN);
        g.drawString(font, text(group.distance ? "distance" : "departure"), x + 7, y + 5, GOLD);
        g.drawCenteredString(font, Component.literal(group.value + " ").append(text(group.distance ? "meters" : "seconds")),
                x + 118, y + 5, CYAN);
        hits.add(new Hit(x, y, 68, REMOVE, null, () -> groups.remove(group)));
        for (int sign : new int[]{-1, 1}) {
            int sx = x + (sign == 1 ? 150 : 68);
            AllGuiTextures.BUTTON.render(g, sx, y);
            g.drawCenteredString(font, sign == 1 ? "+" : "-", sx + 9, y + 5, TEXT);
            hits.add(new Hit(sx, y, 18, null, () -> change(group, sign), null));
        }
        if (group.actions.size() < EnRoute.MAX_ACTIONS)
            button(g, x + WIDTH - 18, y, AllIcons.I_ADD, text("add_action"), () -> chooseAction(group));
    }

    private static void change(Group group, int direction) {
        int multiplier = Screen.hasControlDown() ? 100 : Screen.hasShiftDown() ? 10 : 1;
        group.value = Mth.clamp(group.value + direction * multiplier, 1,
                group.distance ? EnRoute.MAX_DISTANCE : EnRoute.MAX_SECONDS);
    }

    private void actionRow(GuiGraphics g, Font font, int x, int y, Group group, ScheduleInstruction step) {
        g.fill(x + 1, y - 2, x + 2, y + 18, 0xff598e84);
        g.fill(x + 2, y + 8, x + 8, y + 9, 0xff598e84);
        g.fill(x + 8, y, x + WIDTH, y + 18, 0xff363639);
        var summary = step.getSummary();
        boolean disc = step instanceof PlayDiscInstruction;
        ItemStack stack = disc ? step.getItem(0) : summary.getFirst();
        Component label = name(step);
        int end = x + WIDTH - (disc ? 23 : 4);
        int start = x + (disc ? 13 : 32);
        int maxLabel = Math.min(84, font.width(label));
        g.drawString(font, font.substrByWidth(label, maxLabel).getString(), start, y + 5, TEXT);
        if (summary.getSecond() != null && (!disc || !stack.isEmpty())) {
            String value = font.substrByWidth(summary.getSecond(), end - start - maxLabel - 4).getString();
            g.drawString(font, value, end - font.width(value), y + 5, CYAN);
        }
        Runnable remove = () -> group.actions.remove(step);
        hits.add(new Hit(x + 8, y, end - x - 8, REMOVE,
                disc ? null : () -> edit.accept(step, confirmed -> {
                    if (!confirmed) remove.run();
                }), remove));
        if (disc) {
            int slotX = x + WIDTH - 18;
            g.fill(slotX, y, slotX + 18, y + 18, 0xffd7d6d4);
            g.fill(slotX, y, slotX + 17, y + 17, 0xff191919);
            g.fill(slotX + 1, y + 1, slotX + 17, y + 17, 0xff6e6d6b);
            g.renderItem(stack, x + WIDTH - 17, y + 1);
            hits.add(new Hit(x + WIDTH - 18, y, 18, Component.translatable("trainresync.schedule.play_disc.slot"),
                    null, null, step));
        } else {
            if (!step.renderSpecialIcon(g, x + 11, y + 1)) g.renderItem(stack, x + 11, y + 1);
        }
    }

    public void action(GuiGraphics g, Font font, int mx, int my, int click, ItemStack cursor) {
        for (Hit hit : hits) {
            if (!hit.contains(mx, my)) continue;
            if (g != null) {
                if (hit.hint != null && cursor.isEmpty()) g.renderTooltip(font, hit.hint, mx, my);
                return;
            }
            if (hit.slot != null) {
                if (click == 0 && PlayDiscInstruction.accepts(cursor)) hit.slot.setItem(0, cursor.copyWithCount(1));
                else if (click == 1 && cursor.isEmpty()) hit.slot.setItem(0, ItemStack.EMPTY);
                return;
            }
            if (!cursor.isEmpty()) return;
            Runnable action = click == 0 ? hit.left : click == 1 ? hit.right : null;
            if (action != null) {
                action.run();
                hits.clear();
            }
            return;
        }
    }

    public void scroll(int x, int y, double delta) {
        if (addingTo != null || addingCondition || delta == 0) return;
        int row = first + Math.floorDiv(y - firstY, ROW_HEIGHT);
        int direction = delta < 0 ? -1 : 1;
        if (x >= numberX && x < numberX + 100 && row >= first && row < Math.min(rows.size(), first + ROWS)
                && rows.get(row).action == null) {
            change(rows.get(row).group, direction);
        } else {
            scrollTo(first - direction);
        }
    }
}
