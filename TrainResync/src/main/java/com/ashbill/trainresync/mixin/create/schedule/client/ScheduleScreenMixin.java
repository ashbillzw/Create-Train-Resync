package com.ashbill.trainresync.mixin.create.schedule.client;

import com.ashbill.trainresync.schedule.EnRoute;
import com.ashbill.trainresync.schedule.client.EnRoutePanel;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.trains.schedule.IScheduleInput;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.ScheduleMenu;
import com.simibubi.create.content.trains.schedule.ScheduleScreen;
import com.simibubi.create.content.trains.schedule.destination.ChangeThrottleInstruction;
import com.simibubi.create.content.trains.schedule.destination.ScheduleInstruction;
import com.simibubi.create.foundation.gui.ModularGuiLine;
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import com.simibubi.create.foundation.gui.widget.ScrollInput;
import com.simibubi.create.foundation.gui.widget.SelectionScrollInput;
import com.simibubi.create.foundation.utility.Pair;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ScheduleScreen.class, remap = false)
public abstract class ScheduleScreenMixin extends AbstractSimiContainerScreen<ScheduleMenu> {
    @Shadow private ScheduleInstruction editingDestination;
    @Shadow private ModularGuiLine editorSubWidgets;
    @Shadow private SelectionScrollInput scrollInput;
    @Shadow protected abstract void startEditing(IScheduleInput input, Consumer<Boolean> close, boolean deletable);
    @Shadow protected abstract int renderInput(GuiGraphics g, Pair<ItemStack, Component> field, int x, int y,
                                               boolean clean, int minSize);
    @Unique private EnRoutePanel trainresync$panel;
    @Unique private List<Renderable> trainresync$background;
    @Unique private int trainresync$handledButton;
    @Unique private boolean trainresync$showPercent;

