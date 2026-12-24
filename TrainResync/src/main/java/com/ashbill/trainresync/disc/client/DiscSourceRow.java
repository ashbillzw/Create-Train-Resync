package com.ashbill.trainresync.disc.client;

import java.nio.file.Path;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

/** Pixel coordinates are relative to Net Music's computer texture. */
public final class DiscSourceRow {
    private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");
    private static final String[] BUBBLE = {
        ".##########.", "#++++++++++#", "#+++++++++=#", "#+++++++++=#", "#+##+##+##=#",
        "#+++++++++=#", "#+++++++++=#", "#==========#", ".##==######.", "..#=#.......", "..##........"
    };

    private static final String[] TYPES = {"*.mp3", "*.wav", "*.ogg", "*.flac", "*.aac", "*.m4a", "*.webm"};

    private DiscSourceRow() {}

    static boolean accepts(Path path) {
        String name = path.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        for (String glob : TYPES) if (name.endsWith(glob.substring(1))) return true;
        return false;
    }

    public static Path browse(String title) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            PointerBuffer filters = stack.mallocPointer(TYPES.length);
            for (String type : TYPES) filters.put(stack.UTF8(type));
            filters.flip();
            String filename = TinyFileDialogs.tinyfd_openFileDialog(title, "", filters, null, false);
            return filename == null || filename.isBlank() ? null : Path.of(filename);
        }
    }

    public static void buttons(GuiGraphics g, int hover, boolean enabled, boolean selected) {
        tile(g, 124, 13, 18, hover >= 124, selected || enabled);
        if (!selected) {
            tile(g, 106, 13, 18, hover >= 106 && hover < 124, enabled);
            for (int y = 0; y < BUBBLE.length; y++) {
                for (int x = 0; x < 12; x++) {
                    int color = switch (BUBBLE[y].charAt(x)) {
                        case '#' -> 0xff243242;
                        case '+' -> 0xfff5ffff;
                        case '=' -> 0xff92ccdf;
                        default -> 0;
                    };
                    if (color != 0) g.fill(109+x, 16+y, 110+x, 17+y, color);
                }
            }
            g.fill(127,17,133,26,0xff3c2c22);
            g.fill(128,18,138,27,0xff3c2c22);
            g.fill(127,20,139,27,0xff3c2c22);
            g.fill(128,18,132,24,0xffeba841);
            g.fill(128,19,137,25,0xffb67a35);
            g.fill(129,20,137,24,0xfffff9d8);
            g.fill(128,21,138,26,0xffeba84a);
            g.fill(128,21,138,22,0xffffe695);
            g.fill(128,22,137,25,0xffffcf65);
            return;
        }
        for (int row = 1; row >= 0; row--) {
            int color = row == 0 ? 0xffffffff : 0xff373737;
            for (int i = 0; i < 8; i++) {
                g.fill(128+i,18+i+row,130+i,19+i+row,color);
                g.fill(135-i,18+i+row,137-i,19+i+row,color);
            }
        }
    }

    static void tile(GuiGraphics g, int x, int y, int width, boolean hovered, boolean enabled) {
        int v = !enabled ? 46 : hovered ? 86 : 66;
        int w = width/2;
        for (int h = 0; h < 2; h++) {
            g.blit(WIDGETS, x, y+h*9, 0, v+h*11, w, 9);
            g.blit(WIDGETS, x+w, y+h*9, 200-w, v+h*11, w, 9);
        }
    }

    // Only advance when the server reports a stage. The highlight is not a timer for completion.
    public static void progress(GuiGraphics g, String status, long elapsed) {
        int rows = switch (status) {
            case "busy", "upload" -> 4;
            case "convert" -> 22;
            case "done" -> elapsed < 350 ? 43 : 0;
            default -> 0;
        };
        if (rows == 0) return;
        int color = rows == 4 ? 0xff21d2b9 : rows == 22 ? 0xff50b6f9 : 0xff9a75ff;
        int pulse = (int) (elapsed % 1050 * (rows+10) / 1050) - 5;
        for (int i = 0; i < rows; i++) {
            int end = 152 + (i < 35 ? 3 : 43-i);
            g.fill(152, 33+i, end, 34+i, i == rows-1 ? 0xffffffff : color);
            int distance = Math.abs(i-pulse);
            if (distance < 4) g.fill(152, 33+i, end, 34+i, ((4-distance)*60 << 24) | 0xffffff);
        }
    }

    /** Returns true when the displayed name is truncated. */
    public static boolean source(GuiGraphics g, Font font, ItemStack disc, String name, boolean target, boolean hover) {
        g.fill(8, 14, target ? 141 : 124, 30, 0xff373737);
        int x = 10;
        if (!disc.isEmpty()) {
            g.renderItem(disc, 9, 14);
            x = 28;
        }
        if (target) {
            int tint = hover ? 0xffbbff8c : 0xffffdf85;
            for (int i = 0; i < 3; i++) g.fill(28+i,19+i,29+i,25-i,tint);
            Component copy = Component.translatable("trainresync.disc.copy");
            g.drawString(font, copy, 35, 18, tint);
            x = 40 + font.width(copy);
        }
        int space = (target ? 139 : 121) - x;
        if (space <= 0) return !name.isEmpty();
        boolean clipped = font.width(name) > space;
        String shortName = !clipped ? name
                : font.plainSubstrByWidth(name, space - font.width("\u2026")) + "\u2026";
        g.drawString(font, shortName, x, 18, 0xfff3efe0);
        return clipped;
    }
}
