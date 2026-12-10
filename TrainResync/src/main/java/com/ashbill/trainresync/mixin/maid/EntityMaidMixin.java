package com.ashbill.trainresync.mixin.maid;

import com.ashbill.trainresync.chat.PlayerNotice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.entity.player.Player;
import net.minecraft.network.chat.Component;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;

import com.ashbill.trainresync.AdminIsOwner;


@Mixin(value = EntityMaid.class, remap = false)
public abstract class EntityMaidMixin {

    @ModifyExpressionValue(
        method = "mobInteract",
        at = @At(
            value = "INVOKE",
            target = "Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;isOwnedBy(Lnet/minecraft/world/entity/LivingEntity;)Z"
        ),
        remap = true
    )
    private boolean trainresync$allowAdminInteractMaid(boolean original, @Local Player playerIn) {
        if (!original && playerIn.hasPermissions(2) && ((EntityMaid) (Object) this).getOwnerUUID() != null) {
            if (!playerIn.level().isClientSide)
                PlayerNotice.chat(playerIn, Component.literal("[AshBill] 提示：您正在使用管理员权限强行访问女仆喵（其他主人的）"));
            return true;
        }
        return original;
    }

    @ModifyExpressionValue(
        method = "canBeLeashed",
        at = @At(
            value = "INVOKE",
            target = "Lcom/github/tartaricacid/touhoulittlemaid/entity/passive/EntityMaid;isOwnedBy(Lnet/minecraft/world/entity/LivingEntity;)Z"
        ),
        remap = true
    )
    public boolean trainresync$allowAdminLeashMaid(boolean original, @Local Player playerIn) {
        return AdminIsOwner.trainresync$adminIsOwner(original, playerIn);
    }
}
