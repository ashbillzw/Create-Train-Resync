package com.ashbill.trainresync.shop;

import com.mojang.math.Axis;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import static java.lang.Math.*;

final class GiftFlight {
    static final float WINDUP = .24f;
    static final float INTERVAL = .09f;
    private static final int CAPACITY = 32;
    private static final float GOLDEN_ANGLE = 2.3999632f;
    private static final int[] PAPER = {0xffffd86c, 0xffff9082, 0xff72efd7, 0xffe0aafa, 0xfffff5df};
    final List<ItemStack> items;
    final float step, last;
    private final ResourceLocation sprite;
    private final boolean[] flat;

    GiftFlight(ItemStack box, List<ItemStack> items) {
        this.items = items;
        var id = BuiltInRegistries.ITEM.getKey(box.getItem());
        sprite = new ResourceLocation(id.getNamespace(), "textures/item/" + id.getPath() + ".png");
        int count = items.size();
        step = min(INTERVAL, 2.835f / max(1, count - 1));
        last = step * (count - 1);
        var mc = Minecraft.getInstance();
        flat = new boolean[count];
        for (int i = 0; i < count; i++)
            flat[i] = !mc.getItemRenderer().getModel(items.get(i), mc.level, mc.player, 0).isGui3d();
    }

    static float smooth(float x) {
        x = max(0, min(1, x));
        return x * x * (3 - 2 * x);
    }

    private static float pulse(float t) {
        return t < 0 || t > 1 ? 0 : (float) sin(PI * t);
    }

    void draw(GuiGraphics g, int w, int h, float t, float exit) {
        var p = g.pose();
        p.pushPose();
        float scale = min(w / 1540f, h / 1010f);
        float base = min(.81f * h, h - 25 - 107 * scale);
        p.translate(w * .5f, base, 0);
        p.scale(scale, scale, scale);

        float bounce = t < 0 ? 0 : (float) sin(2 * PI * min(t / step, items.size() - 1)) * min(step / .08f, 1);
        float open = smooth((t + .055f) / .16f) * (1 - smooth((t - last - .56f) / .22f));
        float wind = pulse((t + .16f) / .16f);
        float size = 200 * (.04f + .96f * smooth((t + WINDUP) / .15f))
                * (1 - .084f * wind + .088f * pulse(t / .27f) + .024f * bounce);
        float boxY = 17 * wind + 4 * bounce - 16 * pulse(t / .27f) + exit * 104;
        if (open > 0) lid(g, boxY, size, open);
        burst(g, t);
        if (items.size() > CAPACITY) burst(g, t - CAPACITY * step);
        for (int i = 0; i < items.size() && i * step <= t; i++)
            fly(g, i, t - i * step, exit, w / scale, h / scale, base / scale);

        p.pushPose();
        p.translate(0, boxY, 500);
        p.mulPose(Axis.ZP.rotation(-.06f * wind + .02f * bounce));
        orientBox(g, size);
        piece(g, open == 0 ? 0 : 17, 32);
        p.popPose();
        if (items.size() > 1) ring(g, t - last - .045f);
        p.popPose();
    }

    private static void orientBox(GuiGraphics g, float size) {
        var p = g.pose();
        p.mulPose(Axis.YP.rotation(-.21f));
        p.mulPose(Axis.XP.rotation(-.17f));
        p.scale(size / 32, size / 32, size / 32);
    }

    // The upper 17 rows of the 32-pixel item texture form the hinged lid.
    private void lid(GuiGraphics g, float y, float size, float open) {
        var p = g.pose();
        p.pushPose();
        p.translate(0, y, 0);
        orientBox(g, size);
        p.pushPose();
        p.translate(-12, 1, 0);
        p.mulPose(Axis.ZP.rotation(-1.7f * open));
        p.translate(12, -1, 0);
        piece(g, 0, 17);
        p.popPose();
        g.fill(-13, -1, 13, 1, 0xffffe99c);
        g.fill(-10, -2, 10, -1, 0xfff9c177);
        p.popPose();
    }

    private void piece(GuiGraphics g, int from, int end) {
        var p = g.pose();
        p.pushPose();
        p.translate(0, 0, -5);
        g.setColor(.58f, .46f, .64f, 1);
        for (int i = 0; i < 5; i++) {
            g.blit(sprite, -16, from - 16, 0f, (float) from, 32, end - from, 32, 32);
            p.translate(0, 0, 1);
        }
        g.setColor(1, 1, 1, 1);
        p.popPose();
        g.blit(sprite, -16, from - 16, 0f, (float) from, 32, end - from, 32, 32);
    }

