package com.ashbill.trainresync.mixin.search;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import java.util.ArrayList;
import java.util.List;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "mezz.jei.library.gui.ingredients.RecipeSlotIngredients", remap = false)
public abstract class JeiDisplayMixin {
    @Shadow private List<ITypedIngredient<?>> displayIngredients;
    @Unique private boolean trainresync$checked;

    // OEI has already replaced the stacks. Leave the recipe, temporary overrides and linked blanks intact.
    @ModifyReturnValue(method = "getDisplayIngredients", at = @At("RETURN"))
    private List<ITypedIngredient<?>> trainresync$distinct(List<ITypedIngredient<?>> items) {
        if (trainresync$checked || items != displayIngredients || items.size() < 2) return items;
        trainresync$checked = true;
        List<ItemStack> seen = new ArrayList<>();
        List<ITypedIngredient<?>> unique = new ArrayList<>();
        for (var entry : items) {
            if (entry == null) return items;
            if (entry.getIngredient() instanceof ItemStack stack) {
                if (seen.stream().anyMatch(other -> ItemStack.matches(stack, other))) continue;
                seen.add(stack);
            }
            unique.add(entry);
        }
        if (unique.size() != items.size()) displayIngredients = List.copyOf(unique);
        return displayIngredients;
    }
}
