package biotech.content.gtnh.corridor;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;
import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.util.GTOreDictUnificator;

/** Refit a ring window with two ZPM arms for removing the old shell. */
public final class MoltingWallRecipe {

    private MoltingWallRecipe() {}

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:ring_window"),
                ItemList.Hull_ZPM.get(1),
                ItemList.Robot_Arm_ZPM.get(2),
                ItemList.Sensor_ZPM.get(1),
                GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.TungstenSteel, 2))
            .nbtSensitive()
            .circuit(3)
            .fluidInputs(Materials.SolderingAlloy.getMolten(6 * INGOTS))
            .itemOutputs(lookup.apply("biotech:molting_wall"))
            .duration(30 * SECONDS)
            .eut(TierEU.RECIPE_ZPM)
            .addTo(assemblerRecipes);
    }
}
