package com.ashbill.trainresync.mixin.railways;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.railwayteam.railways.content.bogey_menu.handler.BogeyMenuEventsHandler;
import com.railwayteam.railways.content.cycle_menu.TagCycleHandlerClient;
import com.railwayteam.railways.registry.CRKeys;
import com.simibubi.create.AllBlocks;
import java.util.function.Predicate;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = {BogeyMenuEventsHandler.class, TagCycleHandlerClient.class}, remap = false)
abstract class BogeyMenuMixin {
    // Create queues both screens, so apply the same hand rule to both handlers.
    @WrapOperation(method = "onKeyInput", at = @At(value = "INVOKE",
            target = "Lcom/railwayteam/railways/util/EntityUtils;isHolding(Lnet/minecraft/world/entity/player/Player;Ljava/util/function/Predicate;)Z"))
    private static boolean trainresync$preferMainHand(Player player, Predicate<ItemStack> matches, Operation<Boolean> original) {
        if (!original.call(player, matches)) return false;
        ItemStack main = player.getMainHandItem();
        if (matches.test(main)) return true;

        var bogey = CRKeys.BOGEY_MENU.getKeybind();
        var cycle = CRKeys.CYCLE_MENU.getKeybind();
        return bogey.isUnbound() || !bogey.getKey().equals(cycle.getKey())
                || bogey.getKeyModifier() != cycle.getKeyModifier()
                || (!AllBlocks.RAILWAY_CASING.isIn(main)
                && TagCycleHandlerClient.CYCLE_TRACKER.getCycleTag(main.getItem()) == null);
    }
}
