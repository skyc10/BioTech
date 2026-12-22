package biotech.content.gtnh.guide;

import static bartworks.system.material.WerkstoffLoader.CalciumChloride;
import static bartworks.system.material.WerkstoffLoader.PTRawPowder;
import static gregtech.api.enums.OrePrefixes.dust;
import static gregtech.api.recipe.RecipeMaps.chemicalReactorRecipes;
import static gregtech.api.recipe.RecipeMaps.packagerRecipes;

import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.FurnaceRecipes;

import biotech.content.gtnh.PlatinumRecipe;
import biotech.content.gtnh.platinum.PlatinumRecipes.Delivery;
import biotech.content.gtnh.platinum.RecipeContract;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTRecipe;

/** Match each downstream guide independently. No extra recipe, fallback material or inventory mutation. */
final class PlatinumFinishing {

    private PlatinumFinishing() {}

    /** A physical schematic in slot two matches a zero-size GT ingredient. It is not a circuit or a cost. */
    static GTRecipe pack(Delivery loop, boolean salt) {
        try {
            ItemStack tiny = loop.item(salt ? 0 : 1);
            ItemStack powder = salt ? PlatinumRecipe.discover().input : PTRawPowder.get(dust);
            if (!GuideBook.exists(powder) || !ItemList.Schematic_Dust.hasBeenSet()) return null;
            tiny.stackSize = 9;
            GTRecipe[] matches = packagerRecipes.findRecipeQuery()
                .items(tiny, ItemList.Schematic_Dust.get(1))
                .voltage(TierEU.LV)
                .findAll()
                .limit(2)
                .toArray(GTRecipe[]::new);
            if (matches.length != 1) return null;
            GTRecipe recipe = matches[0];
            if (!recipe.mEnabled || recipe.mFakeRecipe
                || recipe.mSpecialItems != null
                || recipe.mNeedsEmptyOutput
                || recipe.mSpecialValue != 0
                || !recipe.getMetadataStorage()
                    .getEntries()
                    .isEmpty()
                || recipe.mFluidInputs.length != 0
                || recipe.mFluidOutputs.length != 0
                || recipe.mInputs.length != 2
                || recipe.mOutputs.length != 1
                || !ItemStack.areItemStacksEqual(tiny, recipe.mInputs[0])
                || !ItemStack.areItemStacksEqual(ItemList.Schematic_Dust.get(0), recipe.mInputs[1])
                || !ItemStack.areItemStacksEqual(powder, recipe.mOutputs[0])
                || recipe.getInputChance(0) != 10000
                || recipe.getInputChance(1) != 10000
                || recipe.getOutputChance(0) != 10000
                || recipe.mEUt != 4
                || recipe.mDuration != 100) return null;
            return recipe.copy();
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }

    static GTRecipe reduce() {
        try {
            return new RecipeContract("platinum_reduction", chemicalReactorRecipes, TierEU.LV, TierEU.RECIPE_LV, 30)
                .in("raw_powder", PTRawPowder.get(dust, 4))
                .in("calcium", Materials.Calcium.getDust(1))
                .out("platinum", Materials.Platinum.getDust(2))
                .out("calcium_chloride", CalciumChloride.get(dust, 3))
                .match()
                .copy();
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }

    static ItemStack smeltingInput(ItemStack ingot) {
        try {
            ItemStack powder = Materials.Platinum.getDust(1);
            if (!GuideBook.exists(powder) || !GuideBook.exists(ingot)) return null;
            ItemStack actual = FurnaceRecipes.smelting()
                .getSmeltingResult(powder);
            return ItemStack.areItemStacksEqual(ingot, actual) ? powder : null;
        } catch (RuntimeException | LinkageError failure) {
            return null;
        }
    }
}
