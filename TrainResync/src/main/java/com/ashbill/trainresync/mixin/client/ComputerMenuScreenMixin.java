package com.ashbill.trainresync.mixin.client;

import com.ashbill.trainresync.disc.DiscNetwork;
import com.ashbill.trainresync.disc.VoiceCatalog;
import com.ashbill.trainresync.disc.client.VoicePicker;
import com.ashbill.trainresync.disc.client.DiscClient;
import com.ashbill.trainresync.disc.client.DiscSourceRow;
import com.github.tartaricacid.netmusic.client.gui.ComputerMenuScreen;
import com.github.tartaricacid.netmusic.inventory.ComputerMenu;
import com.github.tartaricacid.netmusic.item.ItemMusicCD;
import com.github.tartaricacid.netmusic.item.ItemMusicCD.SongInfo;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = ComputerMenuScreen.class, remap = false)
public abstract class ComputerMenuScreenMixin extends AbstractContainerScreen<ComputerMenu> implements VoicePicker.Host {
    @Shadow private EditBox urlTextField;
    @Shadow private EditBox nameTextField;
    @Shadow private EditBox timeTextField;
    @Shadow private Checkbox readOnlyButton;
    @Shadow private Component tips;

    @Unique private Button trainresync$craft;
    @Unique private VoicePicker trainresync$picker;
    @Unique private boolean trainresync$ignoreRelease;
    @Unique private String[] trainresync$draft;
    @Unique private boolean trainresync$draftLock;
    @Unique private boolean trainresync$picking;
    @Unique private boolean trainresync$startedEmpty;
    @Unique private Path trainresync$file;
    @Unique private long trainresync$statusSince;
    @Unique private String trainresync$lastStatus = "";
    @Unique private boolean trainresync$awaitTime;
    @Unique private ItemStack trainresync$source = ItemStack.EMPTY;

