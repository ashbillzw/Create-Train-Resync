package com.ashbill.trainresync.mixin.cookery;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.kitchen.StockpotBlockEntity;
import com.github.ysbbbbbb.kaleidoscopecookery.crafting.serializer.StockpotRecipeSerializer;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import vectorwing.farmersdelight.common.crafting.CookingPotRecipe;

@Mixin(value = StockpotBlockEntity.class, remap = false)
public abstract class StockpotCarrierMixin {
    @Shadow private ResourceLocation recipeId;

    // Converted recipes keep their Farmer's Delight ID but aren't registered as stockpot recipes.
    @ModifyExpressionValue(method = "takeOutProduct", at = @At(value = "FIELD",
            target = "Lcom/github/ysbbbbbb/kaleidoscopecookery/crafting/serializer/StockpotRecipeSerializer;DEFAULT_CARRIER:Lnet/minecraft/world/item/crafting/Ingredient;"))
    private Ingredient trainresync$carrier(Ingredient fallback, Level level) {
        if (!StockpotRecipeSerializer.EMPTY_ID.equals(recipeId)
                && level.getRecipeManager().byKey(recipeId).orElse(null) instanceof CookingPotRecipe recipe)
            return Ingredient.of(recipe.getOutputContainer());
        return fallback;
    }
}
