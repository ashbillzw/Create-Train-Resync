package com.ashbill.trainresync.mixin.inbox;

import cat.jiu.email.EmailAPI;
import cat.jiu.email.EmailMain;
import cat.jiu.email.element.Email;
import cat.jiu.email.net.msg.MsgReceiveEmail;
import cat.jiu.email.ui.gui.GuiInbox;
import cat.jiu.email.ui.gui.component.EmailListWidget;
import com.ashbill.trainresync.ItemPayout;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GuiInbox.class, remap = false)
abstract class InboxClaimMixin {
    @Shadow private Button acceptEmailBtn;
    @Shadow private boolean deleteEmailOverlay;
    @Shadow private EmailListWidget emailList;
    @Shadow public abstract long getCurrentEmailID();
    @Shadow public abstract Email getCurrentEmail();
    @Shadow public abstract void setCurrentEmail(long id);
    @Shadow public abstract void setTip(Component tip);

    @Unique private final Set<Long> trainresync$pending = new HashSet<>();
    @Unique private long trainresync$deadline;
    @Unique private boolean trainresync$disabled;

    @Unique
    private static boolean trainresync$unclaimed(Email mail) {
        return mail != null && mail.hasAttachments() && !mail.isReceived();
    }

    @Unique
    private boolean trainresync$blocked(Email mail, boolean notify) {
        var player = Minecraft.getInstance().player;
        if (player == null) return true;
        if (!mail.hasItems() || ItemPayout.canDrop(player)) return false;
        if (notify) setTip(Component.translatable("trainresync.payout.spectator"));
        return true;
    }

    // The Enter shortcut invokes onPress even when the button is hidden. Never run
    // Inbox's optimistic receive() or its unconditional counter decrement.
    @Inject(method = "lambda$initButtons$17", at = @At("HEAD"), cancellable = true)
    private void trainresync$claim(Button button, CallbackInfo ci) {
        ci.cancel();
        var mail = getCurrentEmail();
        if (!button.visible || !button.active || !trainresync$pending.isEmpty()
                || !trainresync$unclaimed(mail) || trainresync$blocked(mail, true)) return;
        long id = getCurrentEmailID();
        trainresync$pending.add(id);
        trainresync$deadline = Util.getMillis() + 5000;
        EmailMain.NETWORK.sendMessageToServer(new MsgReceiveEmail.Receive(id));
    }

    @Inject(method = "lambda$initFunctionMenu$20", at = @At("HEAD"), cancellable = true)
    private void trainresync$claimAll(CallbackInfo ci) {
        ci.cancel();
        if (!trainresync$pending.isEmpty()) return;
        var ids = new HashSet<Long>();
        for (long id : GuiInbox.INBOX.getEmailIDs()) {
            var mail = GuiInbox.INBOX.getEmail(id);
            if (!trainresync$unclaimed(mail)) continue;
            if (trainresync$blocked(mail, true)) return;
            ids.add(id);
        }
        if (ids.isEmpty()) return;
        trainresync$pending.addAll(ids);
        trainresync$deadline = Util.getMillis() + 5000;
        EmailMain.NETWORK.sendMessageToServer(new MsgReceiveEmail.All());
    }

    // Delete implicitly collects unclaimed items, including via the keyboard.
    @Inject(method = "lambda$initButtons$16", at = @At("HEAD"), cancellable = true)
    private void trainresync$delete(Button button, CallbackInfo ci) {
        var mail = getCurrentEmail();
        if (!button.visible || !button.active || !GuiInbox.INBOX.hasEmail(getCurrentEmailID())
                || mail == null || !mail.isDeletable()
                || trainresync$pending.contains(getCurrentEmailID())
                || (trainresync$unclaimed(mail) && trainresync$blocked(mail, true))) {
            deleteEmailOverlay = false;
            ci.cancel();
        }
    }

    @Inject(method = "lambda$initFunctionMenu$19", at = @At("HEAD"), cancellable = true)
    private void trainresync$deleteRead(CallbackInfo ci) {
        if (GuiInbox.INBOX.isEmptyInbox() || !trainresync$pending.isEmpty()) ci.cancel();
    }

    @Inject(method = "addEmail", at = @At("RETURN"))
    private void trainresync$confirmed(long id, Email mail, CallbackInfo ci) {
        trainresync$pending.remove(id);
        if (getCurrentEmailID() == id) acceptEmailBtn.visible = trainresync$unclaimed(mail);
        // A batch echoes one replacement per ID. Count once on the last reply.
        if (trainresync$pending.isEmpty()) trainresync$recount();
    }

    @Unique
    private static void trainresync$recount() {
        EmailAPI.setAccept(GuiInbox.INBOX.getUnRead(), GuiInbox.INBOX.getUnReceived());
    }

    @Inject(method = "refresh()V", at = @At("RETURN"))
    private static void trainresync$keepCachedCounts(CallbackInfo ci) {
        if (Minecraft.getInstance().screen instanceof GuiInbox) trainresync$recount();
    }

    @Inject(method = "lambda$initButtons$10", at = @At("RETURN"))
    private void trainresync$manualRefresh(CallbackInfo ci) {
        trainresync$recount();
    }

    @Inject(method = "updataData", at = @At("TAIL"))
    private void trainresync$update(CallbackInfo ci) {
        if (!trainresync$pending.isEmpty() && Util.getMillis() >= trainresync$deadline) {
            // Old servers don't echo the result. Fetch only missing IDs, never retry a payout.
            if (trainresync$pending.contains(getCurrentEmailID())) setCurrentEmail(-1);
            trainresync$invalidate();
            emailList.refreshList();
            GuiInbox.refresh();
        }
        var mail = getCurrentEmail();
        boolean disable = acceptEmailBtn.visible && trainresync$unclaimed(mail)
                && (!trainresync$pending.isEmpty() || trainresync$blocked(mail, !trainresync$disabled));
        if (disable && acceptEmailBtn.active) {
            acceptEmailBtn.active = false;
            trainresync$disabled = true;
        } else if (!disable && trainresync$disabled) {
            acceptEmailBtn.active = true;
            trainresync$disabled = false;
        }
    }

    @Inject(method = {"m_7379_", "onClose"}, at = @At("HEAD"))
    private void trainresync$closing(CallbackInfo ci) {
        if (!trainresync$pending.isEmpty()) trainresync$recount();
        trainresync$invalidate();
    }

    @Unique
    private void trainresync$invalidate() {
        for (long id : trainresync$pending) GuiInbox.INBOX.deleteEmail(id);
        trainresync$pending.clear();
    }
}
