package com.ashbill.trainresync.mixin.create;

import com.google.gson.JsonElement;
import com.llamalad7.mixinextras.sugar.Local;
import com.simibubi.create.content.processing.basin.BasinBlockEntity;
import com.simibubi.create.content.processing.basin.BasinOperatingBlockEntity;
import com.simibubi.create.content.processing.basin.BasinRecipe;
import com.simibubi.create.content.processing.burner.BlazeBurnerBlock.HeatLevel;
import com.simibubi.create.foundation.fluid.FluidIngredient;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

@Mixin(value = BasinOperatingBlockEntity.class, remap = false)
abstract class BasinHeatPriorityMixin {
    @Shadow protected Recipe<?> currentRecipe;
    @Shadow protected abstract List<Recipe<?>> getMatchingRecipes();
    @Unique private HeatLevel trainresync$lastHeat;

    @Inject(method = "updateBasin", at = @At(value = "INVOKE", target =
            "Lcom/simibubi/create/content/processing/basin/BasinOperatingBlockEntity;startProcessingBasin()V"))
    private void trainresync$selectHeat(CallbackInfoReturnable<Boolean> ci,
            @Local Optional<BasinBlockEntity> basin, @Local List<Recipe<?>> matches) {
        if (currentRecipe instanceof BasinRecipe selected) {
            trainresync$lastHeat = trainresync$heat(basin.orElseThrow());
            currentRecipe = trainresync$preferHotter(selected, matches);
        }
    }

    // The press and mixer can repeat the previous recipe without calling updateBasin.
    @Inject(method = "applyBasinRecipe", cancellable = true, at = @At(value = "INVOKE", target =
            "Lcom/simibubi/create/content/processing/basin/BasinRecipe;apply(Lcom/simibubi/create/content/processing/basin/BasinBlockEntity;Lnet/minecraft/world/item/crafting/Recipe;)Z"))
    private void trainresync$checkHeatChange(CallbackInfo ci, @Local BasinBlockEntity basin) {
        if (!(currentRecipe instanceof BasinRecipe selected)) return;
        HeatLevel heat = trainresync$heat(basin);
        if (heat == trainresync$lastHeat) return;
        trainresync$lastHeat = heat;
        if (trainresync$preferHotter(selected, getMatchingRecipes()) != selected) {
            // Restart with the new recipe's own processing time before consuming anything.
            currentRecipe = null;
            ci.cancel();
        }
    }

    @Unique
    private static HeatLevel trainresync$heat(BasinBlockEntity basin) {
        return BasinBlockEntity.getHeatLevelOf(basin.getLevel().getBlockState(basin.getBlockPos().below()));
    }

    @Unique
    private static BasinRecipe trainresync$preferHotter(BasinRecipe best, List<Recipe<?>> matches) {
        // Create has already checked the burner, output filter and available inputs.
        for (Recipe<?> recipe : matches) {
            if (recipe instanceof BasinRecipe candidate && candidate.getType() == best.getType()
                    && candidate.getRequiredHeat().compareTo(best.getRequiredHeat()) > 0
                    && trainresync$sameInputs(best.getIngredients(), candidate.getIngredients(), Ingredient::toJson)
                    && trainresync$sameInputs(best.getFluidIngredients(), candidate.getFluidIngredients(), FluidIngredient::serialize)) {
                best = candidate;
            }
        }
        return best;
    }

    @Unique
    private static <T> boolean trainresync$sameInputs(List<T> left, List<T> right, Function<T, JsonElement> key) {
        if (left.size() != right.size()) return false;
        if (left.isEmpty()) return true;
        List<JsonElement> remaining = new ArrayList<>(left.size());
        for (T ingredient : left) remaining.add(key.apply(ingredient));
        for (T ingredient : right) if (!remaining.remove(key.apply(ingredient))) return false;
        return true;
    }
}
