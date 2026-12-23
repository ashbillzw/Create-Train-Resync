package com.ashbill.trainresync.shop;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;

// Composite once so the box and overlapping envelopes fade as one image.
final class GiftLayer {
    private TextureTarget target;

    void draw(GuiGraphics g, int w, int h, float alpha, Runnable drawContents) {
        var main = Minecraft.getInstance().getMainRenderTarget();
        g.flush();
        try {
            if (target == null || main.width != target.width || main.height != target.height) {
                close();
                target = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
                target.setClearColor(0, 0, 0, 0);
            }
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            drawContents.run();
            g.flush();
        } finally {
            main.bindWrite(true);
        }
        var pose = g.pose().last().pose();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, target.getColorTextureId());
            RenderSystem.setShaderColor(1, 1, 1, alpha);
            var quad = Tesselator.getInstance().getBuilder();
            quad.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            quad.vertex(pose, 0, h, 0).uv(0, 0).endVertex();
            quad.vertex(pose, w, h, 0).uv(1, 0).endVertex();
            quad.vertex(pose, w, 0, 0).uv(1, 1).endVertex();
            quad.vertex(pose, 0, 0, 0).uv(0, 1).endVertex();
            BufferUploader.drawWithShader(quad.end());
        } finally {
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
        }
    }

    void close() {
        if (target != null) target.destroyBuffers();
        target = null;
    }
}
