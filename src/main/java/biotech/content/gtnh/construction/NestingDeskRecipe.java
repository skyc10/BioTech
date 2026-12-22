package biotech.content.gtnh.construction;

import static gregtech.api.util.GTRecipeBuilder.INGOTS;
import static gregtech.api.util.GTRecipeBuilder.SECONDS;

import java.util.function.Function;

import net.minecraft.item.ItemStack;

import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TierEU;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;

/** Refit a plain records station. Keep the operating terminal and any named exhibits in place. */
public final class NestingDeskRecipe {

    private NestingDeskRecipe() {}

    public static void register(Function<String, ItemStack> lookup) {
        GTValues.RA.stdBuilder()
            .itemInputsUnified(
                lookup.apply("biotech:museum"),
                ItemList.Sensor_EV.get(1),
                ItemList.Cover_Screen.get(1),
                GTOreDictUnificator.get(OrePrefixes.plate, Materials.Titanium, 2))
            .nbtSensitive()
            .circuit(11)
            .fluidInputs(Materials.SolderingAlloy.getMolten(INGOTS))
            .itemOutputs(lookup.apply("biotech:nesting_desk"))
            .duration(10 * SECONDS)
            .eut(TierEU.RECIPE_EV)
            .addTo(RecipeMaps.assemblerRecipes);
    }
}
