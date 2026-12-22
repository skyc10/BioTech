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

/** Upgrade a plain bud wall. A working wall borrows a real die and has none built in. */
public final class ToolWallRecipe {

    private ToolWallRecipe() {}

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:bud_wall"),
                ItemList.Robot_Arm_IV.get(1),
                ItemList.Sensor_IV.get(1),
                GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.TungstenSteel, 1))
            .nbtSensitive()
            .circuit(1)
            .fluidInputs(Materials.SolderingAlloy.getMolten(2 * INGOTS))
            .itemOutputs(lookup.apply("biotech:tool_wall"))
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_IV)
            .addTo(assemblerRecipes);
    }
}