    private void fly(GuiGraphics g, int i, float age, float exit, float width, float height, float base) {
        int remaining = items.size() - 1 - i;
        float spill = remaining >= CAPACITY ? max(0, age - CAPACITY * step) : 0;
        float fall = spill / (.72f + .04f * (i % 4));
        if (fall >= 1) return;

        // Each arrival pushes earlier envelopes outward along their original spokes.
        float angle = -2.51f + GOLDEN_ANGLE * i;
        float cx = (float) cos(angle), sy = (float) sin(angle);
        float side = cx < 0 ? -1 : 1;
        float pressure = min(CAPACITY, min(remaining, age / step));
        float radius = (float) pow(pressure / CAPACITY, .47);
        float rx = min(606, width * .32f);
        float ry = height * .305f;
        float u = min(1, age / (.435f + .019f * (i % 3)));
        float arc = 4 * u * (1 - u);
        float x = rx * cx * radius;
        float y = height * .426f - base + ry * sy * radius;
        float drift = (float) sin(age * 4.6f + i * 1.29f);
        float dx = x * smooth(u) + side * (97 + 29 * sy) * arc + 5 * u * drift;
        float dy = y * (1 - (1 - u) * (1 - u)) - 115 * arc + 8 * u * (float) cos(i * 2.3f + age * 3.8f);
        dx += side * (192 + 228 * abs(cx)) * fall + (x * .42f + side * 95) * exit;
        dy += height * (1.5f * fall * fall + (.15f * sy - .19f) * fall) - exit * (127 + abs(x) * .19f);

        float roll = .14f * cx + .084f * drift + side * (.40f * arc + .29f * exit + 1.35f * fall);
        float turn = side * (.26f + .58f * arc + .06f * drift + .85f * fall);
        float nod = -.21f + .073f * sy - .275f * arc + .045f * drift + .75f * fall;
        float size = (items.size() == 1 ? 233 : 161)
                * (.29f + .71f * smooth(u * 1.82f) + .08f * pulse((age - .39f) / .17f));
        float flash = pulse((age - .336f) / .291f);
        if (flash > 0) star(g, dx + size * .41f, dy - size * .38f, 15 * flash, 0xffffe79b);

        var p = g.pose();
        p.pushPose();
        p.translate(dx, dy, 230 + i * 2);
        // Fit each tilted envelope in its own depth slot without changing its silhouette or normals.
        if (items.size() > 1) p.last().pose().scale(1, 1, 1f / 256f);
        p.mulPose(Axis.ZP.rotation(roll));
        p.mulPose(Axis.YP.rotation(turn));
        p.mulPose(Axis.XP.rotation(nod));
        p.scale(size / 16, size / 16, size / 16);
        if (flat[i]) p.last().pose().scale(1, 1, 2.25f);
        p.translate(0, 0, -150); // Cancel the GUI item's own depth offset before it rotates.
        g.renderItem(items.get(i), -8, -8);
        p.popPose();
    }

    private static void star(GuiGraphics g, float x, float y, float r, int color) {
        int a = round(x), b = round(y), s = round(r), d = max(1, s / 5);
        if (s <= 1) return;
        g.fill(a - s, b - d, a + s, b + d, color);
        g.fill(a - d, b - s, a + d, b + s, color);
        g.fill(a - d, b - d, a + d, b + d, 0xfffff8cf);
    }

    private static void ring(GuiGraphics g, float t) {
        float f = t / .62f;
        if (f < 0 || f >= 1) return;
        float width = 78 + 205 * (1 - (float) pow(1 - f, 3));
        for (int i = 0; i < 16; i++) {
            float a = i * .392699f + f * .68f;
            float x = width * (float) cos(a), y = -17 - f * 90 + width * .31f * (float) sin(a);
            var p = g.pose();
            p.pushPose();
            p.translate(x, y, 0);
            p.mulPose(Axis.ZP.rotation((float) atan2(.31 * cos(a), -sin(a))));
            int length = round(21 * pulse(f) + 2);
            g.fill(-length, -3, length, 3, i % 4 == 0 ? 0xfffffcc4 : 0xff85fff0);
            p.popPose();
            if (i % 4 == 1) star(g, x, y, 13 * pulse(f), 0xfffff3bd);
        }
    }

    private static void burst(GuiGraphics g, float t) {
        ring(g, t - .09f);
        for (int i = 0; i < 12; i++) {
            float f = (t - (i % 4) * .046f) / (.75f + .055f * (i % 3));
            if (f <= 0 || f >= 1) continue;
            int side = i % 2 == 0 ? 1 : -1;
            float dx = side * (47 + (167 + i % 5 * 38) * (1 - (float) pow(1 - f, 2.4)));
            float dy = -36 - (235 + (i * 73) % 145) * 4 * f * (1 - f) + 88 * f * f;
            var p = g.pose();
            p.pushPose();
            p.translate(dx, dy, 0);
            p.mulPose(Axis.ZP.rotation(i + 7 * f));
            int a = round(13 * pulse(f)), b = 2 + round(5 * abs((float) cos(i + 9 * f)));
            g.fill(-a, -b, a, b, PAPER[i % PAPER.length]);
            p.popPose();
            if (i % 3 != 1) star(g, side * (105 + i * 18), -80 - (i * 79) % 210, 22 * pulse((f - .2f) / .72f), 0xffffcf68);
        }
    }
}