    protected ScheduleScreenMixin(ScheduleMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    // Create computes the card extent independently for rendering, hit testing and the two scroll axes.
    @ModifyConstant(method = {"renderScheduleEntry", "action"}, constant = {
            @Constant(intValue = 24, ordinal = 0), @Constant(intValue = 4, ordinal = 0)}, require = 4)
    private int trainresync$cardHeight(int height, @Local ScheduleEntry entry) {
        return EnRoute.supports(entry.instruction) ? height + 18 : height;
    }

    @ModifyConstant(method = {"m_6050_", "mouseScrolled"}, constant = @Constant(intValue = 46), require = 2)
    private int trainresync$scrollHeight(int height, @Local ScheduleEntry entry) {
        return EnRoute.supports(entry.instruction) ? height + 18 : height;
    }

    @Inject(method = "renderScheduleEntry", at = @At("RETURN"))
    private void trainresync$routeStrip(GuiGraphics g, ScheduleEntry entry, int y, int mx, int my, float partial,
                                        CallbackInfoReturnable<Integer> cir) {
        if (!EnRoute.supports(entry.instruction)) return;
        int count = EnRoute.groups(entry).size();
        Component label = Component.translatable("trainresync.route.section")
                .append(count == 0 ? "  +" : "  (" + count + ")");
        renderInput(g, Pair.of(ItemStack.EMPTY, label), leftPos + 51, topPos + y + cir.getReturnValue() - 21, false, 148);
    }

    @Inject(method = "action", cancellable = true, at = @At(value = "INVOKE",
            target = "Lcom/simibubi/create/content/trains/schedule/ScheduleScreen;getFieldSize(ILcom/simibubi/create/foundation/utility/Pair;)I"))
    private void trainresync$openPanel(GuiGraphics g, double mx, double my, int click, CallbackInfoReturnable<Boolean> cir,
                                       @Local ScheduleEntry entry, @Local(index = 10) int x, @Local(index = 11) int y,
                                       @Local(index = 16) int height) {
        if (!EnRoute.supports(entry.instruction) || x < 23 || x >= 176 || y < height - 21 || y >= height - 5) return;
        if (click == 0) {
            trainresync$panel = new EnRoutePanel(entry, this::trainresync$edit, this::trainresync$close);
            trainresync$enterPanel();
        } else if (g != null) {
            g.renderTooltip(font, Component.translatable("trainresync.route.section"), (int) mx, (int) my);
        }
        cir.setReturnValue(true);
    }

    @Unique
    private void trainresync$edit(ScheduleInstruction step, Consumer<Boolean> save) {
        startEditing(step, save, true);
        // The type was already picked from the eligible subset. Keep Create's own parameter widgets.
        removeWidget(scrollInput);
    }

    @Unique
    private void trainresync$close() {
        trainresync$panel = null;
        trainresync$background = null;
        hoveredSlot = null;
        menu.slotsActive = false;
        init();
    }

    @Inject(method = {"m_7856_", "init"}, at = @At("RETURN"))
    private void trainresync$restorePanel(CallbackInfo ci) {
        if (trainresync$panel != null && editingDestination == null) trainresync$enterPanel();
    }

    @Unique
    private void trainresync$enterPanel() {
        trainresync$background = List.copyOf(renderables);
        clearWidgets();
        trainresync$syncInventory();
    }

    @Unique
    private void trainresync$syncInventory() {
        if (trainresync$panel == null || editingDestination != null) return;
        menu.targetSlotsActive = 0;
        menu.slotsActive = trainresync$panel.showsInventory() || !menu.getCarried().isEmpty();
        if (!menu.slotsActive) hoveredSlot = null;
    }

    // ScheduleScreen chooses its slot/cursor rendering path before it calls renderSchedule.
    @Inject(method = {"m_88315_", "render"}, at = @At("HEAD"))
    private void trainresync$preparePanel(GuiGraphics g, int mx, int my, float partial, CallbackInfo ci) {
        trainresync$syncInventory();
        if (!(editingDestination instanceof ChangeThrottleInstruction)) return;
        boolean shift = Screen.hasShiftDown();
        if (shift == trainresync$showPercent) return;
        trainresync$showPercent = shift;
        // Create caches the label. Reformat its live value without firing the scroll callback.
        editorSubWidgets.forEach(widget -> {
            if (widget instanceof ScrollInput input) input.setState(input.getState());
        });
    }

    @Inject(method = "renderSchedule", at = @At("RETURN"))
    private void trainresync$renderPanel(GuiGraphics g, int mx, int my, float partial, CallbackInfo ci) {
        if (trainresync$panel == null || editingDestination != null) return;
        for (Renderable widget : trainresync$background) widget.render(g, -1, -1, partial);
        g.fillGradient(0, 0, width, height, -1072689136, -804253680);
        trainresync$panel.render(g, font, leftPos, topPos, mx, my);
        if (menu.slotsActive) renderPlayerInventory(g, leftPos + 38, topPos + 122);
    }

    @Inject(method = "action", at = @At("HEAD"), cancellable = true)
    private void trainresync$panelAction(GuiGraphics g, double mx, double my, int click, CallbackInfoReturnable<Boolean> cir) {
        if (trainresync$panel == null || editingDestination != null) return;
        int x = (int) mx - leftPos;
        int y = (int) my - topPos;
        if (click >= 0) trainresync$handledButton = click + 1;
        if (menu.slotsActive && x >= 38 && x < 214 && y >= 122 && y < 230) {
            // Shift-click would quick-move into Create's hidden filter slots.
            boolean block = click >= 0 && Screen.hasShiftDown();
            if (click >= 0 && !block) trainresync$handledButton = 0;
            cir.setReturnValue(block);
            return;
        }
        trainresync$panel.action(g, font, (int) mx, (int) my, click, menu.getCarried());
        if (click >= 0) trainresync$syncInventory();
        cir.setReturnValue(true);
    }

    // A release outside the menu after a ghost-slot click must not drop the carried stack.
    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (trainresync$handledButton != button + 1) return super.mouseReleased(x, y, button);
        trainresync$handledButton = 0;
        return true;
    }

    @Inject(method = {"m_6050_", "mouseScrolled"}, at = @At("HEAD"), cancellable = true)
    private void trainresync$scrollPanel(double x, double y, double delta, CallbackInfoReturnable<Boolean> cir) {
        if (trainresync$panel == null || editingDestination != null) return;
        trainresync$panel.scroll((int) x, (int) y, delta);
        cir.setReturnValue(true);
    }

    @Inject(method = {"m_7933_", "keyPressed"}, at = @At("HEAD"), cancellable = true)
    private void trainresync$escapePanel(int key, int scancode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (trainresync$panel == null || editingDestination != null) return;
        if (key != GLFW.GLFW_KEY_ESCAPE && !minecraft.options.keyInventory.isActiveAndMatches(
                InputConstants.getKey(key, scancode))) return;
        if (menu.getCarried().isEmpty()) {
            trainresync$panel.back();
            trainresync$syncInventory();
        }
        cir.setReturnValue(true);
    }
}
