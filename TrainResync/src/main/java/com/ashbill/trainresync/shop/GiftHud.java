package com.ashbill.trainresync.shop;

import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "trainresync", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class GiftHud {
    private static final SoundEvent OPEN = sound("open"), FINISH = sound("finish");
    private static final SoundEvent[] PAPER = {sound("flick1"), sound("flick2"), sound("flick3"), sound("flick4")};
    private static final int[] ORDER = {1, 2, 4, 3, 2, 1, 3, 4, 1, 3, 2, 4, 3, 1, 4, 2};
    private static final float[] LEVEL = {1f, .84f, .93f, .88f, .97f};
    private static final GiftLayer LAYER = new GiftLayer();
    private static GiftFlight flight;
    private static long start;
    private static int nextSound;
    private static boolean bell;

    @SubscribeEvent
    public static void register(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("gift_burst", (gui, graphics, partialTick, width, height) -> render(graphics, width, height));
        MinecraftForge.EVENT_BUS.addListener(GiftHud::logout);
    }

    private static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        flight = null;
        LAYER.close();
    }

    static void play(ItemStack box, List<ItemStack> items) {
        flight = new GiftFlight(box, List.copyOf(items));
        nextSound = 0;
        bell = false;
        start = Util.getMillis();
    }

    private static SoundEvent sound(String clip) {
        return SoundEvent.createVariableRangeEvent(new ResourceLocation("trainresync", "gift." + clip));
    }

    private static void playSound(SoundEvent sound, float gain) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1f, gain));
    }

    private static void audio(float t) {
        if (t < 0) return;
        int due = Math.min(flight.items.size(), 1 + (int) (t / flight.step));
        // Skip missed paper sounds on slow frames instead of playing them all at once.
        if (nextSound == 0) playSound(OPEN, 1f);
        else if (due > nextSound) {
            int i = due - 2;
            float gain = LEVEL[i % LEVEL.length] * (float) Math.sqrt(flight.step / GiftFlight.INTERVAL);
            playSound(PAPER[ORDER[i % ORDER.length] - 1], gain);
        }
        nextSound = due;
        if (!bell && t >= Math.max(.144f, flight.last + .045f)) {
            bell = true;
            playSound(FINISH, 1f);
        }
    }

    private static void render(GuiGraphics graphics, int width, int height) {
        if (flight == null) return;
        var mc = Minecraft.getInstance();
        float t = (Util.getMillis() - start) / 1000f - GiftFlight.WINDUP;
        if (mc.player == null || t >= flight.last + 1.35f) {
            flight = null;
            LAYER.close();
            return;
        }
        audio(t);
        if (mc.options.hideGui || mc.screen != null) return;
        float release = GiftFlight.smooth((t - flight.last - .96f) / .39f);
        LAYER.draw(graphics, width, height, 1f - release, () -> flight.draw(graphics, width, height, t, release));
    }
}