    protected ComputerMenuScreenMixin(ComputerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    @Inject(method = {"m_7856_", "init"}, at = @At("RETURN"))
    private void trainresync$init(CallbackInfo ci) {
        for (var child : children()) {
            if (child instanceof Button button && button.getY() == topPos + 78) {
                trainresync$craft = button;
                break;
            }
        }
        if (trainresync$picker == null && DiscClient.available()
                && DiscNetwork.supportsVoices(minecraft.getConnection().getConnection()))
            trainresync$voices(VoiceCatalog.EMPTY);
        if (trainresync$speech()) urlTextField.setMaxLength(400);
        urlTextField.setResponder(value -> {
            if (trainresync$speech()) trainresync$resetTime();
        });
    }

    @Override
    public void trainresync$voices(VoiceCatalog catalog) {
        trainresync$picker = new VoicePicker(catalog);
    }

    @Unique
    private boolean trainresync$open() {
        return trainresync$picker != null && trainresync$picker.open;
    }

    @Unique
    private void trainresync$chosen(String before) {
        trainresync$craft.playDownSound(minecraft.getSoundManager());
        if (!before.equals(trainresync$picker.id())) trainresync$resetTime();
    }

    @Unique
    private void trainresync$resetTime() {
        trainresync$awaitTime = false;
        timeTextField.setValue("");
    }

    @Unique
    private boolean trainresync$speech() {
        return trainresync$draft != null && trainresync$file == null && trainresync$source.isEmpty();
    }

    @Unique
    private boolean trainresync$busy() {
        return trainresync$picking || switch (DiscClient.status()) {
            case "busy", "upload", "convert" -> true;
            default -> false;
        };
    }

    @Unique
    private SongInfo trainresync$carried() {
        ItemStack hand = menu.getCarried();
        if (hand.isEmpty() || ItemStack.isSameItemSameTags(hand, trainresync$source)) return null;
        return ItemMusicCD.getSongInfo(hand);
    }

    @Unique
    private void trainresync$select(Path file, SongInfo copy) {
        if (trainresync$draft == null) {
            trainresync$draft = new String[]{urlTextField.getValue(), nameTextField.getValue(), timeTextField.getValue()};
            trainresync$draftLock = readOnlyButton.selected();
        } else {
            DiscClient.cancel();
        }
        setFocused(null);
        tips = Component.empty();
        trainresync$awaitTime = false;
        trainresync$file = file;
        trainresync$source = copy == null ? ItemStack.EMPTY : menu.getCarried().copy();
        urlTextField.setValue("");
        nameTextField.setValue("");
        timeTextField.setValue("");
        if (copy != null) {
            nameTextField.setValue(copy.songName);
            timeTextField.setValue(Integer.toString(copy.songTime));
            if (readOnlyButton.selected() != copy.readOnly) readOnlyButton.onPress();
            DiscClient.copy();
        } else if (file != null) {
            String name = file.getFileName().toString();
            int dot = name.lastIndexOf('.');
            nameTextField.setValue(dot > 0 ? name.substring(0, dot) : name);
        } else {
            urlTextField.setMaxLength(400);
            setFocused(urlTextField);
        }
    }

    @Unique
    private void trainresync$cancel() {
        DiscClient.cancel();
        setFocused(null);
        tips = Component.empty();
        urlTextField.setMaxLength(32500);
        urlTextField.setValue(trainresync$draft[0]);
        nameTextField.setValue(trainresync$draft[1]);
        timeTextField.setValue(trainresync$draft[2]);
        if (readOnlyButton.selected() != trainresync$draftLock) readOnlyButton.onPress();
        trainresync$awaitTime = false;
        trainresync$file = null;
        trainresync$source = ItemStack.EMPTY;
        trainresync$draft = null;
    }

    @Unique
    private void trainresync$browse() {
        trainresync$picking = true;
        String title = Component.translatable("trainresync.disc.pick").getString();
        CompletableFuture.supplyAsync(() -> DiscSourceRow.browse(title)).whenCompleteAsync((path, error) -> {
            trainresync$picking = false;
            if (minecraft.screen != this) return;
            if (error != null) tips = Component.translatable("trainresync.disc.upload_failed");
            else if (path != null) trainresync$select(path, null);
        }, minecraft);
    }

    @Override
    public void onFilesDrop(List<Path> paths) {
        if (DiscClient.available() && trainresync$draft == null && !trainresync$busy() && paths.size() == 1
                && paths.get(0).getFileName() != null) {
            trainresync$select(paths.get(0), null);
        }
    }

    @Inject(method = {"m_6375_", "mouseClicked"}, at = @At("HEAD"), cancellable = true)
    private void trainresync$click(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        // The rendered hover slot can lag a fast press. Only a fresh pickup may select on release.
        trainresync$startedEmpty = button == 0 && menu.getCarried().isEmpty();
        double x = mouseX - leftPos, y = mouseY - topPos;
        trainresync$ignoreRelease = false;
        if (trainresync$open() || (trainresync$speech() && trainresync$picker != null && VoicePicker.toggle(x, y))) {
            trainresync$ignoreRelease = true;
            if (trainresync$open() || (!trainresync$busy() && menu.getCarried().isEmpty())) {
                String before = trainresync$picker.id();
                if (trainresync$picker.click(x, y, button)) {
                    setFocused(null);
                    trainresync$chosen(before);
                }
            }
            cir.setReturnValue(true);
            return;
        }
        if (!DiscClient.available() || x < 7 || x >= 142 || y < 13 || y >= 31 || button != 0) return;
        SongInfo copy = trainresync$carried();
        if (trainresync$busy()) {
            if (trainresync$draft != null && x >= 124) trainresync$cancel();
            cir.setReturnValue(true);
            return;
        }
        if (copy != null) trainresync$select(null, copy);
        else if (trainresync$draft == null && x >= 124) trainresync$browse();
        else if (trainresync$draft == null && x >= 106) trainresync$select(null, null);
        else if (trainresync$draft != null && x >= 124) trainresync$cancel();
        else return;
        trainresync$craft.playDownSound(minecraft.getSoundManager());
        cir.setReturnValue(true);
    }

    @Inject(method = "handleCraftButton", at = @At("HEAD"), cancellable = true)
    private void trainresync$craftDisc(CallbackInfo ci) {
        if (trainresync$draft == null) return; // URL burns still use the original packet and validation.
        ci.cancel();
        if (!DiscClient.available() || !trainresync$craft.active || trainresync$busy() || trainresync$open()) return;
        trainresync$awaitTime = trainresync$source.isEmpty();
        trainresync$lastStatus = "";
        String name = nameTextField.getValue().strip();
        if (!trainresync$source.isEmpty()) DiscClient.duplicate();
        else if (trainresync$file != null) DiscClient.upload(trainresync$file, name, readOnlyButton.selected());
        else DiscClient.speech(urlTextField.getValue().strip(),
                    name, readOnlyButton.selected(), trainresync$picker == null ? "" : trainresync$picker.id());
    }

    @Unique
    private boolean trainresync$valid() {
        if (nameTextField.getValue().isBlank() || menu.getSlot(1).hasItem()) return false;
        if (trainresync$speech() && (urlTextField.getValue().isBlank() || DiscClient.cooldown() > 0
                || (trainresync$picker != null && trainresync$picker.id().isEmpty()))) return false;
        ItemStack input = menu.getSlot(0).getItem();
        if (input.isEmpty()) return false;
        SongInfo previous = ItemMusicCD.getSongInfo(input);
        return previous == null || (trainresync$source.isEmpty() && !previous.readOnly);
    }

    @Inject(method = {"m_88315_", "render"}, at = @At("HEAD"))
    private void trainresync$update(GuiGraphics g, int x, int y, float tick, CallbackInfo ci) {
        if (!DiscClient.available()) return;
        boolean selected = trainresync$draft != null;
        boolean busy = trainresync$busy();
        boolean speech = trainresync$speech();
        boolean editable = !busy && trainresync$source.isEmpty();
        urlTextField.setWidth(selected ? 110 : 92);
        urlTextField.setEditable(urlTextField.active = !busy && (!selected || speech));
        nameTextField.setEditable(nameTextField.active = editable);
        readOnlyButton.active = editable;
        timeTextField.visible = !speech || trainresync$picker == null;
        timeTextField.setEditable(timeTextField.active = !busy && !selected);
        String status = DiscClient.status();
        long now = net.minecraft.Util.getMillis();
        if (!status.equals(trainresync$lastStatus)) {
            trainresync$lastStatus = status;
            trainresync$statusSince = now;
        }
        boolean failed = selected && status.endsWith("failed") && now - trainresync$statusSince < 2000;
        trainresync$craft.active = !busy && !failed && (!selected || trainresync$valid());
        String action = trainresync$source.isEmpty() ? "gui.netmusic.cd_burner.craft" : "trainresync.disc.copy";
        if (status.equals("upload") || status.equals("convert") || (status.equals("busy") && speech)
                || (failed && (status.equals("upload_failed") || status.equals("convert_failed"))))
            action = "trainresync.disc." + status;
        trainresync$craft.setMessage(failed ? Component.translatable(action).withStyle(net.minecraft.ChatFormatting.RED) : Component.translatable(action));
        if (selected) {
            tips = Component.empty();
            if (trainresync$awaitTime && status.equals("done") && menu.getSlot(1).hasItem()) {
                SongInfo output = ItemMusicCD.getSongInfo(menu.getSlot(1).getItem());
                if (output != null) timeTextField.setValue(Integer.toString(output.songTime));
                trainresync$awaitTime = false;
            }
        }
    }

    @ModifyConstant(method = {"m_88315_", "render"}, constant = @Constant(stringValue = "gui.netmusic.computer.url.tips"))
    private String trainresync$prompt(String key) {
        return trainresync$speech() ? "trainresync.disc.text" : key;
    }

    @Inject(method = {"m_88315_", "render"}, at = @At("RETURN"))
    private void trainresync$render(GuiGraphics g, int x, int y, float tick, CallbackInfo ci) {
        if (!DiscClient.available()) return;
        int hover = y >= topPos+13 && y < topPos+31 && x >= leftPos+7 && x < leftPos+142 ? x-leftPos : -1;
        boolean selected = trainresync$draft != null;
        boolean enabled = !trainresync$busy();
        SongInfo copy = enabled ? trainresync$carried() : null;
        Component tooltip = null;
        g.pose().pushPose();
        g.pose().translate(leftPos, topPos, 0);
        if (copy != null) {
            DiscSourceRow.source(g, font, menu.getCarried(), copy.songName, true, hover >= 0);
        } else {
            DiscSourceRow.buttons(g, hover, enabled, selected);
            if (selected && !trainresync$speech()) {
                String name = trainresync$file == null ? nameTextField.getValue() : trainresync$file.getFileName().toString();
                boolean clipped = DiscSourceRow.source(g, font, trainresync$source, name, false, false);
                if (clipped && hover >= 0 && hover < 124) tooltip = Component.literal(name);
            }
            if (hover >= 124) tooltip = Component.translatable(selected ? "gui.cancel" : "trainresync.disc.pick");
            else if (!selected && hover >= 106) tooltip = Component.translatable("trainresync.disc.tts");
        }
        if (trainresync$speech() && trainresync$picker != null) {
            Component voice = trainresync$picker.render(g, font, x-leftPos, y-topPos, enabled && menu.getCarried().isEmpty());
            if (trainresync$open() || voice != null) tooltip = voice;
        }
        if (selected) DiscSourceRow.progress(g, DiscClient.status(), net.minecraft.Util.getMillis() - trainresync$statusSince);
        g.pose().popPose();
        if (tooltip != null && (enabled || selected && hover >= 124)) g.renderTooltip(font, tooltip, x, y);
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int x, int y) {
        if (!trainresync$open()) super.renderTooltip(graphics, x, y);
    }

    @Inject(method = {"m_7933_", "keyPressed"}, at = @At("HEAD"), cancellable = true)
    private void trainresync$key(int key, int scan, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (!trainresync$open()) return;
        String before = trainresync$picker.id();
        if (trainresync$picker.key(key)) trainresync$chosen(before);
        cir.setReturnValue(true);
    }

    @Override
    public boolean charTyped(char value, int modifiers) {
        return trainresync$open() || super.charTyped(value, modifiers);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        if (!trainresync$open()) return super.mouseScrolled(x, y, delta);
        trainresync$picker.wheel(delta);
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!trainresync$open()) return super.mouseDragged(x, y, button, dx, dy);
        trainresync$picker.drag(y - topPos);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (trainresync$ignoreRelease || trainresync$open()) {
            trainresync$ignoreRelease = false;
            trainresync$picker.release();
            return true;
        }
        boolean handled = super.mouseReleased(x, y, button);
        if (button == 0 && trainresync$startedEmpty && DiscClient.available() && !trainresync$busy()
                && x >= leftPos + 7 && x < leftPos + 142 && y >= topPos + 13 && y < topPos + 31) {
            SongInfo song = trainresync$carried();
            if (song != null) {
                trainresync$select(null, song);
                return true;
            }
        }
        return handled;
    }

    @Override
    public void removed() {
        if (DiscClient.available()) DiscClient.clear();
        super.removed();
    }
}
