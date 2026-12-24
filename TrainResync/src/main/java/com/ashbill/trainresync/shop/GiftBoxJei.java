package com.ashbill.trainresync.shop;

import com.ashbill.trainresync.shop.GiftBox.Kind;
import com.simibubi.create.compat.jei.category.CreateRecipeCategory;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import java.util.Arrays;
import java.util.List;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

@JeiPlugin
public final class GiftBoxJei implements IModPlugin {
    private static final RecipeType<Kind> TYPE = RecipeType.create("trainresync", "draw", Kind.class);

    @Override public ResourceLocation getPluginUid() { return TYPE.getUid(); }

    @Override public void registerCategories(IRecipeCategoryRegistration registration) {
        if (!ModList.get().isLoaded("numismatics")) return;
        var gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(new Category(gui.createDrawableItemStack(ServerShop.box(Kind.NORMAL))));
    }

    @Override public void registerRecipes(IRecipeRegistration registration) {
        if (ModList.get().isLoaded("numismatics")) registration.addRecipes(TYPE, List.of(Kind.values()));
    }

    private record Category(IDrawable icon) implements IRecipeCategory<Kind> {
        @Override public RecipeType<Kind> getRecipeType() { return TYPE; }
        @Override public Component getTitle() { return Component.translatable("trainresync.jei.draw"); }
        @Override public IDrawable getIcon() { return icon; }
        @Override public int getWidth() { return 172; }
        @Override public int getHeight() { return 36; }

        @Override public void setRecipe(IRecipeLayoutBuilder layout, Kind kind, IFocusGroup focus) {
            layout.addSlot(RecipeIngredientRole.INPUT, 5, 10)
                    .setBackground(CreateRecipeCategory.getRenderedSlot(), -1, -1)
                    .addItemStack(ServerShop.box(kind));
            int[] chances = kind.percentages();
            int x = 75 + 13 * (int) Arrays.stream(chances).filter(p -> p == 0).count();
            for (int tier = 0; tier < chances.length; tier++) {
                int chance = chances[tier];
                if (chance == 0) continue;
                // Create's float formatter displays 0.01f as "<1%". Keep the exact integer.
                layout.addSlot(RecipeIngredientRole.OUTPUT, x, 10)
                        .setBackground(CreateRecipeCategory.getRenderedSlot(chance / 100f), -1, -1)
                        .addTooltipCallback((slot, lines) -> lines.add(1, Component.translatable(
                                "create.recipe.processing.chance", chance).withStyle(ChatFormatting.GOLD)))
                        .addItemStack(ServerShop.envelope(tier));
                x += 26;
            }
        }

        @Override public void draw(Kind kind, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
            AllGuiTextures.JEI_ARROW.render(graphics, 27, 13);
        }
    }
}
