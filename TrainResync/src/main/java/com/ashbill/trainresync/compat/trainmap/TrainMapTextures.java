package com.ashbill.trainresync.compat.trainmap;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

enum TrainMapTextures {
    TRAINMAP_SPRITES("trainmap_sprite_sheet", 0, 0, 512, 256),
    TRAINMAP_SIGNAL("widgets", 81, 156, 5, 10),
    TRAINMAP_STATION_ORTHO("widgets", 49, 156, 5, 5),
    TRAINMAP_STATION_DIAGO("widgets", 56, 156, 5, 5),
    TRAINMAP_STATION_ORTHO_HIGHLIGHT("widgets", 63, 156, 7, 7),
    TRAINMAP_STATION_DIAGO_HIGHLIGHT("widgets", 72, 156, 7, 7),
    TRAINMAP_TOGGLE_PANEL("widgets", 219, 4, 33, 14),
    TRAINMAP_TOGGLE_ON("widgets", 219, 19, 12, 7),
    TRAINMAP_TOGGLE_OFF("widgets", 219, 27, 12, 7);

    final ResourceLocation location;
    private final int x, y, width, height;

    TrainMapTextures(String sheet, int x, int y, int width, int height) {
        location = new ResourceLocation("trainresync", "textures/gui/trainmap/" + sheet + ".png");
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    int getWidth() { return width; }
    int getHeight() { return height; }
    void bind() { RenderSystem.setShaderTexture(0, location); }
    void render(GuiGraphics graphics, int left, int top) {
        graphics.blit(location, left, top, x, y, width, height);
    }
}
