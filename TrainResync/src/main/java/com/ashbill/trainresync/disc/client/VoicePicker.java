package com.ashbill.trainresync.disc.client;

import com.ashbill.trainresync.disc.VoiceCatalog;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.fml.loading.FMLPaths;
import org.lwjgl.glfw.GLFW;

/** Coordinates are relative to the computer. The dropdown owns input while it is open. */
public final class VoicePicker {
    public interface Host {
        void trainresync$voices(VoiceCatalog catalog);
    }

    private static final int X = 7, Y = 75, ROW = 20, CELL = 17;
    private static final float SCALE = .875f;
    private final VoiceSelection selection;
    private final int width, height, visible, maxScroll, rowWidth, thumb;
    private int scroll, focus = -1;
    private double drag = -1;
    public boolean open;

    public VoicePicker(VoiceCatalog catalog) {
        selection = new VoiceSelection(catalog, FMLPaths.CONFIGDIR.get().resolve("trainresync/disc-voice.properties"));
        int languages = selection.rows.stream().mapToInt(java.util.List::size).max().orElse(0);
        width = Math.min(162, 135 + CELL * Math.max(0, languages - 3));
        visible = Math.min(5, selection.rows.size());
        height = visible * ROW;
        maxScroll = selection.rows.size() - visible;
        rowWidth = width - 8 - (maxScroll > 0 ? 7 : 0);
        thumb = maxScroll == 0 ? height : Math.max(8, Math.round((float) height * visible / selection.rows.size()));
    }

    public String id() { return selection.id(); }

    public static boolean toggle(double x, double y) {
        return x >= X && x < X + 48 && y >= 56 && y < 74;
    }

    public boolean click(double x, double y, int button) {
        if (!open) {
            if (button != 0 || id().isEmpty()) return false;
            open = true;
            scroll = 0;
            focus = -1;
            return true;
        }
        x -= X + 4;
        y -= Y + 4;
        if (x < -4 || x >= width - 4 || y < -4 || y >= height + 4) open = false;
        if (!open || button != 0 || y < 0 || y >= height || x < 0) return false;
        if (x >= rowWidth) {
            if (maxScroll > 0 && x >= rowWidth + 1 && x < rowWidth + 7) {
                double offset = y - thumbY();
                drag = offset >= 0 && offset < thumb ? offset : thumb / 2.0;
                drag(y + Y + 4);
            }
            return false;
        }
        int row = scroll + (int)y / ROW;
        focus = -1;
        var variants = selection.rows.get(row);
        int start = rowWidth - 2 - CELL * variants.size();
        if (x < start - 1) selection.choose(row, -1);
        else if (x >= start && x < rowWidth - 2 && y % ROW >= 1 && y % ROW < ROW - 1 && variants.size() > 1)
            selection.choose(row, (int)(x - start) / CELL);
        else return false;
        return true;
    }

    public void drag(double y) {
        if (drag >= 0) scroll = Mth.clamp((int)Math.round((y - Y - 4 - drag) * maxScroll / (height - thumb)), 0, maxScroll);
    }

    public void release() { drag = -1; }

    private int thumbY() {
        return maxScroll == 0 ? 0 : Math.round((float)(height - thumb) * scroll / maxScroll);
    }

    public void wheel(double delta) {
        focus = -1;
        scroll = Mth.clamp(scroll - (int)Math.signum(delta), 0, maxScroll);
    }

    public boolean key(int key) {
        switch (key) {
            case GLFW.GLFW_KEY_ESCAPE -> { open = false; release(); return false; }
            case GLFW.GLFW_KEY_UP -> focus = Math.max(0, (focus < 0 ? scroll : focus) - 1);
            case GLFW.GLFW_KEY_DOWN -> focus = Math.min(selection.rows.size() - 1, focus < 0 ? scroll : focus + 1);
            case GLFW.GLFW_KEY_HOME -> focus = 0;
            case GLFW.GLFW_KEY_END -> focus = selection.rows.size() - 1;
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER, GLFW.GLFW_KEY_SPACE -> {
                if (focus < 0) return false;
                selection.choose(focus, -1);
                return true;
            }
            default -> { return false; }
        }
        scroll = Mth.clamp(scroll, focus - visible + 1, focus);
        return false;
    }

