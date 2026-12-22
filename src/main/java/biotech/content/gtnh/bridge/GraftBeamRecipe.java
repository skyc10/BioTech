package biotech.content.gtnh.bridge;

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

/** One-way beam for the physical support frames used by the shore workshop. */
public final class GraftBeamRecipe {

    public static final String STATION = "graft_beam";

    private GraftBeamRecipe() {}

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:honey_membrane"),
                ItemList.Hull_LuV.get(1),
                ItemList.Conveyor_Module_LuV.get(2),
                ItemList.Sensor_LuV.get(1),
                GTOreDictUnificator.get(OrePrefixes.frameGt, Materials.TungstenSteel, 2))
            .nbtSensitive()
            .circuit(2)
            .fluidInputs(Materials.SolderingAlloy.getMolten(4 * INGOTS))
            .itemOutputs(lookup.apply("biotech:" + STATION))
            .duration(20 * SECONDS)
            .eut(TierEU.RECIPE_LuV)
            .addTo(assemblerRecipes);
    }
}
