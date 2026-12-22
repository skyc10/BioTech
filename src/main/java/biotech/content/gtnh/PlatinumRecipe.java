package biotech.content.gtnh;

import java.util.Arrays;
import java.util.Random;

import net.minecraft.item.ItemStack;

import bartworks.system.material.WerkstoffLoader;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTRecipe;

/** Validates the GTNH 2.9.3 sifter contract. Never substitutes a recipe if the pack changes. */
public final class PlatinumRecipe {

    public static final int BASE_TICKS = 600;
    private static final int[] CHANCES = { 1000, 1000, 1000, 1000, 1000, 1000, 1000, 1000, 1500 };

    public static int rollsPerUnit() {
        return CHANCES.length;
    }

    public final String error;
    public final ItemStack input, output;
    public final int ticks, power, maximumPerUnit;

    private final GTRecipe recipe;

    private PlatinumRecipe(String error) {
        this.error = error;
        recipe = null;
        input = output = null;
        ticks = power = maximumPerUnit = 0;
    }

    private PlatinumRecipe(GTRecipe source) {
        error = null;
        recipe = source.copy();
        // GTRecipe.copy() copies the stacks but shares the chance arrays.
        recipe.mOutputChances = source.mOutputChances.clone();
        input = recipe.mInputs[0].copy();
        output = recipe.mOutputs[0].copy();
        ticks = recipe.mDuration;
        power = recipe.mEUt;
        maximumPerUnit = recipe.mOutputs.length;
    }

    /** After BartWorks loadComplete. The client can inspect the contract, only the server rolls it. */
    public static PlatinumRecipe discover() {
        try {
            ItemStack crude = WerkstoffLoader.PTSaltCrude.get(OrePrefixes.dust);
            ItemStack refined = WerkstoffLoader.PTSaltRefined.get(OrePrefixes.dust);
            if (!singleDust(crude) || !singleDust(refined) || crude.isItemEqual(refined)) {
                return new PlatinumRecipe("Missing or invalid BartWorks platinum salt dusts");
            }

            GTRecipe[] matches = RecipeMaps.sifterRecipes.findRecipeQuery()
                .items(crude)
                .voltage(TierEU.LV)
                .findAll()
                .limit(2)
                .toArray(GTRecipe[]::new);
            if (matches.length == 0) return new PlatinumRecipe("No LV sifter recipe for platinum salt");
            if (matches.length > 1) return new PlatinumRecipe("Ambiguous LV platinum salt recipes");

            GTRecipe found = matches[0];
            if (found.mInputs.length != 1 || !ItemStack.areItemStacksEqual(crude, found.mInputs[0])
                || found.getInputChance(0) != 10000) {
                return new PlatinumRecipe("Unexpected platinum salt input or consumption chance");
            }
            if (!found.mEnabled || found.mFakeRecipe
                || found.mNeedsEmptyOutput
                || found.mFluidInputs.length != 0
                || found.mFluidOutputs.length != 0
                || found.mSpecialItems != null
                || found.mSpecialValue != 0
                || !found.getMetadataStorage()
                    .getEntries()
                    .isEmpty()) {
                return new PlatinumRecipe("Unsupported platinum salt recipe conditions");
            }
            if (found.mDuration != BASE_TICKS || found.mEUt != TierEU.RECIPE_LV) {
                return new PlatinumRecipe("Unexpected platinum salt duration or power");
            }
            if (found.mOutputs.length != CHANCES.length || !Arrays.equals(found.mOutputChances, CHANCES)) {
                return new PlatinumRecipe("Unexpected platinum salt output chances");
            }
            for (ItemStack stack : found.mOutputs) {
                if (!ItemStack.areItemStacksEqual(refined, stack)) {
                    return new PlatinumRecipe("Unexpected refined platinum salt output");
                }
            }
            return new PlatinumRecipe(found);
        } catch (RuntimeException | LinkageError failure) {
            return new PlatinumRecipe("Platinum salt lookup failed: " + failure);
        }
    }

    private static boolean singleDust(ItemStack stack) {
        return stack != null && stack.getItem() != null && stack.stackSize == 1 && !stack.hasTagCompound();
    }

    /** Independent per-unit rolls, in the same slot order the server uses. Never expose the live GT array. */
    public int[] chances() {
        return recipe == null ? new int[0] : recipe.mOutputChances.clone();
    }

    /** Roll once per committed batch. The controller persists the result, including zero. */
    public int roll(Random random, int units) {
        if (error != null) throw new IllegalStateException(error);
        if (units < 1 || units > Integer.MAX_VALUE / maximumPerUnit) {
            throw new IllegalArgumentException("Invalid parallel count");
        }
        int count = 0;
        for (int unit = 0; unit < units; unit++) {
            for (int slot = 0; slot < maximumPerUnit; slot++) {
                if (recipe.rollOutput(random.nextInt(10000), slot) != null) count++;
            }
        }
        return count;
    }
}