    public Component render(GuiGraphics g, Font font, int mx, int my, boolean enabled) {
        boolean active = enabled && !id().isEmpty();
        boolean hover = toggle(mx, my);
        DiscSourceRow.tile(g, X, 56, 48, hover && !open, active);
        var title = Component.translatable("trainresync.disc.voice");
        g.drawString(font, title, X + (48 - font.width(title)) / 2, 61, active ? 0xffffffff : 0xffaaaaaa);
        if (!open) {
            if (!active || !hover) return null;
            var current = selection.choice(selection.selected);
            return Component.literal(current.name() + "（" + current.language().toUpperCase(Locale.ROOT) + "）");
        }
        g.pose().pushPose();
        g.pose().translate(X, Y, 500);
        g.fill(0, 0, width, height + 8, 0xff101010);
        bevel(g, 1, 1, width - 2, height + 6, 0xffffffff, 0xffc6c6c6, 0xff555555);
        bevel(g, 3, 3, width - 6, height + 2, 0xff555555, 0xff212121, 0xffffffff);
        for (int i = 0; i < visible; i++) row(g, font, i + scroll, 4 + i * ROW, mx - X, my - Y);
        if (maxScroll > 0) {
            int x = width - 10;
            g.fill(x, 4, x + 6, height + 4, 0xff101010);
            bevel(g, x, 4 + thumbY(), 6, thumb, 0xffffffff, 0xffc6c6c6, 0xff767676);
        }
        g.pose().popPose();
        return null;
    }

    private void row(GuiGraphics g, Font font, int i, int y, int mx, int my) {
        var variants = selection.rows.get(i);
        var current = selection.choice(i);
        int right = 4 + rowWidth - 2 - variants.size() * CELL;
        boolean hover = focus == i || (my >= y && my < y + ROW && mx >= 4 && mx < right - 1);
        if (i == selection.selected || hover) {
            g.fill(4, y, 4 + rowWidth, y + ROW, hover ? 0xffffffff : 0xff808080);
            g.fill(5, y + 1, 3 + rowWidth, y + ROW - 1, 0xff000000);
        }
        String name = current.name();
        int space = (int)((right - 23) / SCALE);
        if (font.width(name) > space) name = font.plainSubstrByWidth(name, space - font.width("…")) + "…";
        text(g, font, name, 10, y + 6, 0xffffffff);
        if (i == selection.selected) {
            int tx = 14 + Mth.ceil(font.width(name) * SCALE);
            for (int n = 0; n < 3; n++) g.fill(tx+n, y+9+n, tx+n+2, y+11+n, 0xff55ff55);
            for (int n = 0; n < 6; n++) g.fill(tx+2+n, y+11-n, tx+4+n, y+13-n, 0xff55ff55);
        }
        for (int j = 0; j < variants.size(); j++) {
            int x = right + j * CELL;
            boolean single = variants.size() == 1;
            boolean down = !single && current == variants.get(j);
            if (single) g.fill(x, y+1, x+CELL, y+19, 0xff373737);
            else if (down) bevel(g, x, y+1, CELL, 18, 0xff373737, 0xff888888, 0xffffffff);
            else if (mx >= x && mx < x+CELL && my >= y+1 && my < y+19)
                bevel(g, x, y+1, CELL, 18, 0xffb9b9ef, 0xff7777a0, 0xff3f3f61);
            else bevel(g, x, y+1, CELL, 18, 0xffffffff, 0xff888888, 0xff373737);
            String code = variants.get(j).language().toUpperCase(Locale.ROOT);
            text(g, font, code, x + Math.round((CELL - font.width(code) * SCALE) / 2), y + (down ? 7 : 6),
                    single ? 0xff999999 : down ? 0xffffff55 : 0xffffffff);
        }
    }

    private static void text(GuiGraphics g, Font font, String value, int x, int y, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(SCALE, SCALE, 1);
        g.drawString(font, value, 0, 0, color);
        g.pose().popPose();
    }

    private static void bevel(GuiGraphics g, int x, int y, int w, int h, int light, int face, int dark) {
        g.fill(x, y, x+w, y+h, dark);
        g.fill(x, y, x+w-1, y+h-1, light);
        g.fill(x+1, y+1, x+w-1, y+h-1, face);
    }
}
