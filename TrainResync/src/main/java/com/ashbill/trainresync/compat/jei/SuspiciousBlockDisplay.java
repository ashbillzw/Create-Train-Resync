package com.ashbill.trainresync.compat.jei;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import net.mehvahdjukaar.supplementaries.common.items.crafting.SusRecipe;
import net.minecraft.client.Minecraft;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapelessRecipe;

import java.util.ArrayList;
import java.util.List;

public final class SuspiciousBlockDisplay extends ShapelessRecipe implements ICraftingCategoryExtension {
    private final ItemStack example;

    private SuspiciousBlockDisplay(CraftingRecipe recipe, Ingredient block, ItemStack example) {
        super(recipe.getId(), "sus_crafting", recipe.category(), example,
                NonNullList.of(Ingredient.EMPTY, block, Ingredient.of(Items.APPLE)));
        this.example = example;
    }

    public static List<CraftingRecipe> replaceExamples(List<CraftingRecipe> displays) {
        // Supplementaries 3.1.18 gives every suspicious block example the same slime ball ID.
        if (displays.isEmpty() || !"sus_crafting".equals(displays.get(0).getGroup())
                || !displays.get(0).getId().equals(new ResourceLocation("supplementaries", "slime_ball"))) return displays;

        var level = Minecraft.getInstance().level;
        if (level == null) return List.of();
        var recipes = level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(SusRecipe.class::isInstance).toList();
        List<CraftingRecipe> fixed = new ArrayList<>();
        for (var display : displays) {
            Ingredient block = display.getIngredients().get(0);
            var grid = new TransientCraftingContainer(null, 2, 1,
                    NonNullList.of(ItemStack.EMPTY, block.getItems()[0].copy(), new ItemStack(Items.APPLE)));
            for (var recipe : recipes) {
                if (!recipe.matches(grid, level)) continue;
                fixed.add(new SuspiciousBlockDisplay(recipe, block, recipe.assemble(grid, level.registryAccess())));
                break;
            }
        }
        return fixed;
    }

    @Override public ResourceLocation getRegistryName() {
        return getId();
    }

    @Override public void setRecipe(IRecipeLayoutBuilder builder, ICraftingGridHelper grid, IFocusGroup focuses) {
        grid.createAndSetOutputs(builder, List.of(example)).addRichTooltipCallback((slot, tooltip) -> {
            tooltip.add(Component.translatable("trainresync.jei.suspicious.hide"));
            tooltip.add(Component.translatable("trainresync.jei.suspicious.brush"));
        });
        grid.createAndSetIngredients(builder, getIngredients(), 0, 0);
    }
}
