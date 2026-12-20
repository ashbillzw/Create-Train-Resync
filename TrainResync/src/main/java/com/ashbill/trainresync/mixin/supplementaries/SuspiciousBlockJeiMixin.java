package com.ashbill.trainresync.mixin.supplementaries;

import com.ashbill.trainresync.compat.jei.SuspiciousBlockDisplay;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
import net.minecraft.world.item.crafting.CraftingRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.List;
import java.util.function.Consumer;

@Mixin(targets = "net.mehvahdjukaar.supplementaries.integration.JEICompat", remap = false)
public abstract class SuspiciousBlockJeiMixin implements IModPlugin {
    @Override
    public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registration) {
        registration.getCraftingCategory().addCategoryExtension(SuspiciousBlockDisplay.class, display -> display);
    }

    @ModifyArg(method = "registerRecipes", at = @At(value = "INVOKE", target =
            "Lnet/mehvahdjukaar/supplementaries/common/items/crafting/SpecialRecipeDisplays;registerCraftingRecipes(Ljava/util/function/Consumer;)V"))
    private Consumer<List<CraftingRecipe>> trainresync$fixSusDisplays(Consumer<List<CraftingRecipe>> register) {
        return recipes -> register.accept(SuspiciousBlockDisplay.replaceExamples(recipes));
    }
}
