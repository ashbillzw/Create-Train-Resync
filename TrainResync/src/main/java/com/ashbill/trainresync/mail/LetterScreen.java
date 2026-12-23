package com.ashbill.trainresync.mail;

import static com.ashbill.trainresync.currency.CoinPlan.Source;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.ModList;

import static com.ashbill.trainresync.mail.MailChannel.*;
import static com.ashbill.trainresync.mail.Postage.*;

public final class LetterScreen extends Screen {
    private final Screen inbox;
    private EditBox recipient, subject;
    private MultiLineEditBox body;
    private Button send;
    private UUID waiting;
    private long closeAt;
    private Letter submitted;
    private String error = "";
    private int left, top;

    public LetterScreen(Screen inbox) {
        super(Component.literal("发送邮件"));
        this.inbox = inbox;
    }

    public static boolean available() {
        var connection = Minecraft.getInstance().getConnection();
        return ModList.get().isLoaded("numismatics") && connection != null
                && CHANNEL.isRemotePresent(connection.getConnection());
    }

    private Letter draft() {
        return new Letter(recipient.getValue().strip(), subject.getValue().strip(), body.getValue().strip());
    }

    @Override
    protected void init() {
        int w = Math.min(336, width - 32);
        int h = Math.min(252, height - 24);
        left = (width - w) / 2;
        top = (height - h) / 2;
        String to = recipient == null ? "" : recipient.getValue();
        String title = subject == null ? "" : subject.getValue();
        String message = body == null ? "" : body.getValue();
        recipient = field(26, w, "收件人", 32, to);
        recipient.setHint(Component.literal("玩家名、@p 或 @a"));
        subject = field(52, w, "标题", 64, title);
        body = addRenderableWidget(new MultiLineEditBox(font, left + 46, top + 78, w - 46, h - 108,
                Component.empty(), Component.literal("正文")));
        body.setCharacterLimit(500);
        body.setValue(message);
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(left, top + h - 20, w / 2 - 3, 20).build());
        send = addRenderableWidget(Button.builder(Component.literal("发送"), b -> {
            setWaiting(UUID.randomUUID());
            submitted = draft();
            error = "";
            CHANNEL.sendToServer(new Request(waiting, submitted));
        }).bounds(left + w / 2 + 3, top + h - 20, w / 2 - 3, 20).build());
        recipient.setResponder(value -> updateSend());
        subject.setResponder(value -> updateSend());
        body.setValueListener(value -> updateSend());
        setWaiting(waiting);
        setInitialFocus(recipient);
    }

    private EditBox field(int y, int width, String name, int limit, String text) {
        var box = addRenderableWidget(new EditBox(font, left + 46, top + y, width - 46, 20, Component.literal(name)));
        box.setMaxLength(limit);
        box.setValue(text);
        return box;
    }

    private void setWaiting(UUID request) {
        waiting = request;
        recipient.setEditable(waiting == null);
        subject.setEditable(waiting == null);
        body.active = waiting == null;
        updateSend();
    }

    private void updateSend() {
        send.active = waiting == null && draft().valid();
    }

    @Override
    public void tick() {
        recipient.tick();
        subject.tick();
        body.tick();
        if (closeAt != 0 && Util.getMillis() >= closeAt) onClose();
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (closeAt == 0) return super.keyPressed(key, scanCode, modifiers);
        onClose();
        return true;
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float partial) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, top + 4, 0xffffff);
        g.drawCenteredString(font, error, width / 2, top + 15, 0xffaaaa);
        g.drawString(font, "收件人", left, top + 32, 0xffffff);
        g.drawString(font, "标题", left, top + 58, 0xffffff);
        g.drawString(font, "正文", left, top + 84, 0xffffff);
        super.render(g, x, y, partial);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(inbox);
    }

    static void receive(Reply reply) {
        var mc = Minecraft.getInstance();
        LetterScreen screen = mc.screen instanceof LetterScreen editor && reply.request().equals(editor.waiting)
                ? editor : null;
        if (reply.result() == Result.QUOTE) {
            if (screen == null) return;
            screen.setWaiting(null);
            if (screen.draft().equals(screen.submitted)) screen.confirm(reply);
            return;
        }
        String message = switch (reply.result()) {
            case SENT -> "已发送";
            case PARTIAL -> "已送达 " + reply.sent() + "／" + reply.total() + " 人";
            case DAILY -> "今日发信次数已用完";
            case WEEKLY -> "本周全服邮件已发送";
            case EMPTY -> "没有可投递的玩家";
            case FUNDS -> Component.translatable("trainresync.payment.insufficient").getString();
            default -> "发送失败";
        };
        if (screen != null) {
            if (reply.sent() == 0) {
                screen.setWaiting(null);
                screen.error = message;
                return;
            }
            // Keep the submitted draft locked until dismissal, including across resizes.
            screen.closeAt = Util.getMillis() + 1000;
        }
        mc.getToasts().addToast(new SystemToast(SystemToast.SystemToastIds.PERIODIC_NOTIFICATION,
                Component.literal(message), reply.paid() > 0 ? reply.source().receipt(reply.paid()) : null));
    }

    private void confirm(Reply reply) {
        Letter letter = submitted;
        String target = switch (letter.to()) {
            case "@a" -> "全服玩家（" + reply.total() + " 人）";
            case "@p" -> "全部在线玩家（" + reply.total() + " 人）";
            default -> letter.to();
        };
        String source = reply.source() == Source.ACCOUNT ? "账户" : "现金";
        var summary = Component.literal("收件人：" + target + "\n邮费：" + letter.fee() + " 元（" + source + "）");
        var dialog = new ConfirmScreen(accepted -> {
            if (accepted) waiting = reply.request();
            minecraft.setScreen(this);
            if (accepted) CHANNEL.sendToServer(reply.ticket());
        }, Component.literal("确认发送"), summary, Component.literal("确认发送"), CommonComponents.GUI_CANCEL);
        minecraft.setScreen(dialog);
        dialog.setDelay(10);
    }
}
