package com.ashbill.trainresync.schedule;

import com.simibubi.create.AllItems;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;

@Mod.EventBusSubscriber(modid = "trainresync", bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ScheduleCopyRecipe extends CustomRecipe {
    private static final RecipeSerializer<ScheduleCopyRecipe> SERIALIZER =
            new SimpleCraftingRecipeSerializer<>(ScheduleCopyRecipe::new);

    private ScheduleCopyRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(ForgeRegistries.Keys.RECIPE_SERIALIZERS,
                new ResourceLocation("trainresync", "schedule_copy"), () -> SERIALIZER);
    }

    private static ItemStack original(CraftingContainer grid) {
        ItemStack written = ItemStack.EMPTY;
        boolean blank = false;
        for (int i = 0; i < grid.getContainerSize(); i++) {
            ItemStack stack = grid.getItem(i);
            if (stack.isEmpty()) continue;
            if (!AllItems.SCHEDULE.isIn(stack) || stack.getCount() != 1) return ItemStack.EMPTY;
            if (!stack.hasTag()) {
                if (blank) return ItemStack.EMPTY;
                blank = true;
            } else {
                var schedule = stack.getTagElement("Schedule");
                if (!written.isEmpty() || schedule == null || schedule.getList("Entries", Tag.TAG_COMPOUND).isEmpty())
                    return ItemStack.EMPTY;
                written = stack;
            }
        }
        return blank ? written : ItemStack.EMPTY;
    }

    @Override
    public boolean matches(CraftingContainer grid, Level level) {
        return !original(grid).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingContainer grid, RegistryAccess registries) {
        // Leaving a schedule in the grid lets shift-click continue into Create's schedule_clear recipe.
        return original(grid).copyWithCount(2);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }
}
